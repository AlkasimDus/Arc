# Phase 2 — Database & backend (schema, RPCs, RLS — live Supabase)

**Goal:** Chat schema applied to project `eArena` and verified like docs/08 was — with
every RLS deny-test executed for real.

## Inputs
Approved `docs/09-chat-architecture.md`, docs/07/08 patterns, Supabase connector
(`create_migration`, `execute_query`).
**Foundation note:** chat tables already exist live (migrations `001–004` applied the
docs/07 plan) — Phase 2 is the **additive `005_chat_v1`** from architecture §3 (D1–D8)
plus re-verification of existing chat policies, not a greenfield schema.

## Tasks
1. **Migrations in-repo:** create `supabase/migrations/` and commit each SQL file
   (e.g. `2026xxxx…_chat_core.sql`) BEFORE or WITH applying — the repo is the source of
   truth; the connector applies the same SQL.
2. Apply schema: tables + FKs + indexes + `updated_at` triggers from the approved ERD.
3. Apply RPCs: pair-conversation upsert (create-on-first-message, unique per pair),
   send-path helpers if chosen, inbox query (unread count + last message preview),
   mark-read, block/unblock, report-submit — exactly as Phase 1 specified.
4. Apply RLS: enable on every table; policies per the Phase 1 security matrix.
   Conversation/participant visibility only for members; messages insert only as self,
   only into member conversations; block denies pair messaging server-side; reports
   insert-only for reporter with no read-back of moderation state.
5. Seed nothing user-facing; test identities from docs/08 (`alice_dev`/`bob_dev`) may be
   used ONLY if needed for verification and must be documented.
6. **Verification matrix (execute for real, record results):**
   - Positive: member can SELECT conversation/messages; sender INSERT succeeds.
   - Negative: non-member SELECT denied; INSERT as other user denied; blocked pair
     INSERT denied; UPDATE/DELETE of others' messages denied (if policy says so);
     report table: reporter cannot SELECT their report back if Phase 1 says so.
   - Structural: `pg_policies` listing, index existence, RPC `prosrc` read-back.
7. Write **`docs/11-chat-db-verification.md`** in the docs/08 style: applied list,
   positive/negative/structural results with actual outputs, decisions, open items.

## Out of scope
Any Kotlin code, UI, notifications.

## Definition of done (gate)
- All migrations committed under `supabase/migrations/` and applied via connector.
- `docs/11-chat-db-verification.md` complete — every deny-test shown with real output.
- App build untouched → baseline still **142/142** (run the recipe anyway).
- Commit + report in README format. **STOP for PO review.**
