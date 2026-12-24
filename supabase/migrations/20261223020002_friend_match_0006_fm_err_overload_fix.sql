-- ARC-55 — resolve the fm_err default-argument overload ambiguity.
--
-- Migration 0002 defines fm_err(text, text), whose two-argument behavior is
-- relied on by existing RPCs. Migration 0005 added
-- fm_err(text, text, integer DEFAULT NULL); PostgreSQL cannot choose between
-- those functions for two-argument calls.
--
-- Keep both behaviors and all call sites intact: drop and recreate the 0005
-- overload with an explicit third argument. Two-argument calls continue to
-- resolve to 0002's original function; three-argument calls retain the 0005
-- retry-after behavior. Restore 0005's internal-helper grants after recreation.
DROP FUNCTION public.fm_err(text, text, integer);

CREATE FUNCTION public.fm_err(
  p_code text,
  p_message text,
  p_retry_after_seconds integer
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

REVOKE ALL ON FUNCTION public.fm_err(text, text, integer) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.fm_err(text, text, integer) TO service_role;
