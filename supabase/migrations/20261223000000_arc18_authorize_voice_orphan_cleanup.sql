-- ARC-18: authorize cleanup only for an owned, uncommitted chat-audio object.
-- Storage deletion remains in the server Edge Function, never a broad client policy.
CREATE OR REPLACE FUNCTION public.authorize_uncommitted_chat_audio_cleanup(p_object_key text)
RETURNS boolean
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_match text[];
  v_conversation uuid;
  v_message uuid;
BEGIN
  IF auth.uid() IS NULL OR p_object_key IS NULL THEN RETURN FALSE; END IF;
  v_match := regexp_match(
    p_object_key,
    '^([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})/([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})[.]m4a$'
  );
  IF v_match IS NULL THEN RETURN FALSE; END IF;
  v_conversation := v_match[1]::uuid;
  v_message := v_match[2]::uuid;

  IF NOT EXISTS (
    SELECT 1 FROM public.conversations c
     WHERE c.id = v_conversation
       AND (c.user_a = auth.uid() OR c.user_b = auth.uid())
  ) THEN RETURN FALSE; END IF;

  -- An insert may have committed even if its response was lost. Never remove
  -- media that is linked to a live message or retained deletion tombstone.
  IF EXISTS (SELECT 1 FROM public.messages m
      WHERE m.id = v_message AND m.conversation_id = v_conversation)
     OR EXISTS (SELECT 1 FROM public.chat_message_deletions d
      WHERE d.message_id = v_message AND d.conversation_id = v_conversation) THEN
    RETURN FALSE;
  END IF;

  RETURN NOT EXISTS (
    SELECT 1 FROM storage.objects o
     WHERE o.bucket_id = 'chat-audio'
       AND o.name = p_object_key
       AND o.owner::text IS DISTINCT FROM auth.uid()::text
  );
END;
$$;
REVOKE ALL ON FUNCTION public.authorize_uncommitted_chat_audio_cleanup(text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.authorize_uncommitted_chat_audio_cleanup(text) TO authenticated;
