-- Friend Match v0.2 — 0002 lifecycle RPCs (ARC-19).
-- Contract: docs/contracts/friend-match.md v1 (§1, §4 listings/requests/
-- session/play/code-exchange, §5 error codes, §6 transitions/timeouts).
--
-- Every RPC returns the §1 envelope. Mutating RPCs are SECURITY DEFINER
-- with SET search_path = '', authorize with auth.uid(), and store only
-- successful results under (auth.uid(), rpc_name, p_idempotency_key).
-- Claim RPCs lock the listing/request row (via the expiry enforcers)
-- and create the session in the same transaction, so exactly one
-- concurrent caller wins. All deadline handling is read/action-path:
-- a backdated expires_at is enforced by the next RPC even if the
-- 0004 sweep has not run. IN_GAME / RESULT_PENDING timeouts void the
-- current attempt and retry the SAME logical game in READY_CHECK;
-- DISPUTED has no timeout (§6).
--
-- Block *filtering* on the board and general abuse rate limits are
-- ARC-20; fm_blocked() below only guards join/accept against the
-- baseline public.blocks table when it exists. Reveal bursts are
-- rate-limited here because fm_get_game_code needs it (§4/§10).

-- ── Envelope / validation helpers ──────────────────────────────────────────
CREATE OR REPLACE FUNCTION public.fm_err(p_code text, p_message text)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
BEGIN
  RETURN jsonb_build_object(
    'ok', false,
    'error', jsonb_build_object(
      'code', p_code,
      'message', p_message,
      'retryable', p_code IN ('CODE_NOT_SHARED', 'RATE_LIMITED'),
      'retry_after_seconds', NULL));
END $$;

CREATE OR REPLACE FUNCTION public.fm_err_rate_limited(p_retry_after_seconds int)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
BEGIN
  RETURN jsonb_build_object(
    'ok', false,
    'error', jsonb_build_object(
      'code', 'RATE_LIMITED',
      'message', 'Too many attempts. Please wait and try again.',
      'retryable', true,
      'retry_after_seconds', p_retry_after_seconds));
END $$;

CREATE OR REPLACE FUNCTION public.fm_ok(p_data jsonb)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
BEGIN
  RETURN jsonb_build_object('ok', true, 'data', p_data);
END $$;

CREATE OR REPLACE FUNCTION public.fm_rules_valid(p_rules jsonb)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
BEGIN
  RETURN p_rules IS NOT NULL
    AND jsonb_typeof(p_rules) = 'object'
    AND (p_rules ->> 'match_length_minutes') IN ('5', '10', '15')
    AND jsonb_typeof(p_rules -> 'extra_time') = 'boolean'
    AND jsonb_typeof(p_rules -> 'penalties') = 'boolean'
    AND (p_rules ->> 'max_substitutions') ~ '^[0-5]$';
END $$;

-- Returns 'INVALID_CODE' when the code/password pair is invalid, else NULL.
CREATE OR REPLACE FUNCTION public.fm_code_error(
    p_code text, p_password text, p_allow_null_code boolean)
RETURNS text LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
BEGIN
  IF p_code IS NULL THEN
    IF p_allow_null_code AND p_password IS NULL THEN RETURN NULL; END IF;
    RETURN 'INVALID_CODE';
  END IF;
  IF p_code !~ '^[0-9]{8}$' THEN RETURN 'INVALID_CODE'; END IF;
  IF p_password IS NOT NULL
     AND (char_length(p_password) NOT BETWEEN 1 AND 64
          OR p_password ~ '[[:cntrl:]]') THEN
    RETURN 'INVALID_CODE';
  END IF;
  RETURN NULL;
END $$;

CREATE OR REPLACE FUNCTION public.fm_player_json(p_user uuid)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_name text;
  v_avatar text;
  v_region text;
BEGIN
  IF p_user IS NULL THEN RETURN NULL; END IF;
  IF to_regclass('public.profiles') IS NULL THEN
    RETURN jsonb_build_object(
      'user_id', p_user, 'display_name', 'Player',
      'avatar_url', NULL, 'region', NULL, 'language', NULL);
  END IF;
  EXECUTE 'SELECT display_name, avatar_url, region FROM public.profiles WHERE id = $1'
    INTO v_name, v_avatar, v_region USING p_user;
  IF v_name IS NULL THEN  -- EXECUTE ... INTO does not reliably set FOUND
    RETURN jsonb_build_object(
      'user_id', p_user, 'display_name', 'Player',
      'avatar_url', NULL, 'region', NULL, 'language', NULL);
  END IF;
  RETURN jsonb_build_object(
    'user_id', p_user, 'display_name', v_name,
    'avatar_url', v_avatar, 'region', v_region, 'language', NULL);
END $$;

CREATE OR REPLACE FUNCTION public.fm_blocked(p_a uuid, p_b uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE v_blocked boolean := false;
BEGIN
  IF p_a IS NULL OR p_b IS NULL OR to_regclass('public.blocks') IS NULL THEN
    RETURN false;
  END IF;
  EXECUTE 'SELECT EXISTS (SELECT 1 FROM public.blocks WHERE '
          || '(blocker_id = $1 AND blocked_id = $2) '
          || 'OR (blocker_id = $2 AND blocked_id = $1))'
    INTO v_blocked USING p_a, p_b;
  RETURN coalesce(v_blocked, false);
END $$;

CREATE OR REPLACE FUNCTION public.fm_has_active_session(p_user uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
BEGIN
  RETURN EXISTS (
    SELECT 1 FROM public.fm_sessions
    WHERE (host_id = p_user OR joiner_id = p_user)
      AND status NOT IN ('COMPLETED', 'CANCELED', 'EXPIRED'));
END $$;

CREATE OR REPLACE FUNCTION public.fm_idem_get(p_rpc text, p_key uuid)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE v_result jsonb;
BEGIN
  IF p_key IS NULL OR auth.uid() IS NULL THEN RETURN NULL; END IF;
  SELECT result INTO v_result FROM public.fm_idempotency_keys
   WHERE user_id = auth.uid() AND rpc_name = p_rpc AND idempotency_key = p_key;
  RETURN v_result;
END $$;

CREATE OR REPLACE FUNCTION public.fm_idem_put(p_rpc text, p_key uuid, p_result jsonb)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
BEGIN
  IF p_key IS NULL OR auth.uid() IS NULL THEN RETURN; END IF;
  INSERT INTO public.fm_idempotency_keys (user_id, rpc_name, idempotency_key, result)
  VALUES (auth.uid(), p_rpc, p_key, p_result)
  ON CONFLICT (user_id, rpc_name, idempotency_key) DO NOTHING;
END $$;

-- ── DTO helpers ────────────────────────────────────────────────────────────
CREATE OR REPLACE FUNCTION public.fm_listing_json(p_l public.fm_listings)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
BEGIN
  RETURN jsonb_build_object(
    'listing_id', p_l.listing_id,
    'host', public.fm_player_json(p_l.host_id),
    'platform', p_l.platform,
    'series_format', p_l.series_format,
    'team_type', p_l.team_type,
    'rules', p_l.rules,
    'region', p_l.region,
    'language', p_l.language,
    'status', p_l.status,
    'created_at', p_l.created_at,
    'expires_at', p_l.expires_at,
    'ttl_seconds', GREATEST(0, floor(extract(epoch FROM (p_l.expires_at - now())))::int));
END $$;

CREATE OR REPLACE FUNCTION public.fm_request_json(p_r public.fm_requests)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
BEGIN
  RETURN jsonb_build_object(
    'request_id', p_r.request_id,
    'requester', public.fm_player_json(p_r.requester_id),
    'platform', p_r.platform,
    'series_format', p_r.series_format,
    'team_type', p_r.team_type,
    'rules', p_r.rules,
    'region', p_r.region,
    'language', p_r.language,
    'status', p_r.status,
    'created_at', p_r.created_at,
    'expires_at', p_r.expires_at);
END $$;

CREATE OR REPLACE FUNCTION public.fm_session_json(p_s public.fm_sessions)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
BEGIN
  RETURN jsonb_build_object(
    'session_id', p_s.session_id,
    'listing_id', p_s.listing_id,
    'request_id', p_s.request_id,
    'host', public.fm_player_json(p_s.host_id),
    'joiner', public.fm_player_json(p_s.joiner_id),
    'platform', p_s.platform,
    'series_format', p_s.series_format,
    'team_type', p_s.team_type,
    'rules', p_s.rules,
    'status', p_s.status,
    'host_ready', p_s.host_ready,
    'joiner_ready', p_s.joiner_ready,
    'host_next_ready', p_s.host_next_ready,
    'joiner_next_ready', p_s.joiner_next_ready,
    'join_method', p_s.join_method,
    'current_game_no', p_s.current_game_no,
    'max_games', p_s.max_games,
    'wins_needed', p_s.wins_needed,
    'host_series_wins', p_s.host_series_wins,
    'joiner_series_wins', p_s.joiner_series_wins,
    -- Caller-relative only when terminal; null otherwise (§3).
    'series_result', CASE
      WHEN p_s.status = 'COMPLETED' AND p_s.host_series_wins > p_s.joiner_series_wins THEN 'WIN'
      WHEN p_s.status = 'COMPLETED' AND p_s.joiner_series_wins > p_s.host_series_wins THEN 'LOSS'
      WHEN p_s.status = 'COMPLETED' THEN 'DRAW'
      ELSE NULL END,
    'expires_at', p_s.expires_at,
    'created_at', p_s.created_at,
    'updated_at', p_s.updated_at);
END $$;

-- Note: fm_session_json derives series_result host-relative, not
-- caller-relative. Callers that need the caller's perspective use
-- fm_session_json_for(); fm_session_json is kept for internal use only.
CREATE OR REPLACE FUNCTION public.fm_session_json_for(
    p_s public.fm_sessions, p_caller uuid)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE v jsonb;
BEGIN
  v := public.fm_session_json(p_s);
  IF p_s.status = 'COMPLETED' THEN
    IF p_s.host_series_wins = p_s.joiner_series_wins THEN
      v := jsonb_set(v, '{series_result}', '"DRAW"');
    ELSIF (p_caller = p_s.host_id AND p_s.host_series_wins > p_s.joiner_series_wins)
       OR (p_caller = p_s.joiner_id AND p_s.joiner_series_wins > p_s.host_series_wins) THEN
      v := jsonb_set(v, '{series_result}', '"WIN"');
    ELSE
      v := jsonb_set(v, '{series_result}', '"LOSS"');
    END IF;
  END IF;
  RETURN v;
END $$;

CREATE OR REPLACE FUNCTION public.fm_attempt_json(p_a public.fm_game_attempts)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
BEGIN
  RETURN jsonb_build_object(
    'session_id', p_a.session_id,
    'game_no', p_a.game_no,
    'attempt_no', p_a.attempt_no,
    'status', p_a.status,
    'host_score', p_a.host_score,
    'joiner_score', p_a.joiner_score,
    'submitted_by', p_a.submitted_by,
    'confirmed_at', p_a.confirmed_at,
    'voided_at', p_a.voided_at);
END $$;

CREATE OR REPLACE FUNCTION public.fm_current_attempt(
    p_session_id uuid, p_game_no integer)
RETURNS public.fm_game_attempts LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE v_a public.fm_game_attempts%ROWTYPE;
BEGIN
  SELECT * INTO v_a FROM public.fm_game_attempts
   WHERE session_id = p_session_id AND game_no = p_game_no
   ORDER BY attempt_no DESC LIMIT 1;
  RETURN v_a;
END $$;

-- ── Expiry enforcers (lock the row, apply the §6 deadline) ────────────────
CREATE OR REPLACE FUNCTION public.fm_enforce_listing_expiry(p_listing_id uuid)
RETURNS public.fm_listings LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE v_l public.fm_listings%ROWTYPE;
BEGIN
  SELECT * INTO v_l FROM public.fm_listings WHERE listing_id = p_listing_id FOR UPDATE;
  IF NOT FOUND THEN RETURN NULL; END IF;
  IF v_l.status = 'OPEN' AND v_l.expires_at <= now() THEN
    UPDATE public.fm_listings
       SET status = 'EXPIRED', updated_at = now()
     WHERE listing_id = p_listing_id RETURNING * INTO v_l;
    DELETE FROM public.listing_secrets WHERE listing_id = p_listing_id;
  END IF;
  RETURN v_l;
END $$;

CREATE OR REPLACE FUNCTION public.fm_enforce_request_expiry(p_request_id uuid)
RETURNS public.fm_requests LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE v_r public.fm_requests%ROWTYPE;
BEGIN
  SELECT * INTO v_r FROM public.fm_requests WHERE request_id = p_request_id FOR UPDATE;
  IF NOT FOUND THEN RETURN NULL; END IF;
  IF v_r.status = 'OPEN' AND v_r.expires_at <= now() THEN
    UPDATE public.fm_requests
       SET status = 'EXPIRED', updated_at = now()
     WHERE request_id = p_request_id RETURNING * INTO v_r;
  END IF;
  RETURN v_r;
END $$;

CREATE OR REPLACE FUNCTION public.fm_enforce_session_expiry(p_session_id uuid)
RETURNS public.fm_sessions LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_s public.fm_sessions%ROWTYPE;
  v_a public.fm_game_attempts%ROWTYPE;
BEGIN
  SELECT * INTO v_s FROM public.fm_sessions WHERE session_id = p_session_id FOR UPDATE;
  IF NOT FOUND THEN RETURN NULL; END IF;
  IF v_s.expires_at IS NULL OR v_s.expires_at > now() THEN RETURN v_s; END IF;
  IF v_s.status IN ('COMPLETED', 'CANCELED', 'EXPIRED', 'DISPUTED') THEN
    -- Already terminal: sweep any lingering secret for CANCELED/EXPIRED
    -- sessions so dead secrets never linger (defense in depth; the
    -- transition sites already delete, see below). DISPUTED is not
    -- terminal and has no automatic timeout (§6).
    IF v_s.status IN ('CANCELED', 'EXPIRED') THEN
      DELETE FROM public.game_secrets WHERE session_id = p_session_id;
    END IF;
    RETURN v_s;
  END IF;
  IF v_s.status IN ('READY_CHECK', 'CODE_EXCHANGE', 'NEXT_GAME_READY') THEN
    UPDATE public.fm_sessions
       SET status = 'EXPIRED', expires_at = now(), updated_at = now()
     WHERE session_id = p_session_id RETURNING * INTO v_s;
    -- Session is dead: drop its secrets immediately.
    DELETE FROM public.game_secrets WHERE session_id = p_session_id;
    RETURN v_s;
  END IF;
  -- IN_GAME / RESULT_PENDING: void the current attempt and retry the
  -- same logical game in READY_CHECK with a fresh READY attempt.
  SELECT * INTO v_a FROM public.fm_game_attempts
   WHERE session_id = p_session_id AND game_no = v_s.current_game_no
   ORDER BY attempt_no DESC LIMIT 1;
  IF FOUND AND v_a.status IN ('READY', 'IN_PROGRESS', 'RESULT_PENDING') THEN
    UPDATE public.fm_game_attempts
       SET status = 'VOID', host_score = NULL, joiner_score = NULL,
           submitted_by = NULL, confirmed_at = NULL, voided_at = now(),
           updated_at = now()
     WHERE id = v_a.id;
    DELETE FROM public.game_secrets
     WHERE session_id = p_session_id AND game_no = v_s.current_game_no;
    INSERT INTO public.fm_game_attempts (session_id, game_no, attempt_no, status)
    VALUES (p_session_id, v_s.current_game_no, v_a.attempt_no + 1, 'READY');
  END IF;
  UPDATE public.fm_sessions
     SET status = 'READY_CHECK', host_ready = false, joiner_ready = false,
         host_next_ready = false, joiner_next_ready = false,
         joiner_in_room = false, join_method = NULL,
         expires_at = now() + interval '5 minutes', updated_at = now()
   WHERE session_id = p_session_id RETURNING * INTO v_s;
  RETURN v_s;
END $$;

CREATE OR REPLACE FUNCTION public.fm_cursor_encode(p_key timestamptz, p_id uuid)
RETURNS text LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
BEGIN
  RETURN encode(convert_to(
    jsonb_build_object('k', p_key, 'id', p_id)::text, 'UTF8'), 'base64');
END $$;

CREATE OR REPLACE FUNCTION public.fm_cursor_decode(p_cursor text)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE v jsonb;
BEGIN
  IF p_cursor IS NULL THEN RETURN NULL; END IF;
  v := convert_from(decode(p_cursor, 'base64'), 'UTF8')::jsonb;
  IF v ->> 'k' IS NULL OR v ->> 'id' IS NULL THEN RETURN NULL; END IF;
  RETURN v;
EXCEPTION WHEN OTHERS THEN RETURN NULL;
END $$;

CREATE OR REPLACE FUNCTION public.fm_clamp_limit(p_limit integer)
RETURNS int LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
BEGIN
  RETURN LEAST(GREATEST(COALESCE(p_limit, 20), 1), 50);
END $$;

-- ── Listings & requests ────────────────────────────────────────────────────
CREATE OR REPLACE FUNCTION public.fm_list_rooms(
    p_platform text, p_series_format text, p_team_type text,
    p_region text, p_language text, p_cursor text, p_limit integer)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_limit int;
  v_cur jsonb;
  v_rows public.fm_listings%ROWTYPE;
  v_items jsonb := '[]'::jsonb;
  v_count int := 0;
BEGIN
  IF auth.uid() IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in to view rooms.');
  END IF;
  IF p_platform IS DISTINCT FROM 'EFOOTBALL_ANDROID' THEN
    RETURN public.fm_err('PLATFORM_MISMATCH', 'This room is on an unsupported platform.');
  END IF;
  IF p_series_format IS NOT NULL
     AND p_series_format NOT IN ('SINGLE', 'BO3', 'BO5') THEN
    RETURN public.fm_err('INVALID_STATE', 'Unsupported series format.');
  END IF;
  IF p_team_type IS NOT NULL
     AND p_team_type NOT IN ('DREAM_TEAM', 'AUTHENTIC_TEAM') THEN
    RETURN public.fm_err('INVALID_STATE', 'Unsupported team type.');
  END IF;
  v_limit := public.fm_clamp_limit(p_limit);
  IF p_cursor IS NOT NULL THEN
    v_cur := public.fm_cursor_decode(p_cursor);
    IF v_cur IS NULL THEN
      RETURN public.fm_err('INVALID_STATE', 'Invalid cursor. Please refresh.');
    END IF;
  END IF;
  -- Read-path expiry: drop due listings before listing them (§6).
  UPDATE public.fm_listings SET status = 'EXPIRED', updated_at = now()
   WHERE status = 'OPEN' AND expires_at <= now();
  DELETE FROM public.listing_secrets ls
   USING public.fm_listings l
   WHERE ls.listing_id = l.listing_id AND l.status = 'EXPIRED';

  FOR v_rows IN
    SELECT * FROM public.fm_listings
     WHERE status = 'OPEN'
       AND platform = p_platform
       AND (p_series_format IS NULL OR series_format = p_series_format)
       AND (p_team_type IS NULL OR team_type = p_team_type)
       AND (p_region IS NULL OR region = p_region)
       AND (p_language IS NULL OR language = p_language)
       AND (v_cur IS NULL
            OR (created_at, listing_id) < ((v_cur ->> 'k')::timestamptz, (v_cur ->> 'id')::uuid))
     ORDER BY created_at DESC, listing_id DESC
     LIMIT v_limit + 1
  LOOP
    v_items := v_items || public.fm_listing_json(v_rows);
    v_count := v_count + 1;
  END LOOP;
  IF v_count > v_limit THEN
    v_items := (SELECT jsonb_agg(x) FROM jsonb_array_elements(v_items) x
                ORDER BY x ->> 'created_at' DESC, x ->> 'listing_id' DESC
                LIMIT v_limit);
    -- Recompute next_cursor from the last row actually returned.
    SELECT public.fm_cursor_encode((x ->> 'created_at')::timestamptz,
                                   (x ->> 'listing_id')::uuid)
      INTO v_cur FROM jsonb_array_elements(v_items) x
     ORDER BY x ->> 'created_at' ASC, x ->> 'listing_id' ASC LIMIT 1;
    RETURN public.fm_ok(jsonb_build_object(
      'items', v_items, 'next_cursor', v_cur));
  END IF;
  RETURN public.fm_ok(jsonb_build_object('items', v_items, 'next_cursor', NULL));
END $$;

CREATE OR REPLACE FUNCTION public.fm_create_listing(
    p_platform text, p_series_format text, p_team_type text,
    p_region text, p_language text, p_rules jsonb, p_ttl_minutes integer,
    p_room_code text, p_room_password text, p_idempotency_key uuid)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_stored jsonb;
  v_l public.fm_listings%ROWTYPE;
BEGIN
  v_stored := public.fm_idem_get('fm_create_listing', p_idempotency_key);
  IF v_stored IS NOT NULL THEN RETURN v_stored; END IF;
  IF auth.uid() IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in to create a room.');
  END IF;
  IF public.fm_has_active_session(auth.uid()) THEN
    RETURN public.fm_err('ALREADY_IN_SESSION', 'You already have an active session.');
  END IF;
  IF p_platform IS DISTINCT FROM 'EFOOTBALL_ANDROID' THEN
    RETURN public.fm_err('PLATFORM_MISMATCH', 'This platform is not supported.');
  END IF;
  IF p_series_format NOT IN ('SINGLE', 'BO3', 'BO5')
     OR p_team_type NOT IN ('DREAM_TEAM', 'AUTHENTIC_TEAM') THEN
    RETURN public.fm_err('INVALID_STATE', 'Unsupported series format or team type.');
  END IF;
  IF NOT public.fm_rules_valid(p_rules) THEN
    RETURN public.fm_err('INVALID_STATE', 'Unsupported match rules.');
  END IF;
  IF p_ttl_minutes IS NULL OR p_ttl_minutes NOT BETWEEN 5 AND 30 THEN
    RETURN public.fm_err('INVALID_STATE', 'Listing lifetime must be between 5 and 30 minutes.');
  END IF;
  IF public.fm_code_error(p_room_code, p_room_password, true) IS NOT NULL THEN
    RETURN public.fm_err('INVALID_CODE', 'Room code must be eight digits.');
  END IF;

  INSERT INTO public.fm_listings
    (host_id, platform, series_format, team_type, rules, region, language,
     status, expires_at)
  VALUES (auth.uid(), p_platform, p_series_format, p_team_type, p_rules,
          p_region, p_language, 'OPEN',
          now() + (p_ttl_minutes || ' minutes')::interval)
  RETURNING * INTO v_l;
  IF p_room_code IS NOT NULL THEN
    INSERT INTO public.listing_secrets (listing_id, code, password)
    VALUES (v_l.listing_id, p_room_code, p_room_password);
  END IF;
  v_stored := public.fm_ok(jsonb_build_object('listing', public.fm_listing_json(v_l)));
  PERFORM public.fm_idem_put('fm_create_listing', p_idempotency_key, v_stored);
  RETURN v_stored;
END $$;

CREATE OR REPLACE FUNCTION public.fm_extend_listing(
    p_listing_id uuid, p_ttl_minutes integer, p_idempotency_key uuid)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_stored jsonb;
  v_l public.fm_listings%ROWTYPE;
BEGIN
  v_stored := public.fm_idem_get('fm_extend_listing', p_idempotency_key);
  IF v_stored IS NOT NULL THEN RETURN v_stored; END IF;
  IF auth.uid() IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in to extend a room.');
  END IF;
  v_l := public.fm_enforce_listing_expiry(p_listing_id);
  IF v_l IS NULL OR v_l.status = 'EXPIRED' THEN
    RETURN public.fm_err('ROOM_EXPIRED', 'This room is no longer available.');
  END IF;
  IF v_l.status <> 'OPEN' THEN
    RETURN public.fm_err('ROOM_EXPIRED', 'This room is no longer available.');
  END IF;
  IF v_l.host_id <> auth.uid() THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Only the host can extend this room.');
  END IF;
  IF p_ttl_minutes IS NULL OR p_ttl_minutes NOT BETWEEN 5 AND 30 THEN
    RETURN public.fm_err('INVALID_STATE', 'Listing lifetime must be between 5 and 30 minutes.');
  END IF;
  UPDATE public.fm_listings
     SET expires_at = now() + (p_ttl_minutes || ' minutes')::interval,
         updated_at = now()
   WHERE listing_id = p_listing_id RETURNING * INTO v_l;
  v_stored := public.fm_ok(jsonb_build_object('listing', public.fm_listing_json(v_l)));
  PERFORM public.fm_idem_put('fm_extend_listing', p_idempotency_key, v_stored);
  RETURN v_stored;
END $$;

CREATE OR REPLACE FUNCTION public.fm_close_listing(
    p_listing_id uuid, p_idempotency_key uuid)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_stored jsonb;
  v_l public.fm_listings%ROWTYPE;
BEGIN
  v_stored := public.fm_idem_get('fm_close_listing', p_idempotency_key);
  IF v_stored IS NOT NULL THEN RETURN v_stored; END IF;
  IF auth.uid() IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in to close a room.');
  END IF;
  v_l := public.fm_enforce_listing_expiry(p_listing_id);
  IF v_l IS NULL OR v_l.status = 'EXPIRED' THEN
    RETURN public.fm_err('ROOM_EXPIRED', 'This room is no longer available.');
  END IF;
  IF v_l.host_id <> auth.uid() THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Only the host can close this room.');
  END IF;
  IF v_l.status = 'CLAIMED' THEN
    RETURN public.fm_err('INVALID_STATE', 'This room already has a player.');
  END IF;
  IF v_l.status = 'OPEN' THEN
    UPDATE public.fm_listings SET status = 'CLOSED', updated_at = now()
     WHERE listing_id = p_listing_id;
    DELETE FROM public.listing_secrets WHERE listing_id = p_listing_id;
  END IF;
  v_stored := public.fm_ok(jsonb_build_object('changed', true));
  PERFORM public.fm_idem_put('fm_close_listing', p_idempotency_key, v_stored);
  RETURN v_stored;
END $$;

CREATE OR REPLACE FUNCTION public.fm_join_listing(
    p_listing_id uuid, p_platform text, p_idempotency_key uuid)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_stored jsonb;
  v_l public.fm_listings%ROWTYPE;
  v_s public.fm_sessions%ROWTYPE;
  v_max_games integer;
  v_wins_needed integer;
BEGIN
  v_stored := public.fm_idem_get('fm_join_listing', p_idempotency_key);
  IF v_stored IS NOT NULL THEN RETURN v_stored; END IF;
  -- Unknown ids are ROOM_EXPIRED before any auth/visibility check (§5).
  v_l := public.fm_enforce_listing_expiry(p_listing_id);
  IF v_l IS NULL THEN
    RETURN public.fm_err('ROOM_EXPIRED', 'This room is no longer available.');
  END IF;
  IF auth.uid() IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in to join a room.');
  END IF;
  IF v_l.status = 'CLAIMED' THEN
    RETURN public.fm_err('ROOM_FULL', 'This room is full.');
  END IF;
  IF v_l.status <> 'OPEN' THEN
    RETURN public.fm_err('ROOM_EXPIRED', 'This room is no longer available.');
  END IF;
  IF p_platform IS DISTINCT FROM 'EFOOTBALL_ANDROID'
     OR v_l.platform <> p_platform THEN
    RETURN public.fm_err('PLATFORM_MISMATCH', 'This room is on an unsupported platform.');
  END IF;
  IF v_l.host_id = auth.uid() THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'You cannot join your own room.');
  END IF;
  IF public.fm_has_active_session(auth.uid()) THEN
    RETURN public.fm_err('ALREADY_IN_SESSION', 'You already have an active session.');
  END IF;
  IF public.fm_blocked(auth.uid(), v_l.host_id) THEN
    RETURN public.fm_err('BLOCKED', 'This room is unavailable.');
  END IF;

  v_max_games := CASE v_l.series_format
                   WHEN 'SINGLE' THEN 1 WHEN 'BO3' THEN 3 ELSE 5 END;
  v_wins_needed := CASE v_l.series_format
                     WHEN 'SINGLE' THEN 1 WHEN 'BO3' THEN 2 ELSE 3 END;
  BEGIN
    UPDATE public.fm_listings SET status = 'CLAIMED', updated_at = now()
     WHERE listing_id = p_listing_id;
    INSERT INTO public.fm_sessions
      (listing_id, host_id, joiner_id, platform, series_format, team_type,
       rules, status, current_game_no, max_games, wins_needed, expires_at)
    VALUES (p_listing_id, v_l.host_id, auth.uid(), v_l.platform,
            v_l.series_format, v_l.team_type, v_l.rules, 'READY_CHECK',
            1, v_max_games, v_wins_needed, now() + interval '5 minutes')
    RETURNING * INTO v_s;
    INSERT INTO public.fm_series_games (session_id, game_no) VALUES (v_s.session_id, 1);
    INSERT INTO public.fm_game_attempts (session_id, game_no, attempt_no, status)
    VALUES (v_s.session_id, 1, 1, 'READY');
    -- Transfer the staged game-1 secret atomically, then drop staging.
    INSERT INTO public.game_secrets (session_id, game_no, code, password, set_by)
    SELECT v_s.session_id, 1, ls.code, ls.password, v_l.host_id
      FROM public.listing_secrets ls WHERE ls.listing_id = p_listing_id;
    DELETE FROM public.listing_secrets WHERE listing_id = p_listing_id;
  EXCEPTION WHEN unique_violation THEN
    IF public.fm_has_active_session(auth.uid()) THEN
      RETURN public.fm_err('ALREADY_IN_SESSION', 'You already have an active session.');
    END IF;
    RETURN public.fm_err('ROOM_FULL', 'This room is full.');
  END;
  v_stored := public.fm_ok(jsonb_build_object(
    'session', public.fm_session_json_for(v_s, auth.uid())));
  PERFORM public.fm_idem_put('fm_join_listing', p_idempotency_key, v_stored);
  RETURN v_stored;
END $$;

CREATE OR REPLACE FUNCTION public.fm_create_request(
    p_platform text, p_series_format text, p_team_type text,
    p_region text, p_language text, p_rules jsonb, p_ttl_minutes integer,
    p_idempotency_key uuid)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_stored jsonb;
  v_r public.fm_requests%ROWTYPE;
BEGIN
  v_stored := public.fm_idem_get('fm_create_request', p_idempotency_key);
  IF v_stored IS NOT NULL THEN RETURN v_stored; END IF;
  IF auth.uid() IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in to send a request.');
  END IF;
  IF public.fm_has_active_session(auth.uid()) THEN
    RETURN public.fm_err('ALREADY_IN_SESSION', 'You already have an active session.');
  END IF;
  IF p_platform IS DISTINCT FROM 'EFOOTBALL_ANDROID' THEN
    RETURN public.fm_err('PLATFORM_MISMATCH', 'This platform is not supported.');
  END IF;
  IF p_series_format NOT IN ('SINGLE', 'BO3', 'BO5')
     OR p_team_type NOT IN ('DREAM_TEAM', 'AUTHENTIC_TEAM') THEN
    RETURN public.fm_err('INVALID_STATE', 'Unsupported series format or team type.');
  END IF;
  IF NOT public.fm_rules_valid(p_rules) THEN
    RETURN public.fm_err('INVALID_STATE', 'Unsupported match rules.');
  END IF;
  IF p_ttl_minutes IS NULL OR p_ttl_minutes NOT BETWEEN 5 AND 30 THEN
    RETURN public.fm_err('INVALID_STATE', 'Request lifetime must be between 5 and 30 minutes.');
  END IF;

  INSERT INTO public.fm_requests
    (requester_id, platform, series_format, team_type, rules, region, language,
     status, expires_at)
  VALUES (auth.uid(), p_platform, p_series_format, p_team_type, p_rules,
          p_region, p_language, 'OPEN',
          now() + (p_ttl_minutes || ' minutes')::interval)
  RETURNING * INTO v_r;
  v_stored := public.fm_ok(jsonb_build_object('request', public.fm_request_json(v_r)));
  PERFORM public.fm_idem_put('fm_create_request', p_idempotency_key, v_stored);
  RETURN v_stored;
END $$;

CREATE OR REPLACE FUNCTION public.fm_list_requests(
    p_platform text, p_series_format text, p_team_type text,
    p_region text, p_language text, p_cursor text, p_limit integer)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_limit int;
  v_cur jsonb;
  v_rows public.fm_requests%ROWTYPE;
  v_items jsonb := '[]'::jsonb;
  v_count int := 0;
BEGIN
  IF auth.uid() IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in to view requests.');
  END IF;
  IF p_platform IS DISTINCT FROM 'EFOOTBALL_ANDROID' THEN
    RETURN public.fm_err('PLATFORM_MISMATCH', 'This platform is not supported.');
  END IF;
  IF p_series_format IS NOT NULL
     AND p_series_format NOT IN ('SINGLE', 'BO3', 'BO5') THEN
    RETURN public.fm_err('INVALID_STATE', 'Unsupported series format.');
  END IF;
  IF p_team_type IS NOT NULL
     AND p_team_type NOT IN ('DREAM_TEAM', 'AUTHENTIC_TEAM') THEN
    RETURN public.fm_err('INVALID_STATE', 'Unsupported team type.');
  END IF;
  v_limit := public.fm_clamp_limit(p_limit);
  IF p_cursor IS NOT NULL THEN
    v_cur := public.fm_cursor_decode(p_cursor);
    IF v_cur IS NULL THEN
      RETURN public.fm_err('INVALID_STATE', 'Invalid cursor. Please refresh.');
    END IF;
  END IF;
  UPDATE public.fm_requests SET status = 'EXPIRED', updated_at = now()
   WHERE status = 'OPEN' AND expires_at <= now();

  FOR v_rows IN
    SELECT * FROM public.fm_requests
     WHERE status = 'OPEN' AND requester_id <> auth.uid()
       AND platform = p_platform
       AND (p_series_format IS NULL OR series_format = p_series_format)
       AND (p_team_type IS NULL OR team_type = p_team_type)
       AND (p_region IS NULL OR region = p_region)
       AND (p_language IS NULL OR language = p_language)
       AND (v_cur IS NULL
            OR (created_at, request_id) < ((v_cur ->> 'k')::timestamptz, (v_cur ->> 'id')::uuid))
     ORDER BY created_at DESC, request_id DESC
     LIMIT v_limit + 1
  LOOP
    v_items := v_items || public.fm_request_json(v_rows);
    v_count := v_count + 1;
  END LOOP;
  IF v_count > v_limit THEN
    v_items := (SELECT jsonb_agg(x) FROM jsonb_array_elements(v_items) x
                ORDER BY x ->> 'created_at' DESC, x ->> 'request_id' DESC
                LIMIT v_limit);
    SELECT public.fm_cursor_encode((x ->> 'created_at')::timestamptz,
                                   (x ->> 'request_id')::uuid)
      INTO v_cur FROM jsonb_array_elements(v_items) x
     ORDER BY x ->> 'created_at' ASC, x ->> 'request_id' ASC LIMIT 1;
    RETURN public.fm_ok(jsonb_build_object('items', v_items, 'next_cursor', v_cur));
  END IF;
  RETURN public.fm_ok(jsonb_build_object('items', v_items, 'next_cursor', NULL));
END $$;

CREATE OR REPLACE FUNCTION public.fm_accept_request(
    p_request_id uuid, p_platform text, p_idempotency_key uuid)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_stored jsonb;
  v_r public.fm_requests%ROWTYPE;
  v_s public.fm_sessions%ROWTYPE;
  v_max_games integer;
  v_wins_needed integer;
BEGIN
  v_stored := public.fm_idem_get('fm_accept_request', p_idempotency_key);
  IF v_stored IS NOT NULL THEN RETURN v_stored; END IF;
  -- Unknown ids are ROOM_EXPIRED before any auth/visibility check (§5).
  v_r := public.fm_enforce_request_expiry(p_request_id);
  IF v_r IS NULL THEN
    RETURN public.fm_err('ROOM_EXPIRED', 'This request is no longer available.');
  END IF;
  IF auth.uid() IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in to accept a request.');
  END IF;
  IF v_r.status = 'ACCEPTED' THEN
    RETURN public.fm_err('REQUEST_TAKEN', 'This request was already accepted.');
  END IF;
  IF v_r.status <> 'OPEN' THEN
    RETURN public.fm_err('ROOM_EXPIRED', 'This request is no longer available.');
  END IF;
  IF p_platform IS DISTINCT FROM 'EFOOTBALL_ANDROID'
     OR v_r.platform <> p_platform THEN
    RETURN public.fm_err('PLATFORM_MISMATCH', 'This request is on an unsupported platform.');
  END IF;
  IF v_r.requester_id = auth.uid() THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'You cannot accept your own request.');
  END IF;
  IF public.fm_has_active_session(auth.uid()) THEN
    RETURN public.fm_err('ALREADY_IN_SESSION', 'You already have an active session.');
  END IF;
  IF public.fm_blocked(auth.uid(), v_r.requester_id) THEN
    RETURN public.fm_err('BLOCKED', 'This request is unavailable.');
  END IF;

  v_max_games := CASE v_r.series_format
                   WHEN 'SINGLE' THEN 1 WHEN 'BO3' THEN 3 ELSE 5 END;
  v_wins_needed := CASE v_r.series_format
                     WHEN 'SINGLE' THEN 1 WHEN 'BO3' THEN 2 ELSE 3 END;
  BEGIN
    UPDATE public.fm_requests SET status = 'ACCEPTED', updated_at = now()
     WHERE request_id = p_request_id;
    INSERT INTO public.fm_sessions
      (request_id, host_id, joiner_id, platform, series_format, team_type,
       rules, status, current_game_no, max_games, wins_needed, expires_at)
    VALUES (p_request_id, v_r.requester_id, auth.uid(), v_r.platform,
            v_r.series_format, v_r.team_type, v_r.rules, 'READY_CHECK',
            1, v_max_games, v_wins_needed, now() + interval '5 minutes')
    RETURNING * INTO v_s;
    INSERT INTO public.fm_series_games (session_id, game_no) VALUES (v_s.session_id, 1);
    INSERT INTO public.fm_game_attempts (session_id, game_no, attempt_no, status)
    VALUES (v_s.session_id, 1, 1, 'READY');
  EXCEPTION WHEN unique_violation THEN
    IF public.fm_has_active_session(auth.uid()) THEN
      RETURN public.fm_err('ALREADY_IN_SESSION', 'You already have an active session.');
    END IF;
    RETURN public.fm_err('REQUEST_TAKEN', 'This request was already accepted.');
  END;
  v_stored := public.fm_ok(jsonb_build_object(
    'session', public.fm_session_json_for(v_s, auth.uid())));
  PERFORM public.fm_idem_put('fm_accept_request', p_idempotency_key, v_stored);
  RETURN v_stored;
END $$;

CREATE OR REPLACE FUNCTION public.fm_cancel_request(
    p_request_id uuid, p_idempotency_key uuid)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_stored jsonb;
  v_r public.fm_requests%ROWTYPE;
BEGIN
  v_stored := public.fm_idem_get('fm_cancel_request', p_idempotency_key);
  IF v_stored IS NOT NULL THEN RETURN v_stored; END IF;
  IF auth.uid() IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in to cancel a request.');
  END IF;
  v_r := public.fm_enforce_request_expiry(p_request_id);
  IF v_r IS NULL OR v_r.status = 'EXPIRED' THEN
    RETURN public.fm_err('ROOM_EXPIRED', 'This request is no longer available.');
  END IF;
  IF v_r.requester_id <> auth.uid() THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Only the requester can cancel this request.');
  END IF;
  IF v_r.status <> 'OPEN' THEN
    RETURN public.fm_err('ROOM_EXPIRED', 'This request is no longer available.');
  END IF;
  UPDATE public.fm_requests SET status = 'CANCELED', updated_at = now()
   WHERE request_id = p_request_id RETURNING * INTO v_r;
  v_stored := public.fm_ok(jsonb_build_object('request', public.fm_request_json(v_r)));
  PERFORM public.fm_idem_put('fm_cancel_request', p_idempotency_key, v_stored);
  RETURN v_stored;
END $$;

-- ── Session, Play, and code exchange ───────────────────────────────────────
CREATE OR REPLACE FUNCTION public.fm_get_session(p_session_id uuid)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_s public.fm_sessions%ROWTYPE;
  v_a public.fm_game_attempts%ROWTYPE;
BEGIN
  IF auth.uid() IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in to view this session.');
  END IF;
  v_s := public.fm_enforce_session_expiry(p_session_id);
  IF v_s IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'This session is unavailable.');
  END IF;
  IF v_s.host_id <> auth.uid() AND v_s.joiner_id <> auth.uid() THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'This session is unavailable.');
  END IF;
  v_a := public.fm_current_attempt(p_session_id, v_s.current_game_no);
  RETURN public.fm_ok(jsonb_build_object(
    'session', public.fm_session_json_for(v_s, auth.uid()),
    'current_attempt', CASE WHEN v_a.id IS NULL THEN NULL
                            ELSE public.fm_attempt_json(v_a) END));
END $$;

CREATE OR REPLACE FUNCTION public.fm_set_ready(
    p_session_id uuid, p_ready boolean, p_idempotency_key uuid)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_stored jsonb;
  v_s public.fm_sessions%ROWTYPE;
  v_a public.fm_game_attempts%ROWTYPE;
  v_host_ready boolean;
  v_joiner_ready boolean;
BEGIN
  v_stored := public.fm_idem_get('fm_set_ready', p_idempotency_key);
  IF v_stored IS NOT NULL THEN RETURN v_stored; END IF;
  IF auth.uid() IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in to play.');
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
  -- Tap Play only marks the caller ready; both-ready advances once.
  -- In later states Play is a state-idempotent no-op (§6).
  IF v_s.status = 'READY_CHECK' THEN
    v_host_ready := CASE WHEN v_s.host_id = auth.uid() THEN coalesce(p_ready, false)
                         ELSE v_s.host_ready END;
    v_joiner_ready := CASE WHEN v_s.joiner_id = auth.uid() THEN coalesce(p_ready, false)
                           ELSE v_s.joiner_ready END;
    IF v_host_ready AND v_joiner_ready THEN
      UPDATE public.fm_sessions
         SET host_ready = true, joiner_ready = true,
             status = 'CODE_EXCHANGE',
             expires_at = now() + interval '15 minutes', updated_at = now()
       WHERE session_id = p_session_id RETURNING * INTO v_s;
    ELSE
      UPDATE public.fm_sessions
         SET host_ready = v_host_ready, joiner_ready = v_joiner_ready,
             updated_at = now()
       WHERE session_id = p_session_id RETURNING * INTO v_s;
    END IF;
  ELSIF v_s.status IN ('COMPLETED', 'CANCELED') THEN
    RETURN public.fm_err('INVALID_STATE', 'This session has ended.');
  END IF;
  v_a := public.fm_current_attempt(p_session_id, v_s.current_game_no);
  v_stored := public.fm_ok(jsonb_build_object(
    'session', public.fm_session_json_for(v_s, auth.uid()),
    'current_attempt', CASE WHEN v_a.id IS NULL THEN NULL
                            ELSE public.fm_attempt_json(v_a) END));
  PERFORM public.fm_idem_put('fm_set_ready', p_idempotency_key, v_stored);
  RETURN v_stored;
END $$;

CREATE OR REPLACE FUNCTION public.fm_set_join_method(
    p_session_id uuid, p_join_method text, p_idempotency_key uuid)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_stored jsonb;
  v_s public.fm_sessions%ROWTYPE;
  v_a public.fm_game_attempts%ROWTYPE;
BEGIN
  v_stored := public.fm_idem_get('fm_set_join_method', p_idempotency_key);
  IF v_stored IS NOT NULL THEN RETURN v_stored; END IF;
  IF auth.uid() IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in to join the room.');
  END IF;
  v_s := public.fm_enforce_session_expiry(p_session_id);
  IF v_s IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'This session is unavailable.');
  END IF;
  IF v_s.joiner_id <> auth.uid() THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Only the joiner chooses a join method.');
  END IF;
  IF v_s.status = 'EXPIRED' THEN
    RETURN public.fm_err('INVALID_STATE', 'This session has expired.');
  END IF;
  IF p_join_method NOT IN ('OVERLAY', 'MANUAL') THEN
    RETURN public.fm_err('INVALID_STATE', 'Unsupported join method.');
  END IF;
  IF v_s.status <> 'CODE_EXCHANGE' THEN
    RETURN public.fm_err('INVALID_STATE', 'The room is not in code exchange.');
  END IF;
  UPDATE public.fm_sessions SET join_method = p_join_method, updated_at = now()
   WHERE session_id = p_session_id RETURNING * INTO v_s;
  v_a := public.fm_current_attempt(p_session_id, v_s.current_game_no);
  v_stored := public.fm_ok(jsonb_build_object(
    'session', public.fm_session_json_for(v_s, auth.uid()),
    'current_attempt', CASE WHEN v_a.id IS NULL THEN NULL
                            ELSE public.fm_attempt_json(v_a) END));
  PERFORM public.fm_idem_put('fm_set_join_method', p_idempotency_key, v_stored);
  RETURN v_stored;
END $$;

CREATE OR REPLACE FUNCTION public.fm_set_game_code(
    p_session_id uuid, p_game_no integer, p_code text, p_password text,
    p_idempotency_key uuid)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_stored jsonb;
  v_s public.fm_sessions%ROWTYPE;
BEGIN
  v_stored := public.fm_idem_get('fm_set_game_code', p_idempotency_key);
  IF v_stored IS NOT NULL THEN RETURN v_stored; END IF;
  IF auth.uid() IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in to share a code.');
  END IF;
  v_s := public.fm_enforce_session_expiry(p_session_id);
  IF v_s IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'This session is unavailable.');
  END IF;
  IF v_s.host_id <> auth.uid() THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Only the host sets the room code.');
  END IF;
  IF v_s.status = 'EXPIRED' THEN
    RETURN public.fm_err('INVALID_STATE', 'This session has expired.');
  END IF;
  IF p_game_no IS NULL OR p_game_no <> v_s.current_game_no
     OR p_game_no < 1 OR p_game_no > v_s.max_games THEN
    RETURN public.fm_err('INVALID_GAME', 'This is not the current game.');
  END IF;
  -- Host may set/correct the code from READY_CHECK (pre-shared transfer)
  -- through CODE_EXCHANGE; never once the game has started.
  IF v_s.status NOT IN ('READY_CHECK', 'CODE_EXCHANGE') THEN
    RETURN public.fm_err('INVALID_STATE', 'The room is not in code exchange.');
  END IF;
  IF public.fm_code_error(p_code, p_password, false) IS NOT NULL THEN
    RETURN public.fm_err('INVALID_CODE', 'Room code must be eight digits.');
  END IF;
  INSERT INTO public.game_secrets (session_id, game_no, code, password, set_by)
  VALUES (p_session_id, p_game_no, p_code, p_password, auth.uid())
  ON CONFLICT (session_id, game_no) DO UPDATE
    SET code = EXCLUDED.code, password = EXCLUDED.password,
        set_by = EXCLUDED.set_by, updated_at = now();
  v_stored := public.fm_ok(jsonb_build_object(
    'session', public.fm_session_json_for(v_s, auth.uid())));
  PERFORM public.fm_idem_put('fm_set_game_code', p_idempotency_key, v_stored);
  RETURN v_stored;
END $$;

CREATE OR REPLACE FUNCTION public.fm_get_game_code(
    p_session_id uuid, p_game_no integer, p_reveal_attempt_id uuid)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_s public.fm_sessions%ROWTYPE;
  v_code text;
  v_password text;
  v_recent int;
  v_now timestamptz := now();
BEGIN
  IF auth.uid() IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in to view the code.');
  END IF;
  v_s := public.fm_enforce_session_expiry(p_session_id);
  IF v_s IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'This session is unavailable.');
  END IF;
  IF v_s.host_id <> auth.uid() AND v_s.joiner_id <> auth.uid() THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'This session is unavailable.');
  END IF;
  -- Terminal sessions never reveal a code, regardless of whether a
  -- secret row somehow still exists ('ABANDONED' is reserved for
  -- future terminal states and guarded here defensively).
  IF v_s.status IN ('CANCELED', 'COMPLETED', 'DISPUTED', 'ABANDONED', 'EXPIRED') THEN
    RETURN public.fm_err('INVALID_STATE', 'This session has ended.');
  END IF;
  IF p_game_no IS NULL OR p_game_no <> v_s.current_game_no
     OR p_game_no < 1 OR p_game_no > v_s.max_games THEN
    RETURN public.fm_err('INVALID_GAME', 'This is not the current game.');
  END IF;
  SELECT code, password INTO v_code, v_password
    FROM public.game_secrets
   WHERE session_id = p_session_id AND game_no = p_game_no;
  IF NOT FOUND THEN
    RETURN public.fm_err('CODE_NOT_SHARED', 'The host has not shared a code yet.');
  END IF;
  IF p_reveal_attempt_id IS NULL THEN
    RETURN public.fm_err('INVALID_STATE', 'A reveal attempt id is required.');
  END IF;
  -- Same attempt id for the same caller replays without a rate charge.
  IF EXISTS (SELECT 1 FROM public.fm_code_reveal_audits
              WHERE user_id = auth.uid() AND attempt_id = p_reveal_attempt_id) THEN
    RETURN public.fm_ok(jsonb_build_object(
      'session_id', p_session_id, 'game_no', p_game_no,
      'code', v_code, 'password', v_password,
      'revealed_at', v_now, 'expires_at', v_now + interval '30 seconds'));
  END IF;
  -- Server-owned reveal burst limit: 5 distinct attempts / 60s / game.
  SELECT count(*) INTO v_recent FROM public.fm_code_reveal_audits
   WHERE user_id = auth.uid() AND session_id = p_session_id
     AND game_no = p_game_no AND created_at > v_now - interval '60 seconds';
  IF v_recent >= 5 THEN
    RETURN public.fm_err_rate_limited(60);
  END IF;
  INSERT INTO public.fm_code_reveal_audits (attempt_id, user_id, session_id, game_no)
  VALUES (p_reveal_attempt_id, auth.uid(), p_session_id, p_game_no);
  RETURN public.fm_ok(jsonb_build_object(
    'session_id', p_session_id, 'game_no', p_game_no,
    'code', v_code, 'password', v_password,
    'revealed_at', v_now, 'expires_at', v_now + interval '30 seconds'));
END $$;

CREATE OR REPLACE FUNCTION public.fm_mark_in_room(
    p_session_id uuid, p_idempotency_key uuid)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_stored jsonb;
  v_s public.fm_sessions%ROWTYPE;
  v_a public.fm_game_attempts%ROWTYPE;
BEGIN
  v_stored := public.fm_idem_get('fm_mark_in_room', p_idempotency_key);
  IF v_stored IS NOT NULL THEN RETURN v_stored; END IF;
  IF auth.uid() IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in to join the room.');
  END IF;
  v_s := public.fm_enforce_session_expiry(p_session_id);
  IF v_s IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'This session is unavailable.');
  END IF;
  IF v_s.joiner_id <> auth.uid() THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Only the joiner marks in-room.');
  END IF;
  IF v_s.status = 'EXPIRED' THEN
    RETURN public.fm_err('INVALID_STATE', 'This session has expired.');
  END IF;
  IF v_s.status <> 'CODE_EXCHANGE' THEN
    RETURN public.fm_err('INVALID_STATE', 'The room is not in code exchange.');
  END IF;
  UPDATE public.fm_sessions SET joiner_in_room = true, updated_at = now()
   WHERE session_id = p_session_id RETURNING * INTO v_s;
  v_a := public.fm_current_attempt(p_session_id, v_s.current_game_no);
  v_stored := public.fm_ok(jsonb_build_object(
    'session', public.fm_session_json_for(v_s, auth.uid()),
    'current_attempt', CASE WHEN v_a.id IS NULL THEN NULL
                            ELSE public.fm_attempt_json(v_a) END));
  PERFORM public.fm_idem_put('fm_mark_in_room', p_idempotency_key, v_stored);
  RETURN v_stored;
END $$;

CREATE OR REPLACE FUNCTION public.fm_start_game(
    p_session_id uuid, p_game_no integer, p_idempotency_key uuid)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_stored jsonb;
  v_s public.fm_sessions%ROWTYPE;
  v_a public.fm_game_attempts%ROWTYPE;
BEGIN
  v_stored := public.fm_idem_get('fm_start_game', p_idempotency_key);
  IF v_stored IS NOT NULL THEN RETURN v_stored; END IF;
  IF auth.uid() IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in to start the game.');
  END IF;
  v_s := public.fm_enforce_session_expiry(p_session_id);
  IF v_s IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'This session is unavailable.');
  END IF;
  IF v_s.host_id <> auth.uid() THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Only the host starts the game.');
  END IF;
  IF v_s.status = 'EXPIRED' THEN
    RETURN public.fm_err('INVALID_STATE', 'This session has expired.');
  END IF;
  IF p_game_no IS NULL OR p_game_no <> v_s.current_game_no
     OR p_game_no < 1 OR p_game_no > v_s.max_games THEN
    RETURN public.fm_err('INVALID_GAME', 'This is not the current game.');
  END IF;
  IF v_s.status <> 'CODE_EXCHANGE' THEN
    RETURN public.fm_err('INVALID_STATE', 'The room is not ready to start.');
  END IF;
  IF NOT EXISTS (SELECT 1 FROM public.game_secrets
                  WHERE session_id = p_session_id AND game_no = p_game_no) THEN
    RETURN public.fm_err('CODE_NOT_SHARED', 'The host has not shared a code yet.');
  END IF;
  IF NOT v_s.joiner_in_room THEN
    RETURN public.fm_err('INVALID_STATE', 'The joiner has not entered the room.');
  END IF;
  v_a := public.fm_current_attempt(p_session_id, v_s.current_game_no);
  IF v_a.id IS NULL OR v_a.status <> 'READY' THEN
    RETURN public.fm_err('INVALID_STATE', 'The current game cannot start.');
  END IF;
  UPDATE public.fm_game_attempts SET status = 'IN_PROGRESS', updated_at = now()
   WHERE id = v_a.id RETURNING * INTO v_a;
  UPDATE public.fm_sessions
     SET status = 'IN_GAME', expires_at = now() + interval '15 minutes',
         updated_at = now()
   WHERE session_id = p_session_id RETURNING * INTO v_s;
  v_stored := public.fm_ok(jsonb_build_object(
    'session', public.fm_session_json_for(v_s, auth.uid()),
    'current_attempt', public.fm_attempt_json(v_a)));
  PERFORM public.fm_idem_put('fm_start_game', p_idempotency_key, v_stored);
  RETURN v_stored;
END $$;

CREATE OR REPLACE FUNCTION public.fm_send_in_game_reminder(
    p_session_id uuid, p_idempotency_key uuid)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_stored jsonb;
  v_s public.fm_sessions%ROWTYPE;
BEGIN
  v_stored := public.fm_idem_get('fm_send_in_game_reminder', p_idempotency_key);
  IF v_stored IS NOT NULL THEN RETURN v_stored; END IF;
  IF auth.uid() IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in to send a reminder.');
  END IF;
  v_s := public.fm_enforce_session_expiry(p_session_id);
  IF v_s IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'This session is unavailable.');
  END IF;
  IF v_s.host_id <> auth.uid() AND v_s.joiner_id <> auth.uid() THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'This session is unavailable.');
  END IF;
  IF v_s.status NOT IN ('IN_GAME', 'RESULT_PENDING') THEN
    RETURN public.fm_err('INVALID_STATE', 'A reminder is not available right now.');
  END IF;
  v_stored := public.fm_ok(jsonb_build_object('changed', true));
  PERFORM public.fm_idem_put('fm_send_in_game_reminder', p_idempotency_key, v_stored);
  RETURN v_stored;
END $$;

CREATE OR REPLACE FUNCTION public.fm_remove_participant(
    p_session_id uuid, p_user_id uuid, p_idempotency_key uuid)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_stored jsonb;
  v_s public.fm_sessions%ROWTYPE;
  v_a public.fm_game_attempts%ROWTYPE;
BEGIN
  v_stored := public.fm_idem_get('fm_remove_participant', p_idempotency_key);
  IF v_stored IS NOT NULL THEN RETURN v_stored; END IF;
  IF auth.uid() IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in to manage this session.');
  END IF;
  v_s := public.fm_enforce_session_expiry(p_session_id);
  IF v_s IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'This session is unavailable.');
  END IF;
  IF v_s.host_id <> auth.uid() OR p_user_id <> v_s.joiner_id THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Only the host can remove the joiner.');
  END IF;
  IF v_s.status = 'EXPIRED' THEN
    RETURN public.fm_err('INVALID_STATE', 'This session has expired.');
  END IF;
  IF v_s.status NOT IN ('READY_CHECK', 'CODE_EXCHANGE') THEN
    RETURN public.fm_err('INVALID_STATE', 'The joiner can no longer be removed.');
  END IF;
  v_a := public.fm_current_attempt(p_session_id, v_s.current_game_no);
  IF v_a.id IS NULL OR v_a.status <> 'READY'
     OR EXISTS (SELECT 1 FROM public.fm_code_reveal_audits
                 WHERE session_id = p_session_id) THEN
    RETURN public.fm_err('INVALID_STATE', 'The joiner can no longer be removed.');
  END IF;
  UPDATE public.fm_sessions
     SET status = 'CANCELED', expires_at = now(), updated_at = now()
   WHERE session_id = p_session_id;
  DELETE FROM public.game_secrets WHERE session_id = p_session_id;
  v_stored := public.fm_ok(jsonb_build_object('changed', true));
  PERFORM public.fm_idem_put('fm_remove_participant', p_idempotency_key, v_stored);
  RETURN v_stored;
END $$;

CREATE OR REPLACE FUNCTION public.fm_leave_session(
    p_session_id uuid, p_idempotency_key uuid)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_stored jsonb;
  v_s public.fm_sessions%ROWTYPE;
BEGIN
  v_stored := public.fm_idem_get('fm_leave_session', p_idempotency_key);
  IF v_stored IS NOT NULL THEN RETURN v_stored; END IF;
  IF auth.uid() IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in to leave this session.');
  END IF;
  v_s := public.fm_enforce_session_expiry(p_session_id);
  IF v_s IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'This session is unavailable.');
  END IF;
  IF v_s.host_id <> auth.uid() AND v_s.joiner_id <> auth.uid() THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'This session is unavailable.');
  END IF;
  IF v_s.status IN ('COMPLETED', 'CANCELED', 'EXPIRED') THEN
    RETURN public.fm_err('INVALID_STATE', 'This session has ended.');
  END IF;
  UPDATE public.fm_sessions
     SET status = 'CANCELED', expires_at = now(), updated_at = now()
   WHERE session_id = p_session_id;
  DELETE FROM public.game_secrets WHERE session_id = p_session_id;
  v_stored := public.fm_ok(jsonb_build_object('changed', true));
  PERFORM public.fm_idem_put('fm_leave_session', p_idempotency_key, v_stored);
  RETURN v_stored;
END $$;

CREATE OR REPLACE FUNCTION public.fm_close_session(
    p_session_id uuid, p_idempotency_key uuid)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_stored jsonb;
  v_s public.fm_sessions%ROWTYPE;
BEGIN
  v_stored := public.fm_idem_get('fm_close_session', p_idempotency_key);
  IF v_stored IS NOT NULL THEN RETURN v_stored; END IF;
  IF auth.uid() IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in to close this session.');
  END IF;
  v_s := public.fm_enforce_session_expiry(p_session_id);
  IF v_s IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'This session is unavailable.');
  END IF;
  IF v_s.host_id <> auth.uid() THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Only the host can close this session.');
  END IF;
  IF v_s.status IN ('COMPLETED', 'CANCELED', 'EXPIRED') THEN
    RETURN public.fm_err('INVALID_STATE', 'This session has ended.');
  END IF;
  UPDATE public.fm_sessions
     SET status = 'CANCELED', expires_at = now(), updated_at = now()
   WHERE session_id = p_session_id;
  DELETE FROM public.game_secrets WHERE session_id = p_session_id;
  v_stored := public.fm_ok(jsonb_build_object('changed', true));
  PERFORM public.fm_idem_put('fm_close_session', p_idempotency_key, v_stored);
  RETURN v_stored;
END $$;

-- ── Grants: no PUBLIC/anon EXECUTE; only client RPCs to authenticated ─────
DO $$
DECLARE
  r record;
  v_client text[] := ARRAY[
    'fm_list_rooms','fm_create_listing','fm_extend_listing','fm_close_listing',
    'fm_join_listing','fm_create_request','fm_list_requests','fm_accept_request',
    'fm_cancel_request','fm_get_session','fm_set_ready','fm_set_join_method',
    'fm_set_game_code','fm_get_game_code','fm_mark_in_room','fm_start_game',
    'fm_send_in_game_reminder','fm_remove_participant','fm_leave_session',
    'fm_close_session'];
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
END $$;
