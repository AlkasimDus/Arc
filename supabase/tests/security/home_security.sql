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
--   * authenticated callers only ever receive their own private rows
--     (summary/activity/resume), never another user's;
--   * service_role without a uid gets no data;
--   * blocked hosts/creators/players are excluded from home feeds;
--   * the dev seed stays off unless app.seed_dev=true in non-prod.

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

create temp table home_soft_results (ok boolean, msg text);
grant select, insert on pg_temp.home_soft_results to public;  -- written while role-switched

-- Soft assertions record without aborting so one run prints the full
-- pass/fail matrix; any recorded soft failure fails the suite at the end.
create or replace function pg_temp.assert_soft(p_cond boolean, p_msg text)
returns void language plpgsql as $$
begin
  insert into pg_temp.home_soft_results values (coalesce(p_cond, false), p_msg);
  if coalesce(p_cond, false) then
    raise notice 'HOME PASS (soft): %', p_msg;
  else
    raise notice 'HOME FAIL (soft): %', p_msg;
  end if;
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

-- ── 0. Fixtures: users A/B/C + private rows (superuser, pre-role-switch) ────
do $fixtures$
declare
  a_id constant uuid := '11111111-1111-4111-8111-111111111111';
  b_id constant uuid := '22222222-2222-4222-8222-222222222222';
  c_id constant uuid := '33333333-3333-4333-8333-333333333333';
  v_conv uuid;
begin
  reset role;  -- section 3 left the transaction role as anon
  insert into auth.users (id) values (a_id), (b_id), (c_id) on conflict do nothing;
  insert into public.profiles (id, username, display_name, avatar_url, bio, platform, region)
  values
    (a_id, 'alice_home', 'AliceHome', null, null, 'mobile', 'africa-west'),
    (b_id, 'bob_home', 'BobHome', null, null, 'mobile', 'africa-west'),
    (c_id, 'carol_home', 'CarolHome', null, null, 'mobile', 'africa-west')
  on conflict (id) do nothing;

  -- Private per-user notifications (unread markers must never cross users).
  insert into public.notifications (user_id, type, title, body, read_at) values
    (a_id, 'friend_match', 'AliceHomeNoteRead', 'x', now()),
    (a_id, 'friend_match', 'AliceHomeNoteUnread', 'x', null),
    (b_id, 'friend_match', 'BobHomeNoteUnread', 'x', null);

  -- B -> A unread chat (drives unread_chat derivation in home_user_summary).
  insert into public.conversations (user_a, user_b, last_message_at)
  values (a_id, b_id, now()) returning id into v_conv;
  -- Send trigger requires sender_id = auth.uid(); keep the superuser role
  -- (bootstrap prior-schema has no live table grants) but set B's claims.
  perform set_config('request.jwt.claims',
    jsonb_build_object('sub', b_id, 'role', 'authenticated')::text, true);
  insert into public.messages (conversation_id, sender_id, body)
  values (v_conv, b_id, 'BobHomeChatPrivate1');
  perform set_config('request.jwt.claims', '', true);

  -- Tournaments per creator (featured feed + block filtering).
  insert into public.tournaments
    (creator_id, name, description, format, max_participants, starts_at, organizer, prize_pool, status)
  values
    (a_id, 'AliceHome Tournament', 'x', 'single_elimination', 16, now() + interval '1 day', 'OrgA', 100, 'open'),
    (b_id, 'BobHome Tournament', 'x', 'single_elimination', 16, now() + interval '2 days', 'OrgB', 200, 'open'),
    (c_id, 'CarolHome Tournament', 'x', 'single_elimination', 16, now() + interval '3 days', 'OrgC', 300, 'open');
  insert into public.tournament_participants (tournament_id, user_id)
  select id, c_id from public.tournaments where name = 'BobHome Tournament';

  -- Live-now sample matches: B-C (public) and A-C.
  insert into public.matches
    (tournament_id, round, position, slot_a, slot_b, score_a, score_b, minute, status)
  select id, 1, 1, b_id, c_id, 2, 1, 44, 'ready'
    from public.tournaments where name = 'BobHome Tournament';
  insert into public.matches
    (tournament_id, round, position, slot_a, slot_b, score_a, score_b, minute, status)
  select id, 1, 2, a_id, c_id, 0, 0, 12, 'ready'
    from public.tournaments where name = 'AliceHome Tournament';

  -- A-C friendly: must appear only in A/C activity, never B's.
  insert into public.friendly_matches (requester_id, opponent_id, status, result)
  values (a_id, c_id, 'completed', 'won');
end $fixtures$;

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

-- ── 6. Anon denial completed for the remaining RPCs ─────────────────────────
do $$
declare
  v_name text;
  v_resp jsonb;
begin
  perform pg_temp.act_as('anon', '11111111-1111-4111-8111-111111111111');
  foreach v_name in array array['home_resume_card', 'home_live_now', 'home_recent_activity'] loop
    begin
      execute format('select public.%I()', v_name) into v_resp;
      perform pg_temp.assert_true(false, format('anon %s -> denied', v_name));
    exception when insufficient_privilege then
      perform pg_temp.assert_true(true, format('anon %s -> denied', v_name));
    end;
  end loop;
end $$;

-- ── 7. service_role without a uid gets no data on any home_* RPC ────────────
do $$
declare
  v_name text;
  v_resp jsonb;
  v_denied boolean;
begin
  perform pg_temp.act_as('service_role', null);
  foreach v_name in array array['home_user_summary', 'home_resume_card',
      'home_room_highlights', 'home_featured_tournaments', 'home_live_now',
      'home_recent_activity'] loop
    v_denied := false;
    v_resp := null;
    begin
      execute format('select public.%I()', v_name) into v_resp;
    exception when insufficient_privilege then
      v_denied := true;
    end;
    perform pg_temp.assert_true(
      v_denied or (v_resp->>'ok') = 'false',
      format('service_role w/o uid: %s denied or NOT_AUTHENTICATED (no data)', v_name));
    if not v_denied then
      perform pg_temp.assert_true(
        v_resp::text !~* 'alice_home|bob_home|carol_home|01234567|hunter2|87654321|bobpass',
        format('service_role w/o uid: %s leaks no identities or secrets', v_name));
    end if;
  end loop;
end $$;

-- ── 8. Authenticated cross-user matrix (A/B/C) ───────────────────────────────
-- Note: section 4 already inserted the block B -> A and A's listing
-- (code 01234567 / password hunter2). B gets a distinct listing here
-- (87654321 / bobpass) so both secret sets are greppable in payloads.
do $matrix$
declare
  a_id constant uuid := '11111111-1111-4111-8111-111111111111';
  b_id constant uuid := '22222222-2222-4222-8222-222222222222';
  c_id constant uuid := '33333333-3333-4333-8333-333333333333';
  v_l_a uuid;
  v_l_b uuid;
  v_sess uuid;
  v_m_bc uuid;
  v_m_ac uuid;
  v_f_ac uuid;
  v_resp jsonb;
begin
  reset role;
  select listing_id into v_l_a from public.fm_listings
   where host_id = a_id and status = 'OPEN' order by created_at desc limit 1;
  perform pg_temp.assert_true(v_l_a is not null, 'fixture: A listing from section 4 found');
  select id into v_m_bc from public.matches where slot_a = b_id and slot_b = c_id;
  select id into v_m_ac from public.matches where slot_a = a_id and slot_b = c_id;
  select id into v_f_ac from public.friendly_matches
   where requester_id = a_id and opponent_id = c_id;

  perform pg_temp.act_as('authenticated', b_id);
  v_resp := public.fm_create_listing(
    p_platform => 'EFOOTBALL_ANDROID', p_series_format => 'SINGLE',
    p_team_type => 'DREAM_TEAM', p_region => null, p_language => null,
    p_rules => '{"match_length_minutes":10,"extra_time":false,"penalties":false,"max_substitutions":5}'::jsonb,
    p_ttl_minutes => 15, p_room_code => '87654321', p_room_password => 'bobpass',
    p_idempotency_key => gen_random_uuid());
  perform pg_temp.assert_true((v_resp->>'ok') = 'true', 'fixture: B creates listing with distinct secrets');
  v_l_b := (v_resp#>>'{data,listing,listing_id}')::uuid;

  -- A calls (A has blocked nobody yet; only B -> A exists).
  perform pg_temp.act_as('authenticated', a_id);
  v_resp := public.home_user_summary();
  perform pg_temp.assert_true((v_resp->>'ok') = 'true'
      and (v_resp#>>'{data,profile,user_id}') = a_id::text
      and (v_resp#>>'{data,profile,username}') = 'alice_home',
    'A summary: own profile only');
  perform pg_temp.assert_true(v_resp::text !~* 'bob_home|BobHome|87654321|bobpass|01234567|hunter2',
    'A summary: no B identity or room secrets');
  perform pg_temp.assert_true((v_resp#>>'{data,unread_notifications}')::int = 1,
    'A summary: unread_notifications = 1 (own only)');
  perform pg_temp.assert_true((v_resp#>>'{data,unread_chat}')::int = 1,
    'A summary: unread_chat = 1 (B message predates any block)');
  v_resp := public.home_room_highlights();
  -- ARC-55/PR #50 (L1 fix): fm_blocked is bidirectional, so the B -> A
  -- row from section 4 alone hides B's room from A. (Pre-fix this asserted
  -- visibility under the forward-only filter; flipped per operator ruling.)
  perform pg_temp.assert_true((v_resp->>'ok') = 'true'
      and v_resp::text !~ v_l_b::text,
    'A highlights: B room excluded (B blocked A; ARC-55 bidirectional)');
  perform pg_temp.assert_true(v_resp::text !~* '87654321|bobpass|room_code|room_password',
    'A highlights: no B room secret keys or values');
  v_resp := public.home_featured_tournaments();
  perform pg_temp.assert_true(v_resp::text !~* 'BobHome Tournament',
    'A featured: BobHome Tournament excluded (B blocked A; ARC-55 bidirectional)');
  v_resp := public.home_live_now();
  perform pg_temp.assert_true(v_resp::text !~ v_m_bc::text,
    'A live_now: B-C match excluded (B blocked A; ARC-55 bidirectional)');
  perform pg_temp.assert_true(v_resp::text !~* '01234567|hunter2|87654321|bobpass',
    'A live_now: no room secrets');
  v_resp := public.home_recent_activity();
  perform pg_temp.assert_true(v_resp::text like '%AliceHomeNoteUnread%',
    'A activity: own unread note listed');
  perform pg_temp.assert_true(v_resp::text !~* 'BobHomeNoteUnread',
    'A activity: B notification not leaked');
  perform pg_temp.assert_true(v_resp::text like '%' || v_f_ac::text || '%',
    'A activity: own A-C friendly listed');
  v_resp := public.home_resume_card();
  perform pg_temp.assert_true((v_resp->>'ok') = 'true' and (v_resp->'data') = 'null'::jsonb,
    'A resume: null before any join');

  -- B calls (B blocked A in section 4).
  perform pg_temp.act_as('authenticated', b_id);
  v_resp := public.home_user_summary();
  perform pg_temp.assert_true((v_resp#>>'{data,profile,user_id}') = b_id::text
      and (v_resp#>>'{data,profile,username}') = 'bob_home',
    'B summary: own profile only');
  perform pg_temp.assert_true(v_resp::text !~* 'alice_home|AliceHome',
    'B summary: no A identity');
  perform pg_temp.assert_true((v_resp#>>'{data,unread_notifications}')::int = 1
      and (v_resp#>>'{data,unread_chat}')::int = 0,
    'B summary: own counts only (notif=1, chat=0)');
  v_resp := public.home_room_highlights();
  perform pg_temp.assert_true(v_resp::text !~ v_l_a::text,
    'B highlights: A room excluded (B blocked A)');
  v_resp := public.home_featured_tournaments();
  perform pg_temp.assert_true(v_resp::text !~* 'AliceHome Tournament'
      and v_resp::text like '%BobHome Tournament%',
    'B featured: A tournament excluded, own visible');
  v_resp := public.home_live_now();
  perform pg_temp.assert_true(v_resp::text !~ v_m_ac::text,
    'B live_now: A-C match excluded (A blocked by B)');
  perform pg_temp.assert_true(v_resp::text like '%' || v_m_bc::text || '%',
    'B live_now: own public match visible');
  v_resp := public.home_recent_activity();
  perform pg_temp.assert_true(v_resp::text like '%BobHomeNoteUnread%'
      and v_resp::text !~* 'AliceHomeNote',
    'B activity: own note only, no A notes');
  perform pg_temp.assert_true(v_resp::text !~ v_f_ac::text,
    'B activity: A-C friendly not leaked');

  -- C calls (blocked nobody; nonparticipant until the join below).
  perform pg_temp.act_as('authenticated', c_id);
  v_resp := public.home_user_summary();
  perform pg_temp.assert_true((v_resp#>>'{data,profile,user_id}') = c_id::text
      and v_resp::text !~* 'alice_home|bob_home|AliceHome|BobHome',
    'C summary: own profile only');
  v_resp := public.home_resume_card();
  perform pg_temp.assert_true((v_resp->'data') = 'null'::jsonb,
    'C resume: null (nonparticipant)');
  v_resp := public.home_recent_activity();
  perform pg_temp.assert_true(v_resp::text !~* 'AliceHomeNote|BobHomeNote',
    'C activity: no A/B notifications');
  perform pg_temp.assert_true(v_resp::text like '%' || v_f_ac::text || '%',
    'C activity: own friendly (as opponent) listed');
  v_resp := public.home_room_highlights();
  perform pg_temp.assert_true(v_resp::text like '%' || v_l_a::text || '%'
      and v_resp::text like '%' || v_l_b::text || '%',
    'C highlights: both public rooms visible');

  -- C joins A's listing; resume card is participant-scoped.
  v_resp := public.fm_join_listing(
    p_listing_id => v_l_a, p_platform => 'EFOOTBALL_ANDROID',
    p_idempotency_key => gen_random_uuid());
  perform pg_temp.assert_true((v_resp->>'ok') = 'true', 'fixture: C joins A listing');
  v_sess := (v_resp#>>'{data,session,session_id}')::uuid;
  perform pg_temp.assert_true(v_sess is not null, 'fixture: session created by join');
  v_resp := public.home_resume_card();
  perform pg_temp.assert_true((v_resp#>>'{data,session_id}') = v_sess::text
      and (v_resp#>>'{data,role}') = 'JOINER'
      and (v_resp#>>'{data,opponent,user_id}') = a_id::text,
    'C resume: own session as JOINER, opponent A');
  perform pg_temp.act_as('authenticated', a_id);
  v_resp := public.home_resume_card();
  perform pg_temp.assert_true((v_resp#>>'{data,session_id}') = v_sess::text
      and (v_resp#>>'{data,role}') = 'HOST'
      and (v_resp#>>'{data,opponent,user_id}') = c_id::text,
    'A resume: own session as HOST, opponent C');
  perform pg_temp.assert_true(v_resp::text !~* '01234567|hunter2',
    'A resume: no room secrets');
  perform pg_temp.act_as('authenticated', b_id);
  v_resp := public.home_resume_card();
  perform pg_temp.assert_true((v_resp->'data') = 'null'::jsonb,
    'B resume: null (nonparticipant)');

  -- STRICT both-directions checks (HARD since ARC-55/PR #50): at this
  -- point ONLY B -> A exists; post-fix fm_blocked excludes in EITHER
  -- direction, so A must exclude B's room/tournament/match here too.
  -- (These were soft-recorded pre-fix and failed as leak L1 in PR #49.)
  perform pg_temp.act_as('authenticated', a_id);
  v_resp := public.home_room_highlights();
  perform pg_temp.assert_true(v_resp::text !~ v_l_b::text,
    'STRICT both-directions: A excludes B room when only B blocked A');
  v_resp := public.home_featured_tournaments();
  perform pg_temp.assert_true(v_resp::text !~* 'BobHome Tournament',
    'STRICT both-directions: A excludes B tournament when only B blocked A');
  v_resp := public.home_live_now();
  perform pg_temp.assert_true(v_resp::text !~ v_m_bc::text,
    'STRICT both-directions: A excludes B-C match when only B blocked A');

  -- Mutual block A -> B: exclusion now holds in both directions.
  reset role;
  insert into public.blocks (blocker_id, blocked_id) values (a_id, b_id)
  on conflict do nothing;
  perform pg_temp.act_as('authenticated', a_id);
  v_resp := public.home_room_highlights();
  perform pg_temp.assert_true(v_resp::text !~ v_l_b::text,
    'A highlights: B room excluded (A blocked B)');
  v_resp := public.home_featured_tournaments();
  perform pg_temp.assert_true(v_resp::text !~* 'BobHome Tournament',
    'A featured: B tournament excluded (A blocked B)');
  v_resp := public.home_live_now();
  perform pg_temp.assert_true(v_resp::text !~ v_m_bc::text,
    'A live_now: B-C match excluded (A blocked B)');
  perform pg_temp.act_as('authenticated', c_id);
  v_resp := public.home_room_highlights();
  perform pg_temp.assert_true(v_resp::text like '%' || v_l_b::text || '%',
    'C highlights: unaffected by A<->B blocks');
end $matrix$;

-- ── 9. ACL posture (pgTAP-style catalog assertions) ──────────────────────────
do $acl$
declare
  v_name text;
  v_oid oid;
  v_acl aclitem[];
  v_anon oid;
begin
  reset role;
  select oid into v_anon from pg_roles where rolname = 'anon';
  foreach v_name in array array['home_user_summary', 'home_resume_card',
      'home_room_highlights', 'home_featured_tournaments', 'home_live_now',
      'home_recent_activity'] loop
    select p.oid, p.proacl into v_oid, v_acl
      from pg_proc p join pg_namespace n on n.oid = p.pronamespace
     where n.nspname = 'public' and p.proname = v_name
     limit 1;
    perform pg_temp.assert_true(v_acl is not null,
      format('%s: ACL explicitly set (no implicit PUBLIC default)', v_name));
    perform pg_temp.assert_true(not exists (
      select 1 from aclexplode(coalesce(v_acl, array[]::aclitem[])) a
       where a.privilege_type = 'EXECUTE' and (a.grantee = 0 or a.grantee = v_anon)),
      format('%s: ACL grants EXECUTE to neither PUBLIC nor anon', v_name));
    perform pg_temp.assert_true(has_function_privilege('authenticated', v_oid, 'EXECUTE'),
      format('%s: ACL grants EXECUTE to authenticated', v_name));
    perform pg_temp.assert_true(
      pg_get_functiondef(v_oid) !~* 'fm_get_game_code|game_secrets|listing_secrets',
      format('%s: body never calls secret reveal or reads secret stores', v_name));
  end loop;
end $acl$;

-- ── 10. Seed guard: dev seed cannot run when seed_dev is false / prod ────────
-- The seed is a migration-time DO block gated on
-- app.seed_dev='true' AND app.environment<>'production'. Migrations here
-- were applied without seed_dev=true, so seed artifacts must be absent;
-- toggling the settings now must also produce nothing (no auto-seed path).
do $seed$
begin
  reset role;
  perform pg_temp.assert_true(
    not exists (select 1 from public.profiles
                 where id = '10000000-0000-4000-8000-000000000001'),
    'seed guard: dev-seed Alex profile absent (seed_dev not true at migration time)');
  perform pg_temp.assert_true(
    not exists (select 1 from public.tournaments
                 where name = 'SEF eFootball Championship 2026'),
    'seed guard: seed tournament absent');
  perform set_config('app.seed_dev', 'false', true);
  perform set_config('app.environment', 'production', true);
  perform pg_temp.assert_true(
    not exists (select 1 from public.profiles where username = 'alex'),
    'seed guard: app.seed_dev=false + production -> still no seed data');
end $seed$;

-- ── Final: any soft failure fails the whole suite ────────────────────────────
do $$
declare
  v_fail int;
  v_msgs text;
begin
  select count(*), string_agg(msg, '; ') into v_fail, v_msgs
    from pg_temp.home_soft_results where not ok;
  if v_fail > 0 then
    raise exception 'HOME COMPLETE WITH % FAILURE(S): %', v_fail, v_msgs;
  end if;
end $$;

rollback;

do $$ begin raise notice 'HOME COMPLETE: all home_* security checks passed (rolled back)'; end $$;
