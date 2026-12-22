# ARC-4 / ARC-5 audit — RLS policies & RPC authorization (Agent 7 session)

- **Branch:** `arena/4e5e1f03-first-repo` @ `0c1e4f535aa04286f895aec3a93fc47ab2c8ae62` (audit base)
- **Date:** 2026-12-22 · **Method:** static audit of repo migration 005 + docs/07, plus **read-only live catalog inventory** (SELECT-only via Supabase connector). No DDL/DML executed; no migration applied; no production data read (catalogs only).
- **Target project (identified by evidence, not guessed):** the app's configured Supabase URL in repo source/docs is `https://krqhbunzsyzooghthhwt.supabase.co`, and that project's migration history is exactly `001_init_schema, 002_rls, 003_functions, 004_seed_dev, 005_chat_v1` — matching this repo's `supabase/migrations/20261218000001_005_chat_v1.sql`. (A second connected project with unrelated SEF migrations was identified and left untouched.)
- Builds on Agent 2 (`31137bc`) and Agent 4 (`1298660`) blocker notes: their blocker was *authoritative inventory absent from repo* — the live catalog read resolves the inventory half; runtime authorization tests remain blocked (below).

## ARC-4 — RLS on chat tables

Live state (project above): **RLS enabled on all 13 public tables**; chat-relevant policies (all `PERMISSIVE`, `roles={authenticated}`):

- `conversations_select_own` — `user_a = auth.uid() OR user_b = auth.uid()`; `conversations_insert_own` — member + canonical `user_a < user_b`.
- `messages_select_own_conversation` — EXISTS membership subquery; `messages_insert_sender` — `sender_id = auth.uid() AND EXISTS (membership)` ← **forged `sender_id` rejected by WITH CHECK**.
- `blocks_select/insert/delete_own` — blocker-scoped (`blocked_id <> auth.uid()` on insert).
- **No UPDATE/DELETE policies** on `conversations`/`messages` → denied to clients by default (fail-closed); `last_read` writes go through the SECURITY DEFINER RPC; messages immutable (docs/07 §2.7 "No client UPDATE/DELETE").
- Storage (`chat-audio`): `chat_audio_read_member` (member folders), `chat_audio_write_self` (`owner = auth.uid()`) — verbatim migration 005; no UPDATE/DELETE storage policies.
- Schema note: there is **no `participants` table** — membership is `conversations.user_a/user_b` (the AC's "participants" maps to these columns; `tournament_participants` is a separate domain with its own self-scoped policies).
- Informational: `relforcerowsecurity = false` (standard; forcing would break the SECURITY DEFINER RPCs — do not force). Table ACLs grant DML to anon/authenticated but **no policy targets anon/PUBLIC**, so anon is denied by RLS default-deny. `profiles_select_all` (`qual = true`, authenticated-only) is the documented community-hub behavior (docs/07 §4).

**ARC-4 verdict: PARTIAL — implemented & verified against live catalogs; runtime confirmation BLOCKED.** Static/catalog evidence satisfies AC1 and proves AC2's forge-rejection logically (WITH CHECK text), but AC2's runtime behavior (non-member = zero rows, forged sender rejected) was **not exercised** — no psql/Docker/Supabase CLI in sandbox and no authorized non-production test users/environment. No branch change needed for ARC-4 policies.

## ARC-5 — RPC authorization & parameters

Live definitions (via `pg_get_functiondef`) for all chat functions — bodies match repo migration 005:

- `chat_inbox()` — SECURITY DEFINER, **no parameters**; `me := auth.uid()`; rows scoped `(user_a = me OR user_b = me)`; blocked pairs excluded. Identity strictly from `auth.uid()`. ✓
- `mark_conversation_read(p_conversation uuid)` — sole parameter is the conversation id (not a user id); membership checked against `auth.uid()`; only caller's own side updated; non-members get clean `RAISE 'not_a_member' (P0001)`. ✓
- Triggers on `messages` INSERT: `enforce_message_rules` (sender-in-conversation + block check, raises cleanly), `enforce_send_rate` (≤30/60s per `new.sender_id` — safe because RLS pins `sender_id = auth.uid()`), `touch_conversation` (updates `last_message_at`). Constraints live: `messages_body_audio_exclusive`, `messages_audio_duration_check`, `messages_body_check`. ✓
- **ACL drift found:** 005 intended `REVOKE ... FROM PUBLIC; GRANT ... TO authenticated`, but live `proacl` still shows **`anon=X`** on `chat_inbox`, `mark_conversation_read`, `enforce_send_rate`, and **PUBLIC `=X`** on `enforce_message_rules`/`touch_conversation`. Bodies fail closed for anon (`auth.uid()` NULL → zero rows / `not_a_member`), so no exposure — but it violates least privilege and deviates from 005. (Non-chat functions `set_updated_at`/`notify_friendly_invite` show the same pattern — out of ARC-5 scope, noted for a follow-up.)
- Out-of-scope note: `notify_user(p_user_id …)` accepts a user-id parameter but its ACL is `service_role`-only (not client-reachable) — not a client-trust violation.

**Branch-local implementation:** `supabase/migrations/20261222000001_arc4_arc5_acl_hardening.sql` — revokes the drifted anon/PUBLIC EXECUTE grants (mirrors 005's pattern; authenticated unchanged). **Draft only — NOT applied** anywhere.

**ARC-5 verdict: PARTIAL — authorization design verified live; drift hardening drafted branch-locally; runtime rejection tests BLOCKED** (same missing non-production environment as ARC-4; needs test users for anon/authenticated/non-member cases).

## Limitations & unresolved

- Runtime authorization tests (the ACs' behavioral half) need an authorized non-production Supabase environment with fixture users — not available to this session; **no production DDL/DML was executed** and none is claimed.
- Foundation migrations 001–004 SQL files are **absent from this repo** (applied live; only names/versions known). Repo↔live drift risk remains until they are committed; reconstructing them from catalogs was deliberately not attempted (would be fabrication-grade).
- docs/07 §4 matrix says messages INSERT policy includes a NOT-blocked subquery; live enforcement of the block check is in the `enforce_message_rules` trigger instead — equivalent outcome, different locus (documentation note only).
- SQL hardening file could not be executed in-sandbox (no psql/Docker/CLI); verification = manual review against live ACL evidence. Apply-then-verify steps are recorded in the migration header.
- No live/backend *data-plane* or device evidence is claimed; catalog metadata only.
