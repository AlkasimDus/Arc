# Phase 4 — Core messaging (text path end-to-end, no FCM yet)

**Goal:** Two signed-in users can hold a persisted text conversation through the app:
inbox lists it, thread sends/reloads, unread clears on open.

## Inputs
Phases 1–3 approved; live schema (Phase 2); docs/04 §E specs; build recipe.

## Scope
1. **`ChatRoutes`** + navigation: `Chat` tab → inbox; `chat/{conversationId}` detail
   route registered in `ArcAppShell` (pattern: `TournamentRoutes.BRACKET_PATTERN`).
   Inbox rows navigate; notification deep-link target exists from here on.
2. **Data layer** `feature/chat/data/`:
   - `ChatRepository` interface + **live Supabase implementation**
     (`conversations`, `messages` via Postgrest; RPCs for pair-upsert, mark-read, inbox).
   - Inbox projection: conversation id, peer profile, last message preview, time,
     unread count (FR-CH-03).
   - Thread pagination: page history newest-first on open + older-on-scroll (FR-CH-02).
   - Send: client-generated UUID PK, insert, optimistic bubble, failure → failed state
     with retry (FR-CH-01/06:1000-char cap, control-char strip, inline validation).
3. **Domain** `feature/chat/domain/`: models (`Conversation`, `Message`, `MessageDraft`),
   send-validation pure functions (length, control chars) — unit-tested.
4. **ViewModels**: `ChatInboxViewModel`, `ChatThreadViewModel` — intents per docs/04
   pattern (open, send, retry, delete-if-in-scope, block/report intents emit navigation
   for now), fake-repository VM tests like SCR-10/11.
5. **UI**: implement Phase 3 composables for real — inbox list (tabs/empty/loading/error),
   thread (bubbles, day dividers, input bar, failed-send row), wired to VMs.
   Keep `ChatScreen` tab placeholder replaced by the real inbox.
6. **Block/report surface (UI only if backend ready):** block/report entry points from
   thread header/profile per docs/04 SCR-17 — call Phase 2 RPCs; confirmations per spec.

## Explicitly OUT
Realtime live-push (Phase 5 — here reload-on-open/manual refresh is acceptable),
voice (6), FCM (7), typing/read receipts unless approved in Phase 1.

## Tests (all green before gate)
- Domain: validation unit tests (cap, control chars, empty/whitespace).
- VM: inbox load/error/retry, send flow with fake repo (optimistic + failure + retry),
  mark-read on open, pagination triggers.
- Content (Robolectric): inbox states, thread states, long-press menu, dialogs — from Phase 3.
- Repository: pure parsing/projection tests where separable; live calls documented for Phase 9.

## Gate
Recipe green (**≥142**), APK assembled + copied, dex check for new classes, commit +
report. **STOP for PO review (two-account manual smoke encouraged here).**
