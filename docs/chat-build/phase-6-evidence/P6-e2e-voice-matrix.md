# Phase 6 Voice Messaging — Manual E2E Matrix (post-integration only)

**Status:** Test plan only. Execute only after Phase 6 integration is complete and approved for QA. Every **Actual result** field is intentionally blank; no device or end-to-end tests were run.

**Source notes:** The Phase 6 gate expects a real-device record→send→play check, background during upload, and permission-denial path (`docs/chat-build/phase-6.md:27-35`). The 12 acceptance cases and specific expected behaviors are in `docs/chat-build/phase-6-plan.md:48-63`; current-state UX scaffolding is summarized at `phase-6-plan.md:23-25`. The task references a freeze document, but no `*freeze*` file was present in this checkout, so expectations below cite the available Phase 6 plan and explicitly flag gaps rather than inferring freeze decisions.

## Execution metadata (fill during QA)

- Build commit SHA:
- APK SHA-256 / version:
- Device model / Android version:
- Test account(s):
- Tester / date:
- Network setup:
- CI run ID (if used; copy from run annotation):
- Related CI test names / annotation counts:

## Manual end-to-end matrix

| ID | Scenario | Steps to run after integration | Expected result (source citation) | Actual result (leave blank until executed) |
|---|---|---|---|---|
| E2E-01 | Record → cancel | Open a conversation; begin recording; cancel/discard; inspect thread and storage via approved test evidence. | Cancel discards the file and draft; creates no message row and no storage object (`docs/chat-build/phase-6-plan.md:52-53`). Phase 6 also requires discard action (`docs/chat-build/phase-6.md:14-17,24-25`). | |
| E2E-02 | Record shorter than 1 second | Start recording, stop before 1000 ms, attempt send; inspect UI/thread. | Recording floor `<1000 ms` is rejected (`docs/chat-build/phase-6-plan.md:52`; recorder discard/floor behavior also noted at `phase-6-plan.md:24`). Whether rejection is silent vs inline must follow approved design; no extra outcome inferred. | |
| E2E-03 | Full record → send → upload → message appears → playback | Record 1–60 s, send; observe upload/progress and message row in intended conversation; play, pause, seek, leave screen and return. | 1–60 s produces file/duration/peaks; secure object uses `{conversationId}/{messageId}.m4a`; recipient sees voice bubble in correct thread; playback supports play/pause/seek/duration, single concurrent, no autoplay, pause on dispose (`docs/chat-build/phase-6-plan.md:52,54-57`; upload→insert and playback scope `docs/chat-build/phase-6.md:18-23`). | |
| E2E-04 | Retry after network loss | Record and start send; interrupt network during upload; restore network and retry without re-recording; inspect draft/message state. | Upload failure leads to retry with draft intact; download failure shows inline error and retry; no orphan message row (`docs/chat-build/phase-6-plan.md:60`; `docs/chat-build/phase-6.md:18-20`). Plan risk R1 notes upload-then-insert orphan risk and idempotent same-key retry (`phase-6-plan.md:69`). | |
| E2E-05 | 60-second auto-stop | Record continuously through the cap; observe recorder state and resulting clip duration. | Recording auto-stops at 60 s (`docs/chat-build/phase-6-plan.md:52`; UI spec summary says 60 s auto-stop at `phase-6-plan.md:24`). | |
| E2E-06 | Inbox voice label | Send a voice message; navigate back to inbox and inspect preview row and duration formatting. | Preview is `Voice message (m:ss)` (`docs/chat-build/phase-6-plan.md:55`; Phase 6 client scope references inbox preview at `phase-6-plan.md:37`). | |
| E2E-07 | Second-account realtime receive | Send as account A while account B has the same conversation open; verify new voice message arrives, then open/reload as B. | Member recipient sees the voice bubble in the correct conversation; voice row arrives over existing channel/backfill and existing text/realtime suite stays green (`docs/chat-build/phase-6-plan.md:55-56`). | |
| E2E-08 | Background during upload / return | Start voice upload, background app during transfer, return after completion and inspect message/draft state. | This is explicitly a Phase 6 manual gate test (`docs/chat-build/phase-6.md:31-32`). Exact lifecycle result is not stated there; use approved design as authority and record it before running. | |
| E2E-09 | Lock-screen/background behavior | With screen locked/backgrounded, exercise the supported state only after approved design defines whether recording/upload continues or pauses; unlock and inspect. | **TODO/BLOCKED:** Phase 6 sources specify background during upload (`phase-6.md:31-32`) but do not define lock-screen behavior. Freeze document referenced by task was absent in this checkout. Owner/design decision required; do not assume background recording behavior. | |
| E2E-10 | Voice bubble waveform and scrubber | Open received/sent voice bubble; inspect waveform, duration, seek through clip; verify playback controls and second playback interaction. | Bubble has play/pause, waveform (`audio_peaks`), scrubber and duration (`docs/04-ui-ux-spec.md:87`); playback acceptance includes play/pause/seek/duration and one active player (`docs/chat-build/phase-6-plan.md:57`). | |
| E2E-11 | Permission denied | Revoke microphone permission; attempt to start recording; deny rationale request and use Settings route if offered. | Phase 6 manual report includes permission denial path (`docs/chat-build/phase-6.md:31-32`); exact UX expected by SCR-23 includes rationale + Settings deep link as summarized in `docs/chat-build/phase-6-plan.md:24`. | |
| E2E-12 | Offline cached playback and logout | Download/play a voice message; go offline and reopen; then log out and inspect cache behavior. | Offline reopen plays cached audio and logout evicts cache (`docs/chat-build/phase-6-plan.md:58`). | |
| E2E-13 | Unauthorized cross-conversation attempt | As non-member, request/download object for another conversation using own auth context; record status/result via authorized test process. | Non-member download should return 400/403; cross-conversation key denied (`docs/chat-build/phase-6-plan.md:59`). This is a controlled security test, not permission to alter backend policies. | |
| E2E-14 | Text/realtime regression | Run the established Phase 6 regression suite and a two-account text conversation while voice cases are exercised. | Existing baseline remains green (275 tests per plan); text send/receive/retry unchanged (`docs/chat-build/phase-6-plan.md:28,56,62`). | |

## Execution record

- Cases executed (IDs):
- Deviations / defects:
- Evidence links/artifacts (redact PII):
- Owner/design questions resolved before execution:

**Stop condition:** Do not execute or fill Actual results until Phase 6 integration is complete; this document is a blank manual matrix only (`docs/chat-build/phase-6.md:34-35`; task specification). The freeze referenced by the task was unavailable in the checkout; unresolved freeze-dependent behavior is marked TODO/BLOCKED rather than guessed.
