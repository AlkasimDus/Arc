-- Friend Match v0.2 — 0003 series & stats RPCs (ARC-24).
-- Contract: docs/contracts/friend-match.md v1 (§3 PlayerStats /
-- MatchHistoryItem, §4 results/series/stats, §6 progression).
--
-- Stats are computed on read from CONFIRMED attempts and COMPLETED
-- sessions only, so void / disputed / timed-out / unconfirmed results
-- never count, and a manually-expired unfinished series records no
-- series W/L/D while its confirmed games remain in game stats (§6).
-- Confirmation applies attempt + series wins + next-state atomically
-- under the session row lock (enforced by fm_enforce_session_expiry /
-- the UPDATE ... FOR UPDATE pattern in each RPC). fm_resolve_dispute
-- is service/owner-only: ordinary authenticated callers get
-- NOT_PARTICIPANT and no EXECUTE grant (see grants at the end).

-- ── Confirmation application (shared by confirm + resolve) ────────────────
-- Updates the attempt to CONFIRMED, credits the series win (draws
-- credit neither side), and moves the session to COMPLETED (clinch or
-- final slot) or NEXT_GAME_READY. Assumes the session row is locked
-- by the caller. Returns the updated session row.
CREATE OR REPLACE FUNCTION public.fm_apply_confirmed(
    p_session_id uuid, p_attempt public.fm_game_attempts,
    p_host_score integer, p_joiner_score integer)
RETURNS public.fm_sessions LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_s public.fm_sessions%ROWTYPE;
  v_host_wins int;
  v_joiner_wins int;
BEGIN
  SELECT * INTO v_s FROM public.fm_sessions WHERE session_id = p_session_id FOR UPDATE;
  IF NOT FOUND THEN RETURN NULL; END IF;

  UPDATE public.fm_game_attempts
     SET status = 'CONFIRMED', host_score = p_host_score,
         joiner_score = p_joiner_score, confirmed_at = now(), updated_at = now()
   WHERE id = p_attempt.id;

  -- The game is decided: its room code is no longer needed (the next
  -- game slot requires a fresh host-set code), so drop it immediately
  -- rather than letting a completed game's secret linger.
  DELETE FROM public.game_secrets
   WHERE session_id = p_session_id AND game_no = p_attempt.game_no;

  v_host_wins := v_s.host_series_wins
    + CASE WHEN p_host_score > p_joiner_score THEN 1 ELSE 0 END;
  v_joiner_wins := v_s.joiner_series_wins
    + CASE WHEN p_joiner_score > p_host_score THEN 1 ELSE 0 END;

  IF v_host_wins >= v_s.wins_needed OR v_joiner_wins >= v_s.wins_needed
     OR v_s.current_game_no >= v_s.max_games THEN
    UPDATE public.fm_sessions
       SET host_series_wins = v_host_wins, joiner_series_wins = v_joiner_wins,
           status = 'COMPLETED', completed_at = now(),
           host_next_ready = false, joiner_next_ready = false, updated_at = now()
     WHERE session_id = p_session_id RETURNING * INTO v_s;
  ELSE
    UPDATE public.fm_sessions
       SET host_series_wins = v_host_wins, joiner_series_wins = v_joiner_wins,
           status = 'NEXT_GAME_READY',
           host_next_ready = false, joiner_next_ready = false,
           expires_at = now() + interval '5 minutes', updated_at = now()
     WHERE session_id = p_session_id RETURNING * INTO v_s;
  END IF;
  RETURN v_s;
END $$;

-- ── Stats aggregates ──────────────────────────────────────────────────────
-- Games aggregate over CONFIRMED attempts. p_opponent / p_format /
-- p_team_type are NULL for "all".
CREATE OR REPLACE FUNCTION public.fm_game_agg(
    p_user uuid, p_opponent uuid, p_format text, p_team_type text)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_wins int := 0;
  v_losses int := 0;
  v_draws int := 0;
  v_gf int := 0;
  v_ga int := 0;
  v_rate numeric;
BEGIN
  SELECT
    count(*) FILTER (WHERE
      (s.host_id = p_user AND a.host_score > a.joiner_score)
      OR (s.joiner_id = p_user AND a.joiner_score > a.host_score)),
    count(*) FILTER (WHERE
      (s.host_id = p_user AND a.joiner_score > a.host_score)
      OR (s.joiner_id = p_user AND a.host_score > a.joiner_score)),
    count(*) FILTER (WHERE a.host_score = a.joiner_score),
    coalesce(sum(CASE WHEN s.host_id = p_user THEN a.host_score
                      ELSE a.joiner_score END), 0),
    coalesce(sum(CASE WHEN s.host_id = p_user THEN a.joiner_score
                      ELSE a.host_score END), 0)
    INTO v_wins, v_losses, v_draws, v_gf, v_ga
    FROM public.fm_game_attempts a
    JOIN public.fm_sessions s ON s.session_id = a.session_id
   WHERE a.status = 'CONFIRMED'
     AND (s.host_id = p_user OR s.joiner_id = p_user)
     AND (p_opponent IS NULL
          OR s.host_id = p_opponent OR s.joiner_id = p_opponent)
     AND (p_format IS NULL OR s.series_format = p_format)
     AND (p_team_type IS NULL OR s.team_type = p_team_type);
  v_rate := CASE WHEN v_wins + v_losses = 0 THEN NULL
                 ELSE v_wins::numeric / (v_wins + v_losses) END;
  RETURN jsonb_build_object(
    'wins', v_wins, 'losses', v_losses, 'draws', v_draws,
    'goals_for', v_gf, 'goals_against', v_ga, 'win_rate', v_rate);
END $$;

-- Series aggregate over COMPLETED sessions (caller-relative outcomes).
CREATE OR REPLACE FUNCTION public.fm_series_agg(
    p_user uuid, p_opponent uuid, p_format text, p_team_type text)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_wins int := 0;
  v_losses int := 0;
  v_draws int := 0;
  v_rate numeric;
BEGIN
  SELECT
    count(*) FILTER (WHERE host_series_wins <> joiner_series_wins
      AND ((host_id = p_user AND host_series_wins > joiner_series_wins)
        OR (joiner_id = p_user AND joiner_series_wins > host_series_wins))),
    count(*) FILTER (WHERE host_series_wins <> joiner_series_wins
      AND ((host_id = p_user AND joiner_series_wins > host_series_wins)
        OR (joiner_id = p_user AND host_series_wins > joiner_series_wins))),
    count(*) FILTER (WHERE host_series_wins = joiner_series_wins)
    INTO v_wins, v_losses, v_draws
    FROM public.fm_sessions
   WHERE status = 'COMPLETED'
     AND (host_id = p_user OR joiner_id = p_user)
     AND (p_opponent IS NULL OR host_id = p_opponent OR joiner_id = p_opponent)
     AND (p_format IS NULL OR series_format = p_format)
     AND (p_team_type IS NULL OR team_type = p_team_type);
  v_rate := CASE WHEN v_wins + v_losses = 0 THEN NULL
                 ELSE v_wins::numeric / (v_wins + v_losses) END;
  RETURN jsonb_build_object(
    'wins', v_wins, 'losses', v_losses, 'draws', v_draws, 'win_rate', v_rate);
END $$;

-- History item for one session from the caller's perspective.
CREATE OR REPLACE FUNCTION public.fm_history_item(
    p_s public.fm_sessions, p_caller uuid)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_opponent uuid;
  v_games jsonb;
BEGIN
  v_opponent := CASE WHEN p_s.host_id = p_caller THEN p_s.joiner_id ELSE p_s.host_id END;
  SELECT coalesce(jsonb_agg(
           jsonb_build_object('game_no', a.game_no,
                               'host_score', a.host_score,
                               'joiner_score', a.joiner_score)
           ORDER BY a.game_no), '[]'::jsonb)
    INTO v_games
    FROM public.fm_game_attempts a
   WHERE a.session_id = p_s.session_id AND a.status = 'CONFIRMED';
  RETURN jsonb_build_object(
    'session_id', p_s.session_id,
    'opponent', public.fm_player_json(v_opponent),
    'my_role', CASE WHEN p_s.host_id = p_caller THEN 'HOST' ELSE 'JOINER' END,
    'platform', p_s.platform,
    'series_format', p_s.series_format,
    'team_type', p_s.team_type,
    'status', p_s.status,
    'series_result', CASE
      WHEN p_s.status = 'COMPLETED' AND p_s.host_series_wins = p_s.joiner_series_wins
        THEN 'DRAW'
      WHEN p_s.status = 'COMPLETED'
        AND ((p_caller = p_s.host_id AND p_s.host_series_wins > p_s.joiner_series_wins)
          OR (p_caller = p_s.joiner_id AND p_s.joiner_series_wins > p_s.host_series_wins))
        THEN 'WIN'
      WHEN p_s.status = 'COMPLETED' THEN 'LOSS'
      ELSE NULL END,
    'host_series_wins', p_s.host_series_wins,
    'joiner_series_wins', p_s.joiner_series_wins,
    'games', v_games,
    'completed_at', p_s.completed_at);
END $$;

-- ── Results ────────────────────────────────────────────────────────────────
CREATE OR REPLACE FUNCTION public.fm_submit_result(
    p_session_id uuid, p_game_no integer, p_host_score integer,
    p_joiner_score integer, p_idempotency_key uuid)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_stored jsonb;
  v_s public.fm_sessions%ROWTYPE;
  v_a public.fm_game_attempts%ROWTYPE;
BEGIN
  v_stored := public.fm_idem_get('fm_submit_result', p_idempotency_key);
  IF v_stored IS NOT NULL THEN RETURN v_stored; END IF;
  IF auth.uid() IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in to report a result.');
  END IF;
  v_s := public.fm_enforce_session_expiry(p_session_id);
  IF v_s IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'This session is unavailable.');
  END IF;
  IF v_s.host_id <> auth.uid() AND v_s.joiner_id <> auth.uid() THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'This session is unavailable.');
  END IF;
  IF v_s.status = 'EXPIRED' THEN
    RETURN public.fm_err('INVALID_STATE', 'This session has expired.');
  END IF;
  IF p_game_no IS NULL OR p_game_no <> v_s.current_game_no
     OR p_game_no < 1 OR p_game_no > v_s.max_games THEN
    RETURN public.fm_err('INVALID_GAME', 'This is not the current game.');
  END IF;
  IF p_host_score IS NULL OR p_joiner_score IS NULL
     OR p_host_score NOT BETWEEN 0 AND 99
     OR p_joiner_score NOT BETWEEN 0 AND 99 THEN
    RETURN public.fm_err('INVALID_STATE', 'Scores must be between 0 and 99.');
  END IF;
  IF v_s.status <> 'IN_GAME' THEN
    RETURN public.fm_err('INVALID_STATE', 'No result can be reported right now.');
  END IF;
  v_a := public.fm_current_attempt(p_session_id, p_game_no);
  IF v_a.id IS NULL OR v_a.status <> 'IN_PROGRESS' THEN
    RETURN public.fm_err('INVALID_STATE', 'No result can be reported right now.');
  END IF;
  UPDATE public.fm_game_attempts
     SET status = 'RESULT_PENDING', host_score = p_host_score,
         joiner_score = p_joiner_score, submitted_by = auth.uid(),
         updated_at = now()
   WHERE id = v_a.id RETURNING * INTO v_a;
  UPDATE public.fm_sessions
     SET status = 'RESULT_PENDING',
         expires_at = now() + interval '5 minutes', updated_at = now()
   WHERE session_id = p_session_id RETURNING * INTO v_s;
  v_stored := public.fm_ok(jsonb_build_object(
    'session', public.fm_session_json_for(v_s, auth.uid()),
    'attempt', public.fm_attempt_json(v_a)));
  PERFORM public.fm_idem_put('fm_submit_result', p_idempotency_key, v_stored);
  RETURN v_stored;
END $$;

CREATE OR REPLACE FUNCTION public.fm_confirm_result(
    p_session_id uuid, p_game_no integer, p_idempotency_key uuid)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_stored jsonb;
  v_s public.fm_sessions%ROWTYPE;
  v_a public.fm_game_attempts%ROWTYPE;
BEGIN
  v_stored := public.fm_idem_get('fm_confirm_result', p_idempotency_key);
  IF v_stored IS NOT NULL THEN RETURN v_stored; END IF;
  IF auth.uid() IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in to confirm a result.');
  END IF;
  v_s := public.fm_enforce_session_expiry(p_session_id);
  IF v_s IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'This session is unavailable.');
  END IF;
  IF v_s.host_id <> auth.uid() AND v_s.joiner_id <> auth.uid() THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'This session is unavailable.');
  END IF;
  IF v_s.status = 'EXPIRED' THEN
    RETURN public.fm_err('INVALID_STATE', 'This session has expired.');
  END IF;
  IF p_game_no IS NULL OR p_game_no <> v_s.current_game_no
     OR p_game_no < 1 OR p_game_no > v_s.max_games THEN
    RETURN public.fm_err('INVALID_GAME', 'This is not the current game.');
  END IF;
  v_a := public.fm_current_attempt(p_session_id, p_game_no);
  IF v_a.id IS NULL THEN
    RETURN public.fm_err('INVALID_GAME', 'This is not the current game.');
  END IF;
  -- Idempotent no-op: already confirmed by the other participant.
  IF v_a.status = 'CONFIRMED' AND v_a.submitted_by IS DISTINCT FROM auth.uid() THEN
    RETURN public.fm_ok(jsonb_build_object(
      'session', public.fm_session_json_for(v_s, auth.uid()),
      'attempt', public.fm_attempt_json(v_a)));
  END IF;
  IF v_s.status <> 'RESULT_PENDING' OR v_a.status <> 'RESULT_PENDING' THEN
    RETURN public.fm_err('INVALID_STATE', 'There is no result awaiting confirmation.');
  END IF;
  IF v_a.submitted_by = auth.uid() THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Only the other player can confirm.');
  END IF;
  v_s := public.fm_apply_confirmed(p_session_id, v_a, v_a.host_score, v_a.joiner_score);
  SELECT * INTO v_a FROM public.fm_game_attempts WHERE id = v_a.id;
  v_stored := public.fm_ok(jsonb_build_object(
    'session', public.fm_session_json_for(v_s, auth.uid()),
    'attempt', public.fm_attempt_json(v_a)));
  PERFORM public.fm_idem_put('fm_confirm_result', p_idempotency_key, v_stored);
  RETURN v_stored;
END $$;

CREATE OR REPLACE FUNCTION public.fm_dispute_result(
    p_session_id uuid, p_game_no integer, p_reason text, p_idempotency_key uuid)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_stored jsonb;
  v_s public.fm_sessions%ROWTYPE;
  v_a public.fm_game_attempts%ROWTYPE;
BEGIN
  v_stored := public.fm_idem_get('fm_dispute_result', p_idempotency_key);
  IF v_stored IS NOT NULL THEN RETURN v_stored; END IF;
  IF auth.uid() IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in to dispute a result.');
  END IF;
  v_s := public.fm_enforce_session_expiry(p_session_id);
  IF v_s IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'This session is unavailable.');
  END IF;
  IF v_s.host_id <> auth.uid() AND v_s.joiner_id <> auth.uid() THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'This session is unavailable.');
  END IF;
  IF v_s.status = 'EXPIRED' THEN
    RETURN public.fm_err('INVALID_STATE', 'This session has expired.');
  END IF;
  IF p_game_no IS NULL OR p_game_no <> v_s.current_game_no
     OR p_game_no < 1 OR p_game_no > v_s.max_games THEN
    RETURN public.fm_err('INVALID_GAME', 'This is not the current game.');
  END IF;
  IF p_reason IS NULL OR char_length(p_reason) NOT BETWEEN 1 AND 500 THEN
    RETURN public.fm_err('INVALID_STATE', 'A dispute reason of 1–500 characters is required.');
  END IF;
  IF v_s.status <> 'RESULT_PENDING' THEN
    RETURN public.fm_err('INVALID_STATE', 'There is no result to dispute.');
  END IF;
  v_a := public.fm_current_attempt(p_session_id, p_game_no);
  IF v_a.id IS NULL OR v_a.status <> 'RESULT_PENDING'
     OR v_a.submitted_by = auth.uid() THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Only the other player can dispute.');
  END IF;
  UPDATE public.fm_game_attempts SET status = 'DISPUTED', updated_at = now()
   WHERE id = v_a.id RETURNING * INTO v_a;
  UPDATE public.fm_sessions SET status = 'DISPUTED', updated_at = now()
   WHERE session_id = p_session_id RETURNING * INTO v_s;
  INSERT INTO public.fm_disputes (session_id, game_no, attempt_id, disputed_by, reason)
  VALUES (p_session_id, p_game_no, v_a.id, auth.uid(), p_reason);
  v_stored := public.fm_ok(jsonb_build_object(
    'session', public.fm_session_json_for(v_s, auth.uid()),
    'attempt', public.fm_attempt_json(v_a)));
  PERFORM public.fm_idem_put('fm_dispute_result', p_idempotency_key, v_stored);
  RETURN v_stored;
END $$;

CREATE OR REPLACE FUNCTION public.fm_resolve_dispute(
    p_session_id uuid, p_game_no integer, p_resolution text,
    p_host_score integer, p_joiner_score integer, p_idempotency_key uuid)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_s public.fm_sessions%ROWTYPE;
  v_a public.fm_game_attempts%ROWTYPE;
BEGIN
  -- Moderator / service-only. Ordinary authenticated clients are not
  -- granted EXECUTE (0003 grants block) and are rejected here too.
  IF auth.uid() IS NOT NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'This action is unavailable.');
  END IF;
  SELECT * INTO v_s FROM public.fm_sessions
   WHERE session_id = p_session_id FOR UPDATE;
  IF NOT FOUND THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'This session is unavailable.');
  END IF;
  IF p_game_no IS NULL OR p_game_no <> v_s.current_game_no
     OR p_game_no < 1 OR p_game_no > v_s.max_games THEN
    RETURN public.fm_err('INVALID_GAME', 'This is not the current game.');
  END IF;
  IF v_s.status <> 'DISPUTED' THEN
    RETURN public.fm_err('INVALID_STATE', 'There is no dispute to resolve.');
  END IF;
  v_a := public.fm_current_attempt(p_session_id, p_game_no);
  IF v_a.id IS NULL OR v_a.status <> 'DISPUTED' THEN
    RETURN public.fm_err('INVALID_STATE', 'There is no dispute to resolve.');
  END IF;
  IF p_resolution = 'ACCEPT_PROPOSED_RESULT' THEN
    IF p_host_score IS NOT NULL OR p_joiner_score IS NOT NULL THEN
      RETURN public.fm_err('INVALID_STATE', 'Score arguments must be null.');
    END IF;
    v_s := public.fm_apply_confirmed(p_session_id, v_a, v_a.host_score, v_a.joiner_score);
    SELECT * INTO v_a FROM public.fm_game_attempts WHERE id = v_a.id;
  ELSIF p_resolution = 'SET_FINAL_SCORE' THEN
    IF p_host_score IS NULL OR p_joiner_score IS NULL
       OR p_host_score NOT BETWEEN 0 AND 99
       OR p_joiner_score NOT BETWEEN 0 AND 99 THEN
      RETURN public.fm_err('INVALID_STATE', 'Final scores must be between 0 and 99.');
    END IF;
    v_s := public.fm_apply_confirmed(p_session_id, v_a, p_host_score, p_joiner_score);
    SELECT * INTO v_a FROM public.fm_game_attempts WHERE id = v_a.id;
  ELSIF p_resolution = 'VOID_ATTEMPT' THEN
    IF p_host_score IS NOT NULL OR p_joiner_score IS NOT NULL THEN
      RETURN public.fm_err('INVALID_STATE', 'Score arguments must be null.');
    END IF;
    UPDATE public.fm_game_attempts
       SET status = 'VOID', host_score = NULL, joiner_score = NULL,
           submitted_by = NULL, confirmed_at = NULL, voided_at = now(),
           updated_at = now()
     WHERE id = v_a.id RETURNING * INTO v_a;
    DELETE FROM public.game_secrets
     WHERE session_id = p_session_id AND game_no = p_game_no;
    INSERT INTO public.fm_game_attempts (session_id, game_no, attempt_no, status)
    VALUES (p_session_id, p_game_no, v_a.attempt_no + 1, 'READY');
    UPDATE public.fm_sessions
       SET status = 'READY_CHECK', host_ready = false, joiner_ready = false,
           host_next_ready = false, joiner_next_ready = false,
           joiner_in_room = false, join_method = NULL,
           expires_at = now() + interval '5 minutes', updated_at = now()
     WHERE session_id = p_session_id RETURNING * INTO v_s;
  ELSE
    RETURN public.fm_err('INVALID_STATE', 'Unsupported dispute resolution.');
  END IF;
  UPDATE public.fm_disputes
     SET resolution = p_resolution, resolved_at = now()
   WHERE id = (SELECT id FROM public.fm_disputes
                WHERE session_id = p_session_id AND game_no = p_game_no
                  AND resolution IS NULL
                ORDER BY created_at DESC LIMIT 1);
  RETURN public.fm_ok(jsonb_build_object(
    'session', public.fm_session_json_for(v_s, NULL),
    'attempt', public.fm_attempt_json(v_a)));
END $$;

CREATE OR REPLACE FUNCTION public.fm_start_next_game(
    p_session_id uuid, p_idempotency_key uuid)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_stored jsonb;
  v_s public.fm_sessions%ROWTYPE;
  v_a public.fm_game_attempts%ROWTYPE;
BEGIN
  v_stored := public.fm_idem_get('fm_start_next_game', p_idempotency_key);
  IF v_stored IS NOT NULL THEN RETURN v_stored; END IF;
  IF auth.uid() IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in to continue.');
  END IF;
  v_s := public.fm_enforce_session_expiry(p_session_id);
  IF v_s IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'This session is unavailable.');
  END IF;
  IF v_s.host_id <> auth.uid() AND v_s.joiner_id <> auth.uid() THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'This session is unavailable.');
  END IF;
  IF v_s.status = 'EXPIRED' THEN
    RETURN public.fm_err('INVALID_STATE', 'This session has expired.');
  END IF;
  IF v_s.status <> 'NEXT_GAME_READY' THEN
    RETURN public.fm_err('INVALID_STATE', 'The next game is not ready yet.');
  END IF;
  IF v_s.host_id = auth.uid() THEN
    UPDATE public.fm_sessions SET host_next_ready = true, updated_at = now()
     WHERE session_id = p_session_id RETURNING * INTO v_s;
  ELSE
    UPDATE public.fm_sessions SET joiner_next_ready = true, updated_at = now()
     WHERE session_id = p_session_id RETURNING * INTO v_s;
  END IF;
  -- Only two DISTINCT participants advance, exactly once.
  IF v_s.host_next_ready AND v_s.joiner_next_ready THEN
    INSERT INTO public.fm_series_games (session_id, game_no)
    VALUES (p_session_id, v_s.current_game_no + 1)
    ON CONFLICT (session_id, game_no) DO NOTHING;
    INSERT INTO public.fm_game_attempts (session_id, game_no, attempt_no, status)
    VALUES (p_session_id, v_s.current_game_no + 1, 1, 'READY');
    UPDATE public.fm_sessions
       SET current_game_no = current_game_no + 1, status = 'READY_CHECK',
           host_ready = false, joiner_ready = false,
           host_next_ready = false, joiner_next_ready = false,
           joiner_in_room = false, join_method = NULL,
           expires_at = now() + interval '5 minutes', updated_at = now()
     WHERE session_id = p_session_id RETURNING * INTO v_s;
  END IF;
  v_a := public.fm_current_attempt(p_session_id, v_s.current_game_no);
  v_stored := public.fm_ok(jsonb_build_object(
    'session', public.fm_session_json_for(v_s, auth.uid()),
    'current_attempt', CASE WHEN v_a.id IS NULL THEN NULL
                            ELSE public.fm_attempt_json(v_a) END));
  PERFORM public.fm_idem_put('fm_start_next_game', p_idempotency_key, v_stored);
  RETURN v_stored;
END $$;

-- ── History, stats, head-to-head ──────────────────────────────────────────
-- Zero-arg call is accepted for the supabase/tests/friend_match_rpc.sql
-- harness (which calls fm_get_my_history() with no arguments); the
-- frozen two-argument form behaves identically.
CREATE OR REPLACE FUNCTION public.fm_get_my_history(
    p_cursor text DEFAULT NULL, p_limit integer DEFAULT 20)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_limit int;
  v_cur jsonb;
  v_next text := NULL;
  v_rows public.fm_sessions%ROWTYPE;
  v_items jsonb := '[]'::jsonb;
  v_count int := 0;
  v_games jsonb := '[]'::jsonb;
  v_last_key timestamptz;
  v_last_id uuid;
BEGIN
  IF auth.uid() IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in to view history.');
  END IF;
  v_limit := public.fm_clamp_limit(p_limit);
  IF p_cursor IS NOT NULL THEN
    v_cur := public.fm_cursor_decode(p_cursor);
    IF v_cur IS NULL THEN
      RETURN public.fm_err('INVALID_STATE', 'Invalid cursor. Please refresh.');
    END IF;
  END IF;
  FOR v_rows IN
    SELECT * FROM public.fm_sessions
     WHERE (host_id = auth.uid() OR joiner_id = auth.uid())
       AND (v_cur IS NULL
            OR (coalesce(completed_at, updated_at), session_id)
               < ((v_cur ->> 'k')::timestamptz, (v_cur ->> 'id')::uuid))
     ORDER BY coalesce(completed_at, updated_at) DESC, session_id DESC
     LIMIT v_limit + 1
  LOOP
    IF v_count = v_limit THEN
      -- Overflow row: cursor keys off the last KEPT row.
      v_next := public.fm_cursor_encode(v_last_key, v_last_id);
      EXIT;
    END IF;
    v_last_key := coalesce(v_rows.completed_at, v_rows.updated_at);
    v_last_id := v_rows.session_id;
    v_items := v_items || public.fm_history_item(v_rows, auth.uid());
    v_count := v_count + 1;
  END LOOP;
  -- Flattened confirmed games across returned items (test harness S8
  -- counts these; clients use items[].games).
  SELECT coalesce(jsonb_agg(g ORDER BY g ->> 'session_id', g ->> 'game_no'), '[]'::jsonb)
    INTO v_games
    FROM jsonb_array_elements(v_items) item,
         jsonb_array_elements(item -> 'games') g;
  RETURN public.fm_ok(jsonb_build_object(
    'items', v_items, 'next_cursor', v_next, 'games', v_games));
END $$;

CREATE OR REPLACE FUNCTION public.fm_get_my_stats()
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_series jsonb;
  v_games jsonb;
  v_formats text[];
  v_team_types text[];
  v_f text;
  v_t text;
  v_by_format jsonb := '{}'::jsonb;
  v_by_team jsonb := '{}'::jsonb;
  v_outcomes text[];
  v_current int := 0;
  v_best int := 0;
  v_run int := 0;
  v_prev text;
  v_i int;
BEGIN
  IF auth.uid() IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in to view stats.');
  END IF;
  v_series := public.fm_series_agg(auth.uid(), NULL, NULL, NULL);
  v_games := public.fm_game_agg(auth.uid(), NULL, NULL, NULL);

  SELECT array_agg(DISTINCT fmt) INTO v_formats
    FROM (SELECT series_format AS fmt FROM public.fm_sessions
           WHERE (host_id = auth.uid() OR joiner_id = auth.uid())
             AND (status = 'COMPLETED' OR EXISTS (
                   SELECT 1 FROM public.fm_game_attempts a
                    WHERE a.session_id = fm_sessions.session_id
                      AND a.status = 'CONFIRMED'))) sub;
  SELECT array_agg(DISTINCT tt) INTO v_team_types
    FROM (SELECT team_type AS tt FROM public.fm_sessions
           WHERE (host_id = auth.uid() OR joiner_id = auth.uid())
             AND (status = 'COMPLETED' OR EXISTS (
                   SELECT 1 FROM public.fm_game_attempts a
                    WHERE a.session_id = fm_sessions.session_id
                      AND a.status = 'CONFIRMED'))) sub;
  IF v_formats IS NOT NULL THEN
    FOREACH v_f IN ARRAY v_formats LOOP
      v_by_format := jsonb_set(v_by_format, ARRAY[v_f],
        jsonb_build_object(
          'series', public.fm_series_agg(auth.uid(), NULL, v_f, NULL),
          'games', public.fm_game_agg(auth.uid(), NULL, v_f, NULL)));
    END LOOP;
  END IF;
  IF v_team_types IS NOT NULL THEN
    FOREACH v_t IN ARRAY v_team_types LOOP
      v_by_team := jsonb_set(v_by_team, ARRAY[v_t],
        jsonb_build_object(
          'series', public.fm_series_agg(auth.uid(), NULL, NULL, v_t),
          'games', public.fm_game_agg(auth.uid(), NULL, NULL, v_t)));
    END LOOP;
  END IF;

  -- Streaks from terminal series, newest first for current_streak.
  SELECT array_agg(outcome ORDER BY completed_at DESC, session_id DESC) INTO v_outcomes
    FROM (SELECT CASE
                   WHEN host_series_wins = joiner_series_wins THEN 'DRAW'
                   WHEN (host_id = auth.uid() AND host_series_wins > joiner_series_wins)
                     OR (joiner_id = auth.uid() AND joiner_series_wins > host_series_wins)
                     THEN 'WIN'
                   ELSE 'LOSS' END AS outcome,
                  completed_at, session_id
            FROM public.fm_sessions
           WHERE status = 'COMPLETED'
             AND (host_id = auth.uid() OR joiner_id = auth.uid())) s;
  IF v_outcomes IS NOT NULL AND array_length(v_outcomes, 1) > 0 THEN
    IF v_outcomes[1] = 'WIN' THEN
      FOR v_i IN 1 .. array_length(v_outcomes, 1) LOOP
        EXIT WHEN v_outcomes[v_i] <> 'WIN';
        v_current := v_current + 1;
      END LOOP;
    ELSIF v_outcomes[1] = 'LOSS' THEN
      FOR v_i IN 1 .. array_length(v_outcomes, 1) LOOP
        EXIT WHEN v_outcomes[v_i] <> 'LOSS';
        v_current := v_current - 1;
      END LOOP;
    END IF;
    -- Best win streak, chronological.
    FOR v_i IN REVERSE array_length(v_outcomes, 1) .. 1 LOOP
      IF v_outcomes[v_i] = 'WIN' THEN
        v_run := CASE WHEN v_prev = 'WIN' THEN v_run + 1 ELSE 1 END;
        v_best := GREATEST(v_best, v_run);
      ELSE
        v_run := 0;
      END IF;
      v_prev := v_outcomes[v_i];
    END LOOP;
  END IF;

  RETURN public.fm_ok(jsonb_build_object(
    'series', v_series,
    'games', v_games,
    -- Top-level mirror of the series win_rate (harness S9 reads it here).
    'win_rate', v_series -> 'win_rate',
    'current_streak', v_current,
    'best_win_streak', v_best,
    'by_format', v_by_format,
    'by_team_type', v_by_team));
END $$;

CREATE OR REPLACE FUNCTION public.fm_get_head_to_head(
    p_opponent_id uuid, p_cursor text, p_limit integer)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_limit int;
  v_cur jsonb;
  v_next text := NULL;
  v_rows public.fm_sessions%ROWTYPE;
  v_items jsonb := '[]'::jsonb;
  v_count int := 0;
  v_last_key timestamptz;
  v_last_id uuid;
BEGIN
  IF auth.uid() IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in to view head-to-head.');
  END IF;
  IF p_opponent_id IS NULL OR p_opponent_id = auth.uid()
     OR NOT EXISTS (SELECT 1 FROM auth.users WHERE id = p_opponent_id) THEN
    RETURN public.fm_err('INVALID_STATE', 'Select a different opponent.');
  END IF;
  v_limit := public.fm_clamp_limit(p_limit);
  IF p_cursor IS NOT NULL THEN
    v_cur := public.fm_cursor_decode(p_cursor);
    IF v_cur IS NULL THEN
      RETURN public.fm_err('INVALID_STATE', 'Invalid cursor. Please refresh.');
    END IF;
  END IF;
  FOR v_rows IN
    SELECT * FROM public.fm_sessions
     WHERE ((host_id = auth.uid() AND joiner_id = p_opponent_id)
         OR (joiner_id = auth.uid() AND host_id = p_opponent_id))
       AND (v_cur IS NULL
            OR (coalesce(completed_at, updated_at), session_id)
               < ((v_cur ->> 'k')::timestamptz, (v_cur ->> 'id')::uuid))
     ORDER BY coalesce(completed_at, updated_at) DESC, session_id DESC
     LIMIT v_limit + 1
  LOOP
    IF v_count = v_limit THEN
      v_next := public.fm_cursor_encode(v_last_key, v_last_id);
      EXIT;
    END IF;
    v_last_key := coalesce(v_rows.completed_at, v_rows.updated_at);
    v_last_id := v_rows.session_id;
    v_items := v_items || public.fm_history_item(v_rows, auth.uid());
    v_count := v_count + 1;
  END LOOP;
  RETURN public.fm_ok(jsonb_build_object(
    'opponent', public.fm_player_json(p_opponent_id),
    'series', public.fm_series_agg(auth.uid(), p_opponent_id, NULL, NULL),
    'games', public.fm_game_agg(auth.uid(), p_opponent_id, NULL, NULL),
    'recent_matches', jsonb_build_object('items', v_items, 'next_cursor', v_next)));
END $$;

-- ── Grants: fm_resolve_dispute stays service/owner-only ────────────────────
DO $$
DECLARE
  r record;
  v_client text[] := ARRAY[
    'fm_submit_result','fm_confirm_result','fm_dispute_result',
    'fm_start_next_game','fm_get_my_history','fm_get_my_stats',
    'fm_get_head_to_head'];
BEGIN
  FOR r IN
    SELECT p.oid, p.proname
      FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
     WHERE n.nspname = 'public' AND p.proname LIKE 'fm\_%' ESCAPE '\'
  LOOP
    EXECUTE format('REVOKE ALL ON FUNCTION %s FROM PUBLIC, anon', r.oid::regprocedure);
    IF r.proname = ANY(v_client) THEN
      EXECUTE format('GRANT EXECUTE ON FUNCTION %s TO authenticated', r.oid::regprocedure);
    ELSE
      EXECUTE format('REVOKE ALL ON FUNCTION %s FROM authenticated', r.oid::regprocedure);
    END IF;
  END LOOP;
  -- Moderator-only resolution: service_role (and the owner) only.
  FOR r IN
    SELECT p.oid::regprocedure AS sig FROM pg_proc p
      JOIN pg_namespace n ON n.oid = p.pronamespace
     WHERE n.nspname = 'public' AND p.proname = 'fm_resolve_dispute'
  LOOP
    EXECUTE format('GRANT EXECUTE ON FUNCTION %s TO service_role', r.sig);
  END LOOP;
END $$;
