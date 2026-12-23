-- Friend Match v0.2 — expiry & timeout boundary suite
-- ARC-42 (Agent 6). Contract: docs/contracts/friend-match.md v1 (§4, §6).
--
-- STATUS: AUTHORED, NOT EXECUTED.
--   No Friend Match schema/RPCs exist in this repository yet (contract freeze
--   only, ARC-23). Becomes executable once ARC-26 (schema), ARC-19/24 (RPCs)
--   and ARC-22 (expiry sweep) land. Run ONLY against a local or
--   non-production database seeded with the test users below.
--
-- Timeout values asserted here are the FROZEN contract values (§6):
--   · listing/request TTL           — server accepts 5..30 minutes (§4)
--   · READY_CHECK deadline          — 5 minutes
--   · CODE_EXCHANGE deadline        — 15 minutes
--   · IN_GAME no-result deadline    — 15 minutes → attempt VOID, same game
--   · RESULT_PENDING confirm window — 5 minutes  → attempt VOID, same game
--   · NEXT_GAME_READY opt-in window — 5 minutes  → session EXPIRED
-- Directive aliases that differ from the freeze: "10m code share" and
-- "10m result confirm" do not match contract v1 (15m / 5m); "30m hard close"
-- and "60m inactivity" have no contract-v1 counterpart. Per the contract's
-- source notes, design-vs-contract deltas are reconciled by the tech lead
-- BEFORE this suite changes — do not silently retest unagreed values.
--
-- Method: plain PL/pgSQL assertions (no pgTAP). One transaction, rolled
-- back; fixtures never persist. Every check RAISEs 'FMTEST FAIL: ...' or
-- emits 'FMTEST PASS: ...'. Deadline pairs assert BOTH sides: an action at
-- deadline-1s succeeds and the same action at the deadline fails.
-- Fixture note: RPCs compute expires_at server-side, so boundary tests
-- backdate/advance it with direct owner-level UPDATEs. Table/column names
-- beyond the frozen §6 names (listing_secrets, game_secrets, series_games,
-- game_attempts) follow the fm_* convention and must be aligned with the
-- ARC-26 schema at execution time.
--
-- Run (after prerequisites exist):
--   psql "$NONPROD_DATABASE_URL" -v ON_ERROR_STOP=1 \
--     -f supabase/tests/friend_match_expiry.sql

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

-- Back to the script's owner/superuser: fixture UPDATEs on fm_listings /
-- fm_requests / fm_sessions / fm_game_attempts would be denied by RLS in the
-- authenticated role. Callers act_as() again before any RPC.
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

create or replace function pg_temp.assert_err(p_result jsonb, p_code text, p_msg text)
returns void language plpgsql as $$
begin
  perform pg_temp.assert_true(
    p_result ? 'ok' and (p_result->>'ok')::boolean = false
      and p_result->'error'->>'code' = p_code,
    p_msg || ' (got: ' || coalesce(p_result::text, 'null') || ')');
end $$;

create or replace function pg_temp.assert_ok(p_result jsonb, p_msg text)
returns void language plpgsql as $$
begin
  perform pg_temp.assert_true(
    p_result ? 'ok' and (p_result->>'ok')::boolean = true and p_result ? 'data',
    p_msg || ' (got: ' || coalesce(p_result::text, 'null') || ')');
end $$;

-- Fresh listing/request/session fixtures (host creates, joiner claims).
create or replace function pg_temp.seed_listing(p_ttl smallint,
  p_format text default 'SINGLE')
returns uuid language plpgsql as $$
declare r jsonb;
begin
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  r := public.fm_create_listing('EFOOTBALL_ANDROID', p_format, 'DREAM_TEAM',
    null, null, '{"match_length_minutes":10,"extra_time":false,"penalties":false,"max_substitutions":5}'::jsonb,
    p_ttl, null, null, gen_random_uuid());
  if not (r->>'ok')::boolean then
    raise exception 'FMTEST SETUP: seed_listing failed: %', r::text;
  end if;
  return (r->'data'->'listing'->>'listing_id')::uuid;
end $$;

create or replace function pg_temp.seed_session(p_format text default 'SINGLE')
returns uuid language plpgsql as $$
declare lid uuid; r jsonb;
begin
  lid := pg_temp.seed_listing(15, p_format);
  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  r := public.fm_join_listing(lid, 'EFOOTBALL_ANDROID', gen_random_uuid());
  if not (r->>'ok')::boolean then
    raise exception 'FMTEST SETUP: seed_session failed: %', r::text;
  end if;
  return (r->'data'->'session'->>'session_id')::uuid;
end $$;

-- ── 1. Listing TTL: deadline-1s succeeds, deadline fails, pre-cleanup ─────
do $$
declare lid uuid; r jsonb;
begin
  -- deadline-1s: expires_at one second in the future → joinable.
  lid := pg_temp.seed_listing(5);
  pg_temp.as_owner();
  update public.fm_listings set expires_at = now() + interval '1 second'
   where listing_id = lid;
  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  r := public.fm_join_listing(lid, 'EFOOTBALL_ANDROID', gen_random_uuid());
  perform pg_temp.assert_ok(r, 'E1 join at deadline-1s succeeds (listing still OPEN)');

  -- at deadline: expired listings are unusable immediately, even before any
  -- scheduled sweep runs (§6 read/action-path enforcement).
  lid := pg_temp.seed_listing(5);
  pg_temp.as_owner();
  update public.fm_listings set expires_at = now()
   where listing_id = lid;
  pg_temp.act_as('authenticated', '33333333-3333-4333-8333-333333333333');
  r := public.fm_join_listing(lid, 'EFOOTBALL_ANDROID', gen_random_uuid());
  perform pg_temp.assert_err(r, 'ROOM_EXPIRED',
    'E1 join at the deadline fails with ROOM_EXPIRED before cleanup');
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  r := public.fm_extend_listing(lid, 10, gen_random_uuid());
  perform pg_temp.assert_err(r, 'ROOM_EXPIRED',
    'E1 expired listing cannot be extended');
end $$;

-- ── 2. Listing extend bound: new expiry ≤ 30 minutes from the call (§4) ──
do $$
declare lid uuid; r jsonb; exp1 timestamptz; exp2 timestamptz;
begin
  lid := pg_temp.seed_listing(5);
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  r := public.fm_extend_listing(lid, 30, gen_random_uuid());
  perform pg_temp.assert_ok(r, 'E2 host extends an OPEN listing');
  select expires_at into exp1 from public.fm_listings where listing_id = lid;
  perform pg_temp.assert_true(exp1 <= now() + interval '30 seconds' + interval '30 minutes',
    'E2 extended expiry never exceeds 30 minutes from the call');
  -- Extending again must not compound past the 30-minutes-from-the-call cap.
  r := public.fm_extend_listing(lid, 30, gen_random_uuid());
  perform pg_temp.assert_ok(r, 'E2 second extension accepted');
  select expires_at into exp2 from public.fm_listings where listing_id = lid;
  perform pg_temp.assert_true(exp2 <= now() + interval '30 seconds' + interval '30 minutes',
    'E2 repeated extension stays capped at 30 minutes from the call');
end $$;

-- ── 3. Request TTL: accept at deadline-1s vs at deadline ──────────────────
do $$
declare req uuid; r jsonb;
begin
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  r := public.fm_create_request('EFOOTBALL_ANDROID', 'SINGLE', 'DREAM_TEAM',
    null, null, '{"match_length_minutes":10,"extra_time":false,"penalties":false,"max_substitutions":5}'::jsonb,
    5, gen_random_uuid());
  perform pg_temp.assert_ok(r, 'E3 host creates request');
  req := (r->'data'->'request'->>'request_id')::uuid;
  pg_temp.as_owner();
  update public.fm_requests set expires_at = now() + interval '1 second'
   where request_id = req;
  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  r := public.fm_accept_request(req, 'EFOOTBALL_ANDROID', gen_random_uuid());
  perform pg_temp.assert_ok(r, 'E3 accept at deadline-1s succeeds');

  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  r := public.fm_create_request('EFOOTBALL_ANDROID', 'SINGLE', 'DREAM_TEAM',
    null, null, '{"match_length_minutes":10,"extra_time":false,"penalties":false,"max_substitutions":5}'::jsonb,
    5, gen_random_uuid());
  req := (r->'data'->'request'->>'request_id')::uuid;
  pg_temp.as_owner();
  update public.fm_requests set expires_at = now()
   where request_id = req;
  pg_temp.act_as('authenticated', '33333333-3333-4333-8333-333333333333');
  r := public.fm_accept_request(req, 'EFOOTBALL_ANDROID', gen_random_uuid());
  perform pg_temp.assert_err(r, 'ROOM_EXPIRED',
    'E3 accept at the deadline fails with ROOM_EXPIRED before cleanup');
end $$;

-- ── 4. READY_CHECK 5-minute deadline (§6) ─────────────────────────────────
do $$
declare sess uuid; r jsonb; status text;
begin
  sess := pg_temp.seed_session();

  -- deadline-1s: still READY_CHECK and Play is accepted.
  pg_temp.as_owner();
  update public.fm_sessions set expires_at = now() + interval '1 second'
   where session_id = sess;
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  r := public.fm_set_ready(sess, true, gen_random_uuid());
  perform pg_temp.assert_ok(r, 'E4 Play at the READY_CHECK deadline-1s succeeds');

  -- at deadline: reads report EXPIRED and mutations are refused, all before
  -- any scheduled sweep has run (§6).
  pg_temp.as_owner();
  update public.fm_sessions set expires_at = now(), status = 'READY_CHECK'
   where session_id = sess;
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  r := public.fm_get_session(sess);
  if (r->>'ok')::boolean then
    status := r->'data'->'session'->>'status';
    perform pg_temp.assert_true(status = 'EXPIRED',
      'E4 read path enforces the 5m READY_CHECK deadline (status=EXPIRED), got ' || coalesce(status, 'null'));
  else
    perform pg_temp.assert_true(false,
      'E4 read path must return the expired session, got error: ' || r::text);
  end if;
  r := public.fm_set_ready(sess, true, gen_random_uuid());
  perform pg_temp.assert_true((r->>'ok')::boolean = false
    and r->'error'->>'code' in ('INVALID_STATE', 'ROOM_EXPIRED'),
    'E4 Play at the deadline is refused with a frozen §5 code');
end $$;

-- ── 5. CODE_EXCHANGE 15-minute deadline (§6) ──────────────────────────────
do $$
declare sess uuid; r jsonb; status text;
begin
  sess := pg_temp.seed_session();
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  perform public.fm_set_ready(sess, true, gen_random_uuid());
  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  perform public.fm_set_ready(sess, true, gen_random_uuid());

  -- deadline-1s: host can still share the fresh code.
  pg_temp.as_owner();
  update public.fm_sessions set expires_at = now() + interval '1 second'
   where session_id = sess;
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  r := public.fm_set_game_code(sess, 1, '55667788', null, gen_random_uuid());
  perform pg_temp.assert_ok(r, 'E5 code set at the CODE_EXCHANGE deadline-1s succeeds');

  -- at deadline: session EXPIRED on read; code set refused.
  pg_temp.as_owner();
  update public.fm_sessions set expires_at = now(), status = 'CODE_EXCHANGE'
   where session_id = sess;
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  r := public.fm_get_session(sess);
  status := r->'data'->'session'->>'status';
  perform pg_temp.assert_true(status = 'EXPIRED',
    'E5 read path enforces the 15m CODE_EXCHANGE deadline, got ' || coalesce(status, 'null'));
  r := public.fm_set_game_code(sess, 1, '55667788', null, gen_random_uuid());
  perform pg_temp.assert_true((r->>'ok')::boolean = false
    and r->'error'->>'code' in ('INVALID_STATE', 'ROOM_EXPIRED'),
    'E5 code set at the deadline is refused with a frozen §5 code');
  -- No result or stats are inferred by expiry (§6).
  perform pg_temp.assert_true(
    (public.fm_get_my_stats()->'data'->'series'->>'wins')::int = 0
      or public.fm_get_my_stats()->'data'->'series' is null,
    'E5 expired CODE_EXCHANGE records no series result');
end $$;

-- ── 6. IN_GAME 15-minute no-result → VOID attempt, same logical game ──────
do $$
declare sess uuid; r jsonb; a jsonb; game int; att int; st text;
begin
  sess := pg_temp.seed_session();
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  perform public.fm_set_ready(sess, true, gen_random_uuid());
  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  perform public.fm_set_ready(sess, true, gen_random_uuid());
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  perform public.fm_set_game_code(sess, 1, '99887766', null, gen_random_uuid());
  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  perform public.fm_set_join_method(sess, 'OVERLAY', gen_random_uuid());
  perform public.fm_get_game_code(sess, 1, gen_random_uuid());
  perform public.fm_mark_in_room(sess, gen_random_uuid());
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  a := public.fm_start_game(sess, 1, gen_random_uuid());
  perform pg_temp.assert_ok(a, 'E6 host starts game 1 (attempt IN_PROGRESS)');

  -- deadline-1s: submit still accepted.
  pg_temp.as_owner();
  update public.fm_sessions set expires_at = now() + interval '1 second'
   where session_id = sess;
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  r := public.fm_submit_result(sess, 1, 3, 2, gen_random_uuid());
  perform pg_temp.assert_ok(r, 'E6 submit at the 15m deadline-1s succeeds');

  -- at deadline with no result: attempt VOID, same game_no returns to
  -- READY_CHECK with attempt_no incremented and ready flags reset (§6).
  -- (Model: the stage deadline lives on session.expires_at; if ARC-26 puts a
  -- per-attempt deadline column instead, adjust this fixture only.)
  pg_temp.as_owner();
  update public.fm_sessions set expires_at = now(), status = 'IN_GAME'
   where session_id = sess;
  update public.fm_game_attempts
     set status = 'IN_PROGRESS', host_score = null, joiner_score = null,
         submitted_by = null, confirmed_at = null
   where session_id = sess and game_no = 1;
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  r := public.fm_get_session(sess);
  st := r->'data'->'session'->>'status';
  game := (r->'data'->'session'->>'current_game_no')::int;
  att := (r->'data'->'current_attempt'->>'attempt_no')::int;
  perform pg_temp.assert_true(st = 'READY_CHECK' and game = 1 and att = 2,
    'E6 timed-out attempt voids and retries the SAME logical game (got status='
      || coalesce(st, 'null') || ', game=' || coalesce(game::text, 'null')
      || ', attempt=' || coalesce(att::text, 'null') || ')');
  perform pg_temp.assert_true(
    r->'data'->'current_attempt'->>'status' = 'READY'
      and (r->'data'->'session'->>'host_ready')::boolean = false
      and (r->'data'->'session'->>'joiner_ready')::boolean = false,
    'E6 void attempt leaves a READY attempt with both ready flags false');
  -- The voided attempt is never counted (§6) — no series result recorded.
  perform pg_temp.assert_true(
    (public.fm_get_my_stats()->'data'->'series'->>'wins')::int = 0
      or public.fm_get_my_stats()->'data'->'series' is null,
    'E6 voided attempt records no series result');
end $$;

-- ── 7. RESULT_PENDING 5-minute confirmation window (§6) ───────────────────
do $$
declare sess uuid; r jsonb; a jsonb; att int; st text;
begin
  sess := pg_temp.seed_session();
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  perform public.fm_set_ready(sess, true, gen_random_uuid());
  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  perform public.fm_set_ready(sess, true, gen_random_uuid());
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  perform public.fm_set_game_code(sess, 1, '44556677', null, gen_random_uuid());
  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  perform public.fm_set_join_method(sess, 'MANUAL', gen_random_uuid());
  perform public.fm_get_game_code(sess, 1, gen_random_uuid());
  perform public.fm_mark_in_room(sess, gen_random_uuid());
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  perform public.fm_start_game(sess, 1, gen_random_uuid());
  perform public.fm_submit_result(sess, 1, 1, 1, gen_random_uuid());

  -- deadline-1s: counterpart can still confirm.
  pg_temp.as_owner();
  update public.fm_sessions set expires_at = now() + interval '1 second'
   where session_id = sess;
  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  r := public.fm_confirm_result(sess, 1, gen_random_uuid());
  perform pg_temp.assert_ok(r, 'E7 confirm at the 5m deadline-1s succeeds');

  -- Fresh session for the at-deadline side: unconfirmed proposal voids.
  sess := pg_temp.seed_session();
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  perform public.fm_set_ready(sess, true, gen_random_uuid());
  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  perform public.fm_set_ready(sess, true, gen_random_uuid());
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  perform public.fm_set_game_code(sess, 1, '44556678', null, gen_random_uuid());
  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  perform public.fm_set_join_method(sess, 'MANUAL', gen_random_uuid());
  perform public.fm_get_game_code(sess, 1, gen_random_uuid());
  perform public.fm_mark_in_room(sess, gen_random_uuid());
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  perform public.fm_start_game(sess, 1, gen_random_uuid());
  perform public.fm_submit_result(sess, 1, 2, 0, gen_random_uuid());
  pg_temp.as_owner();
  update public.fm_sessions set expires_at = now(), status = 'RESULT_PENDING'
   where session_id = sess;

  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  r := public.fm_get_session(sess);
  st := r->'data'->'session'->>'status';
  att := (r->'data'->'current_attempt'->>'attempt_no')::int;
  perform pg_temp.assert_true(st = 'READY_CHECK' and att = 2
    and (r->'data'->'session'->>'current_game_no')::int = 1,
    'E7 unconfirmed proposal voids at 5m and retries the SAME logical game');
  -- No timeout ever auto-confirms a score (§6).
  perform pg_temp.assert_true(
    r->'data'->'current_attempt'->>'host_score' is null,
    'E7 timeout leaves the void attempt without a recorded score');
end $$;

-- ── 8. NEXT_GAME_READY 5-minute opt-in deadline (§6) ──────────────────────
do $$
declare sess uuid; r jsonb; status text;
begin
  -- Fixture: BO3 session parked in NEXT_GAME_READY (post-confirmed game 1).
  sess := pg_temp.seed_session('BO3');
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  perform public.fm_set_ready(sess, true, gen_random_uuid());
  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  perform public.fm_set_ready(sess, true, gen_random_uuid());
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  perform public.fm_set_game_code(sess, 1, '66778899', null, gen_random_uuid());
  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  perform public.fm_set_join_method(sess, 'MANUAL', gen_random_uuid());
  perform public.fm_get_game_code(sess, 1, gen_random_uuid());
  perform public.fm_mark_in_room(sess, gen_random_uuid());
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  perform public.fm_start_game(sess, 1, gen_random_uuid());
  perform public.fm_submit_result(sess, 1, 1, 0, gen_random_uuid());
  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  perform public.fm_confirm_result(sess, 1, gen_random_uuid());

  -- deadline-1s: opt-in still accepted.
  pg_temp.as_owner();
  update public.fm_sessions set expires_at = now() + interval '1 second'
   where session_id = sess;
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  r := public.fm_start_next_game(sess, gen_random_uuid());
  perform pg_temp.assert_ok(r, 'E8 next-game opt-in at deadline-1s succeeds');

  -- at deadline: session EXPIRED; unfinished series records no series W/L/D.
  pg_temp.as_owner();
  update public.fm_sessions set expires_at = now(), status = 'NEXT_GAME_READY'
   where session_id = sess;
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  r := public.fm_get_session(sess);
  status := r->'data'->'session'->>'status';
  perform pg_temp.assert_true(status = 'EXPIRED',
    'E8 read path enforces the 5m opt-in deadline, got ' || coalesce(status, 'null'));
  r := public.fm_start_next_game(sess, gen_random_uuid());
  perform pg_temp.assert_true((r->>'ok')::boolean = false,
    'E8 opt-in after the deadline is refused');
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  perform pg_temp.assert_true(
    (public.fm_get_my_stats()->'data'->'series'->>'wins')::int = 0
      and (public.fm_get_my_stats()->'data'->'series'->>'losses')::int = 0,
    'E8 expired unfinished series records no series W/L/D');
end $$;

-- ── 9. Secrets cleanup is idempotent; confirmed history survives ──────────
do $$
declare lid uuid; sess uuid; r jsonb; before_wins int; after_wins int;
  secret_rows bigint;
begin
  -- Listing staged secret is deleted once expiry is enforced on the listing
  -- (§6: staging lives only until join or expiry).
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  r := public.fm_create_listing('EFOOTBALL_ANDROID', 'SINGLE', 'DREAM_TEAM',
    null, null, '{"match_length_minutes":10,"extra_time":false,"penalties":false,"max_substitutions":5}'::jsonb,
    5, '42424242', null, gen_random_uuid());
  lid := (r->'data'->'listing'->>'listing_id')::uuid;
  pg_temp.as_owner();
  update public.fm_listings set expires_at = now() where listing_id = lid;

  -- Idempotency: enforcing expiry repeatedly is stable — same frozen error,
  -- no exception, no additional state change; the staged secret is gone.
  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  r := public.fm_join_listing(lid, 'EFOOTBALL_ANDROID', gen_random_uuid());
  perform pg_temp.assert_err(r, 'ROOM_EXPIRED', 'E9 first expired join fails');
  r := public.fm_join_listing(lid, 'EFOOTBALL_ANDROID', gen_random_uuid());
  perform pg_temp.assert_err(r, 'ROOM_EXPIRED',
    'E9 repeated expired join fails identically (idempotent)');
  select count(*) into secret_rows from public.listing_secrets
   where listing_id = lid;
  perform pg_temp.assert_true(secret_rows = 0,
    'E9 expired listing leaves no staged secret after enforcement');

  -- Confirmed history and stats are never touched by expiry enforcement:
  -- build a confirmed SINGLE series result, expire an unrelated session
  -- twice, re-check that stats do not move.
  sess := pg_temp.seed_session();
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  perform public.fm_set_ready(sess, true, gen_random_uuid());
  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  perform public.fm_set_ready(sess, true, gen_random_uuid());
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  perform public.fm_set_game_code(sess, 1, '77889900', null, gen_random_uuid());
  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  perform public.fm_set_join_method(sess, 'MANUAL', gen_random_uuid());
  perform public.fm_get_game_code(sess, 1, gen_random_uuid());
  perform public.fm_mark_in_room(sess, gen_random_uuid());
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  perform public.fm_start_game(sess, 1, gen_random_uuid());
  perform public.fm_submit_result(sess, 1, 2, 0, gen_random_uuid());
  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  perform public.fm_confirm_result(sess, 1, gen_random_uuid());

  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  before_wins := (public.fm_get_my_stats()->'data'->'series'->>'wins')::int;

  -- Expire an unrelated READY_CHECK session twice; stats must not move.
  sess := pg_temp.seed_session();
  pg_temp.as_owner();
  update public.fm_sessions set expires_at = now() where session_id = sess;
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  perform public.fm_get_session(sess);
  perform public.fm_get_session(sess);

  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  after_wins := (public.fm_get_my_stats()->'data'->'series'->>'wins')::int;
  perform pg_temp.assert_true(before_wins = after_wins,
    'E9 expiry enforcement never alters confirmed stats/history');
end $$;

rollback;
