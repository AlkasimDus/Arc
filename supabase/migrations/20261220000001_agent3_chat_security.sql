-- Agent 3 security hardening for ARC-1 / ARC-3 / ARC-13.
-- Additive; does not change any hosted project until this migration is applied.

-- Serialize per-sender inserts before counting to prevent concurrent sends from
-- racing past the burst limits. Text: 30/min. Voice/media: 6/min.
CREATE OR REPLACE FUNCTION public.enforce_send_rate()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path = public AS $$
DECLARE recent integer; window_size interval; max_count integer;
BEGIN
  IF auth.uid() IS NULL OR new.sender_id <> auth.uid() THEN
    RAISE EXCEPTION 'invalid_sender' USING ERRCODE = '42501';
  END IF;
  PERFORM pg_advisory_xact_lock(hashtextextended(new.sender_id::text, 731));
  IF new.audio_url IS NOT NULL THEN
    window_size := interval '60 seconds'; max_count := 6;
    SELECT count(*) INTO recent FROM public.messages
      WHERE sender_id = new.sender_id AND audio_url IS NOT NULL
        AND created_at > now() - window_size;
  ELSE
    window_size := interval '60 seconds'; max_count := 30;
    SELECT count(*) INTO recent FROM public.messages
      WHERE sender_id = new.sender_id AND audio_url IS NULL
        AND created_at > now() - window_size;
  END IF;
  IF recent >= max_count THEN
    RAISE EXCEPTION 'rate_limit_exceeded' USING ERRCODE = 'P0001';
  END IF;
  RETURN new;
END $$;

-- Enforce participant membership and mutual block state even if table policies
-- are later loosened. This applies to text and audio alike.
CREATE OR REPLACE FUNCTION public.enforce_block_on_message()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path = public AS $$
DECLARE peer uuid;
BEGIN
  SELECT CASE WHEN c.user_a = new.sender_id THEN c.user_b ELSE c.user_a END
    INTO peer FROM public.conversations c
   WHERE c.id = new.conversation_id
     AND (c.user_a = new.sender_id OR c.user_b = new.sender_id);
  IF peer IS NULL THEN RAISE EXCEPTION 'not_a_conversation_member' USING ERRCODE = '42501'; END IF;
  IF EXISTS (SELECT 1 FROM public.blocks b
    WHERE (b.blocker_id = new.sender_id AND b.blocked_id = peer)
       OR (b.blocker_id = peer AND b.blocked_id = new.sender_id)) THEN
    RAISE EXCEPTION 'blocked_conversation' USING ERRCODE = '42501';
  END IF;
  RETURN new;
END $$;
DROP TRIGGER IF EXISTS enforce_block_on_message ON public.messages;
CREATE TRIGGER enforce_block_on_message BEFORE INSERT ON public.messages
FOR EACH ROW EXECUTE FUNCTION public.enforce_block_on_message();

-- Object keys must be conversation-id/message-id; membership SELECT remains
-- private and upload cannot target an unrelated conversation.
DROP POLICY IF EXISTS "chat_audio_write_self" ON storage.objects;
CREATE POLICY "chat_audio_write_member" ON storage.objects FOR INSERT TO authenticated
WITH CHECK (
  bucket_id = 'chat-audio' AND owner = auth.uid()
  AND (storage.foldername(name))[1] IN
    (SELECT id::text FROM public.conversations WHERE user_a = auth.uid() OR user_b = auth.uid())
);

-- Signed access must be issued by a trusted server/Edge Function using the
-- service role after validating caller membership. Direct table reads expose
-- object metadata only; clients should request short-lived URLs, never public URLs.
COMMENT ON FUNCTION public.enforce_send_rate() IS 'Atomic server-side text (30/min) and audio (6/min) abuse limits.';
COMMENT ON POLICY "chat_audio_read_member" ON storage.objects IS 'Private bucket membership gate; use trusted server-issued short-lived signed URLs for playback.';

-- A push payload may contain routing IDs only. Do not include message text,
-- peer names, or media URLs; recipient privacy preference is enforced by sender.
CREATE OR REPLACE FUNCTION public.chat_push_payload(p_message uuid)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = public AS $$
DECLARE row_data record; private_mode boolean;
BEGIN
  SELECT m.id, m.conversation_id, m.sender_id, c.user_a, c.user_b
    INTO row_data FROM public.messages m JOIN public.conversations c ON c.id=m.conversation_id
   WHERE m.id=p_message;
  IF NOT FOUND OR row_data.sender_id <> auth.uid() THEN
    RAISE EXCEPTION 'not_authorized' USING ERRCODE = '42501';
  END IF;
  IF EXISTS (SELECT 1 FROM public.blocks b
    WHERE (b.blocker_id=row_data.sender_id AND b.blocked_id=CASE WHEN row_data.user_a=row_data.sender_id THEN row_data.user_b ELSE row_data.user_a END)
       OR (b.blocked_id=row_data.sender_id AND b.blocker_id=CASE WHEN row_data.user_a=row_data.sender_id THEN row_data.user_b ELSE row_data.user_a END)) THEN
    RAISE EXCEPTION 'blocked_conversation' USING ERRCODE = '42501';
  END IF;
  SELECT COALESCE(p.notifications_private, true) INTO private_mode FROM public.profiles p
   WHERE p.id=CASE WHEN row_data.user_a=row_data.sender_id THEN row_data.user_b ELSE row_data.user_a END;
  RETURN jsonb_build_object('conversation_id',row_data.conversation_id,'message_id',row_data.id,
    'title',CASE WHEN private_mode THEN 'New message' ELSE NULL END,
    'body',CASE WHEN private_mode THEN 'You have a new message' ELSE NULL END);
END $$;
REVOKE ALL ON FUNCTION public.chat_push_payload(uuid) FROM PUBLIC, anon, authenticated;
-- Intended for a trusted server-side dispatcher only; never expose this RPC to clients.
