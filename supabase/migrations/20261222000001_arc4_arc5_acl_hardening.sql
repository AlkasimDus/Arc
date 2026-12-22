-- ARC-4 / ARC-5: draft least-privilege hardening; not applied to any database.
-- Revoke both inherited PUBLIC privileges and direct anon privileges.
-- Existing authenticated grants are unchanged. Run and verify in an authorized
-- non-production environment first; production requires separate approval.
BEGIN;

REVOKE EXECUTE ON FUNCTION public.chat_inbox() FROM PUBLIC, anon;
REVOKE EXECUTE ON FUNCTION public.mark_conversation_read(uuid) FROM PUBLIC, anon;
REVOKE EXECUTE ON FUNCTION public.enforce_send_rate() FROM PUBLIC, anon;
REVOKE EXECUTE ON FUNCTION public.enforce_message_rules() FROM PUBLIC, anon;
REVOKE EXECUTE ON FUNCTION public.touch_conversation() FROM PUBLIC, anon;

COMMIT;
