-- 006_delete_own_chat_messages — owner-only delete-for-everyone with durable voice cleanup.
-- Client never receives general DELETE access to public.messages or chat-audio.

CREATE TABLE public.chat_message_deletions (
  message_id uuid PRIMARY KEY,
  conversation_id uuid NOT NULL REFERENCES public.conversations(id) ON DELETE CASCADE,
  deleted_by uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  object_key text,
  deleted_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT chat_message_deletions_object_key_check CHECK (
    object_key IS NULL OR object_key = (conversation_id::text || '/' || message_id::text || '.m4a')
  )
);
ALTER TABLE public.chat_message_deletions ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON TABLE public.chat_message_deletions FROM PUBLIC, anon, authenticated;
CREATE INDEX chat_message_deletions_conversation_deleted_idx
  ON public.chat_message_deletions(conversation_id, deleted_at, message_id);
CREATE INDEX chat_message_deletions_deleted_by_idx
  ON public.chat_message_deletions(deleted_by, deleted_at);

CREATE OR REPLACE FUNCTION public.delete_own_message_for_everyone(p_message_id uuid)
RETURNS TABLE(message_id uuid, conversation_id uuid, audio_key text)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_actor uuid := auth.uid();
  v_message public.messages%ROWTYPE;
  v_deleted public.chat_message_deletions%ROWTYPE;
BEGIN
  IF v_actor IS NULL THEN
    RAISE EXCEPTION 'not_authenticated' USING ERRCODE = '42501';
  END IF;

  SELECT m.* INTO v_message
    FROM public.messages AS m
    JOIN public.conversations AS c ON c.id = m.conversation_id
   WHERE m.id = p_message_id
     AND m.sender_id = v_actor
     AND (c.user_a = v_actor OR c.user_b = v_actor)
   FOR UPDATE OF m;

  IF NOT FOUND THEN
    SELECT d.* INTO v_deleted
      FROM public.chat_message_deletions AS d
     WHERE d.message_id = p_message_id
       AND d.deleted_by = v_actor;
    IF FOUND THEN
      RETURN QUERY SELECT v_deleted.message_id, v_deleted.conversation_id, v_deleted.object_key;
      RETURN;
    END IF;
    RAISE EXCEPTION 'message_not_found_or_not_owned' USING ERRCODE = '42501';
  END IF;

  IF v_message.audio_url IS NOT NULL
     AND v_message.audio_url <> (v_message.conversation_id::text || '/' || v_message.id::text || '.m4a') THEN
    RAISE EXCEPTION 'invalid_voice_object_key' USING ERRCODE = '22023';
  END IF;
  IF v_message.audio_url IS NOT NULL THEN
    PERFORM pg_advisory_xact_lock(hashtextextended(v_message.audio_url, 0));
  END IF;
  IF v_message.audio_url IS NOT NULL AND EXISTS (
    SELECT 1 FROM storage.objects AS o
     WHERE o.bucket_id = 'chat-audio'
       AND o.name = v_message.audio_url
       AND o.owner::text IS DISTINCT FROM v_actor::text
  ) THEN
    RAISE EXCEPTION 'voice_object_not_owned' USING ERRCODE = '42501';
  END IF;

  INSERT INTO public.chat_message_deletions(message_id, conversation_id, deleted_by, object_key)
  VALUES (v_message.id, v_message.conversation_id, v_actor, v_message.audio_url);

  DELETE FROM public.messages WHERE id = v_message.id;

  UPDATE public.conversations AS c
     SET last_message_at = (
       SELECT max(m.created_at)
         FROM public.messages AS m
        WHERE m.conversation_id = v_message.conversation_id
     )
   WHERE c.id = v_message.conversation_id;

  RETURN QUERY SELECT v_message.id, v_message.conversation_id, v_message.audio_url;
END;
$$;
REVOKE ALL ON FUNCTION public.delete_own_message_for_everyone(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.delete_own_message_for_everyone(uuid) TO authenticated;

CREATE OR REPLACE FUNCTION public.pending_chat_audio_deletions()
RETURNS TABLE(message_id uuid, object_key text)
LANGUAGE sql
SECURITY DEFINER
SET search_path = public
AS $$
  SELECT d.message_id, d.object_key
    FROM public.chat_message_deletions AS d
   WHERE d.deleted_by = auth.uid()
     AND d.object_key IS NOT NULL
   ORDER BY d.deleted_at, d.message_id;
$$;
REVOKE ALL ON FUNCTION public.pending_chat_audio_deletions() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.pending_chat_audio_deletions() TO authenticated;

CREATE OR REPLACE FUNCTION public.complete_chat_audio_deletion(p_message_id uuid)
RETURNS TABLE(completed boolean)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_actor uuid := auth.uid();
BEGIN
  IF v_actor IS NULL THEN
    RAISE EXCEPTION 'not_authenticated' USING ERRCODE = '42501';
  END IF;
  UPDATE public.chat_message_deletions AS d
     SET object_key = NULL
   WHERE d.message_id = p_message_id
     AND d.deleted_by = v_actor
     AND d.object_key IS NOT NULL
     AND NOT EXISTS (
       SELECT 1 FROM storage.objects AS o
        WHERE o.bucket_id = 'chat-audio'
          AND o.name = d.object_key
     );

  RETURN QUERY
  SELECT (d.object_key IS NULL)
    FROM public.chat_message_deletions AS d
   WHERE d.message_id = p_message_id
     AND d.deleted_by = v_actor;
END;
$$;
REVOKE ALL ON FUNCTION public.complete_chat_audio_deletion(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.complete_chat_audio_deletion(uuid) TO authenticated;

CREATE OR REPLACE FUNCTION public.chat_message_deletion_ids(p_conversation_id uuid)
RETURNS TABLE(message_id uuid)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
  IF auth.uid() IS NULL OR NOT EXISTS (
    SELECT 1 FROM public.conversations AS c
     WHERE c.id = p_conversation_id
       AND (c.user_a = auth.uid() OR c.user_b = auth.uid())
  ) THEN
    RAISE EXCEPTION 'not_a_member' USING ERRCODE = '42501';
  END IF;

  RETURN QUERY
  SELECT d.message_id
    FROM public.chat_message_deletions AS d
   WHERE d.conversation_id = p_conversation_id
   ORDER BY d.deleted_at, d.message_id;
END;
$$;
REVOKE ALL ON FUNCTION public.chat_message_deletion_ids(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.chat_message_deletion_ids(uuid) TO authenticated;

CREATE OR REPLACE FUNCTION public.authorize_chat_audio_upload(p_object_key text)
RETURNS boolean
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_conversation_id text;
  v_message_id text;
BEGIN
  IF auth.uid() IS NULL OR p_object_key IS NULL
     OR p_object_key !~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}[.]m4a$' THEN
    RETURN FALSE;
  END IF;

  v_conversation_id := split_part(p_object_key, '/', 1);
  v_message_id := left(split_part(p_object_key, '/', 2), 36);
  IF NOT EXISTS (
    SELECT 1 FROM public.conversations AS c
     WHERE c.id::text = v_conversation_id
       AND (c.user_a = auth.uid() OR c.user_b = auth.uid())
  ) THEN
    RETURN FALSE;
  END IF;

  PERFORM pg_advisory_xact_lock(hashtextextended(p_object_key, 0));
  RETURN NOT EXISTS (
    SELECT 1 FROM public.chat_message_deletions AS d
     WHERE d.conversation_id::text = v_conversation_id
       AND d.message_id::text = v_message_id
  );
END;
$$;
REVOKE ALL ON FUNCTION public.authorize_chat_audio_upload(text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.authorize_chat_audio_upload(text) TO authenticated;

CREATE OR REPLACE FUNCTION public.authorize_chat_audio_delete(p_object_key text)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
  SELECT auth.uid() IS NOT NULL AND EXISTS (
    SELECT 1
      FROM public.chat_message_deletions AS d
      JOIN public.conversations AS c ON c.id = d.conversation_id
     WHERE d.object_key = p_object_key
       AND d.deleted_by = auth.uid()
       AND (c.user_a = auth.uid() OR c.user_b = auth.uid())
  );
$$;
REVOKE ALL ON FUNCTION public.authorize_chat_audio_delete(text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.authorize_chat_audio_delete(text) TO authenticated;

DROP POLICY IF EXISTS "chat_audio_read_member" ON storage.objects;
CREATE POLICY "chat_audio_read_member" ON storage.objects
  FOR SELECT TO authenticated
  USING (
    bucket_id = 'chat-audio'
    AND (storage.foldername(name))[1] IN (
      SELECT id::text FROM public.conversations
       WHERE user_a = auth.uid() OR user_b = auth.uid()
    )
    AND (
      owner = auth.uid()
      OR EXISTS (
        SELECT 1
          FROM public.messages AS m
         WHERE m.audio_url = storage.objects.name
           AND m.conversation_id::text = (storage.foldername(storage.objects.name))[1]
      )
    )
  );

DROP POLICY IF EXISTS "chat_audio_delete_owner" ON storage.objects;
CREATE POLICY "chat_audio_delete_owner" ON storage.objects
  FOR DELETE TO authenticated
  USING (
    bucket_id = 'chat-audio'
    AND owner = auth.uid()
    AND public.authorize_chat_audio_delete(name)
  );

DROP POLICY IF EXISTS "chat_audio_write_self" ON storage.objects;
CREATE POLICY "chat_audio_write_self" ON storage.objects
  FOR INSERT TO authenticated
  WITH CHECK (
    bucket_id = 'chat-audio'
    AND owner = auth.uid()
    AND public.authorize_chat_audio_upload(name)
  );
