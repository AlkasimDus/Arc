-- Reconcile the chat-audio upload policy between 006 and 20261220000001 (Agent 3).
-- 006 puts the tombstone guard on "chat_audio_write_self"; Agent 3 replaces that policy
-- with "chat_audio_write_member", which has no guard. Permissive policies are OR'ed, so
-- drop both names and leave a single INSERT policy, whichever order they were applied in.

-- Agent 3 checks blocks in the messages trigger only, not at upload. RLS on public.blocks
-- hides rows created by the peer, so the policy needs a definer helper to see both
-- directions. Non-members also get FALSE, so it reveals nothing about other conversations.
CREATE OR REPLACE FUNCTION public.chat_audio_upload_not_blocked(p_object_key text)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
  SELECT EXISTS (
    SELECT 1
      FROM public.conversations AS c
     WHERE c.id::text = split_part(p_object_key, '/', 1)
       AND (c.user_a = auth.uid() OR c.user_b = auth.uid())
       AND NOT EXISTS (
         SELECT 1
           FROM public.blocks AS b
          WHERE (b.blocker_id = c.user_a AND b.blocked_id = c.user_b)
             OR (b.blocker_id = c.user_b AND b.blocked_id = c.user_a)
       )
  );
$$;
REVOKE ALL ON FUNCTION public.chat_audio_upload_not_blocked(text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.chat_audio_upload_not_blocked(text) TO authenticated;

DROP POLICY IF EXISTS "chat_audio_write_self" ON storage.objects;
DROP POLICY IF EXISTS "chat_audio_write_member" ON storage.objects;
CREATE POLICY "chat_audio_write_member" ON storage.objects
  FOR INSERT TO authenticated
  WITH CHECK (
    bucket_id = 'chat-audio'
    AND owner = auth.uid()
    AND (storage.foldername(name))[1] IN (
      SELECT id::text FROM public.conversations
       WHERE user_a = auth.uid() OR user_b = auth.uid()
    )
    AND public.chat_audio_upload_not_blocked(name)
    AND public.authorize_chat_audio_upload(name)
  );
