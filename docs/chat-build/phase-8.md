# Phase 8 — Security & privacy (enforcement proven, not assumed)

**Goal:** Every security claim in `docs/09-chat-architecture.md` has an executed proof —
the docs/08 standard applied to chat.

## Inputs
Phase 1 security matrix; Phase 2 schema/RLS; Phase 7 notification privacy.

## Scope
1. **RLS test matrix v2 (execute via Supabase connector `execute_query`):** extend
   docs/11 with adversarial cases discovered since Phase 2:
   - cross-conversation read attempts (user A → conversation B rows),
   - participant-vs-non-participant INSERT, impersonated sender (`sender_id` ≠ auth uid),
   - blocked-pair messaging both directions, unblock restores,
   - message UPDATE/DELETE by non-author, inbox RPC leaking foreign rows,
   - voice object access (if Phase 6 ran): signed URL vs policy, cross-conversation key,
   - report table: reporter can't read moderation state; reported user gets no signal.
2. **Client hardening audit:** secrets scan (only publishable key in APK — verify with
   dex/strings check), no PII in logs (grep logging calls), session handling per docs/06 §8,
   screenshot/privacy for lock screen consistent with Phase 7.
3. **Abuse controls (FR-CH-06):** send rate limit actually enforced server-side (RPC
   counter or policy — prove with a burst test: N inserts → rejection with graceful
   inline error), message length cap enforced in DB (CHECK or trigger) not just UI,
   control-character handling proven.
4. **Block/report UX security:** block applies immediately both ways, no tip-off on
   report, report confirmation copy per docs/04.
5. **Vulnerability checklist sign-off:** IDOR, privilege escalation via RPC params,
   storage enumeration, notification payload leakage, deeplink hijack (route validates
   membership before opening).

## Deliverables
- `docs/11-chat-db-verification.md` §"Phase 8" with every test's real output.
- Any fixes found (schema/RLS/code) — each with a regression test where automatable.

## Gate
All matrix rows PASS with recorded output; recipe green (≥ baseline); APK; commit +
report. **STOP for PO review.**
