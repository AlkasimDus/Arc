-- Friend Match v0.2 — ARC-20 / ARC-21 limits & safety harness (Agent 3).
-- Contract: docs/contracts/friend-match.md v1 (sections 1, 4, 5, 10).
--
-- STATUS: AUTHORED, NOT EXECUTED.
--   Requires migration 20261223020001_friend_match_0005_limits_safety.sql
--   (plus the auth.users seed below). Run ONLY against a local or
--   non-production database. Never against production.
--
-- Covers, standalone of Agent 2's core RPCs: fm_rate_limit_guard
-- boundaries, fm_block_user / fm_unblock_user (bidirectional, BLOCKED
-- helper, canonical public.blocks shadow when present), fm_report_user
-- (FAKE_RESULT intake, category validation, abuse cooldown, canonical
-- public.reports shadow when present), and fm_register_push_token /
-- fm_deactivate_push_token (rotation, no token echo, owner-only
-- deactivation, canonical public.push_tokens sync when present).
-- Also asserts the rate-limit wrappers stay inert when Agent 2's RPCs
-- have not landed yet (no *_impl functions are created).
--
-- Run (after prerequisites exist):
--   psql "$NONPROD_DATABASE_URL" -v ON_ERROR_STOP=1 \
--     -f supabase/tests/friend_match_limits_safety.sql

begin;

-- ── Test identities (same UUIDs as the other Friend Match suites) ────────
do $$
begin
  if not exists (select 1 from auth.users where id = '11111111-1111-4111-8111-111111111111')
     or not exists (select 1 from auth.users where id = '22222222-2222-4222-8222-222222222222')
     or not exists (select 1 from auth.users where id = '33333333-3333-4333-8333-333333333333') then
    raise exception 'FMTEST SETUP: seed host/joiner/rival auth users first';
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

create or replace function pg_temp.assert_err(p_result jsonb, p_code text, p_msg text)
returns void language plpgsql as $$
begin
  perform pg_temp.assert_true(
    p_result ? 'ok' and (p_result->>'ok')::boolean = false
      and p_result->'error'->>'code' = p_code,
    p_msg || ' (got: ' || coalesce(p_result::text, 'null') || ')');
end $$;

-- ── 1. Catalog invariants: no anon/PUBLIC EXECUTE; helpers are DEFINER ──
do $$
declare offenders text;
begin
  select string_agg(p.proname, ', ') into offenders
    from pg_proc p join pg_namespace n on n.oid = p.pronamespace
   where n.nspname = 'public' and p.proname in (
     'fm_block_user', 'fm_unblock_user', 'fm_report_user',
     'fm_register_push_token', 'fm_deactivate_push_token')
     and (has_function_privilege('PUBLIC', p.oid, 'EXECUTE')
       or has_function_privilege('anon', p.oid, 'EXECUTE'));
  perform pg_temp.assert_true(offenders is null,
    'anon/PUBLIC hold no EXECUTE on Agent 3 RPCs (offenders: ' || coalesce(offenders, 'none') || ')');
end $$;

-- ── 2. fm_rate_limit_guard: under cap allows, over cap RATE_LIMITED ─────
do $$
declare
  i int;
  r jsonb;
begin
  -- 'tap_play' is seeded at 10 per 60s per (user, session).
  for i in 1..10 loop
    r := public.fm_rate_limit_guard('11111111-1111-4111-8111-111111111111', 'tap_play',
           '99999999-9999-4999-8999-999999999999');
    perform pg_temp.assert_true(r is null, 'tap_play attempt ' || i || ' within cap is allowed');
  end loop;
  r := public.fm_rate_limit_guard('11111111-1111-4111-8111-111111111111', 'tap_play',
         '99999999-9999-4999-8999-999999999999');
  perform pg_temp.assert_true(
    (r->'error'->>'code') = 'RATE_LIMITED' and (r->'error' ? 'retry_after_seconds'),
    'tap_play attempt 11 returns RATE_LIMITED with retry_after_seconds');
  -- A different session scope has its own budget.
  r := public.fm_rate_limit_guard('11111111-1111-4111-8111-111111111111', 'tap_play',
         '88888888-8888-4888-8888-888888888888');
  perform pg_temp.assert_true(r is null, 'tap_play budget is scoped per session');
end $$;

-- ── 3. Blocks are bidirectional and self-block is rejected ──────────────
do $$
declare r jsonb;
begin
  perform pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  r := public.fm_block_user('11111111-1111-4111-8111-111111111111', gen_random_uuid());
  perform pg_temp.assert_err(r, 'INVALID_STATE', 'self-block rejected');
  r := public.fm_block_user('22222222-2222-4222-8222-222222222222', gen_random_uuid());
  perform pg_temp.assert_true((r->>'ok')::boolean and r->'data'->>'changed' = 'true',
    'fm_block_user returns changed receipt');
  perform pg_temp.assert_true(
    public.fm_is_blocked_between('11111111-1111-4111-8111-111111111111', '22222222-2222-4222-8222-222222222222'),
    'block visible from blocker side');
  perform pg_temp.assert_true(
    public.fm_is_blocked_between('22222222-2222-4222-8222-222222222222', '11111111-1111-4111-8111-111111111111'),
    'block visible from blocked side (bidirectional)');
  perform pg_temp.assert_true(
    public.fm_blocked('22222222-2222-4222-8222-222222222222', '11111111-1111-4111-8111-111111111111'),
    'fm_blocked() alias mirrors the bidirectional check');
  perform pg_temp.assert_true(
    public.fm_assert_not_blocked('22222222-2222-4222-8222-222222222222', '11111111-1111-4111-8111-111111111111')
      ->'error'->>'code' = 'BLOCKED',
    'fm_assert_not_blocked returns the generic BLOCKED envelope');
  if to_regclass('public.blocks') is not null then
    perform pg_temp.assert_true(
      exists (select 1 from public.blocks
               where blocker_id = '11111111-1111-4111-8111-111111111111'
                 and blocked_id = '22222222-2222-4222-8222-222222222222'),
      'canonical public.blocks row written when the table exists');
  end if;
  perform pg_temp.assert_true(
    not public.fm_is_blocked_between('11111111-1111-4111-8111-111111111111', '33333333-3333-4333-8333-333333333333'),
    'unrelated pair is not blocked');
  r := public.fm_unblock_user('22222222-2222-4222-8222-222222222222', gen_random_uuid());
  perform pg_temp.assert_true((r->>'ok')::boolean,
    'fm_unblock_user returns changed receipt');
  perform pg_temp.assert_true(
    not public.fm_is_blocked_between('11111111-1111-4111-8111-111111111111', '22222222-2222-4222-8222-222222222222'),
    'unblock clears both directions');
end $$;

-- ── 4. Reports: FAKE_RESULT intake, validation, duplicate cooldown ───────
do $$
declare r jsonb;
begin
  perform pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  r := public.fm_report_user('22222222-2222-4222-8222-222222222222', 'FAKE_RESULT',
    null, 'Proposed a score that never happened.', gen_random_uuid());
  perform pg_temp.assert_true((r->>'ok')::boolean and r->'data'->>'changed' = 'true',
    'FAKE_RESULT report accepted into moderation queue');
  r := public.fm_report_user('22222222-2222-4222-8222-222222222222', 'NOT_A_CATEGORY',
    null, null, gen_random_uuid());
  perform pg_temp.assert_err(r, 'INVALID_STATE', 'unknown report category rejected');
  r := public.fm_report_user('22222222-2222-4222-8222-222222222222', 'FAKE_RESULT',
    null, null, gen_random_uuid());
  perform pg_temp.assert_err(r, 'RATE_LIMITED',
    'identical report within 60s hits the abuse cooldown, not auto-suspension');
end $$;

-- ── 5. Push tokens: register, rotate, deactivate, no token echo ─────────
do $$
declare r jsonb;
begin
  perform pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  r := public.fm_register_push_token('aaaa1111-1111-4111-8111-111111111111',
    'fcm-token-aaaa-1111', 'ANDROID', gen_random_uuid());
  perform pg_temp.assert_true((r->>'ok')::boolean and r->'data'->>'changed' = 'true',
    'fm_register_push_token returns changed receipt');
  perform pg_temp.assert_true(r::text !~ 'fcm-token-aaaa-1111',
    'fm_register_push_token never echoes the token');
  -- Rotation: same device, new token replaces the old one.
  r := public.fm_register_push_token('aaaa1111-1111-4111-8111-111111111111',
    'fcm-token-aaaa-2222', 'ANDROID', gen_random_uuid());
  perform pg_temp.assert_true((r->>'ok')::boolean, 'token rotation accepted');
  -- Non-ANDROID platform rejected.
  r := public.fm_register_push_token('aaaa1111-1111-4111-8111-111111111111',
    'fcm-token-aaaa-2222', 'IOS', gen_random_uuid());
  perform pg_temp.assert_err(r, 'INVALID_STATE', 'non-ANDROID push platform rejected');
  -- Deactivation is owner-only and idempotent.
  perform pg_temp.act_as('authenticated', '22222222-2222-4222-8222-222222222222');
  r := public.fm_deactivate_push_token('aaaa1111-1111-4111-8111-111111111111', gen_random_uuid());
  perform pg_temp.assert_true((r->>'ok')::boolean,
    'foreign deactivation returns the same receipt without revealing ownership');
  perform pg_temp.act_as('authenticated', '11111111-1111-4111-8111-111111111111');
  r := public.fm_deactivate_push_token('aaaa1111-1111-4111-8111-111111111111', gen_random_uuid());
  perform pg_temp.assert_true((r->>'ok')::boolean, 'owner deactivation accepted');
end $$;

-- ── 6. Rate-limit wrappers are inert without Agent 2's RPCs ─────────────
-- (When 20261223010004 has landed, the DO blocks rename the originals to
-- *_impl and wrap them; here they must have created nothing.)
do $$
declare v_impls text;
begin
  select string_agg(p.proname, ', ') into v_impls
    from pg_proc p join pg_namespace n on n.oid = p.pronamespace
   where n.nspname = 'public'
     and p.proname in ('fm_set_ready_impl', 'fm_get_game_code_impl',
                       'fm_submit_result_impl', 'fm_confirm_result_impl',
                       'fm_dispute_result_impl', 'fm_join_listing_impl',
                       'fm_accept_request_impl');
  perform pg_temp.assert_true(v_impls is null,
    'no *_impl wrappers created before Agent 2 RPCs exist');
  perform pg_temp.assert_true(
    to_regclass('public.fm_code_reveal_audits') is not null
      and to_regclass('public.fm_code_reveal_audit') is null,
    'code-reveal audit table is the unified plural name only');
  perform pg_temp.assert_true(
    exists (select 1 from information_schema.columns
             where table_schema = 'public' and table_name = 'fm_code_reveal_audits'
               and column_name = 'attempt_id')
      and not exists (select 1 from information_schema.columns
             where table_schema = 'public' and table_name = 'fm_code_reveal_audits'
               and column_name = 'reveal_attempt_id'),
    'code-reveal audit table uses attempt_id, not reveal_attempt_id');
end $$;

-- ── 7. When Agent 2's RPCs exist, every wrapper must have installed ─────
-- Fails if any of the seven rate-limit / block wrappers was skipped:
-- each base function must have its *_impl counterpart renamed behind it.
do $$
declare
  v_bases text;
  v_impls text;
begin
  select string_agg(p.proname, ', ') into v_bases
    from pg_proc p join pg_namespace n on n.oid = p.pronamespace
   where n.nspname = 'public'
     and p.proname in ('fm_set_ready', 'fm_get_game_code', 'fm_submit_result',
                       'fm_confirm_result', 'fm_dispute_result', 'fm_join_listing',
                       'fm_accept_request');
  if v_bases is not null then
    select string_agg(p.proname, ', ') into v_impls
      from pg_proc p join pg_namespace n on n.oid = p.pronamespace
     where n.nspname = 'public'
       and p.proname in ('fm_set_ready_impl', 'fm_get_game_code_impl',
                         'fm_submit_result_impl', 'fm_confirm_result_impl',
                         'fm_dispute_result_impl', 'fm_join_listing_impl',
                         'fm_accept_request_impl');
    perform pg_temp.assert_true(v_impls is not null
      and v_impls like '%fm_set_ready_impl%'
      and v_impls like '%fm_get_game_code_impl%'
      and v_impls like '%fm_submit_result_impl%'
      and v_impls like '%fm_confirm_result_impl%'
      and v_impls like '%fm_dispute_result_impl%'
      and v_impls like '%fm_join_listing_impl%'
      and v_impls like '%fm_accept_request_impl%',
      'all rate-limit/block wrappers installed (no wrapper skipped)');
  end if;
end $$;

rollback;

do $$ begin raise notice 'FMTEST COMPLETE: ARC-20/21 limits & safety checks passed (rolled back)'; end $$;
