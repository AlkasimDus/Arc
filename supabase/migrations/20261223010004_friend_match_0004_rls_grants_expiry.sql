-- Friend Match v0.2 — 0004 RLS, grants & expiry sweep (ARC-22).
-- Contract: docs/contracts/friend-match.md v1 (§1 authorization,
-- §6 timeouts, §10 privacy).
--
-- Default-deny everywhere: RLS is enabled (0001) and only SELECT
-- policies are defined, scoped to owners / current participants.
-- Clients never INSERT/UPDATE/DELETE Friend Match tables directly;
-- all writes go through the SECURITY DEFINER RPCs in 0002/0003.
-- Secret tables (game_secrets, listing_secrets) have NO policies
-- and NO client table grants — fm_get_game_code is the only read
-- path. Idempotency / reveal-audit / dispute tables are likewise
-- owner-only.
-- All fm_* functions are revoked from PUBLIC and anon; only the
-- intended client RPCs are granted to `authenticated`. Moderator
-- resolution (fm_resolve_dispute) and the sweep (fm_sweep_expired)
-- are service_role / owner only.
-- Read/action-path expiry in the RPCs remains authoritative if the
-- sweep lags (§6); the sweep is a backstop, not the mechanism.

-- ── RLS policies (SELECT only; no write policies = default deny) ──────────
DROP POLICY IF EXISTS fm_listings_select ON public.fm_listings;
CREATE POLICY fm_listings_select ON public.fm_listings
  FOR SELECT TO authenticated
  USING (status = 'OPEN' OR host_id = auth.uid());

DROP POLICY IF EXISTS fm_requests_select ON public.fm_requests;
CREATE POLICY fm_requests_select ON public.fm_requests
  FOR SELECT TO authenticated
  USING (status = 'OPEN' OR requester_id = auth.uid());

DROP POLICY IF EXISTS fm_sessions_select ON public.fm_sessions;
CREATE POLICY fm_sessions_select ON public.fm_sessions
  FOR SELECT TO authenticated
  USING (host_id = auth.uid() OR joiner_id = auth.uid());

DROP POLICY IF EXISTS fm_series_games_select ON public.fm_series_games;
CREATE POLICY fm_series_games_select ON public.fm_series_games
  FOR SELECT TO authenticated
  USING (EXISTS (
    SELECT 1 FROM public.fm_sessions s
    WHERE s.session_id = fm_series_games.session_id
      AND (s.host_id = auth.uid() OR s.joiner_id = auth.uid())));

DROP POLICY IF EXISTS fm_game_attempts_select ON public.fm_game_attempts;
CREATE POLICY fm_game_attempts_select ON public.fm_game_attempts
  FOR SELECT TO authenticated
  USING (EXISTS (
    SELECT 1 FROM public.fm_sessions s
    WHERE s.session_id = fm_game_attempts.session_id
      AND (s.host_id = auth.uid() OR s.joiner_id = auth.uid())));

-- No policies on game_secrets, listing_secrets, fm_idempotency_keys,
-- fm_code_reveal_audits, fm_disputes: combined with the revokes below,
-- direct client access is denied outright.

-- ── Table grants ───────────────────────────────────────────────────────────
REVOKE ALL ON public.fm_listings FROM PUBLIC, anon, authenticated;
REVOKE ALL ON public.fm_requests FROM PUBLIC, anon, authenticated;
REVOKE ALL ON public.fm_sessions FROM PUBLIC, anon, authenticated;
REVOKE ALL ON public.fm_series_games FROM PUBLIC, anon, authenticated;
REVOKE ALL ON public.fm_game_attempts FROM PUBLIC, anon, authenticated;
REVOKE ALL ON public.game_secrets FROM PUBLIC, anon, authenticated;
REVOKE ALL ON public.listing_secrets FROM PUBLIC, anon, authenticated;
REVOKE ALL ON public.fm_idempotency_keys FROM PUBLIC, anon, authenticated;
REVOKE ALL ON public.fm_code_reveal_audits FROM PUBLIC, anon, authenticated;
REVOKE ALL ON public.fm_disputes FROM PUBLIC, anon, authenticated;
GRANT SELECT ON public.fm_listings TO authenticated;
GRANT SELECT ON public.fm_requests TO authenticated;
GRANT SELECT ON public.fm_sessions TO authenticated;
GRANT SELECT ON public.fm_series_games TO authenticated;
GRANT SELECT ON public.fm_game_attempts TO authenticated;

-- ── Realtime: lobby/overlay subscribe to session state (§6) ───────────────
-- Supabase Realtime only streams tables in the supabase_realtime
-- publication; without this the clients fall back to polling. Guarded
-- on the publication existing (plain Postgres has none) and idempotent
-- via the duplicate_object handler. Secrets are never added.
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_publication WHERE pubname = 'supabase_realtime') THEN
    BEGIN
      ALTER PUBLICATION supabase_realtime ADD TABLE public.fm_sessions;
    EXCEPTION WHEN duplicate_object THEN NULL;
    END;
  END IF;
END $$;

DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_publication WHERE pubname = 'supabase_realtime') THEN
    BEGIN
      ALTER PUBLICATION supabase_realtime ADD TABLE public.fm_series_games;
    EXCEPTION WHEN duplicate_object THEN NULL;
    END;
  END IF;
END $$;

-- ── Expiry sweep (backstop for read/action-path enforcement) ───────────────
CREATE OR REPLACE FUNCTION public.fm_sweep_expired()
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_listings int := 0;
  v_requests int := 0;
  v_sessions int := 0;
  v_attempts int := 0;
  v_id uuid;
  v_before text;
  v_after public.fm_sessions%ROWTYPE;
BEGIN
  UPDATE public.fm_listings
     SET status = 'EXPIRED', updated_at = now()
   WHERE status = 'OPEN' AND expires_at <= now();
  GET DIAGNOSTICS v_listings = ROW_COUNT;
  DELETE FROM public.listing_secrets ls
   USING public.fm_listings l
   WHERE ls.listing_id = l.listing_id AND l.status = 'EXPIRED';

  UPDATE public.fm_requests
     SET status = 'EXPIRED', updated_at = now()
   WHERE status = 'OPEN' AND expires_at <= now();
  GET DIAGNOSTICS v_requests = ROW_COUNT;

  FOR v_id, v_before IN
    SELECT session_id, status FROM public.fm_sessions
     WHERE status NOT IN ('COMPLETED', 'CANCELED', 'EXPIRED', 'DISPUTED')
       AND expires_at <= now()
     ORDER BY expires_at
  LOOP
    v_after := public.fm_enforce_session_expiry(v_id);
    IF v_after IS NOT NULL AND v_after.status = 'EXPIRED' THEN
      v_sessions := v_sessions + 1;
    ELSIF v_after IS NOT NULL AND v_before IN ('IN_GAME', 'RESULT_PENDING')
       AND v_after.status = 'READY_CHECK' THEN
      v_attempts := v_attempts + 1;
    END IF;
  END LOOP;

  RETURN jsonb_build_object(
    'listings_expired', v_listings,
    'requests_expired', v_requests,
    'sessions_expired', v_sessions,
    'attempts_voided', v_attempts);
END $$;

-- Schedule every minute when pg_cron is available (Supabase hosting
-- enables it per-project); the function remains manually callable by
-- service_role regardless.
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_extension WHERE extname = 'pg_cron')
     AND EXISTS (SELECT 1 FROM pg_tables
                  WHERE schemaname = 'cron' AND tablename = 'job') THEN
    BEGIN
      PERFORM cron.unschedule('friend_match_sweep_expired');
    EXCEPTION WHEN OTHERS THEN NULL;
    END;
    PERFORM cron.schedule('friend_match_sweep_expired', '* * * * *',
                           'SELECT public.fm_sweep_expired()');
  END IF;
END $$;

-- ── Function grants (final lockdown) ───────────────────────────────────────
DO $$
DECLARE
  r record;
  v_client text[] := ARRAY[
    'fm_list_rooms','fm_create_listing','fm_extend_listing','fm_close_listing',
    'fm_join_listing','fm_create_request','fm_list_requests','fm_accept_request',
    'fm_cancel_request','fm_get_session','fm_set_ready','fm_set_join_method',
    'fm_set_game_code','fm_get_game_code','fm_mark_in_room','fm_start_game',
    'fm_send_in_game_reminder','fm_remove_participant','fm_leave_session',
    'fm_close_session','fm_submit_result','fm_confirm_result','fm_dispute_result',
    'fm_start_next_game','fm_get_my_history','fm_get_my_stats',
    'fm_get_head_to_head'];
  v_service text[] := ARRAY['fm_resolve_dispute', 'fm_sweep_expired'];
BEGIN
  FOR r IN
    SELECT p.oid, p.proname
      FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
     WHERE n.nspname = 'public' AND p.proname LIKE 'fm\_%' ESCAPE '\'
  LOOP
    EXECUTE format('REVOKE ALL ON FUNCTION %s FROM PUBLIC, anon', r.oid::regprocedure);
    IF r.proname = ANY(v_client) THEN
      EXECUTE format('GRANT EXECUTE ON FUNCTION %s TO authenticated', r.oid::regprocedure);
    ELSIF r.proname = ANY(v_service) THEN
      EXECUTE format('REVOKE ALL ON FUNCTION %s FROM authenticated', r.oid::regprocedure);
      EXECUTE format('GRANT EXECUTE ON FUNCTION %s TO service_role', r.oid::regprocedure);
    ELSE
      -- Internal helpers: owner-only.
      EXECUTE format('REVOKE ALL ON FUNCTION %s FROM authenticated', r.oid::regprocedure);
    END IF;
  END LOOP;
END $$;
