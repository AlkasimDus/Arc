# Phase 7 Plan — Push Notifications (FCM)

**Status:** PREP ONLY. Phase 7 **execution** starts only after (a) Phase 6 accepted by the
owner and (b) owner Firebase inputs present. Scope is grounded in `phase-7.md` (the
source of truth) and `phase-6-evidence/P6-prep-phase7-agent03.md` (inventory, PASSed
2026-12-19). Nothing in this plan invents scope.

## 1. Hard prerequisites (owner)

| # | Item | State |
|---|---|---|
| P1 | Firebase project (owner already has a Firebase account) | OWNER — console checklist §2 |
| P2 | `google-services.json` for Android app **`com.arc.app`** (applicationId verified `app/build.gradle.kts:23`) | **ABSENT in repo** (MD-verified 2026-12-19). Drop path: Google Drive (MD pulls it) |
| P3 | Commit vs git-ignore for P2 | **OWNER DECIDED 2026-12-19: COMMIT it** (`phase-7.md:11-14` default applies; file contains no secrets — designed to ship in the APK) |
| P4 | Token-table status: `push_tokens` exists (`audit-0.md:61-64`) vs "No device-token table" (`audit-0.md:68`) conflict | Resolved by prep task T3 with LIVE evidence |
| P5 | Quiet-hours rule | **OWNER DECIDED 2026-12-19: NONE in V1** (notifications always send; can add a suppression window later) |
| P6 | Token-write scope: standing "never upsert" rule vs required `push_tokens` upsert-on-login/delete-on-logout (flagged by Agent 01 in ALK-14) | **OWNER DECIDED 2026-12-19: rule = storage-only (the `x-upsert` header)** — `push_tokens` upsert/delete at Phase 7 execution is **AUTHORIZED** per `phase-7.md:14-16` (RLS self-owned verified live by T3); the storage rule itself is unchanged |
| P7 | Server-side send ONE-of (T1 decision brief, ALK-13) | **OWNER APPROVED 2026-12-19: Edge Function on `messages` INSERT** (Agent 03 recommendation). Dedup = message UUID per `docs/09:125-127`; this approval also reconciles the `docs/07:180` vs `docs/09:125` trigger-wording discrepancy in favor of the messages-INSERT Edge Function |

## 2. Owner console checklist (only the owner can do these; MD never touches credentials)

1. console.firebase.google.com → open/create project.
2. **Add Android app → package name `com.arc.app`** → register → download `google-services.json`.
3. Share the file to **Google Drive** as `google-services.json` (MD has Drive read access and will pull it into the repo per P3).
4. Answer **P3** (commit or git-ignore) and **P5** (quiet hours).

Note: any FCM server credential stays in Supabase secrets / Edge Function env — **never in the repo** (governance).

## 3. Prep tasks (read-only — issued as ALK-13 / ALK-14 / ALK-15)

| Task | Agent | Deliverable |
|---|---|---|
| **T1** Server-side send **ONE-of decision brief**: database webhook vs Edge Function vs Supabase-native (if available) — grounded in `docs/07` §2.9, `docs/09:125-127`, connector capability; dedup = message uuid at send time; quiet-hours/privacy constraints; **recommendation table for OWNER approval** (`phase-7.md:14-20` requires documenting the choice) | 03 | `P7-server-send-brief-agent03.md` |
| **T2** FCM **client wiring implementation plan** (file:line, no code): version catalog + `google-services` plugin + firebase-bom/messaging, `MessagingService`, token lifecycle (upsert on login / delete on logout against T3's verified table), single `messages` channel, payload → `chat/{conversationId}` deep link incl. cold start, sender/foreground suppression, unit tests per `phase-7.md` Tests section | 01 | `P7-client-wiring-plan-agent01.md` |
| **T3** **LIVE token-table state** via Supabase connector, **STRICTLY SELECT-only**: `push_tokens` columns/RLS/row count, `notifications` table state, `profiles.notifications_private` default → resolves P4 conflict with live evidence (no writes, no schema changes) | 02 | `P7-token-state-agent02.md` |

## 4. Execution sequence (after Phase 6 acceptance + P1–P3 + P5)

- **E1** implement T2 plan (client wiring) → **E2** implement T1's approved choice + token lifecycle → **E3** dedup + privacy + quiet-hours → **E4** debug-only "send test notification" affordance (`phase-7.md` scope 5) → **E5** unit tests per `phase-7.md` Tests → **E6** manual matrix (background receive, cold/warm tap route, foreground suppress, sender-never-notified, lock-screen private vs content, rapid messages → no dupes).
- **Gate** (`phase-7.md`): recipe green ≥ baseline, APK, commit + report with the manual matrix → **STOP for PO review**.

## 5. Governance (unchanged)

Own branches · no force-push · no master/publication push without owner · **credentials/secrets never in repo** · migrations/RLS only in Phase 8 lane with owner approval · four evidence categories · tests never below baseline · stop-and-report on scope expansion.
