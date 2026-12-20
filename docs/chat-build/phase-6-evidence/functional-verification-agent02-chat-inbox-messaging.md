# Functional Verification — Area 02: Chat inbox, conversations & messaging

**Audit:** Arc Phase 0–5 functional verification (pre-Phase 6) · **Date:** 2026-12-19
**Baseline:** `arena/7c78580b-first-repo` @ `e0c922044f1d83a460f359ce4769c44eb8ef3d0e` (PR #17 OPEN)
**Assigned area:** Agent 02 (Khadija) per audit team mapping.

> **Investigator transparency:** Agents 01–06 sessions were not activated for this audit and no
> self-published agent reports existed at audit time. Agent 07 (MD) performed this investigation
> directly as lead auditor. These are MD's own findings, not agent self-evidence.

**Evidence basis:** static inspection at baseline SHA · executed tests = run
[`50588425736`](https://github.com/AlkasimDus/First-repo/actions/runs/50588425736) (SUCCESS @
`6df1452`): compile exit 0, **275 passed / 0 failed / 0 errors / 0 skipped** (36 XML files).
Local re-execution BLOCKED (no JDK). No device evidence for any item below.

## 1. Chat inbox (SCR-16 / SCR-22)

| Field | Finding |
|---|---|
| Source | `feature/chat/ChatScreen.kt` (real `ChatInboxViewModel` wiring + ON_RESUME refresh), `ChatInboxViewModel.kt` (157 L), `ChatInboxContent.kt` (294 L), `data/SupabaseChatRepository.kt` (`chat_inbox` RPC at :122), `ChatModels.kt` |
| Tests | `ChatInboxViewModelTest.kt` (9), `ChatInboxContentTest.kt` (6) |
| Inspected | load→UI-state mapping, error+retry, navigation to `chat/{conversationId}`, search filter (name/username, case-insensitive), unread filter, silent resume refresh, live-event coalesced refresh, single subscription + cleanup on clear |
| Actually tested | 9 VM tests with fake repo/event source; 6 Robolectric content tests (loaded/loading/empty/error/search-no-match states, filter chips) |
| Result | PASS |
| Limitations | Fake repository — the live `chat_inbox()` RPC path (projection, blocked-pairs exclusion) is **not executed** in app tests; its server behaviour is separately verified (area 03, `docs/11` Test B). No device rendering evidence |
| **Status** | **PARTIALLY VERIFIED** |

## 2. Conversation thread (SCR-17)

| Field | Finding |
|---|---|
| Source | `ChatThreadScreen.kt` (hiltViewModel wiring), `ChatThreadViewModel.kt` (601 L), `ChatThreadContent.kt` (714 L), `ChatComponents.kt`, `ChatDialogs.kt`, `ChatRoutes.kt`, `data/SupabaseChatRepository.kt` (messages select/insert, `mark_conversation_read` RPC :280, blocks :293, reports :308) |
| Tests | `ChatThreadViewModelTest.kt` (**36**), `ChatThreadContentTest.kt` (14), `ChatDomainTest.kt` (16), `ChatMergeTest.kt` (8), `ChatProjectionTest.kt` (4), `ChatDialogsTest.kt` (3) |
| Inspected | open/load header+history+mark-read; optimistic send → acked SENT; whitespace/over-cap (1000) rejection; failed send + rate-limit snackbar; keyset pagination `loadOlder`; long-press action sheet; block confirm/fail; report message; realtime subscribe only after successful load; out-of-order/duplicate/LIVE-backfill/resume handling; peer read broadcast → READ tick; typing indicator + throttle; serialized send queue; auto-retry on LIVE for network failures only |
| Actually tested | 36 VM tests (scripted fake event source), 14 Robolectric content tests (day groups, ticks, failed-send retry, a11y labels, mic↔send swap, recording strip, voice bubble render, jump-FAB), 16 domain tests (control-char strip, emoji, 1000-cap, receipts, time labels, grouping), 8 merge tests (uuid dedup/union/order), 4 timestamp-projection tests |
| Result | PASS — largest test surface in the app |
| Limitations | All against fakes; live Supabase insert/select/realtime round-trip not executed in CI; typing/read-receipt broadcast behaviour verified only through fakes (server side of read state verified in area 03) |
| **Status** | **PARTIALLY VERIFIED** |

## 3. Message validation & domain rules

| Field | Finding |
|---|---|
| Source | `feature/chat/domain/ChatDomain.kt` (314 L) |
| Tests | `ChatDomainTest.kt` (16) |
| Inspected | control-character strip (emoji preserved), blank-after-strip → Empty, 1000-char cap, draft uuid freshness, read-receipt derivation, list/day time formatting, bubble-grouping (30 min same-sender), day buckets, unread inbox row mapping |
| Result | PASS (pure functions — deterministic) |
| **Status** | **VERIFIED** (pure-function scope; no environment dependency) |

## 4. Voice-message UI scaffolding (SCR-23 UI only — Phase 6 scope)

| Field | Finding |
|---|---|
| Source | `ChatModels.ChatVoiceUi`, `ChatComponents.VoiceWaveform` (:101) + custom mic glyph (:138), `ChatThreadContent` recording strip (:174) / voice bubble (:324–437), inbox `voiceDurationLabel` |
| Tests | `ChatThreadContentTest`: `emptyInputShowsMicFAB`, `voiceBubbleRendersPlayControlAndDuration`, `recordingStripReplacesInputAndEmitsActions`, `typingInputSwapsToSendAndShowsCounter` |
| Actually tested | static rendering + intent emission of the voice UI states |
| Result | PASS |
| Limitations | **No recorder engine, no RECORD_AUDIO permission in `AndroidManifest.xml`, no playback** — explicitly Phase 6 (`docs/04` SCR-23 "permission + recorder logic land Phase 6"). DB schema/bucket ready (area 03) |
| **Status** | UI **VERIFIED** (render-only); recording/playback **NOT IMPLEMENTED** (by Phase 6 scope) |

## 5. Block / report / confirmations (SCR-24/25)

| Field | Finding |
|---|---|
| Source | `ChatDialogs.kt`, `ChatThreadViewModel` (block confirm → exit thread; report passes message context), `SupabaseChatRepository` (blocks/reports inserts) |
| Tests | `ChatDialogsTest.kt` (3), VM tests: block success/failure, report confirm, long-press menu, header overflow |
| Result | PASS (client-side); server enforcement verified area 03 (`docs/08` N6, `docs/11` Test B) |
| **Status** | **PARTIALLY VERIFIED** (client flow + DB enforcement verified separately; live insert path untested) |

## 6. Journeys & backend dependencies

- Journey: tab → inbox (resume refresh) → open thread → history + mark-read → realtime live sync → send/retry/pagination → block/report → back.
- Backend: `chat_inbox()`, `mark_conversation_read()`, tables `conversations`/`messages`/`profiles`/`blocks`/`reports`, realtime `postgres_changes`, rate-limit trigger (server) — all anon-key + RLS.
- FCM push: explicitly OUT (phase plan) — messages sync only while app alive; no background push.

## 7. Gaps / defects (area 02)

1. **No live end-to-end messaging test** (two accounts, real backend) executed or recorded — `docs/chat-build/phase-4.md` gate ("two-account manual smoke") and `phase-5.md` manual checklist (two devices, background→foreground, airplane mode) have **no recorded results** in the repo.
2. No device evidence for inbox/thread rendering or realtime behaviour.
3. FCM/background notification absent (planned, not a regression).
4. Typing/read-receipt live broadcast behaviour between two real clients unverified.
