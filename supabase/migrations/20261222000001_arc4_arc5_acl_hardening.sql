-- ARC-4 / ARC-5 hardening — branch-local DRAFT (Agent 7, 2026-12-22)
--
-- NOT APPLIED to any database. Prepared from a read-only live catalog audit
-- of the Arc project (see docs/chat-build/phase-8-evidence/ARC4-ARC5-rls-rpc-audit-agent7.md).
--
-- Finding addressed (ARC-5): migration 005 intended
--   REVOKE ALL ... FROM PUBLIC; GRANT EXECUTE ... TO authenticated
-- but live ACLs still carry explicit EXECUTE grants to the `anon` role on the
-- two chat RPCs and on enforce_send_rate() (default-privilege grants survive
-- REVOKE FROM PUBLIC), and PUBLIC execute (=X) on the chat trigger functions
-- enforce_message_rules() / touch_conversation(). Function bodies fail closed
-- for anon (auth.uid() is NULL -> membership checks fail / zero rows), so this
-- is least-privilege drift, not a data-exposure hole. This migration removes
-- the drift, mirroring the exact pattern 005 already used (REVOKE FROM PUBLIC):
--   * anon EXECUTE revoked on chat RPCs + enforce_send_rate()
--   * PUBLIC EXECUTE revoked on the two chat trigger functions
-- Authenticated grants are intentionally unchanged. Trigger functions remain
-- invocable by the trigger mechanism (not by client EXECUTE).
--
-- REQUIRED before applying anywhere: apply first in an authorized
-- non-production environment and re-verify (1) anon RPC execution denied,
-- (2) authenticated chat_inbox()/mark_conversation_read() still work,
-- (3) messages INSERT still fires enforce_message_rules, enforce_send_rate
-- and touch_conversation. Production application needs explicit MD approval.

BEGIN;

REVOKE EXECUTE ON FUNCTION public.chat_inbox() FROM anon;
REVOKE EXECUTE ON FUNCTION public.mark_conversation_read(uuid) FROM anon;
REVOKE EXECUTE ON FUNCTION public.enforce_send_rate() FROM anon;
REVOKE EXECUTE ON FUNCTION public.enforce_message_rules() FROM PUBLIC;
REVOKE EXECUTE ON FUNCTION public.touch_conversation() FROM PUBLIC;

COMMIT;
