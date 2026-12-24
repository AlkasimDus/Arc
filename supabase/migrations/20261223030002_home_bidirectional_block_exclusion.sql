-- Homepage (Home Tab) — ARC-55 (Agent 2): bidirectional block exclusion
-- in the home feed RPCs (L1).
--
-- Finding (Agent 7, ARC-54 / PR #49): home_room_highlights,
-- home_featured_tournaments and home_live_now (20261223030001) filtered
-- only caller -> other blocks in public.blocks. When only the reverse
-- row existed (the other party blocked the caller), the caller's feed
-- still surfaced their rooms, tournaments and matches, violating the
-- bidirectional block invariant (contract §10).
--
-- Fix: the one-directional public.blocks NOT EXISTS guards are replaced
-- with public.fm_blocked(v_uid, owner) — the canonical bidirectional
-- check (both directions across public.blocks and the fm_user_blocks
-- mirror, used by the Friend Match discovery/join paths). Function
-- bodies, signatures, payload shapes, SECURITY DEFINER, empty
-- search_path, and ACLs are otherwise byte-identical to 20261223030001;
-- the grants below are re-asserted so the replace cannot widen access.
-- home_user_summary / home_resume_card / home_recent_activity are
-- caller-only and unchanged.
--
-- Not applied to live production.

-- ── home_room_highlights ─────────────────────────────────────────────────────
-- Open Friend Match listings from other hosts, newest first. Excludes
-- listings involving the caller and a blocked user, in EITHER
-- direction (public.fm_blocked: public.blocks + fm_user_blocks). The secret store is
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
         AND NOT public.fm_blocked(v_uid, l.host_id)
       ORDER BY l.created_at DESC
       LIMIT 6
    ) sub;

  RETURN jsonb_build_object('ok', true, 'data', v_rows);
END $$;

-- ── home_featured_tournaments ────────────────────────────────────────────────
-- Upcoming open tournaments. Excludes tournaments created by users
-- blocked with the caller, in EITHER direction (public.fm_blocked).
-- Public tournament metadata only.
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
         AND NOT public.fm_blocked(v_uid, creator_id)
       ORDER BY starts_at ASC
       LIMIT 5
    ) t;

  RETURN jsonb_build_object('ok', true, 'data', v_rows);
END $$;

-- ── home_live_now ─────────────────────────────────────────────────────────────
-- Matches currently in play (status 'ready'). Excludes matches where
-- either participant is blocked with the caller, in EITHER direction
-- (public.fm_blocked). Public display data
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
         AND NOT public.fm_blocked(v_uid, slot_a)
         AND NOT public.fm_blocked(v_uid, slot_b)
       ORDER BY created_at DESC
       LIMIT 6
    ) m
    JOIN public.profiles pa ON pa.id = m.slot_a
    JOIN public.profiles pb ON pb.id = m.slot_b;

  RETURN jsonb_build_object('ok', true, 'data', v_rows);
END $$;
-- ── Grants re-asserted (authenticated only; no PUBLIC/anon) ─────────────
REVOKE ALL ON FUNCTION public.home_room_highlights() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.home_room_highlights() TO authenticated;
REVOKE ALL ON FUNCTION public.home_featured_tournaments() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.home_featured_tournaments() TO authenticated;
REVOKE ALL ON FUNCTION public.home_live_now() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.home_live_now() TO authenticated;
