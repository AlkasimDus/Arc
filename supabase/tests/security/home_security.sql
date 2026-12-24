-- Home (Home Tab) security & privacy checks — ARC-49 stub, completed by
-- ARC-54. Run against a database with the baseline + Friend Match +
-- home migrations applied (see supabase/tests/security/README.md).
-- Exits non-zero (psql ON_ERROR_STOP=1) on the first failed invariant.
-- Everything runs inside a transaction that is rolled back at the end.
--
-- Invariants (owner rule 3):
--   * every home_* function is SECURITY DEFINER with empty search_path;
--   * no home_* function is EXECUTE-able by anon or PUBLIC;
--   * no home_* function body reads game_secrets / listing_secrets or
--     selects room codes / passwords;
--   * signed-out callers get a NOT_AUTHENTICATED envelope, not data;
--   * home_room_highlights never leaks secret key names and excludes
--     rooms hosted by users the caller has blocked;
--   * home_user_summary exposes only the caller's own profile/stats.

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
    raise exception 'HOME FAIL: %', p_msg;
  end if;
  raise notice 'HOME PASS: %', p_msg;
end $$;

-- ── 1. Function posture: SECURITY DEFINER, empty search_path, no anon ──────
do $$
declare
  v_name text;
  v_names text[] := array['home_user_summary', 'home_resume_card',
    'home_room_highlights', 'home_featured_tournaments', 'home_live_now',
    'home_recent_activity'];
begin
  foreach v_name in array v_names loop
    perform pg_temp.assert_true(
      exists (select 1 from pg_proc p join pg_namespace n on n.oid = p.pronamespace
               where n.nspname = 'public' and p.proname = v_name
                 and p.prosecdef
                 and coalesce(p.proconfig, array[]::text[]) @> array['search_path=""']::text[]),
      format('HOME PASS: %s exists, SECURITY DEFINER, empty search_path', v_name));
    perform pg_temp.assert_true(
      not has_function_privilege('public', (select p.oid from pg_proc p
        join pg_namespace n on n.oid = p.pronamespace
        where n.nspname = 'public' and p.proname = v_name limit 1), 'EXECUTE')
      and not has_function_privilege('anon', (select p.oid from pg_proc p
        join pg_namespace n on n.oid = p.pronamespace
        where n.nspname = 'public' and p.proname = v_name limit 1), 'EXECUTE'),
      format('HOME PASS: %s not EXECUTE-able by PUBLIC or anon', v_name));
  end loop;
end $$;

-- ── 2. No secret-store reads in any home_* function body ─────────────────────
do $$
declare
  r record;
begin
  for r in
    select p.proname, pg_get_functiondef(p.oid) as body
      from pg_proc p join pg_namespace n on n.oid = p.pronamespace
     where n.nspname = 'public' and p.proname like 'home\_%' escape '\'
  loop
    perform pg_temp.assert_true(
      r.body !~* 'game_secrets|listing_secrets|room_code|room_password|p_password',
      format('HOME PASS: %s body reads no secret store / code columns', r.proname));
  end loop;
end $$;

-- ── 3. Signed-out callers get an error envelope, never data ─────────────────
do $$
declare
  host_id constant uuid := '11111111-1111-4111-8111-111111111111';
  v_resp jsonb;
begin
  perform pg_temp.act_as('anon', host_id);
  -- anon has no EXECUTE grant, so the call must be denied outright.
  begin
    v_resp := public.home_user_summary();
    perform pg_temp.assert_true(false, 'anon home_user_summary -> denied');
  exception when insufficient_privilege then
    perform pg_temp.assert_true(true, 'anon home_user_summary -> denied');
  end;
  begin
    v_resp := public.home_room_highlights();
    perform pg_temp.assert_true(false, 'anon home_room_highlights -> denied');
  exception when insufficient_privilege then
    perform pg_temp.assert_true(true, 'anon home_room_highlights -> denied');
  end;
  begin
    v_resp := public.home_featured_tournaments();
    perform pg_temp.assert_true(false, 'anon home_featured_tournaments -> denied');
  exception when insufficient_privilege then
    perform pg_temp.assert_true(true, 'anon home_featured_tournaments -> denied');
  end;
end $$;

-- ── 4. Highlights: no secret keys, blocked hosts excluded ───────────────────
do $highlights$
declare
  host_id   constant uuid := '11111111-1111-4111-8111-111111111111';
  joiner_id constant uuid := '22222222-2222-4222-8222-222222222222';
  v_listing uuid;
  v_resp    jsonb;
begin
  perform pg_temp.act_as('authenticated', host_id);
  v_resp := public.fm_create_listing(
    p_platform => 'EFOOTBALL_ANDROID', p_series_format => 'SINGLE',
    p_team_type => 'DREAM_TEAM', p_region => null, p_language => null,
    p_rules => '{"match_length_minutes":10,"extra_time":false,"penalties":false,"max_substitutions":5}'::jsonb,
    p_ttl_minutes => 15, p_room_code => '01234567', p_room_password => 'hunter2',
    p_idempotency_key => gen_random_uuid());
  perform pg_temp.assert_true((v_resp->>'ok') = 'true',
    'fixture: host creates listing with a secret code');
  v_listing := (v_resp#>>'{data,listing,listing_id}')::uuid;

  perform pg_temp.act_as('authenticated', joiner_id);
  v_resp := public.home_room_highlights();
  perform pg_temp.assert_true((v_resp->>'ok') = 'true'
    and v_resp::text like '%' || v_listing::text || '%',
    'joiner sees open room highlight');
  perform pg_temp.assert_true(v_resp::text !~* 'room_code|room_password|01234567|hunter2',
    'highlight leaks no code/password keys or values');

  -- Block the host: the room must disappear from highlights.
  reset role;
  insert into public.blocks (blocker_id, blocked_id) values (joiner_id, host_id)
  on conflict do nothing;
  perform pg_temp.act_as('authenticated', joiner_id);
  v_resp := public.home_room_highlights();
  perform pg_temp.assert_true(v_resp::text !~ v_listing::text,
    'blocked host room excluded from highlights');
end $highlights$;

-- ── 5. Summary exposes only the caller's own profile ────────────────────────
do $summary$
declare
  host_id constant uuid := '11111111-1111-4111-8111-111111111111';
  v_resp jsonb;
begin
  perform pg_temp.act_as('authenticated', host_id);
  v_resp := public.home_user_summary();
  perform pg_temp.assert_true((v_resp->>'ok') = 'true'
    and (v_resp#>>'{data,profile,user_id}') = host_id::text,
    'home_user_summary returns caller profile only');
end $summary$;

rollback;

do $$ begin raise notice 'HOME COMPLETE: all home_* security checks passed (rolled back)'; end $$;
