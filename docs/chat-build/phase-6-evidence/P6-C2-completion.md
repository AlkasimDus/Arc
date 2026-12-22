# P6-C2 Completion Evidence — Capture, Playback, Drafts & Lifecycle

**Task:** P6-C2 · Capture and playback UI, draft persistence, and voice-session lifecycle
**Implementation:** C2 changes integrated on `arena/7c78580b-first-repo`
**Validated application-source head:** `191b2e5c1d6b98312d9e5674a40d7cb2f8472dd0`
**Evidence status:** **C2 implementation and automated-test gate passed.** This is not whole-Phase-6 acceptance and does not authorize C3 or Phase 7.

## 1. Scope and implementation evidence

The implementation follows `docs/chat-build/phase-6-interface-freeze.md` and its OD-5/OD-8 requirements. The freeze file was not changed in the C2 integration delta.

- **Capture and permission:** `AndroidManifest.xml` declares `RECORD_AUDIO`; `ChatThreadScreen` routes mic requests through `rememberMicrophonePermissionRequest`, with the permission rationale and app-settings intent in `MicrophonePermissionGate.kt`. `ChatThreadViewModel` allocates the stable message UUID before creating the account/conversation-scoped recording file. `MediaRecorderVoiceEngine`, `RecorderController`, and `WaveformSampler` provide the capture, duration ceiling, cancellation, short-recording discard, and sampled peaks.
- **Draft persistence and finalization:** the app-scoped `VoiceDraftStore` persists finalized metadata, validates account/path identity, and prevents phase transitions from mutating draft identity or content. `VoiceRecordingFinalizer` persists `FINALIZED`, then `ENQUEUE_PENDING`, then offers once through the frozen `VoiceDraftHandoff` seam.
- **Playback and cache:** `AudioPlaybackController` and the `MediaPlayerAudioEngine` adapter provide explicit playback, pause/seek, interruption handling, and release. `VoicePlaybackCache` is account/session isolated, returns guarded file leases, validates canonical `{conversationId}/{messageId}.m4a` keys through the canonical domain validator, and caps concurrent downloads at three.
- **Logout lifecycle (OD-8):** writer and media admission close before draining; a durable cleanup marker is written before media stop/writer drain. Timeout, cancellation, marker/journal failure, or corrupt journal leaves cleanup fail-closed. `AuthGateViewModel` attempts local lifecycle cleanup before best-effort sign-out and does not claim cleanup when it failed.
- **UI semantics (OD-5):** `ChatVoiceUi.progress` is documented as the playback playhead, not upload progress. The recording strip renders sampled waveform peaks with zero playhead progress. No upload-byte counter or determinate byte progress was added.

## 2. Frozen seam and owner gate

- `VoiceDraftHandoff` remains the only C2-to-C3 boundary. The current provider deliberately returns `false`; the finalizer therefore reports `PendingHandoff` and leaves the persisted draft at `ENQUEUE_PENDING`.
- C2 does **not** call `enqueueVoiceDraft` directly and does not introduce another `RecordedVoiceDraft` definition. It does not claim that a draft was queued, uploaded, inserted, or delivered.
- C3 execution remains a **separate owner gate**. No C3 or Phase 7 work is authorized by this report. Wait for the owner's explicit `execute` or `skip` decision before proceeding.

## 3. Automated-test evidence

The authoritative current-source validation is the pushed-head workflow, not the separate pinned baseline workflow:

- **Run:** [50810445527 — Phase 6 head build & test gate](https://github.com/AlkasimDus/First-repo/actions/runs/50810445527)
- **Verified head:** `191b2e5c1d6b98312d9e5674a40d7cb2f8472dd0` (workflow SHA annotation confirms exact checkout)
- **Final result:** `compile=0`, `test=0`; `files=56 total=378 passed=378 failed=0 errors=0 skipped=0`; `unique_failure_messages=0`.
- **Recovery detail:** the first test invocation exited 1. The approved recovery step detected missing Robolectric jar(s), downloaded them, and re-ran the exact same test task; GitHub annotates `test-rerun=0(was 1)`. The rerun exited 0 and the final XML tally is 378/378. This is a recovered pass, not a claim that the first invocation passed.
- This is above the frozen 275-test baseline.

### OD-5 direct UI regression

`ChatThreadContentTest.voiceAndRecordingUiNeverRenderUploadByteCounters` inspects the rendered semantics tree for byte/progress counter text while both a voice bubble and recording strip are visible. It passed in the successful 378-test head run `50806628504` at `ab58e18`; the test source is unchanged at the validated current head, whose full suite also reports 378/378 passing. `ChatThreadContentTest.recordingStripReplacesInputAndEmitsActions` and `ChatThreadViewModelTest.voice rows map persisted duration and peaks into the playback bubble` cover adjacent recorder UI and voice-row mapping behavior.

### OD-8 fault-injection coverage

The mandatory fail-closed cases are present and passed in the current full head-gate run:

| OD-8 case | Test |
|---|---|
| Cancellation before marker persistence | `VoiceLifecycleCoordinatorTest.cancellation before marker persistence completes keeps session blocked until retry` |
| Cancellation during drain | `VoiceLogoutBarrierTest.cancel mid drain keeps marker and admission closed until retry` |
| Timeout | `VoiceLifecycleCoordinatorTest.timed out media drain keeps marker and blocks cleanup until retry succeeds` |
| Corrupt journal | `VoiceLifecycleCoordinatorTest.corrupt journal triggers conservative cleanup and remains fail closed` |

Related tests cover marker-before-drain ordering, journal write failure, account isolation, writer admission, and media registry draining.

### Other C2 test coverage

The passing suite also covers permission decision/settings-intent behavior (`MicrophonePermissionTest`, `MicrophoneSettingsIntentTest`), capture lifecycle and duration/cancel boundaries (`RecorderControllerTest`), draft phase and identity persistence (`VoiceDraftStoreTest`, `VoiceRecordingFinalizerTest`), no-autoplay/interruption/playback state (`AudioPlaybackControllerTest`), cache key/session/lease/eviction/download limits (`VoiceKeyValidatorTest`, `VoicePlaybackCacheTest`), and waveform sampling (`WaveformSamplerTest`).

The failed attempt on `ff28f51` exposed one stale realtime voice fixture using non-UUID path segments after canonical key validation was consolidated. Commit `631569b` updated the test fixture to valid canonical UUID segments; no production behavior was weakened. The current-head run above passes all 378 tests.

## 4. Evidence categories and limitations

| Category | Result |
|---|---|
| Implementation | C2 capture, playback, draft persistence, cache, and lifecycle implementation is present on the branch; frozen interfaces and OD-5/OD-8 are preserved. |
| Automated tests | **Passed** — exact current-head compile/unit-test evidence above. |
| Live backend integration | **Not performed.** No real Supabase upload/download, schema execution, bucket configuration, or RLS/policy operation is claimed. |
| Physical-device verification | **Not performed.** Microphone permission UI, OEM MediaRecorder behavior, audio routing, and real-device playback remain unverified. |
| APK/release gate | **Not performed.** The cited workflow is the compile plus unit-test gate, not an APK/device release gate. |

No database migration, bucket setting, storage policy, or RLS change was made as part of C2. The CI artifact ZIP was not downloadable from this sandbox (the artifact endpoint returned EOF); the run's GitHub annotations and summary were retrieved directly and provide the exact aggregate counts and SHA verification above. Because the artifact was unavailable, the first invocation's specific failing test name could not be independently recovered; this report claims only the gate's final successful rerun and aggregate XML results.

## 5. Completion boundary

**C2 implementation/evidence: complete at the frozen C2-to-C3 boundary.** The local recording remains pending when the C3 seam fails closed; this is intentional and is not evidence of end-to-end send completion. Overall Phase 6 integration, downstream independent review/acceptance, and all C3 work remain separate. Do not advance to Phase 7 without explicit owner authorization.
