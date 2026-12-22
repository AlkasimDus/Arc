# Phase 1 — Chat system architecture (design only, NO CODE)

**Goal:** One approved architecture document that every later phase implements verbatim.

## Inputs
`docs/chat-build/audit-0.md`, PRD `docs/03` §4.4, docs/04 §E, docs/05, docs/06, docs/07/08,
SEFBubble capability table.

## Deliverable
**`docs/09-chat-architecture.md`** containing:
1. **Scope statement** — V1 feature list with explicit IN/OUT (voice?, read receipts?,
   typing?, group chat OUT, media/images OUT unless PO says otherwise).
2. **Data model** — ERD for: `profiles` (exists? verify), `conversations`,
   `conversation_participants`, `messages`, `message_state`/receipts (if in scope),
   `blocks`, `reports` (moderation queue), voice asset metadata (if voice in).
   Keys, FKs, indexes (inbox sort by last-message, message pagination by conversation+created_at),
   and `updated_at` triggers for realtime.
3. **Message lifecycle** — states and transitions: draft (voice) → uploading → sent →
   delivered → read (only if receipts in scope); edit/delete policy for V1
   (recommend: delete-for-everyone within N minutes, no edit, or none — justify from
   SEFBubble audit); idempotency (client UUID PK) and ordering (server `created_at` +
   client sequence guard).
4. **Conversation lifecycle** — creation on first message (FR-CH-01), uniqueness guard
   (pair upsert RPC), inbox query with unread counts + preview (FR-CH-03), archive/hide
   on block (FR-CH-04).
5. **Realtime design** — channel strategy per conversation (postgres_changes vs broadcast),
   resume/reconnect behavior, backfill pagination (history on login, FR-CH-02),
   <1 s delivery budget.
6. **Notification design (FCM)** — payload shape (conversation_id, sender, preview vs
   privacy mode), dedup key, tap → deep link to `chat/{conversationId}`, lock-screen
   privacy, foreground vs background paths. Mark Firebase project dependency as Phase 7 input.
7. **Security model** — RLS policy matrix (who can SELECT/INSERT/UPDATE which rows),
   block enforcement server-side, rate limiting for sends (FR-CH-06), storage policies
   for voice (if in), report table rules (reporter-visible, reported-not-tipped-off).
8. **Module/package layout** — exact files to create under `feature/chat/`
   (data/domain/ui), ViewModel contracts, routes to add in `TournamentRoutes`-style
   `ChatRoutes`, strings namespace `chat_*`.
9. **Test strategy per phase** — what is unit-tested (pure logic), VM-tested (fakes),
   Robolectric UI-tested, connector-verified (RLS), and what stays manual until Phase 9.
10. **Traceability table** — every FR-CH-01..06 + SEFBubble checklist item → phase(s)
    that deliver it.

## PO CHECKPOINT
Present the doc; **voice, receipts/typing, and delete/edit policy are approved or cut
here** — later phases may not re-litigate scope.

## Out of scope
Code, migrations, UI.

## Gate
`docs/09-chat-architecture.md` committed; PO approval recorded in the report; baseline
still green. **STOP for approval before Phase 2.**
