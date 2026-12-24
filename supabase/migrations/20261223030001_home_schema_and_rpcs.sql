-- Homepage (Home Tab) — T1 / ARC-49 (Agent 2): home_* feed RPCs + seed.
-- Project: Homepage (Home Tab) (Linear ARC-49..ARC-54).
--
-- Read-only feed RPCs for the Home screen (HOMEPAGE-SPEC v1): caller
-- summary, active match/lobby resume card, open 1v1 room highlights,
-- featured tournaments, live-now rail and recent activity.
--
-- Privacy (owner rule 3): every function is SECURITY DEFINER with an
-- empty search_path, filters strictly by auth.uid(), and projects
-- ONLY caller-safe columns. Room codes / passwords live in
-- game_secrets / listing_secrets and are NEVER read here; no function
-- exposes another user's private stats; rooms/tournaments/matches
-- involving users the caller has blocked are excluded. EXECUTE is
-- revoked from PUBLIC and anon and granted to authenticated only.
--
-- Additive columns (nullable, IF NOT EXISTS): tournaments.prize_pool /
-- tournaments.organizer and matches.minute, used by the featured /
-- live-now projections and the dev seed below.
--
-- The seed at the bottom is DEV/STAGING ONLY: it runs solely when
-- app.seed_dev = 'true' and app.environment <> 'production'. It is
-- never applied to live production.

-- ── Additive display columns ────────────────────────────────────────────────
ALTER TABLE public.tournaments ADD COLUMN IF NOT EXISTS prize_pool integer;
ALTER TABLE public.tournaments ADD COLUMN IF NOT EXISTS organizer text;
ALTER TABLE public.matches ADD COLUMN IF NOT EXISTS minute integer;

-- ── home_user_summary ───────────────────────────────────────────────────────
-- Caller profile + unread badges + caller-only match counts. No other
-- user's data is read.
CREATE OR REPLACE FUNCTION public.home_user_summary()
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_uid uuid := auth.uid();
  v_profile public.profiles%ROWTYPE;
  v_unread_notifications int;
  v_unread_chat int;
  v_active_sessions int;
  v_series_won int;
  v_series_played int;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error',
      jsonb_build_object('code', 'NOT_AUTHENTICATED',
        'message', 'Sign in to view your home feed.', 'retryable', false));
  END IF;

  SELECT * INTO v_profile FROM public.profiles WHERE id = v_uid;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'error',
      jsonb_build_object('code', 'NOT_FOUND',
        'message', 'Profile not found.', 'retryable', false));
  END IF;

  SELECT count(*) INTO v_unread_notifications
    FROM public.notifications
   WHERE user_id = v_uid AND read_at IS NULL;

  SELECT count(*) INTO v_unread_chat
    FROM public.messages m
    JOIN public.conversations c ON c.id = m.conversation_id
   WHERE (c.user_a = v_uid OR c.user_b = v_uid)
     AND m.sender_id <> v_uid
     AND m.created_at > COALESCE(
       CASE WHEN c.user_a = v_uid THEN c.user_a_last_read_at
            ELSE c.user_b_last_read_at END,
       '-infinity'::timestamptz);

  SELECT count(*) INTO v_active_sessions
    FROM public.fm_sessions
   WHERE (host_id = v_uid OR joiner_id = v_uid)
     AND status NOT IN ('COMPLETED', 'CANCELED', 'EXPIRED');

  SELECT count(*) FILTER (WHERE status = 'COMPLETED'),
         count(*) FILTER (WHERE status = 'COMPLETED'
                            AND ((host_id = v_uid AND host_series_wins > joiner_series_wins)
                                 OR (joiner_id = v_uid AND joiner_series_wins > host_series_wins)))
    INTO v_series_played, v_series_won
    FROM public.fm_sessions
   WHERE host_id = v_uid OR joiner_id = v_uid;

  RETURN jsonb_build_object('ok', true, 'data', jsonb_build_object(
    'profile', jsonb_build_object(
      'user_id', v_profile.id,
      'display_name', v_profile.display_name,
      'username', v_profile.username,
      'avatar_url', v_profile.avatar_url,
      'platform', v_profile.platform,
      'region', v_profile.region),
    'unread_notifications', v_unread_notifications,
    'unread_chat', v_unread_chat,
    'active_session_count', v_active_sessions,
    'series_played', COALESCE(v_series_played, 0),
    'series_won', COALESCE(v_series_won, 0)));
END $$;

-- ── home_resume_card ─────────────────────────────────────────────────────────
-- Caller's most recent nonterminal session (lobby / match resume).
-- data = null when there is nothing to resume.
CREATE OR REPLACE FUNCTION public.home_resume_card()
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_uid uuid := auth.uid();
  v_s public.fm_sessions%ROWTYPE;
  v_opp public.profiles%ROWTYPE;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error',
      jsonb_build_object('code', 'NOT_AUTHENTICATED',
        'message', 'Sign in to view your home feed.', 'retryable', false));
  END IF;

  SELECT * INTO v_s FROM public.fm_sessions
   WHERE (host_id = v_uid OR joiner_id = v_uid)
     AND status NOT IN ('COMPLETED', 'CANCELED', 'EXPIRED')
   ORDER BY updated_at DESC
   LIMIT 1;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', true, 'data', null);
  END IF;

  SELECT * INTO v_opp FROM public.profiles
   WHERE id = CASE WHEN v_s.host_id = v_uid THEN v_s.joiner_id
                   ELSE v_s.host_id END;

  RETURN jsonb_build_object('ok', true, 'data', jsonb_build_object(
    'session_id', v_s.session_id,
    'status', v_s.status,
    'role', CASE WHEN v_s.host_id = v_uid THEN 'HOST' ELSE 'JOINER' END,
    'platform', v_s.platform,
    'series_format', v_s.series_format,
    'team_type', v_s.team_type,
    'current_game_no', v_s.current_game_no,
    'max_games', v_s.max_games,
    'host_series_wins', v_s.host_series_wins,
    'joiner_series_wins', v_s.joiner_series_wins,
    'expires_at', v_s.expires_at,
    'opponent', CASE WHEN v_opp.id IS NULL THEN null
                     ELSE jsonb_build_object(
                       'user_id', v_opp.id,
                       'display_name', v_opp.display_name,
                       'username', v_opp.username,
                       'avatar_url', v_opp.avatar_url) END));
END $$;

-- ── home_room_highlights ─────────────────────────────────────────────────────
-- Open Friend Match listings from other hosts, newest first. Excludes
-- listings whose host the caller has blocked. The secret store is
-- never consulted: no code or password column exists in the result.
CREATE OR REPLACE FUNCTION public.home_room_highlights()
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_uid uuid := auth.uid();
  v_rows jsonb;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error',
      jsonb_build_object('code', 'NOT_AUTHENTICATED',
        'message', 'Sign in to view your home feed.', 'retryable', false));
  END IF;

  SELECT coalesce(jsonb_agg(item ORDER BY (item->>'expires_at')::timestamptz),
                  '[]'::jsonb)
    INTO v_rows
    FROM (
      SELECT jsonb_build_object(
        'listing_id', l.listing_id,
        'host', jsonb_build_object(
          'user_id', hp.id,
          'display_name', hp.display_name,
          'username', hp.username,
          'avatar_url', hp.avatar_url),
        'platform', l.platform,
        'series_format', l.series_format,
        'team_type', l.team_type,
        'region', l.region,
        'language', l.language,
        'match_length_minutes', (l.rules ->> 'match_length_minutes')::int,
        'expires_at', l.expires_at,
        'created_at', l.created_at) AS item,
        l.expires_at
        FROM public.fm_listings l
        JOIN public.profiles hp ON hp.id = l.host_id
       WHERE l.status = 'OPEN'
         AND l.expires_at > now()
         AND l.host_id <> v_uid
         AND NOT EXISTS (
           SELECT 1 FROM public.blocks b
            WHERE b.blocker_id = v_uid AND b.blocked_id = l.host_id)
       ORDER BY l.created_at DESC
       LIMIT 6
    ) sub;

  RETURN jsonb_build_object('ok', true, 'data', v_rows);
END $$;

-- ── home_featured_tournaments ────────────────────────────────────────────────
-- Upcoming open tournaments. Excludes tournaments created by users the
-- caller has blocked. Public tournament metadata only.
CREATE OR REPLACE FUNCTION public.home_featured_tournaments()
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_uid uuid := auth.uid();
  v_rows jsonb;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error',
      jsonb_build_object('code', 'NOT_AUTHENTICATED',
        'message', 'Sign in to view your home feed.', 'retryable', false));
  END IF;

  SELECT coalesce(jsonb_agg(jsonb_build_object(
    'tournament_id', t.id,
    'name', t.name,
    'description', t.description,
    'organizer', t.organizer,
    'format', t.format,
    'max_participants', t.max_participants,
    'starts_at', t.starts_at,
    'prize_pool', t.prize_pool,
    'status', t.status,
    'registration_open', (t.status = 'open'),
    'participant_count', (SELECT count(*) FROM public.tournament_participants p
                          WHERE p.tournament_id = t.id),
    'created_at', t.created_at)),
    '[]'::jsonb)
    INTO v_rows
    FROM (
      SELECT * FROM public.tournaments
       WHERE status = 'open'
         AND NOT EXISTS (
           SELECT 1 FROM public.blocks b
            WHERE b.blocker_id = v_uid AND b.blocked_id = creator_id)
       ORDER BY starts_at ASC
       LIMIT 5
    ) t;

  RETURN jsonb_build_object('ok', true, 'data', v_rows);
END $$;

-- ── home_live_now ─────────────────────────────────────────────────────────────
-- Matches currently in play (status 'ready'). Excludes matches where
-- either participant is blocked by the caller. Public display data
-- only: names, scores and minute.
CREATE OR REPLACE FUNCTION public.home_live_now()
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_uid uuid := auth.uid();
  v_rows jsonb;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error',
      jsonb_build_object('code', 'NOT_AUTHENTICATED',
        'message', 'Sign in to view your home feed.', 'retryable', false));
  END IF;

  SELECT coalesce(jsonb_agg(jsonb_build_object(
    'match_id', m.id,
    'tournament_id', m.tournament_id,
    'round', m."round",
    'position', m."position",
    'player_a', jsonb_build_object(
      'user_id', pa.id, 'display_name', pa.display_name,
      'username', pa.username, 'avatar_url', pa.avatar_url),
    'player_b', jsonb_build_object(
      'user_id', pb.id, 'display_name', pb.display_name,
      'username', pb.username, 'avatar_url', pb.avatar_url),
    'score_a', m.score_a,
    'score_b', m.score_b,
    'minute', m.minute,
    'status', m.status,
    'created_at', m.created_at)),
    '[]'::jsonb)
    INTO v_rows
    FROM (
      SELECT * FROM public.matches
       WHERE status = 'ready'
         AND NOT EXISTS (
           SELECT 1 FROM public.blocks b
            WHERE b.blocker_id = v_uid
              AND (b.blocked_id = slot_a OR b.blocked_id = slot_b))
       ORDER BY created_at DESC
       LIMIT 6
    ) m
    JOIN public.profiles pa ON pa.id = m.slot_a
    JOIN public.profiles pb ON pb.id = m.slot_b;

  RETURN jsonb_build_object('ok', true, 'data', v_rows);
END $$;

-- ── home_recent_activity ──────────────────────────────────────────────────────
-- Caller-only activity: own notifications (no `data` payload), recent
-- friendlies involving the caller, and recent completed sessions.
CREATE OR REPLACE FUNCTION public.home_recent_activity()
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_uid uuid := auth.uid();
  v_notifications jsonb;
  v_friendlies jsonb;
  v_sessions jsonb;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'error',
      jsonb_build_object('code', 'NOT_AUTHENTICATED',
        'message', 'Sign in to view your home feed.', 'retryable', false));
  END IF;

  SELECT coalesce(jsonb_agg(jsonb_build_object(
    'notification_id', n.id, 'type', n.type, 'title', n.title,
    'body', n.body, 'read_at', n.read_at, 'created_at', n.created_at)),
    '[]'::jsonb)
    INTO v_notifications
    FROM (SELECT * FROM public.notifications
           WHERE user_id = v_uid ORDER BY created_at DESC LIMIT 10) n;

  SELECT coalesce(jsonb_agg(jsonb_build_object(
    'match_id', fm.id,
    'opponent', jsonb_build_object(
      'user_id', op.id, 'display_name', op.display_name,
      'username', op.username, 'avatar_url', op.avatar_url),
    'status', fm.status, 'result', fm.result, 'created_at', fm.created_at)),
    '[]'::jsonb)
    INTO v_friendlies
    FROM (SELECT * FROM public.friendly_matches
           WHERE requester_id = v_uid OR opponent_id = v_uid
           ORDER BY created_at DESC LIMIT 5) fm
    JOIN public.profiles op
      ON op.id = CASE WHEN fm.requester_id = v_uid THEN fm.opponent_id
                      ELSE fm.requester_id END;

  SELECT coalesce(jsonb_agg(jsonb_build_object(
    'session_id', s.session_id,
    'opponent', jsonb_build_object(
      'user_id', op.id, 'display_name', op.display_name,
      'username', op.username, 'avatar_url', op.avatar_url),
    'series_format', s.series_format, 'status', s.status,
    'host_series_wins', s.host_series_wins,
    'joiner_series_wins', s.joiner_series_wins,
    'completed_at', s.completed_at)),
    '[]'::jsonb)
    INTO v_sessions
    FROM (SELECT * FROM public.fm_sessions
           WHERE (host_id = v_uid OR joiner_id = v_uid)
             AND status = 'COMPLETED'
           ORDER BY completed_at DESC NULLS LAST LIMIT 5) s
    JOIN public.profiles op
      ON op.id = CASE WHEN s.host_id = v_uid THEN s.joiner_id
                      ELSE s.host_id END;

  RETURN jsonb_build_object('ok', true, 'data', jsonb_build_object(
    'notifications', v_notifications,
    'friendlies', v_friendlies,
    'sessions', v_sessions));
END $$;

-- ── Grants: authenticated only ────────────────────────────────────────────────
REVOKE ALL ON FUNCTION public.home_user_summary() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.home_user_summary() TO authenticated;
REVOKE ALL ON FUNCTION public.home_resume_card() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.home_resume_card() TO authenticated;
REVOKE ALL ON FUNCTION public.home_room_highlights() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.home_room_highlights() TO authenticated;
REVOKE ALL ON FUNCTION public.home_featured_tournaments() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.home_featured_tournaments() TO authenticated;
REVOKE ALL ON FUNCTION public.home_live_now() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.home_live_now() TO authenticated;
REVOKE ALL ON FUNCTION public.home_recent_activity() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.home_recent_activity() TO authenticated;

-- ── Dev / staging seed (render parity) ────────────────────────────────────────
-- Runs ONLY when app.seed_dev = 'true' AND app.environment <> 'production'.
-- Never applied to live production. Demo data only:
--   * featured "SEF eFootball Championship 2026", Dec 20-31 2026,
--     128 teams, prize $5,000, registration open;
--   * live samples: Rangers FC 1-0 United FC @32', Ninja vs Shroud 2-1,
--     TenZ vs s1mple 0-0;
--   * profile "Alex" with 3 unread chat messages.
DO $$
DECLARE
  v_alex constant uuid := '10000000-0000-4000-8000-000000000001';
  v_mate constant uuid := '10000000-0000-4000-8000-000000000002';
  v_ninja constant uuid := '10000000-0000-4000-8000-000000000003';
  v_shroud constant uuid := '10000000-0000-4000-8000-000000000004';
  v_tenz constant uuid := '10000000-0000-4000-8000-000000000005';
  v_s1mple constant uuid := '10000000-0000-4000-8000-000000000006';
  v_rangers constant uuid := '10000000-0000-4000-8000-000000000007';
  v_united constant uuid := '10000000-0000-4000-8000-000000000008';
  v_tournament uuid;
  v_conversation uuid;
BEGIN
  IF current_setting('app.environment', true) = 'production' THEN
    RAISE NOTICE 'home seed skipped: production environment';
    RETURN;
  END IF;
  IF current_setting('app.seed_dev', true) IS DISTINCT FROM 'true' THEN
    RAISE NOTICE 'home seed skipped: set app.seed_dev=true in dev/staging only';
    RETURN;
  END IF;

  INSERT INTO auth.users (id) VALUES
    (v_alex), (v_mate), (v_ninja), (v_shroud),
    (v_tenz), (v_s1mple), (v_rangers), (v_united)
  ON CONFLICT (id) DO NOTHING;

  INSERT INTO public.profiles (id, username, display_name, avatar_url, bio, platform, region)
  VALUES
    (v_alex,   'alex',    'Alex',      NULL, 'eFootball companion', 'mobile', 'africa-west'),
    (v_mate,   'mate',    'Mate',      NULL, NULL, 'mobile', 'africa-west'),
    (v_ninja,  'ninja',   'Ninja',     NULL, NULL, 'mobile', 'africa-west'),
    (v_shroud, 'shroud',  'Shroud',    NULL, NULL, 'mobile', 'africa-west'),
    (v_tenz,   'tenz',    'TenZ',      NULL, NULL, 'mobile', 'africa-west'),
    (v_s1mple, 's1mple',  's1mple',    NULL, NULL, 'mobile', 'africa-west'),
    (v_rangers,'rangers', 'Rangers FC',NULL, NULL, 'mobile', 'africa-west'),
    (v_united, 'united',  'United FC', NULL, NULL, 'mobile', 'africa-west')
  ON CONFLICT (id) DO NOTHING;

  SELECT id INTO v_tournament FROM public.tournaments
   WHERE name = 'SEF eFootball Championship 2026';
  IF v_tournament IS NULL THEN
    INSERT INTO public.tournaments
      (creator_id, name, description, format, max_participants,
       starts_at, organizer, prize_pool, status)
    VALUES
      (v_alex, 'SEF eFootball Championship 2026',
       'Dec 20 - 31, 2026. Sade Esport Federation flagship championship.',
       'single_elimination', 128,
       '2026-12-20T12:00:00Z', 'Sade Esport Federation', 5000, 'open')
    RETURNING id INTO v_tournament;
  END IF;

  -- Live-now samples (matches.status 'ready' = in play).
  INSERT INTO public.matches
    (tournament_id, "round", "position", slot_a, slot_b, score_a, score_b, minute, status)
  SELECT v_tournament, 0, 1, v_rangers, v_united, 1, 0, 32, 'ready'
   WHERE NOT EXISTS (
     SELECT 1 FROM public.matches m
      WHERE m.tournament_id = v_tournament AND m.slot_a = v_rangers AND m.slot_b = v_united);
  INSERT INTO public.matches
    (tournament_id, "round", "position", slot_a, slot_b, score_a, score_b, minute, status)
  SELECT v_tournament, 0, 2, v_ninja, v_shroud, 2, 1, 44, 'ready'
   WHERE NOT EXISTS (
     SELECT 1 FROM public.matches m
      WHERE m.tournament_id = v_tournament AND m.slot_a = v_ninja AND m.slot_b = v_shroud);
  INSERT INTO public.matches
    (tournament_id, "round", "position", slot_a, slot_b, score_a, score_b, minute, status)
  SELECT v_tournament, 0, 3, v_tenz, v_s1mple, 0, 0, 12, 'ready'
   WHERE NOT EXISTS (
     SELECT 1 FROM public.matches m
      WHERE m.tournament_id = v_tournament AND m.slot_a = v_tenz AND m.slot_b = v_s1mple);

  -- Alex / Mate conversation with 3 unread messages from Mate.
  SELECT id INTO v_conversation FROM public.conversations
   WHERE (user_a = v_alex AND user_b = v_mate)
      OR (user_a = v_mate AND user_b = v_alex);
  IF v_conversation IS NULL THEN
    INSERT INTO public.conversations (user_a, user_b, last_message_at)
    VALUES (LEAST(v_alex, v_mate), GREATEST(v_alex, v_mate), now())
    RETURNING id INTO v_conversation;
  END IF;
  INSERT INTO public.messages (conversation_id, sender_id, body, created_at)
  SELECT v_conversation, v_mate, b, now() - (interval '3 minutes' * (n - 1))
    FROM (VALUES (1, 'GG last game!'), (2, 'Ready for the SEF qualifier?'),
                 (3, 'I am online now, jump in.')) AS t(n, b)
   WHERE NOT EXISTS (
     SELECT 1 FROM public.messages m
      WHERE m.conversation_id = v_conversation AND m.sender_id = v_mate
        AND m.body = t.b);
END $$;
