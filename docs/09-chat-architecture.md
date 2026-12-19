# Stage 9-D — Chat System Architecture (Arc)

**Date:** 2026-12-18 · **Status:** DRAFT for PO approval (Phase 1 gate)
**Depends on:** `03-prd.md` §4.4 (FR-CH-01..06) · `04` §E (SCR-16/17) · `05` (bubble/input) ·
`06` (stack) · `07` §2.7–§5 (live chat schema + RLS — **already applied**) · `08` (verification
method) · `docs/chat-build/audit-0.md` (findings + locked PO answers).

---

## 1. Scope statement (LOCKED — Phase 0 answers, 2026-12-18)

**IN (V1):**
1. 1:1 text messaging with persisted history (FR-CH-01/02)
2. Inbox with unread counts + preview + block-aware filtering (FR-CH-03/04)
3. Report flow to moderation queue (FR-CH-05)
4. Input validation + server-side send rate limit (FR-CH-06)
5. **Voice messages** (record → upload → play; SEFBubble "draft" parity) — Phase 6
6. **Read receipts + typing indicators** — designed here (§3/§5), delivered Phase 5
7. FCM push with **privacy setting (default = hidden content)**, dedup,
   tap→conversation routing — Phase 7
8. Block/report UI entries, long-press Copy/Report (docs/04 SCR-17)

**OUT (V1):** group chat · image/file messages · **message edit/delete** (docs/04 menu is
Copy/Report only; docs/07 §2.7 already forbids client UPDATE/DELETE — revisit post-V1) ·
ephemeral/vanish mode · voice calls · message search beyond inbox filter · reactions.

**SEFBubble reference:** checklist-only design path (PO checkpoint 2) — every checklist
item maps in §10.

## 2. Foundation: what already exists (verified live, this session)

Stage 7's plan is **already applied** — migrations `001–004` created all 13 tables
(connector-verified): chat-relevant = `profiles`, `conversations`, `messages`, `blocks`,
`reports`, `notifications`, `push_tokens`, with RLS on all of them (27 policies),
triggers `touch_conversation` + `enforce_block_on_message`, and the docs/07 §4 RLS
matrix for `conversations`/`messages`/`blocks`/`reports`.

Reused as-is (design decisions from docs/07, still correct):
- **Canonical pair:** `conversations.user_a < user_b` CHECK + UNIQUE — no duplicate pairs.
- **Messages:** uuid PK (client may supply its own uuid for idempotency — Postgres
  DEFAULT applies only when omitted), `body` CHECK 1–1000, index
  `(conversation_id, created_at)`, direct INSERT via RLS (sender = me ∧ member ∧
  NOT blocked ∧ length) — no chat RPC needed for the happy path.
- **Safety:** `blocks` composite PK; `reports` insert-only by reporter, no read-back
  (confirmation is client-side only → no tip-off, FR-CH-05).
- **Push:** `push_tokens` (user, token, platform=android, unique); product choice
  (docs/07 §2.9): **new messages create push only, never an `notifications` row**
  (avoids inbox spam).

## 3. Scope deltas — the ONLY schema changes (migration `005_chat_v1`)

| # | Change | Why |
|---|--------|-----|
| D1 | `messages.body` → **nullable**; new CHECK `exactly one of (body, audio_url)` | voice messages carry audio instead of text |
| D2 | `messages` + `audio_url text`, + `audio_duration_ms int` (CHECK 1000–60000), + `audio_peaks smallint[]` NULL | voice metadata (Phase 6) |
| D3 | `conversations` + `user_a_last_read_at timestamptz`, + `user_b_last_read_at timestamptz` (NULL = never) | read receipts + unread counts (checkpoint 5) |
| D4 | `profiles` + `notifications_private boolean NOT NULL DEFAULT true` | lock-screen privacy setting, **default hidden** (checkpoint 4) |
| D5 | New trigger `enforce_send_rate`: BEFORE INSERT on `messages` — > **30 sends / 60 s per sender** → `RAISE EXCEPTION` (SQLSTATE mapped to `AppError`) | FR-CH-06 server-side rate limit (currently missing) |
| D6 | New RPC `mark_conversation_read(p_conversation uuid)` — sets the caller's own `*_last_read_at = now()` (membership checked) | single safe write path for D3 |
| D7 | New RPC `chat_inbox()` → rows `(conversation_id, peer_id, peer_name, peer_username, preview, last_message_at, unread_count)` for the caller, **excluding blocked pairs** (either direction) | unread + preview without N+1; block filter server-side (FR-CH-03/04) |
| D8 | Storage bucket **`chat-audio`** (private) + storage policies: read = conversation member (path prefix `{conversation_id}/…`), write = auth'd (client uploads, then inserts message row) | Phase 6 |

Typing indicators need **no schema** (ephemeral broadcast, §5). Nothing else changes —
Phase 2 = apply `005_chat_v1` + full re-verification of old *and* new policies.

## 4. Message lifecycle

```
[voice only] DRAFT ──record──▶ UPLOADING ──ok──┐ ▼ │
[all]        (compose) ──send──▶ PENDING ──insert ack──▶ SENT ──peer receives──▶ DELIVERED ──peer last_read ≥ ts──▶ READ
                                     │
                                     └──fail──▶ FAILED (retry keeps client uuid → idempotent)
```
- **States client-side:** `PENDING` (optimistic bubble, clock icon) → `SENT` (server
  ack: insert confirmed or realtime echo of own uuid) → `READ` (peer's
  `*_last_read_at >= message.created_at`) → `FAILED` (retry re-sends same uuid;
  duplicate insert = no-op via PK).
- **DELIVERED** is implicit (row exists server-side = delivered to peer's device
  history); ticks: pending clock → single tick (sent/delivered) → double tick (read).
  *Deviation note:* docs/04 SCR-17 says "V1: delivered tick only" — **superseded by
  checkpoint 5** (receipts in V1); Phase 3 updates that row.
- **Ordering:** display order = server `created_at` (ties broken by uuid); client never
  trusts local clock for order. Rapid sends preserve insertion order via ack sequence.
- **Edit/delete:** none (§1 OUT). Long-press = Copy / Report only (docs/04 SCR-17).

## 5. Realtime design (FR-CH-02: < 1 s, recoverable)

**Channel per open thread:** `conversation:{id}` carrying two mechanisms:
1. **`postgres_changes` INSERT on `messages`** (filtered `conversation_id=eq.{id}`,
   RLS-scoped by the subscriber's JWT) → append to thread; own uuid already rendered
   optimistically → **dedup by message uuid** (idempotent merge, never double-render).
2. **`broadcast` events** on the same channel (no DB writes):
   - `typing {user_id}` — sender emits every ~2 s while composing; receiver shows
     indicator for 3 s after last event; never persisted.
   - `read {user_id, at}` — emitted after `mark_conversation_read` succeeds → peer's
     thread flips bubbles to READ without refetch.

**Inbox:** `chat_inbox()` RPC on (a) app resume, (b) thread close, (c) any `messages`
INSERT received while inbox visible (subscribe to `postgres_changes` on `messages` for
the visible set, or refetch — Phase 5 picks the cheaper; the RPC guarantees correctness).

**Recovery:** on reconnect/resume → resubscribe + **keyset backfill**
(`WHERE conversation_id = ? AND created_at > :last_seen ORDER BY created_at`) applied
with the same uuid-dedup merge → gap-free before live events apply. Subscription
lifecycle = open on thread enter, close on leave (leak audit in Phase 10).

**Budget:** insert → peer render < 1 s normal network; sender ack path never waits on
realtime (insert ack is authoritative).

## 6. Conversation lifecycle

- **Create on first message (FR-CH-01):** app calls ensure-conversation =
  INSERT `conversations (user_a, user_b)` canonical order; on unique-violation →
  SELECT existing (race-safe). Entry points: profile "Message" (SCR-18), post-match
  shortcut, inbox empty-state CTA.
- **Block (FR-CH-04):** `blocks` row (either direction) → RLS INSERT policy on
  `messages` denies both ways + `enforce_block_on_message` trigger backstop + inbox
  RPC excludes the pair + thread UI exits on block (docs/04 SCR-17).
- **Unread (FR-CH-03):** `unread_count = COUNT(messages WHERE conv AND sender ≠ me
  AND created_at > my_last_read_at)` — inside `chat_inbox()`; opening a thread calls
  `mark_conversation_read` → badge clears (acceptance: accurate after open).

## 7. Notification design (FCM — Phase 7 input; checkpoint 3 = Firebase ready)

- **Trigger:** Edge Function on `messages` INSERT (docs/07 §2.9 choice; connector
  `create_edge_function` available). **Dedup key = message uuid** (exactly one push per
  insert by construction; redelivery guarded by idempotency key in the function).
- **Payload:** `{ title, body, conversation_id, message_id, sender_id }` where `body`
  is **preview text iff `profiles.notifications_private = false`, else the sender's
  display name only** (e.g. "New message from {name}") — lock-screen content follows
  the setting (checkpoint 4: default hidden). In-app expansion shows full text when the
  app is open (Android style/BigText set from the same flag).
- **Routing:** tap → deep link `chat/{conversation_id}` (route from Phase 4; cold-start
  → nav graph → thread; validates membership via `chat_inbox`/RPC before render).
- **Suppression:** never push to `sender_id`; suppress when thread is foreground-open
  (app-side `conversation:{id}` visible); inbox badge stays server-derived (unread
  counts) — push is never the source of truth.
- **Channels:** one channel `messages` (importance default), no duplicates.
- `push_tokens` upsert on login, delete on logout (table exists, RLS self-managed).

## 8. Security model (delta view over docs/07 §4)

| Concern | Enforcement |
|---|---|
| Read own conversations only | existing RLS (participants) + `chat_inbox()` membership-scoped |
| Send as self only, into own conversations, unblocked, 1–1000 chars | existing RLS INSERT policy (all four conditions) |
| Rate limit ≤30/60 s | **NEW** trigger D5 (server-side; app maps error → inline feedback, FR-CH-06) |
| Block both directions | RLS subquery + trigger (existing) + inbox filter D7 + UI |
| No tip-off on report | `reports` insert-only, no SELECT for reporter (existing) |
| Read-mark only own side | **NEW** RPC D6 (sets only caller's column) |
| Voice files | private bucket D8: read = conversation member (path-prefix policy), no public URLs |
| Secrets | publishable key only in APK; Edge Function secrets via `create_secrets` (Phase 7) |
| No PII in logs | app logs message ids/conversation ids only (Phase 8 audit) |

## 9. Module / package layout (exact files)

```
feature/chat/
├── ChatRoutes.kt                     # list + "chat/{id}" (Phase 4)
├── data/
│   ├── ChatRepository.kt             # interface (AppResult-based)
│   ├── SupabaseChatRepository.kt     # Postgrest + RPCs + storage (Phase 4/6)
│   ├── ChatRealtimeSource.kt         # channel mgmt, dedup, backfill (Phase 5)
│   ├── ChatDto.kt / mappers
│   └── ChatDataModule.kt             # Hilt @Provides (pattern: TournamentDataModule)
├── domain/
│   ├── ChatModels.kt                 # Conversation, Message, MessageState, Peer…
│   ├── MessageValidator.kt           # pure: length, control-char strip, voice limits
│   └── ChatInboxRow.kt projections
├── ui/
│   ├── inbox/   ChatInboxScreen.kt + ChatInboxViewModel.kt (+Content)
│   ├── thread/  ChatThreadScreen.kt + ChatThreadViewModel.kt (+Content)
│   ├── components/  MessageBubble, DayDivider, InputBar, VoiceRecorderSheet,
│   │                AudioBubble, TypingIndicator, StatusTick, ConversationRow
│   └── report/  ReportDialog (reuses safety tables)
└── notifications/ (Phase 7)  ChatFirebaseMessagingService.kt, payload parser (pure)
```
- Strings namespace **`chat_*`** (messages in `strings.xml`, validated after edits).
- Routes object mirrors `TournamentRoutes`; navigation registered in `ArcAppShell`
  (hidden bottom bar for increments — same rule as tournaments).
- VM contracts: `ChatInboxState/Intent`, `ChatThreadState/Intent` — `onAction` pattern,
  fake-repo VM tests, stateless `XxxContent` Robolectric tests (SCR-08..11 pattern).

## 10. Test strategy per phase

| Phase | Layer | What |
|---|---|---|
| 2 | SQL (connector) | `005` applied; deny-tests: rate trigger fires, cross-pair insert denied, blocked insert denied both directions, `mark_conversation_read` only own column, `chat_inbox` excludes blocked, voice path policies — docs/08-style evidence in `docs/11` |
| 3 | Robolectric content | inbox/thread/voice-sheet/dialog component states (from specs) |
| 4 | domain+VM+content | validator (text+voice limits), send flow (optimistic/ack/fail/retry idempotent), inbox load/unread/mark-read, pagination |
| 5 | VM scripted events | out-of-order/duplicate events, reconnect backfill, rapid sends, read/typing event handling |
| 6 | VM + manual | recording state machine, draft persistence, upload progress/fail, single-active playback |
| 7 | pure unit | payload→intent parsing, privacy flag logic, dedup guard, suppression rules |
| 8 | connector matrix | adversarial RLS/RPC/trigger matrix (docs/11 §Phase 8) |
| 9 | manual/e2e | two accounts, offline, slow net, push matrix (qa-9.md) |
| 10 | perf/a11y | EXPLAIN indexes, subscription churn, TalkBack, contrast,200% font |

## 11. Traceability

**PRD:** FR-CH-01 → §6 create-on-first + P4 · FR-CH-02 → §5 + P4/P5 · FR-CH-03 → §6 +
P4 · FR-CH-04 → §6/§8 + P2/P8 · FR-CH-05 → §8 + P2/P4/P8 · FR-CH-06 → D5 + P2/P4/P8.

**SEFBubble checklist:**1:1 → P4 · text → P4 · voice drafts → P6 (D1/D2/D8) ·
conversation/contact mgmt → P4 (inbox RPC D7) · Supabase auth+RLS → P2/P8 (existing +
D-deltas) · FCM → P7 (§7) · lock-screen privacy → P7 (D4, default hidden) ·
dedup → §7 message-uuid key · tap→conversation → §7 + P4 route · **receipts/typing →
§4/§5 (P1 design), P5 delivery**.

## 12. Deviations & decisions log (for the approval checkpoint)

1. **Receipts derived, not per-message rows:** READ = peer's `*_last_read_at ≥ ts` —
   zero write amplification, one RPC (D6), one broadcast.
2. **No edits/deletes** (matches docs/04 menu + docs/07 policy) — locked unless PO says
   otherwise at approval.
3. **Rate limit via trigger, not RPC** — keeps docs/07's direct-INSERT happy path;
   error mapped to inline feedback.
4. **`notifications` table stays unused for chat** (docs/07 product choice: push only).
5. **docs/04 SCR-17 "delivered tick only" superseded** by checkpoint 5 — Phase 3 edits
   the row when extending §E.
6. **Audit correction:** `audit-0.md` GAP #3 ("no chat tables") was wrong — tables exist
   (applied in `001–004`); Phase 2 = additive `005` + verification, not greenfield.
   (Corrected in the same commit as this doc.)
