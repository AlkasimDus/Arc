# Phase 5 — Realtime messaging (live sync + recovery)

**Goal:** Messages appear on the peer device <1 s (FR-CH-02) with correct behavior across
background/foreground, reconnects, and rapid paging.

## Inputs
Phase 4 code; Phase 1 realtime design; Supabase Realtime dependency (already in Gradle).

## Scope
1. **Channel layer** `feature/chat/data/RealtimeChatSource` (or per-conversation
   subscription manager): subscribe on thread open, unsubscribe on close; postgres_changes
   (or broadcast, per Phase 1) filtered to the conversation; insert events append to the
   thread VM state idempotently (client UUID dedup — never double-render).
2. **Connection recovery:** resubscribe on reconnect/resume; gap-fill via keyset
   pagination (anything after last known `created_at` backfilled before live events apply);
   app background → foreground refetch (docs/06 resume pattern).
3. **Inbox live updates:** last-message + unread refresh on events for visible rows
   (simplest correct: refresh inbox on any conversation event; optimize only if needed).
4. **Delivery/send pipeline hardening:** in-flight ordering (rapid sends preserve order),
   retry queue behavior on transient failures, no lost sends on brief disconnect.
5. **Presence/typing/read receipts:** ONLY if approved in Phase 1 — otherwise explicitly
   documented as out.

## Tests
- VM tests with a scripted fake event source: out-of-order events, duplicate events,
  reconnect gap + backfill, rapid consecutive sends, event after leave-screen.
- Pure-function tests for merge/dedup/keyset logic.
- Content tests unchanged unless new states (e.g., "reconnecting" inline chip).
- Manual checklist for the report: two devices/emulators, background→foreground,
  airplane-mode toggle, rapid-fire sends.

## Gate
Recipe green (≥ baseline), APK, commit + report with the manual checklist results.
**STOP for PO review.**
