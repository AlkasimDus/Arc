# P6-C2 coordination API and lifecycle definition — Agent 05

**Status: PROPOSAL for Agent 07 review; not implemented or interface-frozen.**
Inspected C1 branch `arena/af14acb5-first-repo` at
`2dacbf50d85df0da0a4b43200cfb1a448608bec8`, especially
`docs/chat-build/phase-6-evidence/P6-C1-slices-2-3.md` and the actual
`VoiceSendFlow.kt` and `ChatDomain.kt`. This document does not change a shared
send contract or authorize C1/C3 integration.

## 1. Proposed playback cache API

The following are exact proposed **C2-owned** signatures. Names and types are for
review; no source implementation or claim of behavior exists yet.

```kotlin
import java.io.Closeable
import java.io.File

interface VoicePlaybackCache {
    suspend fun resolve(accountId: String, objectKey: String): VoiceCacheResult
    suspend fun evictAccount(accountId: String): VoiceCacheEvictionResult
}

sealed interface VoiceCacheResult {
    data class Ready(val lease: PlaybackFileLease) : VoiceCacheResult
    data class Failed(val reason: VoiceCacheFailure) : VoiceCacheResult
}

interface PlaybackFileLease : Closeable {
    val file: File
    // close() is idempotent; the file is usable only while this lease and
    // the corresponding authenticated session are active.
}

enum class VoiceCacheFailure {
    SESSION_CLOSED, INVALID_KEY, UNAUTHORIZED, DOWNLOAD_FAILED,
    INVALID_CONTENT, CAPACITY_EXCEEDED, STORAGE_FAILURE
}

sealed interface VoiceCacheEvictionResult {
    data object Cleared : VoiceCacheEvictionResult
    data object Busy : VoiceCacheEvictionResult
    data class Failed(val reason: VoiceCacheFailure) : VoiceCacheEvictionResult
}
```

- `accountId` must equal the coordinator's current **authenticated** account and
  session generation; a caller-supplied ID alone is not authorization. Object key
  must match the C1 shape `{conversationId}/{messageId}.m4a` with validated IDs;
  reject separators, traversal, malformed keys and unsupported extensions. Use
  safely encoded IDs or deterministic filesystem-safe names under the private
  `cacheDir/chat-audio/<account>/<conversation>/<message>.m4a` root. Canonical-path
  checks must reject symlinks and paths outside the root. Never expose a public URL.
- `resolve` returns a pinned read lease on a valid hit. A miss uses the existing
  C1 `suspend fun VoiceStorageGateway.download(path: String): ByteArray`, whose
  adapter uses authenticated download. The API does not invent a second gateway.
  Only report `UNAUTHORIZED` if C1 exposes a reliable distinct authorization
  error; otherwise map the exception to `DOWNLOAD_FAILED` without guessing.
- Bound cache content to **100 MiB** (`104_857_600` bytes) across accounts, using
  last-access LRU on completed entries, excluding pinned/live leases and active
  temporary files. Maximum accepted object is **1 MiB** (`1_048_576` bytes), per
  design. Reserve capacity before publication under the cache lock; evict oldest
  unpinned entries until the completed-entry budget fits, or return
  `CAPACITY_EXCEEDED`. Separate in-flight temporary-byte reservation enforces a
  bounded transient disk budget; reservations are released in `finally`. Define
  and test a small bound on simultaneous downloads. These are proposed limits;
  they have not been implemented or device-measured.
- C1 currently downloads a **whole ByteArray**, not a stream. Consequently the
  1 MiB content check can run only *after* that API returns; it cannot guarantee
  an upper bound on memory allocated by a malicious or misconfigured server. This
  is an explicit open risk and a streaming/limit-aware gateway would require
  separate C1 authorization. No unsupported byte-level progress is promised.
- Coalesce in-flight resolves per `(session generation, accountId, objectKey)`;
  do not hold the global cache lock over download. Write validated bytes to a
  unique app-private temporary file in the target directory, flush and sync the
  file, then use an atomic same-filesystem rename. Never publish partial data.
  Clean incomplete temporary files after cancellation, errors and safe startup.
  Directory-sync/power-loss durability varies by Android/filesystem and must be
  tested; atomic visibility is not an unconditional power-loss guarantee.
- Propagate `CancellationException`, not a `Failed` result. A cancelled waiter
  releases its waiter/lease; the shared download is cancelled only when no waiter
  remains or the session closes. Cleanup and lease release occur in `finally`.
  Recheck the session generation immediately before publishing and before
  returning a lease, so a logout cannot publish an old-session file.
- `evictAccount` is permitted only after the coordinator closes admission and
  stops/join writers and playback; otherwise return `Busy`. `Cleared` means the
  account tree and index have actually been removed; a failed or incomplete
  deletion is `Failed`, never success. Read leases prevent LRU eviction but do not
  override logout: stop playback, close/revoke the leases, then delete. Raw `File`
  references cannot enforce revocation for arbitrary external consumers; this API
  must remain internal to the controlled playback owner. Offline cache access
  cannot prove current server membership; account isolation/logout invalidation
  do not imply revalidation after remote membership revocation.

## 2. Proposed writer barrier and logout lifecycle

```kotlin
import java.io.Closeable
import kotlinx.coroutines.Job

sealed interface VoiceSessionState {
    data object Closed : VoiceSessionState
    data class Open(val accountId: String, val generation: Long) : VoiceSessionState
    data class Closing(val accountId: String, val generation: Long) : VoiceSessionState
    data class CleanupPending(val accountId: String) : VoiceSessionState
}

interface VoiceWriterLease : Closeable {
    // close() is idempotent and safe from any thread.
}

sealed interface VoiceLeaseResult {
    data class Granted(val lease: VoiceWriterLease) : VoiceLeaseResult
    data object SessionClosed : VoiceLeaseResult
}

interface VoiceMediaHandle {
    // Stop on the required platform thread, and complete only after resources
    // and any read lease are released. Must be idempotent.
    suspend fun stopAndJoin()
}

sealed interface VoiceLogoutBarrierResult {
    data object SafeToClean : VoiceLogoutBarrierResult
    data object TimedOut : VoiceLogoutBarrierResult
    data object JournalUnavailable : VoiceLogoutBarrierResult
    data class StopFailed(val component: String) : VoiceLogoutBarrierResult
}

sealed interface VoiceCleanupResult {
    data object Cleared : VoiceCleanupResult
    data object NotQuiescent : VoiceCleanupResult
    data object Failed : VoiceCleanupResult
}

sealed interface VoiceStartupResult {
    data object Ready : VoiceStartupResult
    data object CleanupPending : VoiceStartupResult
    data object JournalUnavailable : VoiceStartupResult
}

interface VoiceLifecycleCoordinator {
    val state: kotlinx.coroutines.flow.StateFlow<VoiceSessionState>
    // Run before any voice session is opened; retries all persisted cleanup markers.
    suspend fun prepareStartup(): VoiceStartupResult
    suspend fun openSession(accountId: String): Boolean
    suspend fun acquireWriter(accountId: String, worker: Job): VoiceLeaseResult
    suspend fun registerMedia(accountId: String, handle: VoiceMediaHandle): Boolean
    suspend fun unregisterMedia(handle: VoiceMediaHandle)
    suspend fun closeForLogout(accountId: String, timeoutMs: Long): VoiceLogoutBarrierResult
    // Performs and verifies cleanup itself; only legal after SafeToClean.
    suspend fun cleanupAndClose(accountId: String): VoiceCleanupResult
}
```

- App-scoped coordinator serializes admission/generation transitions with a
  mutex; every capture/draft commit and download/cache publication is represented
  by a **dedicated child Job** and an acquired writer lease. Do not register a
  long-lived ViewModel job or the logout job as a writer. Each owner closes its
  lease in `finally` on success, exception, or cancellation; admission must roll
  back a newly recorded lease if the acquiring coroutine is cancelled. Media handles
  cover capture and playback, including open cached-file read leases.
- `closeForLogout` atomically changes `Open` to `Closing`, rejecting new media and
  writers; persist a logout-pending marker, snapshot active handles/jobs, and leave
  the admission mutex. Stop recording and playback on the main thread, cancel
  downloads/samplers/other writer jobs, and join jobs and leases outside the mutex.
  Never call a suspendable stop/join while holding the global lock. After all
  handles and writers have drained, `SafeToClean` allows draft/cache deletion;
  `cleanupAndClose` performs cleanup with admission still closed. Delete marker
  only once all deletion is verified and durable metadata commit succeeds.
  Confirmed cleanup moves to `Closed`; failures move to `CleanupPending`.
- `timeoutMs` bounds the drain. A timed-out or failed stop is **not** permission
  to delete files concurrently with live writers: return `TimedOut`/`StopFailed`,
  leave admission closed, keep the marker, log, and retry at the next safe point.
  Calling sign-out may proceed per best-effort owner policy; it must not claim
  deletion succeeded. A missing/unwritable marker yields `JournalUnavailable`,
  logs the issue and fails voice admission closed; never claim safe cleanup. The
  OS can prevent durable journal writes altogether, so an unconditional retry
  across a crash cannot honestly be guaranteed under permanent storage failure.
- **Startup:** `prepareStartup` runs before granting voice access; inspect a durable journal for *all*
  accounts, including previously signed-out accounts. For each pending marker,
  quiesce, clean that account's local voice trees/metadata, verify deletion, then
  clear the marker. Unreadable/corrupt journal => fail closed and schedule a
  conservative local voice cleanup rather than treat it as clean. Compare the
  persisted previous authenticated session/account identity with restored auth;
  absent/unverifiable or changed identity requires cleanup before voice access.
  No backup service can guarantee a marker when all durable storage has failed;
  such a case remains blocked and logged, not reported as successful cleanup.
- **Process death:** a committed pending marker remains for startup. If death
  happens before any marker can be committed, startup's session-identity check
  and conservative cleanup handle unverified sign-out; a same-session restart
  can instead recover valid drafts as specified below. The exact ordering with
  auth session persistence and logout failure needs integration testing; no such
  startup or barrier code exists today.

## 3. Draft metadata and recovery proposal

DataStore Preferences entry scoped by authenticated account + conversation,
versioned JSON (or an equivalently atomic, versioned encoding). Required fields:

| Field | Type and rule |
|---|---|
| `schemaVersion` | integer, currently `1` |
| `accountId`, `conversationId` | nonempty authenticated owner and conversation |
| `messageId` | UUID allocated when recording begins; never changed on retry |
| `localPath` | canonical private path `voice-drafts/<conversationId>/<messageId>.m4a` or approved account-scoped equivalent; no bytes |
| `startedAtMs` | recording start epoch milliseconds |
| `durationMs` | finalized `Int`, 1000–60000 inclusive |
| `peaks` | nonempty list of 1–120 integers, each 0–1000 |
| `phase` | local `FINALIZED`, `ENQUEUE_PENDING`, or `OUTCOME_UNCERTAIN`; never use queue acceptance as insertion proof |

Only a complete, immutable, closed file is recorded as finalized. `objectKey` is
**derived** as `{conversationId}/{messageId}.m4a` and revalidated; avoid a second
mutable identity. At most one recoverable draft per account/conversation unless
management approves another indexing policy. During capture an incomplete marker
may be stored separately but it is **never** eligible for enqueue/recovery as a
completed draft.

- **Metadata and file valid:** verify owner, path, non-symlink private file,
  bounded size, duration via media inspection and peaks; restore the same ID and
  file. A pending/uncertain insert must be reconciled with the approved C3 path
  before deciding to retry or clean up. Do not silently delete a possibly sent but
  unconfirmed draft; never fabricate a `Sent` state from a queue acknowledgement.
- **File without metadata:** after writers are quiescent, sweep only strictly
  recognized app-owned incomplete/orphan files. A process-killed in-progress file
  has no provable final duration and cannot be enqueued. Log local cleanup failure;
  do not sweep a live writer's file or arbitrary paths. Account/session mismatch
  and pending logout cleanup take precedence over draft restoration.
- **Metadata without valid file:** fail closed; discard invalid metadata without
  following/deleting an untrusted path. If a validated app-owned file is corrupt,
  delete only under the barrier and report cleanup failure. Do not enqueue it.
- **Persistence failure:** capture finalization must await successful DataStore
  commit and file validation before *any* queue call. On failure retain the valid
  local file when possible, surface a retryable local error, and do not enqueue;
  if process dies before metadata is committed, the orphan rule applies. Current
  code does not enqueue at all; this is the **required design**, not a tested
  guarantee of the eventual integration.
- **Confirmed insertion:** only `voiceSendStates[messageId]` backed by confirmed
  server insertion authorizes C2 to remove its local metadata and recording under
  the barrier. Cancel/discard removes local data only. A cleanup failure remains
  locally retryable, never causes a server-side delete, and must not create a
  duplicate send. `VoiceSendFlow.Reused.verifiedBytes` may seed the C2 cache only
  through the same account-scoped barrier and atomic write rules.

## 4. Test matrix

| Scenario | Existing evidence | Remaining tests before freeze/integration |
|---|---|---|
| Concurrent writers | None for barrier/cache | race admission vs closing; same-key single-flight; different-key parallelism; lease release on success/error/cancel; capacity reservations and pinned LRU |
| Logout during recording | `RecorderControllerTest` has isolated cancel and failure tests | active recorder stopped/joined; no new write; no post-logout file publication; timeout and late callback |
| Logout during download/playback | `AudioPlaybackControllerTest` checks interruption/release with fake player | shared waiter cancellation, actual gateway cancellation, no late rename, stop/revoke read lease before delete, focus/noisy/device cases |
| Process restart | `VoiceDraftStoreTest` checks explicit restore and missing file | restart with stable ID and atomic metadata, orphan/incomplete sweep, corrupt journal, logout marker, unknown session and interrupted cleanup |
| Failed cleanup | `VoiceDraftStoreTest` checks successful local removal only | inject metadata/filesystem deletion and marker failures, timeout, retry at startup; no false `Cleared`; no unsafe deletion while busy |
| Failed persistence | `VoiceDraftStoreTest` rejects an outside path; no DataStore write-failure integration test | inject DataStore I/O failure, ensure zero queue attempts and retained file/retry UI; cancellation during commit and restart |
| Account isolation | store test checks another account cannot restore the same draft | cache path collision/traversal, mismatched active account, logout one account, session generation race and no cross-account cache hit |
| Media/UI | permission-decision, Settings intent, waveform, fake recorder/player tests exist | real runtime permission/rationale lifecycle, screen/VM wiring, MediaPlayer focus/headphone behavior and physical device checklist |

Existing tests are partial: they do not establish any unimplemented cache/barrier,
C1 integration, live backend or device guarantee. C1's own report records
301/301 at its tested head `40b391f0b282899cfa3e687adaa88bd87e319d90`, not at
this branch's head.

## 5. Compatibility with Balkisu C1 proposal

- C1's proposed `RecordedVoiceDraft(conversationId: String, messageId: String,
  localFile: File, durationMs: Int, startedAtMs: Long, peaks: List<Int>)` is the
  proposed local draft type; C2 must persist all its fields plus account and
  recovery state without creating a competing send type. Current C2
  `LocalVoiceDraft(file, durationMs: Long, peaks)` lacks conversation/message ID
  and start time and uses `Long`; a deliberate migration/conversion to the agreed
  C1/C3 shape is needed after freeze. C1 `VoiceAudio` remains persisted-row data.
- C1's proposed `enqueueVoiceDraft(RecordedVoiceDraft): Boolean` is **queue
  acceptance only**, and its `voiceSendStates: StateFlow<Map<String, VoiceSendState>>`
  is proposal-only. Existing C1 FIFO is private and text-only; no queue handoff,
  state type or voice insert API exists yet. Do not implement a competing send API.
- C1 `VoiceStorageGateway.download(path): ByteArray` matches the proposed cache
  retrieval boundary but offers no progress, streaming, account argument or typed
  error result. C2 binds it to authenticated session identity and translates only
  reliable errors. Current `VoiceSendFlow.Reused.verifiedBytes` permits potential
  cache seeding but C1 has no cache callback; coordination is still required.
- C1's report proposes `cacheDir/chat-audio/{conversationId}/{messageId}.m4a`;
  this proposal **adds an account directory**, a necessary path/lifecycle change
  for owner-required isolation. Agent 07 must explicitly resolve this difference;
  do not assume C1 code will use the new path. The analogous draft-path proposal
  is account-keyed in metadata but C1's stated file path has no account segment;
  file ownership and logout scope need review.
- C1 explicitly requires a single FIFO, duplicate queued/active reservation, and
  immutable bytes/object key on retry. Cache/barrier design must not alter that
  queue or release C2's draft on enqueue/upload/realtime alone. Current C2 logout
  directly clears cache and draft metadata without a writer barrier or retry
  marker: it must change before the owner logout guarantees can be claimed.

## Evidence

The previous C2 source head `6765ea9a68189a7416b20750b93e273c83eb104f`
passed [gate 50633241938](https://github.com/AlkasimDus/First-repo/actions/runs/50633241938)
on its recovery rerun: 301 passed / 0 failed, compile=0, test=0. Its initial test
attempt failed; this is not a clean first-pass claim. No C1 combined-head, live
backend or physical-device result is claimed. The exact new document commit and
its gate status are reported separately in the turn response.
