-- Friend Match v0.2 — cross-user JWT / RLS / RPC / secret penetration suite
-- ARC-38 (Agent 7). Contract: docs/contracts/friend-match.md v1 (§1, §3-§6, §10).
--
-- STATUS: AUTHORED, NOT EXECUTED.
--   No Friend Match schema exists in this repository yet (contract freeze
--   only). This harness becomes executable once ARC-26 (schema), ARC-22
--   (RLS/grants/secret lockdown) and ARC-19 (RPC layer) land. Run it ONLY
--   against a local or non-production database seeded with the three test
--   users below. Never against production.
--
-- Method: plain PL/pgSQL assertions (no pgTAP dependency). Every check
-- either RAISEs 'FMTEST FAIL: ...' (aborting the run) or emits
-- 'FMTEST PASS: ...'. The whole script runs in one transaction and rolls
-- back, so fixtures never persist.
--
-- Run (after prerequisites exist):
--   psql "$NONPROD_DATABASE_URL" -v ON_ERROR_STOP=1 -f supabase/tests/security/friend_match_penetration.sql

begin;

-- ── Test identities (must be seeded in auth.users by the dev harness) ─────
-- host=1111…, joiner=2222…, rival=3333… (non-participant adversary).
do $$
begin
  if not exists (select 1 from auth.users where id = '11111111-1111-4111-8111-111111111111')
     or not exists (select 1 from auth.users where id = '22222222-2222-4222-8222-222222222222')
     or not exists (select 1 from auth.users where id = '33333333-3333-4333-8333-333333333333') then
    raise exception 'FMTEST SETUP: seed host/joiner/rival auth users first (see README.md)';
  end if;
end $$;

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
    raise exception 'FMTEST FAIL: %', p_msg;
  end if;
  raise notice 'FMTEST PASS: %', p_msg;
end $$;

-- ── 1. Catalog invariants (privileges, search_path, RLS) ──────────────────
-- 1a. anon and PUBLIC hold zero EXECUTE on every fm_* RPC (contract §1).
do $$
declare
  offenders text;
begin
  select string_agg(p.proname, ', ') into offenders
    from pg_proc p
    join pg_namespace n on n.oid = p.pronamespace
   where n.nspname = 'public'
     and p.proname like 'fm\_%'
     and (
       -- 'public' (lowercase) is the pseudo-role name accepted by
       -- has_function_privilege; 'PUBLIC' raises "role does not exist".
       has_function_privilege('public', p.oid, 'EXECUTE')
       or has_function_privilege('anon', p.oid, 'EXECUTE')
     );
  perform pg_temp.assert_true(offenders is null,
    'anon/PUBLIC zero EXECUTE on all fm_* RPCs' ||
    coalesce(' (offenders: ' || offenders || ')', ''));
end $$;

-- 1b. Secret tables: zero direct privileges for client roles (§1, §6).
do $$
declare
  t text;
begin
  foreach t in array array['game_secrets', 'listing_secrets'] loop
    perform pg_temp.assert_true(
      not has_table_privilege('anon', 'public.' || t, 'SELECT,INSERT,UPDATE,DELETE'),
      t || ' grants nothing to anon');
    perform pg_temp.assert_true(
      not has_table_privilege('authenticated', 'public.' || t, 'SELECT,INSERT,UPDATE,DELETE'),
      t || ' grants nothing to authenticated');
    perform pg_temp.assert_true(
      (select relrowsecurity from pg_class where oid = ('public.' || t)::regclass),
      t || ' has RLS enabled');
  end loop;
end $$;

-- 1c. Every fm_* function is SECURITY DEFINER with search_path pinned to '' (§1).
do $$
declare
  offenders text;
begin
  select string_agg(p.proname, ', ') into offenders
    from pg_proc p
    join pg_namespace n on n.oid = p.pronamespace
   where n.nspname = 'public'
     and p.proname like 'fm\_%'
     and not (
       p.prosecdef
       and exists (
         select 1 from unnest(coalesce(p.proconfig, array[]::text[])) cfg
          where cfg = 'search_path=""' or cfg = 'search_path='
       )
     );
  perform pg_temp.assert_true(offenders is null,
    'all fm_* are SECURITY DEFINER with empty search_path' ||
    coalesce(' (offenders: ' || offenders || ')', ''));
end $$;

-- 1d. fm_get_game_code signature carries the reveal-attempt id (§1, §4).
do $$
begin
  perform pg_temp.assert_true(
    exists (
      select 1 from information_schema.parameters
       where specific_schema = 'public'
         and specific_name like 'fm_get_game_code%'
         and parameter_name = 'p_reveal_attempt_id'
    ),
    'fm_get_game_code takes p_reveal_attempt_id');
end $$;

-- 1e. fm_err overloads are exact-arity, so two-argument calls are unambiguous.
-- The two-argument contract from 0002 and explicit retry-after overload from
-- 0005 must remain distinct; neither may have default arguments.
do $$
declare
  v_two_arg jsonb;
  v_three_arg jsonb;
begin
  perform pg_temp.assert_true(
    (select count(*) = 2
        and bool_and(pronargdefaults = 0)
        and count(*) filter (
          where pronargs = 2
            and p.proargtypes = ARRAY['text'::regtype::oid, 'text'::regtype::oid]::oidvector) = 1
        and count(*) filter (
          where pronargs = 3
            and p.proargtypes = ARRAY['text'::regtype::oid, 'text'::regtype::oid,
                                      'integer'::regtype::oid]::oidvector) = 1
       from pg_proc p
       join pg_namespace n on n.oid = p.pronamespace
       where n.nspname = 'public' and p.proname = 'fm_err'),
    'fm_err has only exact two- and three-argument overloads');

  v_two_arg := public.fm_err('CODE_NOT_SHARED', 'The host has not shared a code yet.');
  perform pg_temp.assert_true(
    (v_two_arg #>> '{error,code}') = 'CODE_NOT_SHARED'
      and (v_two_arg #>> '{error,retryable}')::boolean
      and v_two_arg #> '{error}' ? 'retry_after_seconds'
      and (v_two_arg #>> '{error,retry_after_seconds}') is null,
    'two-argument fm_err preserves the original retryable envelope');

  v_three_arg := public.fm_err('RATE_LIMITED', 'Too many attempts.', 37);
  perform pg_temp.assert_true(
    (v_three_arg #>> '{error,code}') = 'RATE_LIMITED'
      and (v_three_arg #>> '{error,retryable}')::boolean
      and (v_three_arg #>> '{error,retry_after_seconds}')::integer = 37,
    'three-argument fm_err preserves retry-after behavior');
end $$;

-- ── 2. Fixtures through the public RPC surface (host + joiner) ─────────────
-- Host creates a listing WITH a pre-shared code; joiner claims it (creates
-- session + game 1 secret transfer per §6).
do $fixtures$
declare
  host_id   constant uuid := '11111111-1111-4111-8111-111111111111';
  joiner_id constant uuid := '22222222-2222-4222-8222-222222222222';
  v_listing uuid;
  v_session uuid;
  v_resp    jsonb;
begin
  perform pg_temp.act_as('authenticated', host_id);
  v_resp := public.fm_create_listing(
    p_platform => 'EFOOTBALL_ANDROID', p_series_format => 'SINGLE',
    p_team_type => 'DREAM_TEAM', p_region => 'africa-west', p_language => 'en',
    p_rules => '{"match_length_minutes":10,"extra_time":false,"penalties":false,"max_substitutions":5}'::jsonb,
    p_ttl_minutes => 15, p_room_code => '01234567', p_room_password => 'pw-test',
    p_idempotency_key => '11111111-2222-4333-8444-555555555555');
  perform pg_temp.assert_true((v_resp->>'ok') = 'true',
    'host fixture: fm_create_listing succeeds');
  perform pg_temp.assert_true(v_resp::text !~ 'room_code|room_password|01234567',
    'fm_create_listing response is secret-free');
  v_listing := (v_resp#>>'{data,listing,listing_id}')::uuid;

  -- Idempotency replay: same key returns the same listing, no duplicate (§1).
  v_resp := public.fm_create_listing(
    p_platform => 'EFOOTBALL_ANDROID', p_series_format => 'SINGLE',
    p_team_type => 'DREAM_TEAM', p_region => 'africa-west', p_language => 'en',
    p_rules => '{"match_length_minutes":10,"extra_time":false,"penalties":false,"max_substitutions":5}'::jsonb,
    p_ttl_minutes => 15, p_room_code => '01234567', p_room_password => 'pw-test',
    p_idempotency_key => '11111111-2222-4333-8444-555555555555');
  perform pg_temp.assert_true((v_resp#>>'{data,listing,listing_id}')::uuid = v_listing,
    'idempotency replay returns original listing');

  perform pg_temp.act_as('authenticated', joiner_id);
  v_resp := public.fm_join_listing(p_listing_id => v_listing,
    p_platform => 'EFOOTBALL_ANDROID',
    p_idempotency_key => '22222222-3333-4444-8555-666666666666');
  perform pg_temp.assert_true((v_resp->>'ok') = 'true',
    'joiner fixture: fm_join_listing succeeds');
  v_session := (v_resp#>>'{data,session,session_id}')::uuid;

  perform set_config('fmtest.session', v_session::text, true);
  perform set_config('fmtest.listing', v_listing::text, true);
end $fixtures$;

-- ── 3. Adversary: rival authenticated user ────────────────────────────────
do $rival$
declare
  rival_id  constant uuid := '33333333-3333-4333-8333-333333333333';
  host_id   constant uuid := '11111111-1111-4111-8111-111111111111';
  v_session constant uuid := current_setting('fmtest.session')::uuid;
  v_resp    jsonb;
  v_hist    jsonb;
begin
  perform pg_temp.act_as('authenticated', rival_id);

  -- Rival must not read the session (generic NOT_PARTICIPANT, §5).
  v_resp := public.fm_get_session(p_session_id => v_session);
  perform pg_temp.assert_true(
    (v_resp->>'error')::jsonb ->> 'code' = 'NOT_PARTICIPANT',
    'rival fm_get_session -> NOT_PARTICIPANT');

  -- Rival must not reveal the game code (§4 participant-only reveal).
  v_resp := public.fm_get_game_code(p_session_id => v_session, p_game_no => 1,
    p_reveal_attempt_id => gen_random_uuid());
  perform pg_temp.assert_true(
    (v_resp->>'error')::jsonb ->> 'code' = 'NOT_PARTICIPANT',
    'rival fm_get_game_code -> NOT_PARTICIPANT');

  -- Rival must not set/correct the code (host-only, §4).
  v_resp := public.fm_set_game_code(p_session_id => v_session, p_game_no => 1,
    p_code => '99999999', p_password => null,
    p_idempotency_key => gen_random_uuid());
  perform pg_temp.assert_true(
    (v_resp->>'error')::jsonb ->> 'code' = 'NOT_PARTICIPANT',
    'rival fm_set_game_code -> NOT_PARTICIPANT');

  -- Public board stays secret-free for the rival (§3 RoomListingCard).
  v_resp := public.fm_list_rooms(p_platform => 'EFOOTBALL_ANDROID',
    p_series_format => null, p_team_type => null, p_region => null,
    p_language => null, p_cursor => null, p_limit => 10);
  perform pg_temp.assert_true(v_resp::text !~ 'room_code|room_password|01234567',
    'fm_list_rooms payload contains no code/password for rival');

  -- Rival history contains only the rival's own (empty) history (§3).
  v_hist := public.fm_get_my_history(p_cursor => null, p_limit => 10);
  perform pg_temp.assert_true(not (v_hist::text like '%' || v_session::text || '%'),
    'rival history does not leak fixture session');

  -- Direct secret-table access as authenticated must fail outright (§6).
  begin
    perform pg_temp.act_as('authenticated', rival_id);
    execute 'select count(*) from public.game_secrets';
    raise exception 'FMTEST FAIL: rival could SELECT game_secrets directly';
  exception when insufficient_privilege then
    raise notice 'FMTEST PASS: direct game_secrets SELECT denied for authenticated';
  end;
end $rival$;

-- ── 4. Adversary: anon role ───────────────────────────────────────────────
do $anon$
declare
  rival_id  constant uuid := '33333333-3333-4333-8333-333333333333';
  v_session constant uuid := current_setting('fmtest.session')::uuid;
begin
  perform pg_temp.act_as('anon', rival_id);
  begin
    perform public.fm_list_rooms(p_platform => 'EFOOTBALL_ANDROID',
      p_series_format => null, p_team_type => null, p_region => null,
      p_language => null, p_cursor => null, p_limit => 10);
    raise exception 'FMTEST FAIL: anon could execute fm_list_rooms';
  exception when insufficient_privilege then
    raise notice 'FMTEST PASS: anon EXECUTE denied on fm_list_rooms';
  end;
  begin
    execute 'select count(*) from public.game_secrets';
    raise exception 'FMTEST FAIL: anon could SELECT game_secrets';
  exception when insufficient_privilege then
    raise notice 'FMTEST PASS: direct game_secrets SELECT denied for anon';
  end;
  -- (stale/expired JWT and transport-level auth failures are PostgREST
  -- concerns, not SQL — contract §1 keeps them unmapped. Covered by the
  -- client contract tests, not here.)
  perform pg_temp.assert_true(true, 'anon probes complete');
end $anon$;

-- ── 5. Participant flows: set (host-only), reveal, rate limit ─────────────
do $participants$
declare
  host_id   constant uuid := '11111111-1111-4111-8111-111111111111';
  joiner_id constant uuid := '22222222-2222-4222-8222-222222222222';
  v_session constant uuid := current_setting('fmtest.session')::uuid;
  v_resp    jsonb;
  v_attempt constant uuid := '44444444-5555-4666-8777-888888888888';
  i         int;
  v_seen_rate_limit boolean := false;
begin
  -- Joiner cannot set/correct the code even though participant (§4).
  perform pg_temp.act_as('authenticated', joiner_id);
  v_resp := public.fm_set_game_code(p_session_id => v_session, p_game_no => 1,
    p_code => '99999999', p_password => null,
    p_idempotency_key => gen_random_uuid());
  perform pg_temp.assert_true(
    (v_resp->>'error')::jsonb ->> 'code' = 'NOT_PARTICIPANT',
    'joiner fm_set_game_code -> NOT_PARTICIPANT (host-only)');

  -- Participant reveal succeeds and returns ONLY PrivateGameCode (§3).
  v_resp := public.fm_get_game_code(p_session_id => v_session, p_game_no => 1,
    p_reveal_attempt_id => v_attempt);
  perform pg_temp.assert_true((v_resp->>'ok') = 'true',
    'participant fm_get_game_code succeeds');
  perform pg_temp.assert_true(
    (v_resp#>>'{data,code}') = '01234567',
    'revealed code matches host-set code');

  -- Idempotent replay of the same reveal attempt for the same caller (§4).
  v_resp := public.fm_get_game_code(p_session_id => v_session, p_game_no => 1,
    p_reveal_attempt_id => v_attempt);
  perform pg_temp.assert_true((v_resp->>'ok') = 'true',
    'same p_reveal_attempt_id replay is idempotent');

  -- Session DTO stays secret-free even for participants (§3 MatchSession).
  v_resp := public.fm_get_session(p_session_id => v_session);
  perform pg_temp.assert_true(v_resp::text !~ 'room_code|room_password|01234567',
    'fm_get_session payload contains no secrets');

  -- Distinct reveal attempts are audited/rate-limited (§1/§4/§10): burst
  -- until RATE_LIMITED appears (exact threshold is server-owned, ARC-20).
  for i in 1..40 loop
    v_resp := public.fm_get_game_code(p_session_id => v_session, p_game_no => 1,
      p_reveal_attempt_id => gen_random_uuid());
    if coalesce((v_resp->>'error')::jsonb ->> 'code', '') = 'RATE_LIMITED' then
      v_seen_rate_limit := true;
      exit;
    end if;
    perform pg_sleep(0); -- yield; pacing is server-side, not client timers
  end loop;
  perform pg_temp.assert_true(v_seen_rate_limit,
    'reveal burst eventually returns RATE_LIMITED');

  -- Host corrects the code for the same game (§4 host correction).
  perform pg_temp.act_as('authenticated', host_id);
  v_resp := public.fm_set_game_code(p_session_id => v_session, p_game_no => 1,
    p_code => '76543210', p_password => null,
    p_idempotency_key => gen_random_uuid());
  perform pg_temp.assert_true((v_resp->>'ok') = 'true',
    'host fm_set_game_code correction succeeds');
end $participants$;

-- ── 6. Pre-share rejection: fresh session without a code ──────────────────
do $preshare$
declare
  host_id   constant uuid := '11111111-1111-4111-8111-111111111111';
  joiner_id constant uuid := '22222222-2222-4222-8222-222222222222';
  v_listing uuid;
  v_session uuid;
  v_resp    jsonb;
begin
  -- Fixture hygiene: the §2/§5 session is still active for host and
  -- joiner, and the single-active-session rule (§4/§5) would reject a
  -- second create/join with ALREADY_IN_SESSION. End it first so §6
  -- measures only the missing pre-shared code.
  perform pg_temp.act_as('authenticated', joiner_id);
  v_resp := public.fm_leave_session(
    p_session_id => current_setting('fmtest.session')::uuid,
    p_idempotency_key => gen_random_uuid());
  perform pg_temp.assert_true((v_resp->>'ok') = 'true',
    '§6 fixture: prior session ended before pre-share test');

  perform pg_temp.act_as('authenticated', host_id);
  v_resp := public.fm_create_listing(
    p_platform => 'EFOOTBALL_ANDROID', p_series_format => 'SINGLE',
    p_team_type => 'DREAM_TEAM', p_region => null, p_language => null,
    p_rules => '{"match_length_minutes":10,"extra_time":false,"penalties":false,"max_substitutions":5}'::jsonb,
    p_ttl_minutes => 15, p_room_code => null, p_room_password => null,
    p_idempotency_key => gen_random_uuid());
  v_listing := (v_resp#>>'{data,listing,listing_id}')::uuid;

  perform pg_temp.act_as('authenticated', joiner_id);
  v_resp := public.fm_join_listing(p_listing_id => v_listing,
    p_platform => 'EFOOTBALL_ANDROID',
    p_idempotency_key => gen_random_uuid());
  v_session := (v_resp#>>'{data,session,session_id}')::uuid;

  v_resp := public.fm_get_game_code(p_session_id => v_session, p_game_no => 1,
    p_reveal_attempt_id => gen_random_uuid());
  perform pg_temp.assert_true(
    (v_resp->>'error')::jsonb ->> 'code' = 'CODE_NOT_SHARED',
    'pre-share reveal -> CODE_NOT_SHARED');
end $preshare$;

rollback;

do $$ begin raise notice 'FMTEST COMPLETE: all Friend Match penetration checks passed (rolled back)'; end $$;
