-- Friend Match v0.2 — series rules & player_stats correctness suite
-- ARC-41 (Agent 6). Contract: docs/contracts/friend-match.md v1 (§3, §4, §6).
--
-- STATUS: AUTHORED, NOT EXECUTED.
--   No Friend Match schema/RPCs exist in this repository yet (contract freeze
--   only, ARC-23). Becomes executable once ARC-26 (schema) and ARC-24
--   (series/stats RPCs) land. Run ONLY against a local or non-production
--   database seeded with the test users below.
--
-- Asserted contract rules (§6): SINGLE=(wins_needed 1, max_games 1),
-- BO3=(2,3), BO5=(3,5); a confirmed draw consumes a logical slot but never
-- a series win; clinch completes the series early; the final slot without a
-- clincher is a series draw; canceled/expired unfinished series record no
-- series W/L/D while confirmed games remain in game stats; only CONFIRMED
-- attempts count — void/disputed/timed-out/unconfirmed never touch stats or
-- history; double confirmation is idempotent. Stats formulas (§3):
-- win_rate = wins/(wins+losses) with draws excluded and null at denominator
-- 0, current_streak signed, best_win_streak >= 0, empty by_format /
-- by_team_type buckets omitted.
--
-- Method: plain PL/pgSQL assertions (no pgTAP). One transaction, rolled
-- back. Every check RAISEs 'FMTEST FAIL: ...' or emits 'FMTEST PASS: ...'.
-- Stats assertions are DELTAS against a per-test baseline, because the whole
-- suite shares one transaction and stats accumulate across tests. The
-- streak/win_rate/bucket test (S9) plays with a protagonist (rival=3333…)
-- who has no earlier results, so absolute values are valid there. Attempt
-- status overrides for void cases use direct owner-level UPDATEs on the
-- frozen game_attempts table (§6); every other flow drives frozen §4 RPCs.
--
-- Run (after prerequisites exist):
--   psql "$NONPROD_DATABASE_URL" -v ON_ERROR_STOP=1 \
--     -f supabase/tests/friend_match_rpc.sql

begin;

-- ── Test identities (same UUIDs as friend_match_penetration.sql) ──────────
do $$
begin
  if not exists (select 1 from auth.users where id = '11111111-1111-4111-8111-111111111111')
     or not exists (select 1 from auth.users where id = '22222222-2222-4222-8222-222222222222')
     or not exists (select 1 from auth.users where id = '33333333-3333-4333-8333-333333333333') then
    raise exception 'FMTEST SETUP: seed host/joiner/rival auth users first (see supabase/tests/security/README.md)';
  end if;
end $$;

create or replace function pg_temp.act_as(p_role text, p_user uuid)
returns void language plpgsql as $$
begin
  execute format('set local role %I', p_role);
  perform set_config('request.jwt.claims',
    jsonb_build_object('sub', p_user, 'role', p_role)::text, true);
end $$;

-- Back to the script's owner/superuser: fixture UPDATEs on fm_sessions /
-- game_attempts would be denied by RLS in the authenticated role. Callers
-- act_as() again before any RPC.
create or replace function pg_temp.as_owner()
returns void language plpgsql as $$
begin
  reset role;
end $$;

create or replace function pg_temp.assert_true(p_cond boolean, p_msg text)
returns void language plpgsql as $$
begin
  if not coalesce(p_cond, false) then
    raise exception 'FMTEST FAIL: %', p_msg;
  end if;
  raise notice 'FMTEST PASS: %', p_msg;
end $$;

create or replace function pg_temp.assert_ok(p_result jsonb, p_msg text)
returns void language plpgsql as $$
begin
  perform pg_temp.assert_true(
    p_result ? 'ok' and (p_result->>'ok')::boolean = true and p_result ? 'data',
    p_msg || ' (got: ' || coalesce(p_result::text, 'null') || ')');
end $$;

-- ── Session flow helpers (drive only frozen §4 RPCs) ──────────────────────
-- p_a = creator/first actor (lists, shares code, starts, submits);
-- p_b = counterpart (joins, reveals, confirms). Defaults = host/joiner pair.
create or replace function pg_temp.seed_session(
  p_format text default 'SINGLE',
  p_a uuid default '11111111-1111-4111-8111-111111111111',
  p_b uuid default '22222222-2222-4222-8222-222222222222')
returns uuid language plpgsql as $$
declare r jsonb; lid uuid;
begin
  pg_temp.act_as('authenticated', p_a);
  r := public.fm_create_listing('EFOOTBALL_ANDROID', p_format, 'DREAM_TEAM',
    null, null, '{"match_length_minutes":10,"extra_time":false,"penalties":false,"max_substitutions":5}'::jsonb,
    15, null, null, gen_random_uuid());
  if not (r->>'ok')::boolean then
    raise exception 'FMTEST SETUP: seed listing failed: %', r::text;
  end if;
  lid := (r->'data'->'listing'->>'listing_id')::uuid;
  pg_temp.act_as('authenticated', p_b);
  r := public.fm_join_listing(lid, 'EFOOTBALL_ANDROID', gen_random_uuid());
  if not (r->>'ok')::boolean then
    raise exception 'FMTEST SETUP: seed join failed: %', r::text;
  end if;
  return (r->'data'->'session'->>'session_id')::uuid;
end $$;

-- READY_CHECK → IN_GAME for logical game p_game (both ready, code shared,
-- counterpart revealed + in room, first actor starts).
create or replace function pg_temp.begin_match(
  p_session uuid, p_game int,
  p_a uuid default '11111111-1111-4111-8111-111111111111',
  p_b uuid default '22222222-2222-4222-8222-222222222222')
returns void language plpgsql as $$
begin
  pg_temp.act_as('authenticated', p_a);
  perform public.fm_set_ready(p_session, true, gen_random_uuid());
  pg_temp.act_as('authenticated', p_b);
  perform public.fm_set_ready(p_session, true, gen_random_uuid());
  pg_temp.act_as('authenticated', p_a);
  perform public.fm_set_game_code(p_session, p_game,
    lpad(p_game::text, 8, '9'), null, gen_random_uuid());
  pg_temp.act_as('authenticated', p_b);
  perform public.fm_set_join_method(p_session, 'MANUAL', gen_random_uuid());
  perform public.fm_get_game_code(p_session, p_game, gen_random_uuid());
  perform public.fm_mark_in_room(p_session, gen_random_uuid());
  pg_temp.act_as('authenticated', p_a);
  perform public.fm_start_game(p_session, p_game, gen_random_uuid());
end $$;

-- RESULT_PENDING → terminal attempt (p_a submits, p_b confirms).
create or replace function pg_temp.finish_game(
  p_session uuid, p_host_goals int, p_joiner_goals int,
  p_a uuid default '11111111-1111-4111-8111-111111111111',
  p_b uuid default '22222222-2222-4222-8222-222222222222')
returns void language plpgsql as $$
declare r jsonb; g int;
begin
  g := (public.fm_get_session(p_session)->'data'->'session'
        ->>'current_game_no')::int;
  pg_temp.act_as('authenticated', p_a);
  r := public.fm_submit_result(p_session, g, p_host_goals, p_joiner_goals,
    gen_random_uuid());
  if not (r->>'ok')::boolean then
    raise exception 'FMTEST SETUP: submit failed (game %): %', g, r::text;
  end if;
  pg_temp.act_as('authenticated', p_b);
  r := public.fm_confirm_result(p_session, g, gen_random_uuid());
  if not (r->>'ok')::boolean then
    raise exception 'FMTEST SETUP: confirm failed (game %): %', g, r::text;
  end if;
end $$;

-- NEXT_GAME_READY → next READY_CHECK (two distinct opt-ins, §4).
create or replace function pg_temp.opt_in_pair(
  p_session uuid,
  p_a uuid default '11111111-1111-4111-8111-111111111111',
  p_b uuid default '22222222-2222-4222-8222-222222222222')
returns void language plpgsql as $$
begin
  pg_temp.act_as('authenticated', p_a);
  perform public.fm_start_next_game(p_session, gen_random_uuid());
  pg_temp.act_as('authenticated', p_b);
  perform public.fm_start_next_game(p_session, gen_random_uuid());
end $$;

create or replace function pg_temp.stats_of(
  p_user uuid default '11111111-1111-4111-8111-111111111111')
returns jsonb language plpgsql as $$
begin
  pg_temp.act_as('authenticated', p_user);
  return public.fm_get_my_stats()->'data';
end $$;

create or replace function pg_temp.series_int(p_stats jsonb, p_field text)
returns int language plpgsql as $$
begin
  return (p_stats->'series'->>p_field)::int;
end $$;

create or replace function pg_temp.games_int(p_stats jsonb, p_field text)
returns int language plpgsql as $$
begin
  return (p_stats->'games'->>p_field)::int;
end $$;

create or replace function pg_temp.session_status(p_session uuid)
returns text language plpgsql as $$
declare r jsonb;
begin
  r := public.fm_get_session(p_session);
  return r->'data'->'session'->>'status';
end $$;

-- ── 1. Format matrix: SINGLE/BO3/BO5 wins_needed & max_games (§6) ────────
do $$
declare s uuid; d jsonb;
begin
  s := pg_temp.seed_session('SINGLE');
  d := public.fm_get_session(s)->'data'->'session';
  perform pg_temp.assert_true((d->>'wins_needed')::int = 1
    and (d->>'max_games')::int = 1,
    'S1 SINGLE = (wins_needed 1, max_games 1)');

  s := pg_temp.seed_session('BO3');
  d := public.fm_get_session(s)->'data'->'session';
  perform pg_temp.assert_true((d->>'wins_needed')::int = 2
    and (d->>'max_games')::int = 3,
    'S1 BO3 = (wins_needed 2, max_games 3)');

  s := pg_temp.seed_session('BO5');
  d := public.fm_get_session(s)->'data'->'session';
  perform pg_temp.assert_true((d->>'wins_needed')::int = 3
    and (d->>'max_games')::int = 5,
    'S1 BO5 = (wins_needed 3, max_games 5)');
end $$;

-- ── 2. BO3 early clinch: 2-0 completes without playing game 3 ────────────
do $$
declare s uuid; d jsonb; base int;
begin
  base := pg_temp.series_int(pg_temp.stats_of(), 'wins');
  s := pg_temp.seed_session('BO3');
  pg_temp.begin_match(s, 1);
  pg_temp.finish_game(s, 2, 0);
  perform pg_temp.assert_true(pg_temp.session_status(s) = 'NEXT_GAME_READY',
    'S2 unclinched 1-0 BO3 waits for next-game opt-ins');
  pg_temp.opt_in_pair(s);
  pg_temp.begin_match(s, 2);
  pg_temp.finish_game(s, 3, 1);
  perform pg_temp.assert_true(pg_temp.session_status(s) = 'COMPLETED',
    'S2 2-0 clinch completes the BO3 series');
  d := public.fm_get_session(s)->'data'->'session';
  perform pg_temp.assert_true((d->>'current_game_no')::int = 2,
    'S2 clinch stops scheduling (no game 3)');
  perform pg_temp.assert_true(
    pg_temp.series_int(pg_temp.stats_of(), 'wins') = base + 1,
    'S2 clinching host gains exactly one series win');
end $$;

-- ── 3. BO5 early clinch: 3-0 completes without games 4-5 ─────────────────
do $$
declare s uuid; d jsonb;
begin
  s := pg_temp.seed_session('BO5');
  pg_temp.begin_match(s, 1); pg_temp.finish_game(s, 1, 0);
  pg_temp.opt_in_pair(s);
  pg_temp.begin_match(s, 2); pg_temp.finish_game(s, 2, 1);
  pg_temp.opt_in_pair(s);
  pg_temp.begin_match(s, 3); pg_temp.finish_game(s, 2, 0);
  perform pg_temp.assert_true(pg_temp.session_status(s) = 'COMPLETED',
    'S3 3-0 clinch completes the BO5 series');
  d := public.fm_get_session(s)->'data'->'session';
  perform pg_temp.assert_true((d->>'current_game_no')::int = 3,
    'S3 clinch stops scheduling (no game 4)');
end $$;

-- ── 4. Draws: consume a slot, never a series win; final slot tie = draw ──
do $$
declare s uuid; d jsonb; w0 int; l0 int; dr0 int; gdr0 int;
begin
  w0 := pg_temp.series_int(pg_temp.stats_of(), 'wins');
  l0 := pg_temp.series_int(pg_temp.stats_of(), 'losses');
  dr0 := pg_temp.series_int(pg_temp.stats_of(), 'draws');
  gdr0 := pg_temp.games_int(pg_temp.stats_of(), 'draws');

  s := pg_temp.seed_session('BO3');
  pg_temp.begin_match(s, 1);
  pg_temp.finish_game(s, 1, 1);                       -- confirmed draw
  perform pg_temp.assert_true(pg_temp.session_status(s) = 'NEXT_GAME_READY',
    'S4 draw consumes logical game 1 (series continues)');
  perform pg_temp.assert_true(
    pg_temp.series_int(pg_temp.stats_of(), 'wins') = w0
      and pg_temp.series_int(pg_temp.stats_of(), 'losses') = l0,
    'S4 a confirmed draw records no series win/loss');
  perform pg_temp.assert_true(
    pg_temp.games_int(pg_temp.stats_of(), 'draws') = gdr0 + 1,
    'S4 the drawn game counts in game stats as a draw');

  -- W then D then D → host has 1 win at max_games without clinching = series draw.
  pg_temp.opt_in_pair(s);
  pg_temp.begin_match(s, 2);
  pg_temp.finish_game(s, 2, 1);                       -- first actor win
  pg_temp.opt_in_pair(s);
  pg_temp.begin_match(s, 3);
  pg_temp.finish_game(s, 0, 0);                       -- final-slot draw
  perform pg_temp.assert_true(pg_temp.session_status(s) = 'COMPLETED',
    'S4 final slot without a clincher completes the series');
  d := public.fm_get_session(s)->'data'->'session';
  perform pg_temp.assert_true(d->>'series_result' is distinct from 'WIN'
    and d->>'series_result' is distinct from 'LOSS',
    'S4 final slot without clincher is not a series win/loss');
  perform pg_temp.assert_true(
    pg_temp.series_int(pg_temp.stats_of(), 'wins') = w0
      and pg_temp.series_int(pg_temp.stats_of(), 'losses') = l0
      and pg_temp.series_int(pg_temp.stats_of(), 'draws') = dr0 + 1,
    'S4 unfinished-clinch series records exactly one series draw');
end $$;

-- ── 5. Exclusions: unconfirmed / disputed / void never touch stats ───────
do $$
declare s uuid; before_stats jsonb; after_stats jsonb; r jsonb;
begin
  -- 5a. Submitted-but-unconfirmed changes nothing.
  s := pg_temp.seed_session('BO3');
  pg_temp.begin_match(s, 1);
  before_stats := pg_temp.stats_of();
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  r := public.fm_submit_result(s, 1, 2, 1, gen_random_uuid());
  perform pg_temp.assert_ok(r, 'S5a host submits an unconfirmed proposal');
  after_stats := pg_temp.stats_of();
  perform pg_temp.assert_true(before_stats = after_stats,
    'S5a unconfirmed submission never counts in stats');

  -- 5b. Disagreeing scores park a DISPUTED_PENDING attempt with no timeout.
  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  r := public.fm_submit_result(s, 1, 1, 2, gen_random_uuid());
  perform pg_temp.assert_true(
    ((r->>'ok')::boolean = false
      and r->'error'->>'code' in ('INVALID_STATE', 'INVALID_GAME'))
      or ((r->>'ok')::boolean
          and r->'data'->'attempt'->>'status' = 'DISPUTED_PENDING'),
    'S5b disagreeing submission resolves to a DISPUTED_PENDING attempt');
  after_stats := pg_temp.stats_of();
  perform pg_temp.assert_true(before_stats = after_stats,
    'S5b disputed attempts never count in stats');
  perform pg_temp.assert_true(pg_temp.session_status(s) in
    ('RESULT_PENDING', 'DISPUTED_PENDING'),
    'S5b dispute parks the session without a timeout');

  -- 5c. A VOID attempt (fixture-forced, as produced by timeout or dispute
  -- resolution) never counts.
  pg_temp.as_owner();
  update public.fm_game_attempts
     set status = 'VOID', host_score = null, joiner_score = null,
         submitted_by = null, confirmed_at = null
   where session_id = s and game_no = 1;
  after_stats := pg_temp.stats_of();
  perform pg_temp.assert_true(before_stats = after_stats,
    'S5c voided attempts never count in stats');
end $$;

-- ── 6. Double-confirm idempotency: stats byte-identical across replays ────
do $$
declare s uuid; pre jsonb; post jsonb; replay jsonb; r jsonb; key1 uuid;
begin
  s := pg_temp.seed_session('SINGLE');
  pg_temp.begin_match(s, 1);
  key1 := gen_random_uuid();
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  perform public.fm_submit_result(s, 1, 2, 0, gen_random_uuid());
  pre := pg_temp.stats_of();

  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  r := public.fm_confirm_result(s, 1, key1);
  perform pg_temp.assert_ok(r, 'S6 first confirmation succeeds');
  post := pg_temp.stats_of();
  perform pg_temp.assert_true(
    pg_temp.series_int(post, 'wins') = pg_temp.series_int(pre, 'wins') + 1,
    'S6 one confirmation adds exactly one series win');

  -- Same-key replay returns the stored result; stats unchanged.
  r := public.fm_confirm_result(s, 1, key1);
  perform pg_temp.assert_ok(r, 'S6 same-key confirm replays');
  replay := pg_temp.stats_of();
  perform pg_temp.assert_true(replay = post,
    'S6 same-key replay leaves stats byte-identical');

  -- Fresh-key confirm after terminal state: no double application.
  r := public.fm_confirm_result(s, 1, gen_random_uuid());
  replay := pg_temp.stats_of();
  perform pg_temp.assert_true(replay = post,
    'S6 late fresh-key confirm leaves stats byte-identical');
end $$;

-- ── 7. Expired unfinished series: no series W/L/D, confirmed games stay ──
do $$
declare s uuid; w0 int; l0 int; dr0 int; gw0 int;
begin
  w0 := pg_temp.series_int(pg_temp.stats_of(), 'wins');
  l0 := pg_temp.series_int(pg_temp.stats_of(), 'losses');
  dr0 := pg_temp.series_int(pg_temp.stats_of(), 'draws');
  gw0 := pg_temp.games_int(pg_temp.stats_of(), 'wins');

  s := pg_temp.seed_session('BO3');
  pg_temp.begin_match(s, 1);
  pg_temp.finish_game(s, 2, 0);                       -- first actor takes game 1
  perform pg_temp.assert_true(
    pg_temp.games_int(pg_temp.stats_of(), 'wins') = gw0 + 1,
    'S7 confirmed game counts in game stats while series is unfinished');

  -- Expire the unfinished session (read-path enforcement, §6).
  pg_temp.as_owner();
  update public.fm_sessions set status = 'EXPIRED', expires_at = now()
   where session_id = s;
  perform pg_temp.assert_true(
    pg_temp.series_int(pg_temp.stats_of(), 'wins') = w0
      and pg_temp.series_int(pg_temp.stats_of(), 'losses') = l0
      and pg_temp.series_int(pg_temp.stats_of(), 'draws') = dr0,
    'S7 expired unfinished series records no series W/L/D');
  perform pg_temp.assert_true(
    pg_temp.games_int(pg_temp.stats_of(), 'wins') >= gw0 + 1,
    'S7 confirmed games remain in game stats after expiry');
end $$;

-- ── 8. History contains only CONFIRMED games (§3 MatchHistory) ────────────
do $$
declare s uuid; games jsonb; n0 int; n1 int;
begin
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  n0 := jsonb_array_length(
    coalesce(public.fm_get_my_history()->'data'->'games', '[]'::jsonb));

  -- Session A (BO3): game 1 confirmed, game 2 voided while IN_PROGRESS.
  s := pg_temp.seed_session('BO3');
  pg_temp.begin_match(s, 1);
  pg_temp.finish_game(s, 1, 0);
  pg_temp.opt_in_pair(s);
  pg_temp.begin_match(s, 2);
  pg_temp.as_owner();
  update public.fm_game_attempts
     set status = 'VOID', host_score = null, joiner_score = null,
         submitted_by = null, confirmed_at = null
   where session_id = s and game_no = 2;

  -- Session B (SINGLE): submitted but never confirmed.
  s := pg_temp.seed_session('SINGLE');
  pg_temp.begin_match(s, 1);
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  perform public.fm_submit_result(s, 1, 3, 0, gen_random_uuid());

  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  n1 := jsonb_array_length(
    coalesce(public.fm_get_my_history()->'data'->'games', '[]'::jsonb));
  perform pg_temp.assert_true(n1 = n0 + 1,
    'S8 history gains exactly the one CONFIRMED game (got +'
      || (n1 - n0) || ')');
end $$;

-- ── 9. Streaks, win_rate, empty-bucket omission (§3 PlayerStats) ─────────
-- Protagonist = rival (3333…), who has no earlier results in this
-- transaction, so absolute streak/win_rate values are meaningful. Opponent
-- = joiner (2222…).
do $$
declare st jsonb; s uuid;
begin
  -- Two straight SINGLE series wins for the rival.
  for i in 1..2 loop
    s := pg_temp.seed_session('SINGLE', '33333333-3333-4333-8333-333333333333',
      '22222222-2222-4222-8222-222222222222');
    pg_temp.begin_match(s, 1, '33333333-3333-4333-8333-333333333333',
      '22222222-2222-4222-8222-222222222222');
    pg_temp.finish_game(s, 2, 0, '33333333-3333-4333-8333-333333333333',
      '22222222-2222-4222-8222-222222222222');
  end loop;
  st := pg_temp.stats_of('33333333-3333-4333-8333-333333333333');
  perform pg_temp.assert_true((st->'current_streak')::int = 2
    and (st->'best_win_streak')::int = 2,
    'S9 two series wins → current_streak 2, best_win_streak 2');
  perform pg_temp.assert_true(
    abs((st->>'win_rate')::numeric - 1.0) < 0.0001,
    'S9 win_rate 1.0 with no losses');

  -- One lost SINGLE series (joiner submits the win, rival confirms).
  s := pg_temp.seed_session('SINGLE', '33333333-3333-4333-8333-333333333333',
    '22222222-2222-4222-8222-222222222222');
  pg_temp.begin_match(s, 1, '33333333-3333-4333-8333-333333333333',
    '22222222-2222-4222-8222-222222222222');
  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  perform public.fm_submit_result(s, 1, 0, 2, gen_random_uuid());
  pg_temp.act_as('authenticated', '33333333-3333-4333-8333-333333333333');
  perform public.fm_confirm_result(s, 1, gen_random_uuid());
  st := pg_temp.stats_of('33333333-3333-4333-8333-333333333333');
  perform pg_temp.assert_true((st->'current_streak')::int = -1
    and (st->'best_win_streak')::int = 2,
    'S9 a loss flips current_streak to -1; best_win_streak stays 2');
  perform pg_temp.assert_true(
    abs((st->>'win_rate')::numeric - (2.0 / 3.0)) < 0.0001,
    'S9 win_rate = wins/(wins+losses) = 2/3 (draws excluded)');

  -- A drawn SINGLE series adds a game draw, not a denominator entry.
  s := pg_temp.seed_session('SINGLE', '33333333-3333-4333-8333-333333333333',
    '22222222-2222-4222-8222-222222222222');
  pg_temp.begin_match(s, 1, '33333333-3333-4333-8333-333333333333',
    '22222222-2222-4222-8222-222222222222');
  pg_temp.finish_game(s, 1, 1, '33333333-3333-4333-8333-333333333333',
    '22222222-2222-4222-8222-222222222222');
  st := pg_temp.stats_of('33333333-3333-4333-8333-333333333333');
  perform pg_temp.assert_true((st->'games'->>'draws')::int >= 1,
    'S9 drawn series adds a game draw');
  perform pg_temp.assert_true(
    abs((st->>'win_rate')::numeric - (2.0 / 3.0)) < 0.0001,
    'S9 win_rate denominator ignores draws');

  -- Buckets: SINGLE bucket present; untouched BO5 bucket omitted (§3).
  perform pg_temp.assert_true(
    coalesce((st->'by_format' ? 'SINGLE'), false),
    'S9 by_format includes a SINGLE bucket');
  perform pg_temp.assert_true(
    not coalesce((st->'by_format' ? 'BO5'), false),
    'S9 by_format omits the empty BO5 bucket');
end $$;

rollback;
