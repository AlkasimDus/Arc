-- 005_chat_v1 — chat scope deltas (docs/09-chat-architecture.md §3, D1–D8)
-- Additive only: foundation tables already applied in 001–004.

-- ── D1/D2: voice message columns + exclusive payload check ───────────────
ALTER TABLE public.messages ADD COLUMN audio_url text;
ALTER TABLE public.messages ADD COLUMN audio_duration_ms integer;
ALTER TABLE public.messages ADD COLUMN audio_peaks smallint[];
ALTER TABLE public.messages ALTER COLUMN body DROP NOT NULL;
-- messages_body_check (1–1000) stays: it passes when body IS NULL (voice rows).
ALTER TABLE public.messages ADD CONSTRAINT messages_body_audio_exclusive
  CHECK ((body IS NOT NULL AND audio_url IS NULL)
      OR (body IS NULL AND audio_url IS NOT NULL));
ALTER TABLE public.messages ADD CONSTRAINT messages_audio_duration_check
  CHECK (audio_duration_ms IS NULL
      OR audio_duration_ms BETWEEN 1000 AND 60000);

-- ── D3: per-participant read state (receipts + unread derivation) ─────────
ALTER TABLE public.conversations ADD COLUMN user_a_last_read_at timestamptz;
ALTER TABLE public.conversations ADD COLUMN user_b_last_read_at timestamptz;

-- ── D4: lock-screen notification privacy (PO default = hidden) ────────────
ALTER TABLE public.profiles
  ADD COLUMN notifications_private boolean NOT NULL DEFAULT true;

-- ── D5: server-side send rate limit (FR-CH-06): ≤ 30 / 60 s per sender ───
CREATE OR REPLACE FUNCTION public.enforce_send_rate()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE recent int;
BEGIN
  SELECT count(*) INTO recent
    FROM public.messages
   WHERE sender_id = new.sender_id
     AND created_at > now() - interval '60 seconds';
  IF recent >= 30 THEN
    RAISE EXCEPTION 'rate_limit_exceeded' USING ERRCODE = 'P0001';
  END IF;
  RETURN new;
END;
$$;
REVOKE ALL ON FUNCTION public.enforce_send_rate() FROM PUBLIC;
CREATE TRIGGER enforce_send_rate
  BEFORE INSERT ON public.messages
  FOR EACH ROW EXECUTE FUNCTION public.enforce_send_rate();

-- ── D6: mark own side of a conversation read ──────────────────────────────
CREATE OR REPLACE FUNCTION public.mark_conversation_read(p_conversation uuid)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM public.conversations
     WHERE id = p_conversation
       AND (user_a = auth.uid() OR user_b = auth.uid())
  ) THEN
    RAISE EXCEPTION 'not_a_member' USING ERRCODE = 'P0001';
  END IF;
  UPDATE public.conversations
     SET user_a_last_read_at = CASE WHEN user_a = auth.uid() THEN now() ELSE user_a_last_read_at END,
         user_b_last_read_at = CASE WHEN user_b = auth.uid() THEN now() ELSE user_b_last_read_at END
   WHERE id = p_conversation;
END;
$$;
REVOKE ALL ON FUNCTION public.mark_conversation_read(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.mark_conversation_read(uuid) TO authenticated;

-- ── D7: inbox projection — preview + unread, blocked pairs excluded ───────
CREATE OR REPLACE FUNCTION public.chat_inbox()
RETURNS TABLE (
  conversation_id uuid,
  peer_id uuid,
  peer_name text,
  peer_username text,
  preview text,
  last_message_at timestamptz,
  unread_count bigint
)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE me uuid := auth.uid();
BEGIN
  RETURN QUERY
  SELECT c.id,
         CASE WHEN c.user_a = me THEN c.user_b ELSE c.user_a END,
         p.display_name,
         p.username,
         (SELECT m.body FROM public.messages m
           WHERE m.conversation_id = c.id
           ORDER BY m.created_at DESC LIMIT 1),
         c.last_message_at,
         (SELECT count(*) FROM public.messages m
           WHERE m.conversation_id = c.id
             AND m.sender_id <> me
             AND m.created_at > COALESCE(
                   CASE WHEN c.user_a = me THEN c.user_a_last_read_at
                        ELSE c.user_b_last_read_at END,
                   timestamptz '1970-01-01'))
    FROM public.conversations c
    JOIN public.profiles p
      ON p.id = CASE WHEN c.user_a = me THEN c.user_b ELSE c.user_a END
   WHERE (c.user_a = me OR c.user_b = me)
     AND NOT EXISTS (
       SELECT 1 FROM public.blocks b
        WHERE (b.blocker_id = me AND b.blocked_id = p.id)
           OR (b.blocked_id = me AND b.blocker_id = p.id))
   ORDER BY c.last_message_at DESC NULLS LAST;
END;
$$;
REVOKE ALL ON FUNCTION public.chat_inbox() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.chat_inbox() TO authenticated;

-- ── D8: private voice bucket + member-read / owner-write policies ─────────
INSERT INTO storage.buckets (id, name, public)
VALUES ('chat-audio', 'chat-audio', false)
ON CONFLICT (id) DO NOTHING;

CREATE POLICY "chat_audio_read_member" ON storage.objects
  FOR SELECT TO authenticated
  USING (
    bucket_id = 'chat-audio'
    AND (storage.foldername(name))[1] IN (
      SELECT id::text FROM public.conversations
       WHERE user_a = auth.uid() OR user_b = auth.uid())
  );

CREATE POLICY "chat_audio_write_self" ON storage.objects
  FOR INSERT TO authenticated
  WITH CHECK (bucket_id = 'chat-audio' AND owner = auth.uid());
