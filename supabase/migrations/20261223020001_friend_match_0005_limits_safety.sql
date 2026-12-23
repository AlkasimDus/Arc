-- ARC-20 / ARC-21 (Agent 3): server-side rate limits, block/report enforcement,
-- push-token lifecycle tables, and the notification dedupe ledger.
-- Contract: docs/contracts/friend-match.md v1 (sections 1-5, 10).
--
-- ORDERING: runs after Agent 2's core schema/RPC migration
-- 20261223010004 (and after 20261222000000). It is strictly additive and
-- defensive: every object uses IF NOT EXISTS / ON CONFLICT DO NOTHING,
-- canonical-table writes are guarded on table/column existence and wrapped
-- in exception blocks (best-effort shadow writes), and no pre-existing
-- function body is edited in place -- Agent 2 RPCs are wrapped by rename
-- (see "Rate-limit wrappers" below) only when their exact contract
-- signatures already exist. The only fm_* functions defined outright by
-- this slice are the ones Agent 3 owns per contract section 4:
-- fm_block_user, fm_unblock_user, fm_report_user, fm_register_push_token,
-- fm_deactivate_push_token.
--
-- CANONICAL STORES (Agent 2's 0001 / baseline 001-004): public.blocks,
-- public.reports and public.push_tokens remain the canonical stores.
-- fm_block_user / fm_unblock_user write to public.blocks (guarded), and
-- fm_is_blocked_between / fm_blocked() consult public.blocks first, then
-- the Friend Match mirror public.fm_user_blocks. fm_report_user keeps
-- full-fidelity Friend Match reports in public.fm_reports and shadows
-- them into public.reports (category mapped onto the canonical reason
-- set; the exact Friend Match category is preserved as a note prefix).
-- fm_register_push_token / fm_deactivate_push_token likewise sync
-- public.push_tokens (platform 'android', PK (user_id, token)). The
-- fm_* mirrors exist so this slice still applies where 001-004 have not
-- run; they are never the sole copy when the canonical tables exist.
--
-- RATE-LIMIT WRAPPERS: fm_set_ready (tap_play), fm_get_game_code
-- (get_game_code), fm_submit_result (submit_result), fm_confirm_result
-- (confirm_result) and fm_dispute_result (dispute_result) are renamed
-- to *_impl and re-created as guard-first wrappers by the DO blocks at
-- the end of this migration, only if their exact section-4 signatures
-- already exist. fm_join_listing / fm_accept_request get the same
-- treatment for blocked-pair rejection (generic BLOCKED). Until Agent
-- 2's functions land the DO blocks are inert no-ops.
--
-- NOT APPLIED TO LIVE PRODUCTION. Apply and verify in a non-production
-- environment first. No secrets or service-role keys belong in this file.
--
-- Privacy invariants: block/report/push tables have RLS enabled with no
-- client policies and no client table grants. Only SECURITY DEFINER
-- functions (owned by the migration role) touch them. Push tokens are never
-- echoed by fm_register_push_token and never leave the server except via
-- the friend-match-notifications dispatcher (verify_jwt = true).
-- Blocking a user cancels in-flight sessions between the pair and
-- deletes their public.game_secrets rows so canceled codes can never
-- be revealed.

BEGIN;

-- ---------------------------------------------------------------------------
-- Envelope helpers (contract section 1). fm_err omits retry_after_seconds
-- for every code except RATE_LIMITED.
-- ---------------------------------------------------------------------------

CREATE OR REPLACE FUNCTION public.fm_ok(p_data jsonb)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
BEGIN
  RETURN jsonb_build_object('ok', true, 'data', p_data);
END;
$$;

CREATE OR REPLACE FUNCTION public.fm_err(
  p_code text,
  p_message text,
  p_retry_after_seconds integer DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
BEGIN
  IF p_code = 'RATE_LIMITED' THEN
    RETURN jsonb_build_object(
      'ok', false,
      'error', jsonb_build_object(
        'code', p_code,
        'message', p_message,
        'retryable', true,
        'retry_after_seconds', COALESCE(p_retry_after_seconds, 60)
      )
    );
  END IF;
  RETURN jsonb_build_object(
    'ok', false,
    'error', jsonb_build_object(
      'code', p_code,
      'message', p_message,
      'retryable', false
    )
  );
END;
$$;

-- ---------------------------------------------------------------------------
-- Rate-limit configuration + transactional guard (contract section 10).
-- Limits are server-owned; clients cannot choose or override them. The
-- guard serializes per (user, action, scope) with an advisory transaction
-- lock so concurrent bursts cannot race past the cap.
-- ---------------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS public.fm_rate_limits (
  action text PRIMARY KEY,
  rpc_name text NOT NULL,
  -- 'user' counts per caller; 'user_session' / 'user_target' count per
  -- caller + scope_id (session id or target user id).
  scope text NOT NULL DEFAULT 'user'
    CHECK (scope IN ('user', 'user_session', 'user_target')),
  max_requests integer NOT NULL CHECK (max_requests > 0),
  window_seconds integer NOT NULL CHECK (window_seconds > 0)
);

INSERT INTO public.fm_rate_limits (action, rpc_name, scope, max_requests, window_seconds) VALUES
  ('tap_play',          'fm_set_ready',       'user_session', 10, 60),
  ('get_game_code',     'fm_get_game_code',   'user_session', 10, 60),
  ('report_user',       'fm_report_user',     'user',          5, 60),
  ('confirm_result',    'fm_confirm_result',  'user_session', 10, 60),
  ('dispute_result',    'fm_dispute_result',  'user_session',  5, 60),
  ('submit_result',     'fm_submit_result',   'user_session', 10, 60),
  ('block_user',        'fm_block_user',      'user',         10, 60),
  ('register_push_token', 'fm_register_push_token', 'user',  10, 60),
  ('friend_request',    'fm_send_friend_request', 'user',     10, 60)
ON CONFLICT (action) DO NOTHING;

CREATE TABLE IF NOT EXISTS public.fm_rate_limit_events (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  user_id uuid NOT NULL,
  action text NOT NULL,
  scope_id uuid,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS fm_rate_limit_events_lookup_idx
  ON public.fm_rate_limit_events (user_id, action, scope_id, created_at DESC);

-- Returns NULL when the call is allowed (and records the event), or a
-- RATE_LIMITED error envelope when the window is exhausted. Unconfigured
-- actions are allowed without recording (all ARC-20 actions are seeded
-- above). Never grant this to authenticated: p_user is caller-supplied.
CREATE OR REPLACE FUNCTION public.fm_rate_limit_guard(
  p_user uuid,
  p_action text,
  p_scope_id uuid DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_cfg record;
  v_count integer;
  v_oldest timestamptz;
  v_retry_after integer;
  v_scope_id uuid;
BEGIN
  IF p_user IS NULL OR p_action IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in required.');
  END IF;

  SELECT action, scope, max_requests, window_seconds
    INTO v_cfg
    FROM public.fm_rate_limits
   WHERE action = p_action;

  IF NOT FOUND THEN
    RETURN NULL;
  END IF;

  -- Serialize concurrent calls for the same (user, action, scope) so two
  -- parallel bursts cannot both count below the cap.
  PERFORM pg_advisory_xact_lock(
    hashtextextended(p_user::text || '|' || p_action || '|' || COALESCE(p_scope_id::text, ''), 42));

  IF v_cfg.scope = 'user' THEN
    v_scope_id := NULL;
    SELECT count(*), min(created_at)
      INTO v_count, v_oldest
      FROM public.fm_rate_limit_events
     WHERE user_id = p_user
       AND action = p_action
       AND scope_id IS NULL
       AND created_at > now() - make_interval(secs => v_cfg.window_seconds);
  ELSIF p_scope_id IS NOT NULL THEN
    v_scope_id := p_scope_id;
    SELECT count(*), min(created_at)
      INTO v_count, v_oldest
      FROM public.fm_rate_limit_events
     WHERE user_id = p_user
       AND action = p_action
       AND scope_id = p_scope_id
       AND created_at > now() - make_interval(secs => v_cfg.window_seconds);
  ELSE
    -- Scoped action called without a scope: fail safe, count all of the
    -- caller's events for this action in the window.
    v_scope_id := NULL;
    SELECT count(*), min(created_at)
      INTO v_count, v_oldest
      FROM public.fm_rate_limit_events
     WHERE user_id = p_user
       AND action = p_action
       AND created_at > now() - make_interval(secs => v_cfg.window_seconds);
  END IF;

  IF v_count >= v_cfg.max_requests THEN
    IF v_oldest IS NOT NULL THEN
      v_retry_after := GREATEST(1, CEIL(EXTRACT(EPOCH FROM (v_oldest + make_interval(secs => v_cfg.window_seconds) - now())))::integer);
    ELSE
      v_retry_after := v_cfg.window_seconds;
    END IF;
    RETURN public.fm_err('RATE_LIMITED', 'Too many attempts. Try again later.', v_retry_after);
  END IF;

  INSERT INTO public.fm_rate_limit_events (user_id, action, scope_id)
  VALUES (p_user, p_action, v_scope_id);

  RETURN NULL;
END;
$$;

-- Retention helper for the event log (dispatcher / scheduled job only).
CREATE OR REPLACE FUNCTION public.fm_prune_rate_limit_events()
RETURNS integer
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_deleted integer;
BEGIN
  DELETE FROM public.fm_rate_limit_events
   WHERE created_at < now() - interval '7 days';
  GET DIAGNOSTICS v_deleted = ROW_COUNT;
  RETURN v_deleted;
END;
$$;

-- Audit table for distinct fm_get_game_code reveal attempts (contract
-- section 4: every distinct p_reveal_attempt_id is audited/rate-limited;
-- a repeated id is idempotent for the same caller). The fm_get_game_code
-- wrapper checks this table for replays; the impl inserts here.
CREATE TABLE IF NOT EXISTS public.fm_code_reveal_audits (
  user_id uuid NOT NULL,
  session_id uuid NOT NULL,
  game_no smallint NOT NULL,
  attempt_id uuid NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, attempt_id)
);

CREATE INDEX IF NOT EXISTS fm_code_reveal_audits_session_idx
  ON public.fm_code_reveal_audits (session_id, game_no, created_at DESC);

-- ---------------------------------------------------------------------------
-- Blocks (contract sections 4-5). Bidirectional: a block in either
-- direction hides the pair from discovery/matching and returns BLOCKED.
-- ---------------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS public.fm_user_blocks (
  blocker_id uuid NOT NULL,
  blocked_id uuid NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (blocker_id, blocked_id),
  CHECK (blocker_id <> blocked_id)
);

CREATE INDEX IF NOT EXISTS fm_user_blocks_blocked_idx
  ON public.fm_user_blocks (blocked_id);

CREATE OR REPLACE FUNCTION public.fm_is_blocked_between(p_a uuid, p_b uuid)
RETURNS boolean
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_blocked boolean;
BEGIN
  IF p_a IS NULL OR p_b IS NULL OR p_a = p_b THEN
    RETURN false;
  END IF;
  -- Canonical store first (Agent 2's 0001): public.blocks. Dynamic SQL
  -- so this function still creates when 001-004 have not run. The
  -- fm_user_blocks mirror below covers that case and any shadow miss.
  IF to_regclass('public.blocks') IS NOT NULL
     AND EXISTS (SELECT 1 FROM information_schema.columns
                  WHERE table_schema = 'public' AND table_name = 'blocks'
                    AND column_name = 'blocker_id')
     AND EXISTS (SELECT 1 FROM information_schema.columns
                  WHERE table_schema = 'public' AND table_name = 'blocks'
                    AND column_name = 'blocked_id') THEN
    EXECUTE 'SELECT EXISTS(SELECT 1 FROM public.blocks
              WHERE (blocker_id = $1 AND blocked_id = $2)
                 OR (blocker_id = $2 AND blocked_id = $1))'
      INTO v_blocked USING p_a, p_b;
    IF v_blocked THEN
      RETURN true;
    END IF;
  END IF;
  RETURN EXISTS (
    SELECT 1 FROM public.fm_user_blocks
     WHERE (blocker_id = p_a AND blocked_id = p_b)
        OR (blocker_id = p_b AND blocked_id = p_a)
  );
END;
$$;

-- Canonical alias used by discovery/join paths (Agent 2's 0001 naming).
-- Service-role only: probing arbitrary pairs would leak block state.
CREATE OR REPLACE FUNCTION public.fm_blocked(p_a uuid, p_b uuid)
RETURNS boolean
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
BEGIN
  RETURN public.fm_is_blocked_between(p_a, p_b);
END;
$$;

-- Returns the generic BLOCKED error envelope when the pair is blocked in
-- either direction, else NULL. Never reveals which side blocked.
CREATE OR REPLACE FUNCTION public.fm_assert_not_blocked(p_caller uuid, p_other uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
BEGIN
  IF public.fm_is_blocked_between(p_caller, p_other) THEN
    RETURN public.fm_err('BLOCKED', 'This match is unavailable.');
  END IF;
  RETURN NULL;
END;
$$;

-- Idempotency store for Agent 3's own RPCs only (contract section 1).
-- Agent 2 keeps its own store for its RPCs; this table never holds
-- results for fm_* functions defined elsewhere. Only successful results
-- are stored, so a rate-limited or invalid call can be retried with the
-- same key after the condition clears.
CREATE TABLE IF NOT EXISTS public.fm_safety_idempotency (
  user_id uuid NOT NULL,
  rpc_name text NOT NULL,
  idempotency_key uuid NOT NULL,
  result jsonb NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, rpc_name, idempotency_key)
);

CREATE OR REPLACE FUNCTION public.fm_block_user(
  p_user_id uuid,
  p_idempotency_key uuid
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_caller uuid := auth.uid();
  v_stored jsonb;
  v_guard jsonb;
  v_result jsonb;
  v_canceled uuid[];
BEGIN
  IF v_caller IS NULL OR p_idempotency_key IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in required.');
  END IF;

  SELECT result INTO v_stored
    FROM public.fm_safety_idempotency
   WHERE user_id = v_caller AND rpc_name = 'fm_block_user'
     AND idempotency_key = p_idempotency_key;
  IF FOUND THEN
    RETURN v_stored;
  END IF;

  IF p_user_id IS NULL THEN
    RETURN public.fm_err('INVALID_STATE', 'Choose a player to block.');
  END IF;
  IF p_user_id = v_caller THEN
    RETURN public.fm_err('INVALID_STATE', 'You cannot block yourself.');
  END IF;

  v_guard := public.fm_rate_limit_guard(v_caller, 'block_user');
  IF v_guard IS NOT NULL THEN
    RETURN v_guard;
  END IF;

  -- Canonical store (Agent 2's 0001). Best-effort: an FK miss against
  -- profiles must not fail the block; the fm_user_blocks mirror below
  -- still records it. Dynamic SQL so this creates before 001-004 run.
  BEGIN
    IF to_regclass('public.blocks') IS NOT NULL
       AND EXISTS (SELECT 1 FROM information_schema.columns
                    WHERE table_schema = 'public' AND table_name = 'blocks'
                      AND column_name = 'blocker_id')
       AND EXISTS (SELECT 1 FROM information_schema.columns
                    WHERE table_schema = 'public' AND table_name = 'blocks'
                      AND column_name = 'blocked_id') THEN
      EXECUTE 'INSERT INTO public.blocks (blocker_id, blocked_id) VALUES ($1, $2)
               ON CONFLICT (blocker_id, blocked_id) DO NOTHING'
        USING v_caller, p_user_id;
    END IF;
  EXCEPTION WHEN OTHERS THEN
    NULL;
  END;

  INSERT INTO public.fm_user_blocks (blocker_id, blocked_id)
  VALUES (v_caller, p_user_id)
  ON CONFLICT (blocker_id, blocked_id) DO NOTHING;

  -- Cancellation: end any in-flight session between the pair (both
  -- directions) and delete its game_secrets rows, so a canceled
  -- session's codes can never be revealed. Guarded on the Agent 2
  -- fm_sessions shape observed in supabase/tests (host_id / joiner_id /
  -- status); a no-op until that table lands. Open listings/requests
  -- are hidden, not closed, via fm_is_blocked_between in discovery
  -- paths.
  IF to_regclass('public.fm_sessions') IS NOT NULL
     AND EXISTS (SELECT 1 FROM information_schema.columns
                  WHERE table_schema = 'public' AND table_name = 'fm_sessions'
                    AND column_name = 'host_id')
     AND EXISTS (SELECT 1 FROM information_schema.columns
                  WHERE table_schema = 'public' AND table_name = 'fm_sessions'
                    AND column_name = 'joiner_id')
     AND EXISTS (SELECT 1 FROM information_schema.columns
                  WHERE table_schema = 'public' AND table_name = 'fm_sessions'
                    AND column_name = 'status')
     AND EXISTS (SELECT 1 FROM information_schema.columns
                  WHERE table_schema = 'public' AND table_name = 'fm_sessions'
                    AND column_name = 'session_id') THEN
    EXECUTE 'SELECT array_agg(session_id) FROM public.fm_sessions
              WHERE ((host_id = $1 AND joiner_id = $2)
                  OR (host_id = $2 AND joiner_id = $1))
                AND status NOT IN (''COMPLETED'', ''CANCELED'', ''EXPIRED'')'
      INTO v_canceled USING v_caller, p_user_id;
    IF v_canceled IS NOT NULL THEN
      EXECUTE 'UPDATE public.fm_sessions SET status = ''CANCELED''
                WHERE session_id = ANY($1)' USING v_canceled;
      IF to_regclass('public.game_secrets') IS NOT NULL
         AND EXISTS (SELECT 1 FROM information_schema.columns
                      WHERE table_schema = 'public' AND table_name = 'game_secrets'
                        AND column_name = 'session_id') THEN
        EXECUTE 'DELETE FROM public.game_secrets WHERE session_id = ANY($1)'
          USING v_canceled;
      END IF;
    END IF;
  END IF;

  v_result := public.fm_ok(jsonb_build_object('changed', true));
  INSERT INTO public.fm_safety_idempotency (user_id, rpc_name, idempotency_key, result)
  VALUES (v_caller, 'fm_block_user', p_idempotency_key, v_result)
  ON CONFLICT DO NOTHING;
  RETURN v_result;
END;
$$;

CREATE OR REPLACE FUNCTION public.fm_unblock_user(
  p_user_id uuid,
  p_idempotency_key uuid
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_caller uuid := auth.uid();
  v_stored jsonb;
  v_guard jsonb;
  v_result jsonb;
BEGIN
  IF v_caller IS NULL OR p_idempotency_key IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in required.');
  END IF;

  SELECT result INTO v_stored
    FROM public.fm_safety_idempotency
   WHERE user_id = v_caller AND rpc_name = 'fm_unblock_user'
     AND idempotency_key = p_idempotency_key;
  IF FOUND THEN
    RETURN v_stored;
  END IF;

  IF p_user_id IS NULL THEN
    RETURN public.fm_err('INVALID_STATE', 'Choose a player to unblock.');
  END IF;

  v_guard := public.fm_rate_limit_guard(v_caller, 'block_user');
  IF v_guard IS NOT NULL THEN
    RETURN v_guard;
  END IF;

  BEGIN
    IF to_regclass('public.blocks') IS NOT NULL
       AND EXISTS (SELECT 1 FROM information_schema.columns
                    WHERE table_schema = 'public' AND table_name = 'blocks'
                      AND column_name = 'blocker_id')
       AND EXISTS (SELECT 1 FROM information_schema.columns
                    WHERE table_schema = 'public' AND table_name = 'blocks'
                      AND column_name = 'blocked_id') THEN
      EXECUTE 'DELETE FROM public.blocks WHERE blocker_id = $1 AND blocked_id = $2'
        USING v_caller, p_user_id;
    END IF;
  EXCEPTION WHEN OTHERS THEN
    NULL;
  END;

  DELETE FROM public.fm_user_blocks
   WHERE blocker_id = v_caller AND blocked_id = p_user_id;

  v_result := public.fm_ok(jsonb_build_object('changed', true));
  INSERT INTO public.fm_safety_idempotency (user_id, rpc_name, idempotency_key, result)
  VALUES (v_caller, 'fm_unblock_user', p_idempotency_key, v_result)
  ON CONFLICT DO NOTHING;
  RETURN v_result;
END;
$$;

-- ---------------------------------------------------------------------------
-- Reports (contract sections 4-5). Private moderation queue for human
-- review. Report volume alone never suspends an account; the only
-- automatic effect is the per-reporter abuse cooldown (RATE_LIMITED).
-- ---------------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS public.fm_reports (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  reporter_id uuid NOT NULL,
  reported_id uuid NOT NULL,
  category text NOT NULL
    CHECK (category IN ('FAKE_CODE', 'FAKE_RESULT', 'HARASSMENT', 'SPAM', 'OTHER')),
  session_id uuid,
  detail text CHECK (detail IS NULL OR (char_length(detail) BETWEEN 1 AND 500)),
  status text NOT NULL DEFAULT 'PENDING'
    CHECK (status IN ('PENDING', 'UNDER_REVIEW', 'RESOLVED', 'DISMISSED')),
  created_at timestamptz NOT NULL DEFAULT now(),
  resolved_at timestamptz,
  CHECK (reporter_id <> reported_id)
);

CREATE INDEX IF NOT EXISTS fm_reports_reported_idx
  ON public.fm_reports (reported_id, created_at DESC);
CREATE INDEX IF NOT EXISTS fm_reports_status_idx
  ON public.fm_reports (status, created_at);

CREATE OR REPLACE FUNCTION public.fm_report_user(
  p_user_id uuid,
  p_category text,
  p_session_id uuid,
  p_detail text,
  p_idempotency_key uuid
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_caller uuid := auth.uid();
  v_stored jsonb;
  v_guard jsonb;
  v_result jsonb;
BEGIN
  IF v_caller IS NULL OR p_idempotency_key IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in required.');
  END IF;

  SELECT result INTO v_stored
    FROM public.fm_safety_idempotency
   WHERE user_id = v_caller AND rpc_name = 'fm_report_user'
     AND idempotency_key = p_idempotency_key;
  IF FOUND THEN
    RETURN v_stored;
  END IF;

  IF p_category IS NULL OR p_category NOT IN
       ('FAKE_CODE', 'FAKE_RESULT', 'HARASSMENT', 'SPAM', 'OTHER') THEN
    RETURN public.fm_err('INVALID_STATE', 'Choose a valid report category.');
  END IF;
  IF p_user_id IS NULL OR p_user_id = v_caller THEN
    RETURN public.fm_err('INVALID_STATE', 'Choose a player to report.');
  END IF;
  IF p_detail IS NOT NULL AND (char_length(btrim(p_detail)) = 0 OR char_length(p_detail) > 500) THEN
    RETURN public.fm_err('INVALID_STATE', 'Report detail is too long.');
  END IF;

  -- When the Agent 2 session table exists, a session-scoped report must
  -- name a real session the caller took part in; unknown ids use the
  -- generic error so they never enumerate sessions. Until then, the
  -- session_id is recorded as moderation context only.
  IF p_session_id IS NOT NULL
     AND to_regclass('public.fm_sessions') IS NOT NULL
     AND EXISTS (SELECT 1 FROM information_schema.columns
                  WHERE table_schema = 'public' AND table_name = 'fm_sessions'
                    AND column_name = 'session_id')
     AND EXISTS (SELECT 1 FROM information_schema.columns
                  WHERE table_schema = 'public' AND table_name = 'fm_sessions'
                    AND column_name = 'host_id')
     AND EXISTS (SELECT 1 FROM information_schema.columns
                  WHERE table_schema = 'public' AND table_name = 'fm_sessions'
                    AND column_name = 'joiner_id') THEN
    IF NOT EXISTS (
      SELECT 1 FROM public.fm_sessions
       WHERE session_id = p_session_id
         AND (host_id = v_caller OR joiner_id = v_caller)
    ) THEN
      RETURN public.fm_err('NOT_PARTICIPANT', 'That match is unavailable.');
    END IF;
  END IF;

  v_guard := public.fm_rate_limit_guard(v_caller, 'report_user');
  IF v_guard IS NOT NULL THEN
    RETURN v_guard;
  END IF;

  -- Abuse cooldown: the same report (same reporter, target and category)
  -- again within a minute is rate-limited, not silently deduplicated.
  IF EXISTS (
    SELECT 1 FROM public.fm_reports
     WHERE reporter_id = v_caller
       AND reported_id = p_user_id
       AND category = p_category
       AND created_at > now() - interval '60 seconds'
  ) THEN
    RETURN public.fm_err('RATE_LIMITED', 'Too many reports. Try again later.', 60);
  END IF;

  INSERT INTO public.fm_reports (reporter_id, reported_id, category, session_id, detail)
  VALUES (v_caller, p_user_id, p_category, p_session_id, p_detail);

  -- Canonical shadow (Agent 2's 0001): public.reports has no FAKE_CODE /
  -- FAKE_RESULT reason, so those map to 'other' and the exact Friend
  -- Match category is preserved as a note prefix. Best-effort only:
  -- an FK miss against profiles must not lose the fm_reports row.
  BEGIN
    IF to_regclass('public.reports') IS NOT NULL
       AND EXISTS (SELECT 1 FROM information_schema.columns
                    WHERE table_schema = 'public' AND table_name = 'reports'
                      AND column_name = 'reporter_id')
       AND EXISTS (SELECT 1 FROM information_schema.columns
                    WHERE table_schema = 'public' AND table_name = 'reports'
                      AND column_name = 'reported_id')
       AND EXISTS (SELECT 1 FROM information_schema.columns
                    WHERE table_schema = 'public' AND table_name = 'reports'
                      AND column_name = 'reason')
       AND EXISTS (SELECT 1 FROM information_schema.columns
                    WHERE table_schema = 'public' AND table_name = 'reports'
                      AND column_name = 'context_type') THEN
      EXECUTE 'INSERT INTO public.reports
                 (reporter_id, reported_id, reason, note, context_type, context_id, status)
               VALUES ($1, $2, $3, $4, ''user'', $5, ''open'')
               ON CONFLICT (id) DO NOTHING'
        USING v_caller, p_user_id,
              CASE p_category
                WHEN 'HARASSMENT' THEN 'harassment'
                WHEN 'SPAM' THEN 'spam'
                ELSE 'other'
              END,
              left('[' || p_category || '] ' || COALESCE(p_detail, ''), 500),
              p_session_id;
    END IF;
  EXCEPTION WHEN OTHERS THEN
    NULL;
  END;

  v_result := public.fm_ok(jsonb_build_object('changed', true));
  INSERT INTO public.fm_safety_idempotency (user_id, rpc_name, idempotency_key, result)
  VALUES (v_caller, 'fm_report_user', p_idempotency_key, v_result)
  ON CONFLICT DO NOTHING;
  RETURN v_result;
END;
$$;

-- ---------------------------------------------------------------------------
-- Push-token lifecycle (contract sections 4, 10). Tokens are private
-- device data: rotated on re-registration, deactivated on logout
-- (fm_deactivate_push_token), and deactivated by the dispatcher on
-- provider invalid-token responses. fm_register_push_token never echoes
-- the token.
-- ---------------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS public.fm_push_tokens (
  user_id uuid NOT NULL,
  device_id uuid NOT NULL,
  token text NOT NULL CHECK (char_length(token) BETWEEN 10 AND 4096),
  platform text NOT NULL DEFAULT 'ANDROID' CHECK (platform = 'ANDROID'),
  is_active boolean NOT NULL DEFAULT true,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  deactivated_at timestamptz,
  PRIMARY KEY (user_id, device_id)
);

-- Uniqueness applies to ACTIVE tokens only: deactivation (rotation,
-- logout, provider invalid-token cleanup) keeps the historical row, so a
-- plain UNIQUE(token) would block the token's next registration.
CREATE UNIQUE INDEX IF NOT EXISTS fm_push_tokens_active_token_key
  ON public.fm_push_tokens (token) WHERE is_active;
CREATE INDEX IF NOT EXISTS fm_push_tokens_user_active_idx
  ON public.fm_push_tokens (user_id) WHERE is_active;

CREATE OR REPLACE FUNCTION public.fm_register_push_token(
  p_device_id uuid,
  p_token text,
  p_platform text,
  p_idempotency_key uuid
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_caller uuid := auth.uid();
  v_stored jsonb;
  v_guard jsonb;
  v_result jsonb;
  v_old_token text;
BEGIN
  IF v_caller IS NULL OR p_idempotency_key IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in required.');
  END IF;

  SELECT result INTO v_stored
    FROM public.fm_safety_idempotency
   WHERE user_id = v_caller AND rpc_name = 'fm_register_push_token'
     AND idempotency_key = p_idempotency_key;
  IF FOUND THEN
    RETURN v_stored;
  END IF;

  IF p_device_id IS NULL THEN
    RETURN public.fm_err('INVALID_STATE', 'Choose a device to register.');
  END IF;
  IF p_platform IS DISTINCT FROM 'ANDROID' THEN
    RETURN public.fm_err('INVALID_STATE', 'Unsupported push platform.');
  END IF;
  IF p_token IS NULL OR char_length(p_token) < 10 OR char_length(p_token) > 4096 THEN
    RETURN public.fm_err('INVALID_STATE', 'Invalid device token.');
  END IF;

  v_guard := public.fm_rate_limit_guard(v_caller, 'register_push_token');
  IF v_guard IS NOT NULL THEN
    RETURN v_guard;
  END IF;

  SELECT token INTO v_old_token
    FROM public.fm_push_tokens
   WHERE user_id = v_caller AND device_id = p_device_id;

  -- Rotation / transfer: the same token must never stay active for a
  -- different owner or a different device of the same owner.
  UPDATE public.fm_push_tokens
     SET is_active = false,
         deactivated_at = COALESCE(deactivated_at, now()),
         updated_at = now()
   WHERE token = p_token
     AND (user_id <> v_caller OR device_id <> p_device_id);

  INSERT INTO public.fm_push_tokens (user_id, device_id, token, platform, is_active, updated_at, deactivated_at)
  VALUES (v_caller, p_device_id, p_token, 'ANDROID', true, now(), NULL)
  ON CONFLICT (user_id, device_id) DO UPDATE
    SET token = EXCLUDED.token,
        platform = 'ANDROID',
        is_active = true,
        updated_at = now(),
        deactivated_at = NULL;

  -- Canonical sync (Agent 2's 0001): public.push_tokens (user_id, token)
  -- has no device_id / is_active, so rotation deletes this device's
  -- previous token row and inserts the new one. The token is purged
  -- from every other user first so a token transferred between accounts
  -- never stays live under the previous owner. Sync errors are NOT
  -- swallowed: a canonical-store failure aborts the registration so the
  -- shadow and canonical stores cannot silently diverge.
  IF to_regclass('public.push_tokens') IS NOT NULL
     AND EXISTS (SELECT 1 FROM information_schema.columns
                  WHERE table_schema = 'public' AND table_name = 'push_tokens'
                    AND column_name = 'user_id')
     AND EXISTS (SELECT 1 FROM information_schema.columns
                  WHERE table_schema = 'public' AND table_name = 'push_tokens'
                    AND column_name = 'token')
     AND EXISTS (SELECT 1 FROM information_schema.columns
                  WHERE table_schema = 'public' AND table_name = 'push_tokens'
                    AND column_name = 'platform') THEN
    EXECUTE 'DELETE FROM public.push_tokens WHERE token = $1 AND user_id <> $2'
      USING p_token, v_caller;
    IF v_old_token IS NOT NULL AND v_old_token <> p_token THEN
      EXECUTE 'DELETE FROM public.push_tokens WHERE user_id = $1 AND token = $2'
        USING v_caller, v_old_token;
    END IF;
    EXECUTE 'INSERT INTO public.push_tokens (user_id, token, platform) VALUES ($1, $2, ''android'')
             ON CONFLICT (user_id, token) DO NOTHING'
      USING v_caller, p_token;
  END IF;

  v_result := public.fm_ok(jsonb_build_object('changed', true));
  INSERT INTO public.fm_safety_idempotency (user_id, rpc_name, idempotency_key, result)
  VALUES (v_caller, 'fm_register_push_token', p_idempotency_key, v_result)
  ON CONFLICT DO NOTHING;
  RETURN v_result;
END;
$$;

CREATE OR REPLACE FUNCTION public.fm_deactivate_push_token(
  p_device_id uuid,
  p_idempotency_key uuid
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_caller uuid := auth.uid();
  v_stored jsonb;
  v_result jsonb;
BEGIN
  IF v_caller IS NULL OR p_idempotency_key IS NULL THEN
    RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in required.');
  END IF;

  SELECT result INTO v_stored
    FROM public.fm_safety_idempotency
   WHERE user_id = v_caller AND rpc_name = 'fm_deactivate_push_token'
     AND idempotency_key = p_idempotency_key;
  IF FOUND THEN
    RETURN v_stored;
  END IF;

  IF p_device_id IS NULL THEN
    RETURN public.fm_err('INVALID_STATE', 'Choose a device to deactivate.');
  END IF;

  -- Owner-only and intentionally idempotent: an absent or already
  -- inactive device returns the same receipt, so logout cleanup never
  -- enumerates devices.
  UPDATE public.fm_push_tokens
     SET is_active = false,
         deactivated_at = COALESCE(deactivated_at, now()),
         updated_at = now()
   WHERE user_id = v_caller AND device_id = p_device_id;

  -- Canonical sync (Agent 2's 0001): drop this device's token row from
  -- public.push_tokens. Sync errors are NOT swallowed: a canonical-store
  -- failure aborts the deactivation so the shadow and canonical stores
  -- cannot silently diverge.
  IF to_regclass('public.push_tokens') IS NOT NULL
     AND EXISTS (SELECT 1 FROM information_schema.columns
                  WHERE table_schema = 'public' AND table_name = 'push_tokens'
                    AND column_name = 'user_id')
     AND EXISTS (SELECT 1 FROM information_schema.columns
                  WHERE table_schema = 'public' AND table_name = 'push_tokens'
                    AND column_name = 'token') THEN
    EXECUTE 'DELETE FROM public.push_tokens
              WHERE user_id = $1 AND token IN
                    (SELECT token FROM public.fm_push_tokens
                      WHERE user_id = $1 AND device_id = $2)'
      USING v_caller, p_device_id;
  END IF;

  v_result := public.fm_ok(jsonb_build_object('changed', true));
  INSERT INTO public.fm_safety_idempotency (user_id, rpc_name, idempotency_key, result)
  VALUES (v_caller, 'fm_deactivate_push_token', p_idempotency_key, v_result)
  ON CONFLICT DO NOTHING;
  RETURN v_result;
END;
$$;

-- ---------------------------------------------------------------------------
-- Notification dedupe ledger (contract section 3 PushData). The dispatcher
-- claims a dedupe_key BEFORE sending; a second claim for the same key is
-- suppressed. dedupe_key is stable for the same
-- (recipient, type, entity, state transition) and unique across distinct
-- transitions, so host reminders at 60s and 5m claim distinct keys.
-- ---------------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS public.fm_notification_deliveries (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  recipient_id uuid NOT NULL,
  notification_id uuid NOT NULL,
  dedupe_key uuid NOT NULL UNIQUE,
  type text NOT NULL
    CHECK (type IN ('MATCH_REQUEST', 'REQUEST_ACCEPTED', 'ROOM_JOINED',
                    'READY_REMINDER', 'IN_GAME_REMINDER', 'RESULT_NEEDS_CONFIRMATION',
                    'RESULT_DISPUTED', 'NEXT_GAME_READY', 'SERIES_COMPLETE',
                    'FRIEND_REQUEST', 'FRIEND_ACCEPTED')),
  entity_type text NOT NULL
    CHECK (entity_type IN ('LISTING', 'REQUEST', 'SESSION', 'FRIEND_REQUEST')),
  entity_id uuid NOT NULL,
  deep_link text NOT NULL,
  status text NOT NULL DEFAULT 'RECORDED'
    CHECK (status IN ('RECORDED', 'SENT', 'SUPPRESSED_FOREGROUND', 'FAILED')),
  created_at timestamptz NOT NULL DEFAULT now(),
  sent_at timestamptz
);

CREATE INDEX IF NOT EXISTS fm_notification_deliveries_recipient_idx
  ON public.fm_notification_deliveries (recipient_id, created_at DESC);

-- Deterministic dedupe_key derivation, mirrored byte-for-byte by
-- supabase/functions/_shared/friend-match-push-payload.mjs and
-- FriendMatchPush.kt. Canonical form:
--   <recipient>|<type>|<entity_type>|<entity_id>|<state_transition>
CREATE OR REPLACE FUNCTION public.fm_dedupe_key(
  p_recipient_id uuid,
  p_type text,
  p_entity_type text,
  p_entity_id uuid,
  p_state_transition text
)
RETURNS uuid
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_hex text;
BEGIN
  v_hex := md5(
    p_recipient_id::text || '|' || p_type || '|' || p_entity_type || '|'
    || p_entity_id::text || '|' || COALESCE(p_state_transition, '')
  );
  RETURN (
    substr(v_hex, 1, 8) || '-' || substr(v_hex, 9, 4) || '-' || '4' || substr(v_hex, 14, 3) || '-' ||
    CASE WHEN substr(v_hex, 17, 1) IN ('8', '9', 'a', 'b') THEN substr(v_hex, 17, 1) ELSE '8' END
    || substr(v_hex, 18, 3) || '-' || substr(v_hex, 21, 12)
  )::uuid;
END;
$$;

-- Atomically claim a notification. Returns true only for the first claim
-- of a dedupe_key; retries and foreground duplicates must be suppressed.
CREATE OR REPLACE FUNCTION public.fm_claim_notification(
  p_recipient_id uuid,
  p_notification_id uuid,
  p_dedupe_key uuid,
  p_type text,
  p_entity_type text,
  p_entity_id uuid,
  p_deep_link text
)
RETURNS boolean
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_id uuid;
BEGIN
  INSERT INTO public.fm_notification_deliveries
    (recipient_id, notification_id, dedupe_key, type, entity_type, entity_id, deep_link)
  VALUES (p_recipient_id, p_notification_id, p_dedupe_key, p_type, p_entity_type, p_entity_id, p_deep_link)
  ON CONFLICT (dedupe_key) DO NOTHING
  RETURNING id INTO v_id;
  RETURN v_id IS NOT NULL;
END;
$$;

-- ---------------------------------------------------------------------------
-- Lockdown: RLS on every new table, no client policies, no client table
-- grants. SECURITY DEFINER functions above bypass RLS by design; the
-- dispatcher uses the service role for token reads and delivery status.
-- ---------------------------------------------------------------------------

ALTER TABLE public.fm_rate_limits ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.fm_rate_limit_events ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.fm_code_reveal_audits ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.fm_user_blocks ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.fm_safety_idempotency ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.fm_reports ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.fm_push_tokens ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.fm_notification_deliveries ENABLE ROW LEVEL SECURITY;

REVOKE ALL ON TABLE public.fm_rate_limits FROM PUBLIC, anon, authenticated;
REVOKE ALL ON TABLE public.fm_rate_limit_events FROM PUBLIC, anon, authenticated;
REVOKE ALL ON TABLE public.fm_code_reveal_audits FROM PUBLIC, anon, authenticated;
REVOKE ALL ON TABLE public.fm_user_blocks FROM PUBLIC, anon, authenticated;
REVOKE ALL ON TABLE public.fm_safety_idempotency FROM PUBLIC, anon, authenticated;
REVOKE ALL ON TABLE public.fm_reports FROM PUBLIC, anon, authenticated;
REVOKE ALL ON TABLE public.fm_push_tokens FROM PUBLIC, anon, authenticated;
REVOKE ALL ON TABLE public.fm_notification_deliveries FROM PUBLIC, anon, authenticated;

GRANT SELECT ON TABLE public.fm_rate_limits TO service_role;
GRANT ALL ON TABLE public.fm_notification_deliveries TO service_role;
GRANT SELECT, UPDATE ON TABLE public.fm_push_tokens TO service_role;

-- Client RPCs: authenticated only (contract section 1).
REVOKE ALL ON FUNCTION public.fm_block_user(uuid, uuid) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.fm_block_user(uuid, uuid) TO authenticated;
REVOKE ALL ON FUNCTION public.fm_unblock_user(uuid, uuid) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.fm_unblock_user(uuid, uuid) TO authenticated;
REVOKE ALL ON FUNCTION public.fm_report_user(uuid, text, uuid, text, uuid) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.fm_report_user(uuid, text, uuid, text, uuid) TO authenticated;
REVOKE ALL ON FUNCTION public.fm_register_push_token(uuid, text, text, uuid) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.fm_register_push_token(uuid, text, text, uuid) TO authenticated;
REVOKE ALL ON FUNCTION public.fm_deactivate_push_token(uuid, uuid) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.fm_deactivate_push_token(uuid, uuid) TO authenticated;

-- Internal helpers: service_role only. SECURITY DEFINER Agent 2 RPCs run
-- as their owner, so they can call these without a client grant; granting
-- them to authenticated would let a caller burn another user's budget or
-- probe block state.
REVOKE ALL ON FUNCTION public.fm_ok(jsonb) FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION public.fm_err(text, text, integer) FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION public.fm_rate_limit_guard(uuid, text, uuid) FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION public.fm_prune_rate_limit_events() FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION public.fm_is_blocked_between(uuid, uuid) FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION public.fm_blocked(uuid, uuid) FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION public.fm_assert_not_blocked(uuid, uuid) FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION public.fm_dedupe_key(uuid, text, text, uuid, text) FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION public.fm_claim_notification(uuid, uuid, uuid, text, text, uuid, text) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.fm_ok(jsonb) TO service_role;
GRANT EXECUTE ON FUNCTION public.fm_err(text, text, integer) TO service_role;
GRANT EXECUTE ON FUNCTION public.fm_rate_limit_guard(uuid, text, uuid) TO service_role;
GRANT EXECUTE ON FUNCTION public.fm_prune_rate_limit_events() TO service_role;
GRANT EXECUTE ON FUNCTION public.fm_is_blocked_between(uuid, uuid) TO service_role;
GRANT EXECUTE ON FUNCTION public.fm_blocked(uuid, uuid) TO service_role;
GRANT EXECUTE ON FUNCTION public.fm_assert_not_blocked(uuid, uuid) TO service_role;
GRANT EXECUTE ON FUNCTION public.fm_dedupe_key(uuid, text, text, uuid, text) TO service_role;
GRANT EXECUTE ON FUNCTION public.fm_claim_notification(uuid, uuid, uuid, text, text, uuid, text) TO service_role;

COMMENT ON TABLE public.fm_user_blocks IS 'ARC-20 bidirectional blocks. Existence in either direction hides the pair and returns BLOCKED; never expose which side blocked.';
COMMENT ON TABLE public.fm_reports IS 'ARC-20 private moderation queue. Human review only; report volume alone never suspends an account.';
COMMENT ON TABLE public.fm_push_tokens IS 'ARC-21 private device tokens. Never echoed by RPCs, never in push payloads or logs.';
COMMENT ON TABLE public.fm_notification_deliveries IS 'ARC-21 dedupe ledger. Claim via fm_claim_notification before sending; duplicate dedupe_keys are suppressed.';
COMMENT ON FUNCTION public.fm_rate_limit_guard(uuid, text, uuid) IS 'ARC-20 transactional per-user rate limit. Returns NULL when allowed, RATE_LIMITED envelope when exhausted.';

-- ---------------------------------------------------------------------------
-- Rate-limit wrappers (ARC-20). Agent 2's RPCs already exist when this
-- migration runs (20261223010004 < 20261223020001), so each DO block
-- renames the original to *_impl and re-creates the public name as a
-- guard-first wrapper. The blocks are inert no-ops until the exact
-- contract signature exists, and skip functions that are already
-- wrapped (marker: *_impl exists). Impl grants are revoked from client
-- roles so the guard cannot be bypassed by calling the impl directly.
-- ---------------------------------------------------------------------------

DO $$
DECLARE
  v_exists boolean;
  v_wrapped boolean;
BEGIN
  SELECT EXISTS (
    SELECT 1 FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
     WHERE n.nspname = 'public' AND p.proname = 'fm_set_ready'
       AND p.pronargs = 3
       AND p.proargtypes[0] = 'uuid'::regtype AND p.proargtypes[1] = 'boolean'::regtype AND p.proargtypes[2] = 'uuid'::regtype)
    INTO v_exists;
  SELECT EXISTS (
    SELECT 1 FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
     WHERE n.nspname = 'public' AND p.proname = 'fm_set_ready_impl')
    INTO v_wrapped;
  IF NOT v_exists OR v_wrapped THEN
    RETURN;
  END IF;
  EXECUTE 'ALTER FUNCTION public.fm_set_ready(uuid, boolean, uuid) RENAME TO fm_set_ready_impl';
  EXECUTE $wrap$
    CREATE OR REPLACE FUNCTION public.fm_set_ready(p_session_id uuid, p_ready boolean, p_idempotency_key uuid)
    RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $body$
    DECLARE
      v_caller uuid := auth.uid();
      v_guard jsonb;
    BEGIN
      IF v_caller IS NULL THEN
        RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in required.');
      END IF;
      v_guard := public.fm_rate_limit_guard(v_caller, 'tap_play', p_session_id);
      IF v_guard IS NOT NULL THEN
        RETURN v_guard;
      END IF;
      RETURN public.fm_set_ready_impl(p_session_id, p_ready, p_idempotency_key);
    END;
    $body$;
  $wrap$;
  EXECUTE 'REVOKE ALL ON FUNCTION public.fm_set_ready_impl(uuid, boolean, uuid) FROM PUBLIC, anon, authenticated';
  EXECUTE 'REVOKE ALL ON FUNCTION public.fm_set_ready(uuid, boolean, uuid) FROM PUBLIC, anon, authenticated';
  EXECUTE 'GRANT EXECUTE ON FUNCTION public.fm_set_ready(uuid, boolean, uuid) TO authenticated';
END $$;

DO $$
DECLARE
  v_exists boolean;
  v_wrapped boolean;
BEGIN
  SELECT EXISTS (
    SELECT 1 FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
     WHERE n.nspname = 'public' AND p.proname = 'fm_get_game_code'
       AND p.pronargs = 3
       AND p.proargtypes[0] = 'uuid'::regtype AND p.proargtypes[1] = 'integer'::regtype AND p.proargtypes[2] = 'uuid'::regtype)
    INTO v_exists;
  SELECT EXISTS (
    SELECT 1 FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
     WHERE n.nspname = 'public' AND p.proname = 'fm_get_game_code_impl')
    INTO v_wrapped;
  IF NOT v_exists OR v_wrapped THEN
    RETURN;
  END IF;
  EXECUTE 'ALTER FUNCTION public.fm_get_game_code(uuid, integer, uuid) RENAME TO fm_get_game_code_impl';
  EXECUTE $wrap$
    CREATE OR REPLACE FUNCTION public.fm_get_game_code(p_session_id uuid, p_game_no integer, p_reveal_attempt_id uuid)
    RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $body$
    DECLARE
      v_caller uuid := auth.uid();
      v_guard jsonb;
    BEGIN
      IF v_caller IS NULL THEN
        RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in required.');
      END IF;
      -- Replay of a distinct reveal attempt is idempotent (contract
      -- section 4): delegate without consuming rate-limit budget.
      IF EXISTS (SELECT 1 FROM public.fm_code_reveal_audits
                  WHERE user_id = v_caller AND attempt_id = p_reveal_attempt_id) THEN
        RETURN public.fm_get_game_code_impl(p_session_id, p_game_no, p_reveal_attempt_id);
      END IF;
      v_guard := public.fm_rate_limit_guard(v_caller, 'get_game_code', p_session_id);
      IF v_guard IS NOT NULL THEN
        RETURN v_guard;
      END IF;
      RETURN public.fm_get_game_code_impl(p_session_id, p_game_no, p_reveal_attempt_id);
    END;
    $body$;
  $wrap$;
  EXECUTE 'REVOKE ALL ON FUNCTION public.fm_get_game_code_impl(uuid, integer, uuid) FROM PUBLIC, anon, authenticated';
  EXECUTE 'REVOKE ALL ON FUNCTION public.fm_get_game_code(uuid, integer, uuid) FROM PUBLIC, anon, authenticated';
  EXECUTE 'GRANT EXECUTE ON FUNCTION public.fm_get_game_code(uuid, integer, uuid) TO authenticated';
END $$;

DO $$
DECLARE
  v_exists boolean;
  v_wrapped boolean;
BEGIN
  SELECT EXISTS (
    SELECT 1 FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
     WHERE n.nspname = 'public' AND p.proname = 'fm_submit_result'
       AND p.pronargs = 5
       AND p.proargtypes[0] = 'uuid'::regtype AND p.proargtypes[1] = 'integer'::regtype AND p.proargtypes[2] = 'integer'::regtype AND p.proargtypes[3] = 'integer'::regtype AND p.proargtypes[4] = 'uuid'::regtype)
    INTO v_exists;
  SELECT EXISTS (
    SELECT 1 FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
     WHERE n.nspname = 'public' AND p.proname = 'fm_submit_result_impl')
    INTO v_wrapped;
  IF NOT v_exists OR v_wrapped THEN
    RETURN;
  END IF;
  EXECUTE 'ALTER FUNCTION public.fm_submit_result(uuid, integer, integer, integer, uuid) RENAME TO fm_submit_result_impl';
  EXECUTE $wrap$
    CREATE OR REPLACE FUNCTION public.fm_submit_result(p_session_id uuid, p_game_no integer, p_host_score integer, p_joiner_score integer, p_idempotency_key uuid)
    RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $body$
    DECLARE
      v_caller uuid := auth.uid();
      v_guard jsonb;
    BEGIN
      IF v_caller IS NULL THEN
        RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in required.');
      END IF;
      v_guard := public.fm_rate_limit_guard(v_caller, 'submit_result', p_session_id);
      IF v_guard IS NOT NULL THEN
        RETURN v_guard;
      END IF;
      RETURN public.fm_submit_result_impl(p_session_id, p_game_no, p_host_score, p_joiner_score, p_idempotency_key);
    END;
    $body$;
  $wrap$;
  EXECUTE 'REVOKE ALL ON FUNCTION public.fm_submit_result_impl(uuid, integer, integer, integer, uuid) FROM PUBLIC, anon, authenticated';
  EXECUTE 'REVOKE ALL ON FUNCTION public.fm_submit_result(uuid, integer, integer, integer, uuid) FROM PUBLIC, anon, authenticated';
  EXECUTE 'GRANT EXECUTE ON FUNCTION public.fm_submit_result(uuid, integer, integer, integer, uuid) TO authenticated';
END $$;

DO $$
DECLARE
  v_exists boolean;
  v_wrapped boolean;
BEGIN
  SELECT EXISTS (
    SELECT 1 FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
     WHERE n.nspname = 'public' AND p.proname = 'fm_confirm_result'
       AND p.pronargs = 3
       AND p.proargtypes[0] = 'uuid'::regtype AND p.proargtypes[1] = 'integer'::regtype AND p.proargtypes[2] = 'uuid'::regtype)
    INTO v_exists;
  SELECT EXISTS (
    SELECT 1 FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
     WHERE n.nspname = 'public' AND p.proname = 'fm_confirm_result_impl')
    INTO v_wrapped;
  IF NOT v_exists OR v_wrapped THEN
    RETURN;
  END IF;
  EXECUTE 'ALTER FUNCTION public.fm_confirm_result(uuid, integer, uuid) RENAME TO fm_confirm_result_impl';
  EXECUTE $wrap$
    CREATE OR REPLACE FUNCTION public.fm_confirm_result(p_session_id uuid, p_game_no integer, p_idempotency_key uuid)
    RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $body$
    DECLARE
      v_caller uuid := auth.uid();
      v_guard jsonb;
    BEGIN
      IF v_caller IS NULL THEN
        RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in required.');
      END IF;
      v_guard := public.fm_rate_limit_guard(v_caller, 'confirm_result', p_session_id);
      IF v_guard IS NOT NULL THEN
        RETURN v_guard;
      END IF;
      RETURN public.fm_confirm_result_impl(p_session_id, p_game_no, p_idempotency_key);
    END;
    $body$;
  $wrap$;
  EXECUTE 'REVOKE ALL ON FUNCTION public.fm_confirm_result_impl(uuid, integer, uuid) FROM PUBLIC, anon, authenticated';
  EXECUTE 'REVOKE ALL ON FUNCTION public.fm_confirm_result(uuid, integer, uuid) FROM PUBLIC, anon, authenticated';
  EXECUTE 'GRANT EXECUTE ON FUNCTION public.fm_confirm_result(uuid, integer, uuid) TO authenticated';
END $$;

DO $$
DECLARE
  v_exists boolean;
  v_wrapped boolean;
BEGIN
  SELECT EXISTS (
    SELECT 1 FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
     WHERE n.nspname = 'public' AND p.proname = 'fm_dispute_result'
       AND p.pronargs = 4
       AND p.proargtypes[0] = 'uuid'::regtype AND p.proargtypes[1] = 'integer'::regtype AND p.proargtypes[2] = 'text'::regtype AND p.proargtypes[3] = 'uuid'::regtype)
    INTO v_exists;
  SELECT EXISTS (
    SELECT 1 FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
     WHERE n.nspname = 'public' AND p.proname = 'fm_dispute_result_impl')
    INTO v_wrapped;
  IF NOT v_exists OR v_wrapped THEN
    RETURN;
  END IF;
  EXECUTE 'ALTER FUNCTION public.fm_dispute_result(uuid, integer, text, uuid) RENAME TO fm_dispute_result_impl';
  EXECUTE $wrap$
    CREATE OR REPLACE FUNCTION public.fm_dispute_result(p_session_id uuid, p_game_no integer, p_reason text, p_idempotency_key uuid)
    RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $body$
    DECLARE
      v_caller uuid := auth.uid();
      v_guard jsonb;
    BEGIN
      IF v_caller IS NULL THEN
        RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in required.');
      END IF;
      v_guard := public.fm_rate_limit_guard(v_caller, 'dispute_result', p_session_id);
      IF v_guard IS NOT NULL THEN
        RETURN v_guard;
      END IF;
      RETURN public.fm_dispute_result_impl(p_session_id, p_game_no, p_reason, p_idempotency_key);
    END;
    $body$;
  $wrap$;
  EXECUTE 'REVOKE ALL ON FUNCTION public.fm_dispute_result_impl(uuid, integer, text, uuid) FROM PUBLIC, anon, authenticated';
  EXECUTE 'REVOKE ALL ON FUNCTION public.fm_dispute_result(uuid, integer, text, uuid) FROM PUBLIC, anon, authenticated';
  EXECUTE 'GRANT EXECUTE ON FUNCTION public.fm_dispute_result(uuid, integer, text, uuid) TO authenticated';
END $$;

-- Join / accept block wrappers: reject blocked pairs with the generic
-- BLOCKED envelope before delegating. Inert until the functions exist.
DO $$
DECLARE
  v_exists boolean;
  v_wrapped boolean;
BEGIN
  SELECT EXISTS (
    SELECT 1 FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
     WHERE n.nspname = 'public' AND p.proname = 'fm_join_listing'
       AND p.pronargs = 3
       AND p.proargtypes[0] = 'uuid'::regtype AND p.proargtypes[1] = 'text'::regtype AND p.proargtypes[2] = 'uuid'::regtype)
    INTO v_exists;
  SELECT EXISTS (
    SELECT 1 FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
     WHERE n.nspname = 'public' AND p.proname = 'fm_join_listing_impl')
    INTO v_wrapped;
  IF NOT v_exists OR v_wrapped THEN
    RETURN;
  END IF;
  EXECUTE 'ALTER FUNCTION public.fm_join_listing(uuid, text, uuid) RENAME TO fm_join_listing_impl';
  EXECUTE $wrap$
    CREATE OR REPLACE FUNCTION public.fm_join_listing(p_listing_id uuid, p_platform text, p_idempotency_key uuid)
    RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $body$
    DECLARE
      v_caller uuid := auth.uid();
      v_host uuid;
      v_err jsonb;
    BEGIN
      IF v_caller IS NULL THEN
        RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in required.');
      END IF;
      IF to_regclass('public.fm_listings') IS NOT NULL
         AND EXISTS (SELECT 1 FROM information_schema.columns
                      WHERE table_schema = 'public' AND table_name = 'fm_listings'
                        AND column_name = 'listing_id')
         AND EXISTS (SELECT 1 FROM information_schema.columns
                      WHERE table_schema = 'public' AND table_name = 'fm_listings'
                        AND column_name = 'host_id') THEN
        EXECUTE 'SELECT host_id FROM public.fm_listings WHERE listing_id = $1'
          INTO v_host USING p_listing_id;
        IF FOUND AND v_host IS NOT NULL THEN
          v_err := public.fm_assert_not_blocked(v_caller, v_host);
          IF v_err IS NOT NULL THEN
            RETURN v_err;
          END IF;
        END IF;
      END IF;
      RETURN public.fm_join_listing_impl(p_listing_id, p_platform, p_idempotency_key);
    END;
    $body$;
  $wrap$;
  EXECUTE 'REVOKE ALL ON FUNCTION public.fm_join_listing_impl(uuid, text, uuid) FROM PUBLIC, anon, authenticated';
  EXECUTE 'REVOKE ALL ON FUNCTION public.fm_join_listing(uuid, text, uuid) FROM PUBLIC, anon, authenticated';
  EXECUTE 'GRANT EXECUTE ON FUNCTION public.fm_join_listing(uuid, text, uuid) TO authenticated';
END $$;

DO $$
DECLARE
  v_exists boolean;
  v_wrapped boolean;
BEGIN
  SELECT EXISTS (
    SELECT 1 FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
     WHERE n.nspname = 'public' AND p.proname = 'fm_accept_request'
       AND p.pronargs = 3
       AND p.proargtypes[0] = 'uuid'::regtype AND p.proargtypes[1] = 'text'::regtype AND p.proargtypes[2] = 'uuid'::regtype)
    INTO v_exists;
  SELECT EXISTS (
    SELECT 1 FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
     WHERE n.nspname = 'public' AND p.proname = 'fm_accept_request_impl')
    INTO v_wrapped;
  IF NOT v_exists OR v_wrapped THEN
    RETURN;
  END IF;
  EXECUTE 'ALTER FUNCTION public.fm_accept_request(uuid, text, uuid) RENAME TO fm_accept_request_impl';
  EXECUTE $wrap$
    CREATE OR REPLACE FUNCTION public.fm_accept_request(p_request_id uuid, p_platform text, p_idempotency_key uuid)
    RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $body$
    DECLARE
      v_caller uuid := auth.uid();
      v_owner uuid;
      v_err jsonb;
    BEGIN
      IF v_caller IS NULL THEN
        RETURN public.fm_err('NOT_PARTICIPANT', 'Sign in required.');
      END IF;
      IF to_regclass('public.fm_requests') IS NOT NULL
         AND EXISTS (SELECT 1 FROM information_schema.columns
                      WHERE table_schema = 'public' AND table_name = 'fm_requests'
                        AND column_name = 'request_id')
         AND EXISTS (SELECT 1 FROM information_schema.columns
                      WHERE table_schema = 'public' AND table_name = 'fm_requests'
                        AND column_name = 'requester_id') THEN
        EXECUTE 'SELECT requester_id FROM public.fm_requests WHERE request_id = $1'
          INTO v_owner USING p_request_id;
        IF FOUND AND v_owner IS NOT NULL THEN
          v_err := public.fm_assert_not_blocked(v_caller, v_owner);
          IF v_err IS NOT NULL THEN
            RETURN v_err;
          END IF;
        END IF;
      END IF;
      RETURN public.fm_accept_request_impl(p_request_id, p_platform, p_idempotency_key);
    END;
    $body$;
  $wrap$;
  EXECUTE 'REVOKE ALL ON FUNCTION public.fm_accept_request_impl(uuid, text, uuid) FROM PUBLIC, anon, authenticated';
  EXECUTE 'REVOKE ALL ON FUNCTION public.fm_accept_request(uuid, text, uuid) FROM PUBLIC, anon, authenticated';
  EXECUTE 'GRANT EXECUTE ON FUNCTION public.fm_accept_request(uuid, text, uuid) TO authenticated';
END $$;

-- Discovery hiding: RESTRICTIVE SELECT policies on fm_listings hide a
-- blocked host's listings from the blocked caller (and vice versa).
-- RESTRICTIVE policies AND together with any permissive policy, so
-- existing visibility rules are preserved. Guarded on table/column
-- existence; created once.
DO $$
BEGIN
  IF to_regclass('public.fm_listings') IS NOT NULL
     AND EXISTS (SELECT 1 FROM information_schema.columns
                  WHERE table_schema = 'public' AND table_name = 'fm_listings'
                    AND column_name = 'host_id')
     AND to_regclass('public.blocks') IS NOT NULL
     AND NOT EXISTS (SELECT 1 FROM pg_policies
                      WHERE schemaname = 'public' AND tablename = 'fm_listings'
                        AND policyname = 'fm_listings_hide_blocked') THEN
    EXECUTE 'CREATE POLICY fm_listings_hide_blocked ON public.fm_listings
              AS RESTRICTIVE FOR SELECT
              USING (NOT EXISTS (
                SELECT 1 FROM public.blocks b
                 WHERE (b.blocker_id = auth.uid() AND b.blocked_id = fm_listings.host_id)
                    OR (b.blocked_id = auth.uid() AND b.blocker_id = fm_listings.host_id)))';
  END IF;
  IF to_regclass('public.fm_listings') IS NOT NULL
     AND EXISTS (SELECT 1 FROM information_schema.columns
                  WHERE table_schema = 'public' AND table_name = 'fm_listings'
                    AND column_name = 'host_id')
     AND NOT EXISTS (SELECT 1 FROM pg_policies
                      WHERE schemaname = 'public' AND tablename = 'fm_listings'
                        AND policyname = 'fm_listings_hide_blocked_fm') THEN
    EXECUTE 'CREATE POLICY fm_listings_hide_blocked_fm ON public.fm_listings
              AS RESTRICTIVE FOR SELECT
              USING (NOT EXISTS (
                SELECT 1 FROM public.fm_user_blocks b
                 WHERE (b.blocker_id = auth.uid() AND b.blocked_id = fm_listings.host_id)
                    OR (b.blocked_id = auth.uid() AND b.blocker_id = fm_listings.host_id)))';
  END IF;
END $$;

COMMIT;
