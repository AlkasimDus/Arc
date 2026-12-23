# ARC-4 / ARC-5 — ACL hardening summary

This branch proposes revoking EXECUTE from both PUBLIC and anon on `chat_inbox()`, `mark_conversation_read(uuid)`, `enforce_send_rate()`, `enforce_message_rules()`, and `touch_conversation()`. Existing authenticated grants are unchanged. The change is a draft migration, not applied to any database.

The coordinator reported direct anon EXECUTE grants on both `enforce_message_rules` and `touch_conversation`; PUBLIC revocation alone does not remove direct grants. This session has not independently verified the live catalog snapshot. The draft in PR #18 reported additional direct anon grants on the other three functions. The source repository's migration 005 defines `chat_inbox()` and `mark_conversation_read(uuid)` with membership based on `auth.uid()`. The foundation schema and existing table policies are not present in this checkout.

## Verification and outstanding work

- Static checks cover the exact signatures and both revocation targets; they do not establish behavior or live ACL state.
- Execute the migration only in an authorized non-production environment. Check direct and inherited ACLs, authenticated RPC success, denial for anon and non-members, all three message triggers, RLS table access, and forged sender rejection.
- No SQL was run, no runtime authorization checks were performed, and ARC-4 / ARC-5 acceptance is not established. Production changes require separate approval.
