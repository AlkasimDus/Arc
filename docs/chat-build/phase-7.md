# Phase 7 — Push notifications (FCM — absorbs old queue item D2)

**Goal:** SEFBubble-grade notifications: right conversation, right content, no dupes,
lock-screen privacy respected.

## Inputs
Phase 1 notification design; **PO CHECKPOINT from Phase 0: Firebase project +
`google-services.json`** (hard prerequisite — if missing, stop and ask); docs/04 SCR-17/20.

## Scope
1. **Firebase wiring:** add `google-services` plugin + `firebase-bom` + `messaging` to
   the version catalog/build files; `google-services.json` placed in `app/` (confirm
   with PO whether it may be committed or must be git-ignored — default: commit is
   acceptable for debug builds, PO decides); FCM token registration tied to Supabase
   `profiles` (device-token table if Phase 1 designed one — upsert on login, delete on
   logout).
2. **Server side:** since V1 has no custom server, choose ONE from Phase 1 (document
   the choice): database webhooks / Edge Function triggered on message insert to send
   FCM, or Supabase-native approach if available — with **dedup** at send time
   (one notification per message id) and quiet-hours/privacy handling per Phase 1.
3. **Privacy:** notification content follows the Phase 0 answer — private mode shows
   sender only (or nothing) on lock screen; in-app expanded preview when open.
   Use notification channels with correct importance; no duplicate channels.
4. **Dedup + routing:** `conversationId` in payload; tap → `chat/{conversationId}`
   (deep link through `ArcAppShell`, works from cold start); suppress notification for
   the sender; suppress when thread is foreground-visible; inbox badge sync (FR-CH-03)
   — unread counts stay server-derived, notifications never become the source of truth.
5. **Testing affordances:** a debug-only "send test notification" path (RPC or local
   trigger) so QA doesn't need two devices for every case.

## Tests
- VM/service: payload → intent parsing (valid, missing fields, unknown conversation),
  dedup logic, privacy-mode rendering decision — pure/unit tests.
- Content: notification-adjacent in-app surfaces (if any new state).
- Manual matrix in report: background receive, tap routes correctly (cold/warm),
  foreground suppress, sender-never-notified, lock-screen private vs show-content,
  rapid messages → no duplicates.

## Gate
Recipe green (≥ baseline), APK, commit + report with the manual matrix.
**STOP for PO review.**
