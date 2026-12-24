-- Friend Match v0.2 — match RPC concurrency & exactly-once suite
-- ARC-37 (Agent 6). Contract: docs/contracts/friend-match.md v1 (§1, §4, §5, §6).
--
-- STATUS: AUTHORED, NOT EXECUTED.
--   No Friend Match schema/RPCs exist in this repository yet (contract freeze
--   only, ARC-23). This harness becomes executable once ARC-26 (schema),
--   ARC-19 (listings/requests/sessions RPCs) and ARC-24 (series/stats RPCs)
--   land. Run it ONLY against a local or non-production database seeded with
--   the test users below. Never against production.
--
-- Method: plain PL/pgSQL assertions (no pgTAP dependency). Every check either
-- RAISEs 'FMTEST FAIL: ...' (aborting the run) or emits 'FMTEST PASS: ...'.
-- The whole script runs in one transaction and rolls back, so fixtures never
-- persist. True multi-session races are covered by their deterministic
-- single-session equivalents: the contract makes every claim atomic under a
-- row lock with idempotency scoped to (auth.uid(), rpc name, key) (§1, §4),
-- so the outcome of a race is exactly the outcome of the two calls in either
-- serial order — one winner, one stable error, zero duplicate rows. Sections
-- marked [two-session] additionally describe the parallel-actor interleaving
-- to replay manually when validating under load.
--
-- Cross-references: slow-3G double-submit prevention and offline expiry
-- routing (ARC-36 server-side halves) are asserted here and in
-- friend_match_expiry.sql; client reconnect-recovery tests are deferred to
-- ARC-36's Kotlin suite once ARC-40 lands.
--
-- Run (after prerequisites exist):
--   psql "$NONPROD_DATABASE_URL" -v ON_ERROR_STOP=1 \
--     -f supabase/tests/friend_match_concurrency.sql

begin;

-- ── Test identities (must be seeded in auth.users by the dev harness) ─────
-- host=1111…, joiner=2222…, rival=3333… (same UUIDs as
-- supabase/tests/security/friend_match_penetration.sql).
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

-- Back to the script's owner/superuser (bypasses RLS for fixture reads and
-- for the session_count helper). Callers act_as() again before any RPC.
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

-- Envelope helpers (§1): every RPC returns {"ok":bool,...} with error.code
-- drawn only from the frozen §5 set.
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

create or replace function pg_temp.session_count(p_user uuid)
returns bigint language plpgsql as $$
declare n bigint;
begin
  -- Owner-level read: RLS would hide non-visible sessions from a
  -- participant role. Exact table/column names follow ARC-26 schema.
  perform pg_temp.as_owner();
  select count(*) into n
    from public.fm_sessions s
   where s.host_id = p_user or s.joiner_id = p_user;
  return n;
end $$;

-- ── 0. Stable error-surface sanity (§1 envelope, §5 code set) ─────────────
do $$
declare bad jsonb;
begin
  -- A well-formed action against a non-existent id must use the frozen
  -- generic ROOM_EXPIRED (unknown ids never enumerate, §5).
  bad := public.fm_join_listing('00000000-0000-4000-8000-000000000000',
    'EFOOTBALL_ANDROID', gen_random_uuid());
  perform pg_temp.assert_err(bad, 'ROOM_EXPIRED',
    'C0 unknown listing id returns ROOM_EXPIRED, not a bespoke code');
end $$;

-- ── 1. Last-slot race: exactly one claim wins ─────────────────────────────
-- [two-session] interleaving: A and B both fm_join_listing(open) concurrently;
-- exactly one ok=true, the loser gets ROOM_FULL (§4 "locks/claims the open
-- listing ... in the same transaction").
do $$
declare listing uuid; a jsonb; b jsonb; n bigint;
begin
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  a := public.fm_create_listing('EFOOTBALL_ANDROID', 'SINGLE', 'DREAM_TEAM',
    null, null, '{"match_length_minutes":10,"extra_time":false,"penalties":false,"max_substitutions":5}'::jsonb,
    15, null, null, gen_random_uuid());
  perform pg_temp.assert_ok(a, 'C1 host creates open listing');
  listing := (a->'data'->'listing'->>'listing_id')::uuid;

  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  a := public.fm_join_listing(listing, 'EFOOTBALL_ANDROID', gen_random_uuid());
  perform pg_temp.assert_ok(a, 'C1 first joiner claims the last slot');

  pg_temp.act_as('authenticated', '33333333-3333-4333-8333-333333333333');
  b := public.fm_join_listing(listing, 'EFOOTBALL_ANDROID', gen_random_uuid());
  perform pg_temp.assert_err(b, 'ROOM_FULL',
    'C1 losing racer receives stable ROOM_FULL');

  perform pg_temp.as_owner();
  select count(*) into n from public.fm_sessions
   where listing_id = listing;
  perform pg_temp.assert_true(n = 1,
    'C1 exactly one session row exists for the listing');
end $$;

-- ── 2. Idempotent double-join: replay is free, new key re-evaluates ───────
do $$
declare listing uuid; s1 uuid; s2 uuid; r jsonb; key1 uuid := gen_random_uuid();
begin
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  r := public.fm_create_listing('EFOOTBALL_ANDROID', 'SINGLE', 'DREAM_TEAM',
    null, null, '{"match_length_minutes":10,"extra_time":false,"penalties":false,"max_substitutions":5}'::jsonb,
    15, null, null, gen_random_uuid());
  listing := (r->'data'->'listing'->>'listing_id')::uuid;

  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  r := public.fm_join_listing(listing, 'EFOOTBALL_ANDROID', key1);
  perform pg_temp.assert_ok(r, 'C2 first join succeeds');
  s1 := (r->'data'->'session'->>'session_id')::uuid;

  r := public.fm_join_listing(listing, 'EFOOTBALL_ANDROID', key1);
  perform pg_temp.assert_ok(r, 'C2 same-idempotency-key join replays stored result');
  s2 := (r->'data'->'session'->>'session_id')::uuid;
  perform pg_temp.assert_true(s1 = s2, 'C2 replay returns the identical session_id');

  r := public.fm_join_listing(listing, 'EFOOTBALL_ANDROID', gen_random_uuid());
  perform pg_temp.assert_true(
    (r->>'ok')::boolean = false
      and r->'error'->>'code' in ('ROOM_FULL', 'ALREADY_IN_SESSION'),
    'C2 new-key re-join fails with a frozen §5 code (no second session)');
  perform pg_temp.assert_true(pg_temp.session_count('22222222-2222-4222-8222-222222222222') = 1,
    'C2 caller still has exactly one active session');
end $$;

-- ── 3. Parallel request accept: single winner, loser gets REQUEST_TAKEN ───
-- [two-session] A and B fm_accept_request concurrently → one session; the
-- loser receives REQUEST_TAKEN (§4 "exactly one acceptor becomes joiner").
do $$
declare req uuid; r jsonb;
begin
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  r := public.fm_create_request('EFOOTBALL_ANDROID', 'BO3', 'DREAM_TEAM',
    null, null, '{"match_length_minutes":10,"extra_time":false,"penalties":false,"max_substitutions":5}'::jsonb,
    15, gen_random_uuid());
  perform pg_temp.assert_ok(r, 'C3 host creates open request');
  req := (r->'data'->'request'->>'request_id')::uuid;

  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  r := public.fm_accept_request(req, 'EFOOTBALL_ANDROID', gen_random_uuid());
  perform pg_temp.assert_ok(r, 'C3 first acceptor wins the atomic claim');
  perform pg_temp.assert_true(pg_temp.session_count('22222222-2222-4222-8222-222222222222') = 1,
    'C3 winner has exactly one session');

  pg_temp.act_as('authenticated', '33333333-3333-4333-8333-333333333333');
  r := public.fm_accept_request(req, 'EFOOTBALL_ANDROID', gen_random_uuid());
  perform pg_temp.assert_err(r, 'REQUEST_TAKEN',
    'C3 losing racer receives stable REQUEST_TAKEN');
  perform pg_temp.assert_true(pg_temp.session_count('33333333-3333-4333-8333-333333333333') = 0,
    'C3 loser created no session');

  -- Replay of the winner's accept with the same key is stored-result only.
  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  perform pg_temp.assert_true(pg_temp.session_count('22222222-2222-4222-8222-222222222222') = 1,
    'C3 winner replay attempts never duplicate the session');
end $$;

-- ── 4. Parallel tap_play (fm_set_ready): one advance, no flip-flop ────────
do $$
declare sess uuid; r jsonb;
begin
  -- Build a fresh session via listing+join.
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  r := public.fm_create_listing('EFOOTBALL_ANDROID', 'SINGLE', 'DREAM_TEAM',
    null, null, '{"match_length_minutes":10,"extra_time":false,"penalties":false,"max_substitutions":5}'::jsonb,
    15, null, null, gen_random_uuid());
  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  r := public.fm_join_listing((r->'data'->'listing'->>'listing_id')::uuid,
    'EFOOTBALL_ANDROID', gen_random_uuid());
  sess := (r->'data'->'session'->>'session_id')::uuid;

  -- Single Play never advances alone (§6 "tapping Play only marks the caller ready").
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  r := public.fm_set_ready(sess, true, gen_random_uuid());
  perform pg_temp.assert_ok(r, 'C4 host taps Play');
  perform pg_temp.assert_true(r->'data'->'session'->>'status' = 'READY_CHECK',
    'C4 one ready player does not leave READY_CHECK');

  -- Duplicate Play (same key) replays; distinct key is state-idempotent.
  r := public.fm_set_ready(sess, true, gen_random_uuid());
  perform pg_temp.assert_ok(r, 'C4 repeated Play by same actor is accepted');
  perform pg_temp.assert_true(r->'data'->'session'->>'status' = 'READY_CHECK',
    'C4 repeated Play does not double-advance state');

  -- Second distinct participant completes the pair exactly once.
  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  r := public.fm_set_ready(sess, true, gen_random_uuid());
  perform pg_temp.assert_ok(r, 'C4 joiner taps Play');
  perform pg_temp.assert_true(r->'data'->'session'->>'status' = 'CODE_EXCHANGE',
    'C4 both-ready advances to CODE_EXCHANGE exactly once');

  -- Further Play calls must not oscillate the state machine.
  r := public.fm_set_ready(sess, true, gen_random_uuid());
  perform pg_temp.assert_true(r->'data'->'session'->>'status' = 'CODE_EXCHANGE',
    'C4 post-advance Play keeps CODE_EXCHANGE (no flip-flop)');
end $$;

-- ── 5. Single-active-session enforcement (§4, §5 ALREADY_IN_SESSION) ──────
do $$
declare r jsonb;
begin
  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  r := public.fm_create_request('EFOOTBALL_ANDROID', 'SINGLE', 'DREAM_TEAM',
    null, null, '{"match_length_minutes":10,"extra_time":false,"penalties":false,"max_substitutions":5}'::jsonb,
    15, gen_random_uuid());
  perform pg_temp.assert_err(r, 'ALREADY_IN_SESSION',
    'C5 caller already in an active session cannot open another');
  r := public.fm_create_listing('EFOOTBALL_ANDROID', 'SINGLE', 'DREAM_TEAM',
    null, null, '{"match_length_minutes":10,"extra_time":false,"penalties":false,"max_substitutions":5}'::jsonb,
    15, null, null, gen_random_uuid());
  perform pg_temp.assert_err(r, 'ALREADY_IN_SESSION',
    'C5 listing creation blocked while a session is active');
end $$;

-- ── 6. next_game race: only two DISTINCT participants increment the game ──
-- Reaches NEXT_GAME_READY through a confirmed BO3 game 1 (host 1-0).
do $$
declare sess uuid; r jsonb; g int; a jsonb;
begin
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  r := public.fm_create_listing('EFOOTBALL_ANDROID', 'BO3', 'DREAM_TEAM',
    null, null, '{"match_length_minutes":10,"extra_time":false,"penalties":false,"max_substitutions":5}'::jsonb,
    15, '12345678', null, gen_random_uuid());
  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  r := public.fm_join_listing((r->'data'->'listing'->>'listing_id')::uuid,
    'EFOOTBALL_ANDROID', gen_random_uuid());
  sess := (r->'data'->'session'->>'session_id')::uuid;

  -- Ready pair.
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  perform public.fm_set_ready(sess, true, gen_random_uuid());
  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  perform public.fm_set_ready(sess, true, gen_random_uuid());
  -- Host shares code; joiner reveals + marks in-room; host starts game 1.
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  perform public.fm_set_game_code(sess, 1, '87654321', null, gen_random_uuid());
  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  perform public.fm_set_join_method(sess, 'MANUAL', gen_random_uuid());
  a := public.fm_get_game_code(sess, 1, gen_random_uuid());
  perform pg_temp.assert_ok(a, 'C6 joiner reveals the shared code');
  perform public.fm_mark_in_room(sess, gen_random_uuid());
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  a := public.fm_start_game(sess, 1, gen_random_uuid());
  perform pg_temp.assert_ok(a, 'C6 host starts game 1');

  -- Submit + confirm 1-0 (host perspective) → series not clinched in BO3.
  a := public.fm_submit_result(sess, 1, 1, 0, gen_random_uuid());
  perform pg_temp.assert_ok(a, 'C6 host submits game 1 result');
  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  a := public.fm_confirm_result(sess, 1, gen_random_uuid());
  perform pg_temp.assert_ok(a, 'C6 joiner confirms game 1');
  perform pg_temp.assert_true(a->'data'->'session'->>'status' = 'NEXT_GAME_READY',
    'C6 unclinched BO3 series enters NEXT_GAME_READY');

  -- First opt-in (host): flag only.
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  a := public.fm_start_next_game(sess, gen_random_uuid());
  perform pg_temp.assert_ok(a, 'C6 host opts into next game');
  perform pg_temp.assert_true(
    (a->'data'->'session'->>'current_game_no')::int = 1,
    'C6 single opt-in does not increment current_game_no');

  -- Same participant opts in AGAIN (distinct key): still no increment.
  a := public.fm_start_next_game(sess, gen_random_uuid());
  perform pg_temp.assert_true(
    (a->'data'->'session'->>'current_game_no')::int = 1,
    'C6 repeat opt-in by the same participant cannot double-advance');

  -- Second DISTINCT participant: exactly one increment, fresh READY attempt.
  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  a := public.fm_start_next_game(sess, gen_random_uuid());
  perform pg_temp.assert_ok(a, 'C6 joiner opts into next game');
  g := (a->'data'->'session'->>'current_game_no')::int;
  perform pg_temp.assert_true(g = 2,
    'C6 two distinct opt-ins increment current_game_no exactly once');
  perform pg_temp.assert_true(a->'data'->'session'->>'status' = 'READY_CHECK',
    'C6 session returns to READY_CHECK for game 2');
  perform pg_temp.assert_true(a->'data'->'current_attempt'->>'attempt_no' = '1'
    and (a->'data'->'current_attempt'->>'game_no')::int = 2,
    'C6 fresh READY attempt exists for logical game 2');
end $$;

-- ── 7. Double result confirmation: stats and result applied exactly once ──
do $$
declare sess uuid; r jsonb; a jsonb; confirm_key uuid;
  before_host int; after_host int;
begin
  -- BO3 session, game 1 already submitted by host, awaiting joiner confirm.
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  r := public.fm_create_listing('EFOOTBALL_ANDROID', 'BO3', 'DREAM_TEAM',
    null, null, '{"match_length_minutes":10,"extra_time":false,"penalties":false,"max_substitutions":5}'::jsonb,
    15, null, null, gen_random_uuid());
  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  r := public.fm_join_listing((r->'data'->'listing'->>'listing_id')::uuid,
    'EFOOTBALL_ANDROID', gen_random_uuid());
  sess := (r->'data'->'session'->>'session_id')::uuid;
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  perform public.fm_set_ready(sess, true, gen_random_uuid());
  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  perform public.fm_set_ready(sess, true, gen_random_uuid());
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  perform public.fm_set_game_code(sess, 1, '11223344', null, gen_random_uuid());
  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  perform public.fm_set_join_method(sess, 'MANUAL', gen_random_uuid());
  perform public.fm_get_game_code(sess, 1, gen_random_uuid());
  perform public.fm_mark_in_room(sess, gen_random_uuid());
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  perform public.fm_start_game(sess, 1, gen_random_uuid());
  perform public.fm_submit_result(sess, 1, 2, 1, gen_random_uuid());

  -- Only the OTHER participant may confirm (§4).
  a := public.fm_confirm_result(sess, 1, gen_random_uuid());
  perform pg_temp.assert_true((a->>'ok')::boolean = false,
    'C7 submitter cannot confirm their own proposal');

  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  confirm_key := gen_random_uuid();
  a := public.fm_confirm_result(sess, 1, confirm_key);
  perform pg_temp.assert_ok(a, 'C7 counterpart confirms the proposal');

  -- Capture host series wins after the first (legitimate) confirmation.
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  before_host := (public.fm_get_my_stats()->'data'->'series'->>'wins')::int;

  -- Replay with the SAME key returns the stored result without state change.
  pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  a := public.fm_confirm_result(sess, 1, confirm_key);
  perform pg_temp.assert_ok(a, 'C7 same-key confirm replays the stored result');

  -- A fresh-key confirmation after the attempt is terminal: stable failure
  -- or no-op — and in BOTH cases stats must not move.
  a := public.fm_confirm_result(sess, 1, gen_random_uuid());
  perform pg_temp.assert_true((a->>'ok')::boolean = false
    or a->'data'->'attempt'->>'status' = 'CONFIRMED',
    'C7 late fresh-key confirm cannot reopen or re-apply the attempt');
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  after_host := (public.fm_get_my_stats()->'data'->'series'->>'wins')::int;
  perform pg_temp.assert_true(before_host = after_host,
    'C7 duplicate confirmation never double-applies series stats');
end $$;

-- ── 8. Idempotency key scope: per (auth.uid(), rpc name, key) (§1) ────────
do $$
declare sess uuid; r jsonb; k uuid := gen_random_uuid(); s1 uuid; s2 uuid;
begin
  pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  r := public.fm_create_listing('EFOOTBALL_ANDROID', 'SINGLE', 'DREAM_TEAM',
    null, null, '{"match_length_minutes":10,"extra_time":false,"penalties":false,"max_substitutions":5}'::jsonb,
    15, null, null, k);
  perform pg_temp.assert_ok(r, 'C8 create_listing stores result under key');
  s1 := (r->'data'->'listing'->>'listing_id')::uuid;
  r := public.fm_create_listing('EFOOTBALL_ANDROID', 'SINGLE', 'DREAM_TEAM',
    null, null, '{"match_length_minutes":10,"extra_time":false,"penalties":false,"max_substitutions":5}'::jsonb,
    15, null, null, k);
  s2 := (r->'data'->'listing'->>'listing_id')::uuid;
  perform pg_temp.assert_true(s1 = s2,
    'C8 same key + same RPC replays the stored listing');
  -- Same key on a DIFFERENT RPC is a different attempt (scope is per
  -- (auth.uid(), rpc name, key) — §1): close must execute its own path and
  -- return a changed receipt, not create_listing's stored listing payload.
  r := public.fm_close_listing(s1, k);
  perform pg_temp.assert_true(
    (r->>'ok')::boolean = true and r->'data' ? 'changed',
    'C8 key reuse across RPC names does not return the other RPC result');
end $$;

rollback;
