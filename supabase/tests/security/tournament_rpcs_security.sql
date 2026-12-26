-- =============================================================================
-- ARC-75 [T-QA] — Cross-JWT security checks for the tournament RPCs.
-- Run against a database with migrations 001-004 applied (see
-- supabase/tests/security/README.md). psql ON_ERROR_STOP=1; the first failed
-- invariant aborts the suite. Everything runs in a transaction that is
-- rolled back at the end. House style mirrors home_security.sql: simulated
-- JWTs via pg_temp.act_as (role + request.jwt.claims), no pgTAP dependency.
--
-- RPCs under test (baseline snapshot §6 ACLs):
--   cancel_tournament(uuid)                     authenticated EXECUTE
--   start_tournament(uuid, jsonb)               authenticated EXECUTE
--   report_match_result(uuid, uuid, int, int)   authenticated EXECUTE
--   advance_winner(uuid, int, int, uuid)        internal: revoked from
--                                               anon + authenticated
--
-- Actors: A = tournament creator, B/D = seated slot players,
--         C = authenticated outsider (not creator, not in the match).
-- Invariants:
--   * only the creator can cancel/start a tournament (cross-JWT: B and C
--     get 'not_tournament_creator', and the row is left untouched);
--   * only the creator or a seated slot player can report a result
--     (outsider gets 'not_allowed_to_report'); the winner must be a slot
--     player and scores must be non-negative;
--   * even the creator cannot seat a non-participant via start_tournament;
--   * anon holds no EXECUTE on any of the four functions (42501);
--   * authenticated (even the creator) cannot call advance_winner directly.
-- =============================================================================

begin;

create or replace function pg_temp.act_as(p_role text, p_user uuid)
returns void language plpgsql as $$
begin
  execute format('set local role %I', p_role);
  perform set_config('request.jwt.claims',
    jsonb_build_object('sub', p_user, 'role', p_role)::text, true);
end $$;

create or replace function pg_temp.assert_true(p_cond boolean, p_msg text)
returns void language plpgsql as $$
begin
  if not coalesce(p_cond, false) then
    raise exception 'TOURNAMENT FAIL: %', p_msg;
  end if;
  raise notice 'TOURNAMENT PASS: %', p_msg;
end $$;

create or replace function pg_temp.expect_error(
  p_sql text, p_sqlstate text, p_message text, p_msg text)
returns void language plpgsql as $$
begin
  begin
    execute p_sql;
  exception when others then
    if sqlstate = p_sqlstate and sqlerrm = p_message then
      raise notice 'TOURNAMENT PASS: %', p_msg;
      return;
    end if;
    raise exception 'TOURNAMENT FAIL: % (got sqlstate % message %)',
      p_msg, sqlstate, sqlerrm;
  end;
  raise exception 'TOURNAMENT FAIL: % (statement succeeded, expected % %)',
    p_msg, p_sqlstate, p_message;
end $$;

create or replace function pg_temp.expect_ok(p_sql text, p_msg text)
returns void language plpgsql as $$
begin
  begin
    execute p_sql;
  exception when others then
    raise exception 'TOURNAMENT FAIL: % (unexpected %: %)', p_msg, sqlstate, sqlerrm;
  end;
  raise notice 'TOURNAMENT PASS: %', p_msg;
end $$;

-- ── Fixtures ────────────────────────────────────────────────────────────────
-- Replica mode bypasses the profiles.id -> auth.users.id FK so the suite
-- needs no real GoTrue users; fixture rows roll back with the transaction.
set local session_replication_role = replica;

insert into public.profiles (id, username, display_name, platform) values
  ('11111111-1111-1111-1111-111111111111', 'arc75_creator',  'Arc75 Creator',  'mobile'),
  ('22222222-2222-2222-2222-222222222222', 'arc75_player_b', 'Arc75 Player B', 'mobile'),
  ('33333333-3333-3333-3333-333333333333', 'arc75_player_c', 'Arc75 Player C', 'mobile'),
  ('44444444-4444-4444-4444-444444444444', 'arc75_player_d', 'Arc75 Player D', 'mobile');

-- T1 open (cancel target) · T2 open (start target) · T3 started, B-vs-D
-- ready match (report target) · T4 started, B-vs-C ready match (creator
-- override target). All created by A.
insert into public.tournaments
  (id, creator_id, name, description, format, max_participants, starts_at, rules_text, status)
values
  ('a1111111-1111-4111-8111-111111111111', '11111111-1111-1111-1111-111111111111',
   'ARC75 Cancel Cup', 'Cross-JWT cancel fixture', 'single_elimination', 16,
   now() + interval '1 day', 'Single elimination.', 'open'),
  ('a2222222-2222-4222-8222-222222222222', '11111111-1111-1111-1111-111111111111',
   'ARC75 Start Cup', 'Cross-JWT start fixture', 'single_elimination', 16,
   now() + interval '1 day', 'Single elimination.', 'open'),
  ('a3333333-3333-4333-8333-333333333333', '11111111-1111-1111-1111-111111111111',
   'ARC75 Report Cup', 'Cross-JWT report fixture', 'single_elimination', 16,
   now() - interval '1 hour', 'Single elimination.', 'started'),
  ('a4444444-4444-4444-8444-444444444444', '11111111-1111-1111-1111-111111111111',
   'ARC75 Creator Cup', 'Cross-JWT creator-report fixture', 'single_elimination', 16,
   now() - interval '1 hour', 'Single elimination.', 'started');

insert into public.tournament_participants (tournament_id, user_id, joined_at) values
  ('a1111111-1111-4111-8111-111111111111', '11111111-1111-1111-1111-111111111111', now() - interval '2 hours'),
  ('a1111111-1111-4111-8111-111111111111', '22222222-2222-2222-2222-222222222222', now() - interval '1 hour'),
  ('a2222222-2222-4222-8222-222222222222', '11111111-1111-1111-1111-111111111111', now() - interval '2 hours'),
  ('a2222222-2222-4222-8222-222222222222', '22222222-2222-2222-2222-222222222222', now() - interval '1 hour'),
  ('a3333333-3333-4333-8333-333333333333', '11111111-1111-1111-1111-111111111111', now() - interval '3 hours'),
  ('a3333333-3333-4333-8333-333333333333', '22222222-2222-2222-2222-222222222222', now() - interval '2 hours'),
  ('a3333333-3333-4333-8333-333333333333', '44444444-4444-4444-4444-444444444444', now() - interval '1 hour'),
  ('a4444444-4444-4444-8444-444444444444', '11111111-1111-1111-1111-111111111111', now() - interval '3 hours'),
  ('a4444444-4444-4444-8444-444444444444', '22222222-2222-2222-2222-222222222222', now() - interval '2 hours'),
  ('a4444444-4444-4444-8444-444444444444', '33333333-3333-3333-3333-333333333333', now() - interval '1 hour');

insert into public.matches (id, tournament_id, round, position, slot_a, slot_b, status) values
  ('b3333333-3333-4333-8333-333333333333', 'a3333333-3333-4333-8333-333333333333',
   0, 0, '22222222-2222-2222-2222-222222222222', '44444444-4444-4444-4444-444444444444', 'ready'),
  ('b3333333-3333-4333-8333-333333333334', 'a3333333-3333-4333-8333-333333333333',
   1, 0, null, null, 'pending'),
  ('b4444444-4444-4444-8444-444444444444', 'a4444444-4444-4444-8444-444444444444',
   0, 0, '22222222-2222-2222-2222-222222222222', '33333333-3333-3333-3333-333333333333', 'ready'),
  ('b4444444-4444-4444-8444-444444444445', 'a4444444-4444-4444-8444-444444444444',
   1, 0, null, null, 'pending');

set local session_replication_role = origin;

-- ── 1. cancel_tournament: creator-only ──────────────────────────────────────
select pg_temp.act_as('authenticated', '22222222-2222-2222-2222-222222222222');
select pg_temp.expect_error(
  $$select public.cancel_tournament('a1111111-1111-4111-8111-111111111111'::uuid)$$,
  'P0001', 'not_tournament_creator',
  'cross-JWT: participant B cannot cancel creator A''s tournament');
reset role;

select pg_temp.act_as('authenticated', '33333333-3333-3333-3333-333333333333');
select pg_temp.expect_error(
  $$select public.cancel_tournament('a1111111-1111-4111-8111-111111111111'::uuid)$$,
  'P0001', 'not_tournament_creator',
  'cross-JWT: outsider C cannot cancel creator A''s tournament');
reset role;

select pg_temp.act_as('anon', null);
select pg_temp.expect_error(
  $$select public.cancel_tournament('a1111111-1111-4111-8111-111111111111'::uuid)$$,
  '42501', 'permission denied for function cancel_tournament(uuid)',
  'anon cannot execute cancel_tournament');
reset role;

select pg_temp.assert_true(
  (select status from public.tournaments where id = 'a1111111-1111-4111-8111-111111111111') = 'open',
  'T1 remains open after cross-JWT cancel attempts');

select pg_temp.act_as('authenticated', '11111111-1111-1111-1111-111111111111');
select pg_temp.expect_ok(
  $$select public.cancel_tournament('a1111111-1111-4111-8111-111111111111'::uuid)$$,
  'creator A can cancel their own open tournament');
reset role;

select pg_temp.assert_true(
  (select status from public.tournaments where id = 'a1111111-1111-4111-8111-111111111111') = 'cancelled',
  'T1 is cancelled after creator cancel');

-- ── 2. start_tournament: creator-only, bracket must seat participants ───────
select pg_temp.act_as('authenticated', '22222222-2222-2222-2222-222222222222');
select pg_temp.expect_error(
  $$select public.start_tournament('a2222222-2222-4222-8222-222222222222'::uuid,
     '[{"round":0,"position":0,"slot_a":"11111111-1111-1111-1111-111111111111","slot_b":"22222222-2222-2222-2222-222222222222"}]'::jsonb)$$,
  'P0001', 'not_tournament_creator',
  'cross-JWT: participant B cannot start creator A''s tournament');
reset role;

select pg_temp.act_as('authenticated', '33333333-3333-3333-3333-333333333333');
select pg_temp.expect_error(
  $$select public.start_tournament('a2222222-2222-4222-8222-222222222222'::uuid,
     '[{"round":0,"position":0,"slot_a":"11111111-1111-1111-1111-111111111111","slot_b":"22222222-2222-2222-2222-222222222222"}]'::jsonb)$$,
  'P0001', 'not_tournament_creator',
  'cross-JWT: outsider C cannot start creator A''s tournament');
reset role;

select pg_temp.act_as('anon', null);
select pg_temp.expect_error(
  $$select public.start_tournament('a2222222-2222-4222-8222-222222222222'::uuid,
     '[{"round":0,"position":0,"slot_a":"11111111-1111-1111-1111-111111111111","slot_b":"22222222-2222-2222-2222-222222222222"}]'::jsonb)$$,
  '42501', 'permission denied for function start_tournament(uuid, jsonb)',
  'anon cannot execute start_tournament');
reset role;

select pg_temp.act_as('authenticated', '11111111-1111-1111-1111-111111111111');
select pg_temp.expect_error(
  $$select public.start_tournament('a2222222-2222-4222-8222-222222222222'::uuid,
     '[{"round":0,"position":0,"slot_a":"11111111-1111-1111-1111-111111111111","slot_b":"33333333-3333-3333-3333-333333333333"}]'::jsonb)$$,
  'P0001', 'invalid_bracket: slot_b is not a participant',
  'creator cannot seat outsider C (not a participant) in the bracket');
reset role;

select pg_temp.act_as('authenticated', '11111111-1111-1111-1111-111111111111');
select pg_temp.expect_ok(
  $$select public.start_tournament('a2222222-2222-4222-8222-222222222222'::uuid,
     '[{"round":0,"position":0,"slot_a":"11111111-1111-1111-1111-111111111111","slot_b":"22222222-2222-2222-2222-222222222222"}]'::jsonb)$$,
  'creator A can start their own tournament with a valid bracket');
reset role;

select pg_temp.assert_true(
  (select status from public.tournaments where id = 'a2222222-2222-4222-8222-222222222222') = 'started',
  'T2 is started after creator start');

select pg_temp.assert_true(
  (select status from public.matches
    where tournament_id = 'a2222222-2222-4222-8222-222222222222' and round = 0 and position = 0) = 'ready',
  'T2 round-0 match is ready after start');

-- ── 3. report_match_result: creator OR seated slot player only ──────────────
-- M3 (T3) = B slot_a vs D slot_b, status ready.
select pg_temp.act_as('authenticated', '33333333-3333-3333-3333-333333333333');
select pg_temp.expect_error(
  $$select public.report_match_result('b3333333-3333-4333-8333-333333333333'::uuid,
     '22222222-2222-2222-2222-222222222222'::uuid, 2, 1)$$,
  'P0001', 'not_allowed_to_report',
  'cross-JWT: outsider C cannot report a match they are not seated in');
reset role;

select pg_temp.act_as('anon', null);
select pg_temp.expect_error(
  $$select public.report_match_result('b3333333-3333-4333-8333-333333333333'::uuid,
     '22222222-2222-2222-2222-222222222222'::uuid, 2, 1)$$,
  '42501', 'permission denied for function report_match_result(uuid, uuid, integer, integer)',
  'anon cannot execute report_match_result');
reset role;

select pg_temp.act_as('authenticated', '22222222-2222-2222-2222-222222222222');
select pg_temp.expect_error(
  $$select public.report_match_result('b3333333-3333-4333-8333-333333333333'::uuid,
     '33333333-3333-3333-3333-333333333333'::uuid, 2, 1)$$,
  'P0001', 'winner_must_be_a_slot_player',
  'seated player B cannot report a non-slot winner');
reset role;

select pg_temp.act_as('authenticated', '22222222-2222-2222-2222-222222222222');
select pg_temp.expect_error(
  $$select public.report_match_result('b3333333-3333-4333-8333-333333333333'::uuid,
     '22222222-2222-2222-2222-222222222222'::uuid, -1, 0)$$,
  'P0001', 'invalid_scores',
  'seated player B cannot report negative scores');
reset role;

select pg_temp.act_as('authenticated', '44444444-4444-4444-4444-444444444444');
select pg_temp.expect_ok(
  $$select public.report_match_result('b3333333-3333-4333-8333-333333333333'::uuid,
     '22222222-2222-2222-2222-222222222222'::uuid, 2, 1)$$,
  'seated player D can report the match result');
reset role;

select pg_temp.assert_true(
  (select status from public.matches where id = 'b3333333-3333-4333-8333-333333333333') = 'completed',
  'M3 is completed after seated report');

select pg_temp.assert_true(
  (select winner_id from public.matches where id = 'b3333333-3333-4333-8333-333333333333')
    = '22222222-2222-2222-2222-222222222222'::uuid,
  'M3 winner recorded as B');

-- Creator override: A created T4 but is NOT a slot player in M4 (B vs C).
select pg_temp.act_as('authenticated', '11111111-1111-1111-1111-111111111111');
select pg_temp.expect_ok(
  $$select public.report_match_result('b4444444-4444-4444-8444-444444444444'::uuid,
     '33333333-3333-3333-3333-333333333333'::uuid, 3, 0)$$,
  'creator A can report a match in their own tournament without being seated');
reset role;

select pg_temp.assert_true(
  (select status from public.matches where id = 'b4444444-4444-4444-8444-444444444444') = 'completed',
  'M4 is completed after creator report');

-- ── 4. advance_winner: internal helper, revoked from clients ────────────────
select pg_temp.act_as('authenticated', '11111111-1111-1111-1111-111111111111');
select pg_temp.expect_error(
  $$select public.advance_winner('a3333333-3333-4333-8333-333333333333'::uuid,
     0, 0, '22222222-2222-2222-2222-222222222222'::uuid)$$,
  '42501', 'permission denied for function advance_winner(uuid, integer, integer, uuid)',
  'authenticated creator cannot execute internal advance_winner directly');
reset role;

select pg_temp.act_as('anon', null);
select pg_temp.expect_error(
  $$select public.advance_winner('a3333333-3333-4333-8333-333333333333'::uuid,
     0, 0, '22222222-2222-2222-2222-222222222222'::uuid)$$,
  '42501', 'permission denied for function advance_winner(uuid, integer, integer, uuid)',
  'anon cannot execute internal advance_winner');
reset role;

raise notice 'TOURNAMENT PASS: tournament RPC cross-JWT suite complete';

rollback;
