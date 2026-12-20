# P6-C2 contract review — Agent 05

**Status:** management decisions received; C1/C3 integration remains deferred. The
following is an assessment of the implementation on Agent 05's working branch,
not an assertion of a frozen implementation or completed integration.

## Decision-by-decision assessment

1. **Stable message ID:** not satisfied. `RecorderController.permissionResult` and
   `CapturedRecording` carry only a file and duration; nothing allocates or persists
   `messageId` or binds it to a conversation at capture start.
2. **Queue acceptance and outcome:** not implemented. There is no invocation of
   `enqueueVoiceDraft` or observation of `voiceSendStates`; acceptance cannot be
   presented as successful delivery. The management-proposed entry point is not
   reproduced or modified in this branch.
3. **C2-owned file and metadata:** partial. `VoiceDraftStore.save` stores path,
   duration and peaks, never audio bytes, and validates a finalized file. It does
   not persist the stable message ID or perform screen orchestration, and no send
   is currently enqueued at all. The recorder does not call `save`.
4. **Idempotent retry:** not implemented; stable IDs, a persistent per-ID state,
   immutable handoff and the shared queue integration are absent.
5. **Cleanup after confirmed insert:** not implemented. `RecorderController.cancel`
   removes the current local draft file, and `VoiceDraftStore.clear` removes local
   metadata; these actions are not coordinated or linked to a server insertion.
   No server-side deletion exists in C2.
6. **Authenticated retrieval/cache:** not implemented. The local-only playback
   adapter accepts an already supplied file. There is no download caller, cache API,
   account-scoped cache or integration with `VoiceStorageGateway.download(path)`.
7. **Logout barrier and retry:** not satisfied. `AuthGateViewModel.signOut` invokes
   `VoiceDraftStore.clearForLogout` before sign-out and logs failure, but it does not
   stop recording or playback, block new writes, await existing operations, or
   persist a cleanup-retry marker. A concurrent writer can recreate files.

## Exact integration changes needed

- `voice/RecorderController.kt` (`permissionResult`, `stop`, `cancel`, state) and
  `voice/MediaRecorderVoiceEngine.kt` (`start`, `stop`): allocate/retain the ID on
  actual capture start, preserve it through finalized local metadata, handle native
  limit timing, freeze the completed file and serialize lifecycle operations.
- `voice/VoiceDraftStore.kt` (`LocalVoiceDraft`, `save`, `restore`, `clear`,
  `clearForLogout`): persist and recover the stable ID, durable cleanup marker,
  coordinate delete/write leases and ensure errors are surfaced. Metadata must not
  contain bytes. Decide safe handling for orphan/incomplete capture files.
- `ChatThreadViewModel.kt` (`onIntent`, state mapping, lifecycle cleanup) and
  `ChatThreadScreen.kt` (permission callback and `ON_STOP`/dispose): wire capture,
  live samples, preview, lock/cancel, persistence before the authorized queue
  handoff, status collection, error handling and playback lifecycle. Keep existing
  text-message paths intact.
- `ChatModels.kt` and `ChatThreadContent.kt`: project recording/preview/permission,
  lock and playback state, progress and explicit failures; continue using existing
  recording controls and `VoiceBubbleBody`.
- `voice/AudioPlaybackController.kt`, `voice/MediaPlayerAudioEngine.kt`: expose
  observable playback/preparation/error and position state, implement resume, and
  make release/focus/noisy handling cooperate with the lifecycle barrier.
- New C2-owned `voice/VoicePlaybackCache.kt`: implement the cache proposal below.
  Invoke the confirmed C1 authenticated gateway only after integration authorization.
- `feature/auth/AuthGateViewModel.kt` (`signOut`) and a C2 lifecycle coordinator:
  replace direct `clearForLogout` with the barrier, cleanup marker and safe-startup
  retry. Also handle session-loss paths, not only an explicit sign-out button.
- Extend `voice/RecorderControllerTest.kt`, `VoiceDraftStoreTest.kt`,
  `AudioPlaybackControllerTest.kt`, add cache/barrier/fault-injection tests and
  extend `ChatThreadContentTest.kt` / `ChatThreadViewModelTest.kt`.

## Proposed C2 playback-cache boundary

A C2 cache operation accepts an authenticated account ID and validated C1 object
key, returns a local file only after a successful cache hit or authenticated
`VoiceStorageGateway.download(path)`, and supports cancellation. It should expose
`resolve(accountId, objectKey)`, `evictAccount(accountId)` and a bounded LRU;
no public URLs. Cache paths must be account-scoped with safe encoded path segments,
validate object-key shape and prevent path traversal; write into a temporary file
and atomically rename only complete downloads. Duplicate concurrent resolves for
one account/key share a single in-flight download. Size/format and failure handling
must be agreed in review. These are C2 cache operations, not a new send contract.

## Serialization and restart proposal

An application-scoped lifecycle coordinator has an **open/closing/closed** state
and leases for active draft and cache writers. Admission of a writer requires an
open session and returns a lease released in `finally`; file/metadata operations
for the same draft ID and cache operations for the same key are individually
serialized. On logout: atomically close admission, stop capture and playback on the
main thread, cancel and join outstanding writers, wait for all leases, record a
persistent cleanup-needed marker, then clear draft metadata/files and the account
cache. Remove the marker only after verified cleanup. Log failure and retry before
allowing voice work for the next session. Do not hold a global mutex across a
network request or while calling stop/join; the barrier drains registered jobs
outside the admission lock. Coordinate session replacement/expiry as well as button
sign-out. This is a proposal, not an implemented guarantee.

Today `VoiceDraftStore.restore` parses metadata, checks the file is in the expected
private directory, nonempty, bounded, has valid peaks and a verifiable media
length, and removes invalid metadata without deleting an arbitrary path. Since
capture is not wired, recovery is not automatically invoked on thread open;
unpersisted in-progress files are not yet swept. `save` validates before writing
DataStore and propagates failures; no current caller catches the error, and the
shared queue is not called. Proposed wiring must keep the file locally, show a
retryable failure, and never enqueue if persistence fails. On restart, restore the
same stable ID only from a fully committed, validated draft; cleanup/incomplete
markers prevent replay or use of partial files.

## Evidence and limitations

The preceding head gate on `9af6154f312023e6b2762d79280fa50855dcff42` was
[run 50632376024](https://github.com/AlkasimDus/First-repo/actions/runs/50632376024):
final recovery rerun 298 passed / 0 failed, compile=0, test=0. Its initial test
attempt failed. No claim is made about the 293-test C1 head, a live backend or a
physical device. See the current turn report for this review's exact head/gate.
