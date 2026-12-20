# Phase 6 — C1/C2 Interface Freeze Record (canonical contract)

**Author:** Agent 07 (Alkasim, MD) · **Date:** 2026-12-19 (UTC)
**Owner decision:** **OD-1 … OD-10 APPROVED as adjudicated by the MD** — captured in-session this date (owner directive dated 2026-12-20). The recommendations in `phase-6-integration-plan.md` §0.11 (Agent 06) are hereby **decisions**, except OD-1 where the MD reversed the recommendation on hard evidence (below).
**Status:** **INTERFACE FROZEN.** This record is the single contract source for C1 completion (Agent 04), C2 completion (Agent 05), independent review (Agents 01/02), and C3 (Agent 06, still requiring separate owner authorization).
**Basis:** `phase-6-design.md` v1.2 (owner-approved) — unchanged by this record; the register §0.11; MD review of both branches this date.
**Supersedes:** proposal status of `P6-C1-slices-2-3.md` (contract sections), `P6-C2-contract-request/review/api-lifecycle-definition-agent05.md`.

---

## 1. Decisions (owner-approved this session)

| OD | Decision as approved |
|---|---|
| **OD-1** | **B — object key stays `{conversationId}/{messageId}.m4a` (design §5).** MD reversal of the register's recommendation A, on evidence: the live SELECT policy `chat_audio_read_member` qual is `(bucket_id='chat-audio' AND (storage.foldername(name))[1] IN (SELECT id FROM conversations WHERE user_a=auth.uid() OR user_b=auth.uid()))` (P6-A1) — an `<account>/…` prefix would put the accountId in folder 1 and **break every download for every user**; fixing it would require an RLS policy change, which governance forbids. **Account isolation moves to local cache paths only** (§3, §4). |
| **OD-2** | **A — layered drafts.** `RecordedVoiceDraft` (queue handoff) + persisted metadata superset (accountId/schemaVersion/phase); draft file path `cacheDir/voice-drafts/<accountId>/<conversationId>/<messageId>.m4a`; **`MessageDraft.audio` retired** (C1 completion removes the field and updates the slice-1 test); one recoverable draft per account+conversation. |
| **OD-3** | **A — single-flight spans upload AND insert.** Amend `VoiceSendFlow.send` to hold the in-flight key across both phases; add test `second send during insert is ignored`. |
| **OD-4** | **B, with one frozen vocabulary.** The repository voice branch exposes only `insertVoiceMessage(...): AppResult<Message>`; flow outcomes are mapped to app state at the single VM/coordinator voice branch using the table in §5. `OUTCOME_UNCERTAIN` reconciler: re-enqueue converges via insert-409→fetch; phase cleared **only** on confirmed success. |
| **OD-5** | **A — V1 has no byte progress.** `Uploading` state exists with null counters; progress-capable gateway = post-V1 amendment. UI must never render counters. |
| **OD-6** | **A — `ContentMismatch` ⇒ FAILED bubble, generic send-failed copy, `retryable=false`, draft retained, no discard affordance in V1** (tracked follow-up; defect signal in tests/logs). |
| **OD-7** | **A at queue + B as flow-level fallback.** Duplicate enqueue ⇒ returns `false`, no state change, no bubble error; if the flow itself returns `InFlight` to a direct caller ⇒ deferred retry, never a bubble error. |
| **OD-8** | **Fail-closed logout (Maryam's design) with:** marker persisted **before** drain; leases via coordinator-owned helper scope (raw `Job` misuse unrepresentable); timeout/failure ⇒ admission stays closed, marker kept, sign-out proceeds best-effort but cleanup never claimed, voice blocked until cleanup retry succeeds; corrupt journal ⇒ conservative fail-closed cleanup. **Mandatory fault-injection tests:** cancel pre-marker, cancel mid-drain, timeout, corrupt journal. |
| **OD-9** | **A — app-scoped singletons** (`@Singleton` Hilt): storage gateway, send flow, draft store, playback cache, lifecycle coordinator; engines/controller bound once. VM owns only queue + state observation. Replaces the ad-hoc `VoiceDraftStore(context)` construction in `AuthGateViewModel`. |
| **OD-10** | Pins: (a) simultaneous playback-cache downloads **≤ 3** as a tested constant; (b) `UNAUTHORIZED` only when the session-generation check fails (never from a bare HTTP code alone); (c) **shared strengthened key validator**: both segments must parse as UUIDs + `.m4a` suffix + exactly one `/` — canonical implementation lives in C1 domain, reused everywhere; (d) **`Reused.verifiedBytes` cache seeding OFF in V1** (cache resolves via download); (e) `<message>` segment literal = `{messageId}.m4a`. |

## 2. Frozen types

```kotlin
// [implemented, slice 1] persisted-row type — unchanged
data class VoiceAudio(val url: String, val durationMs: Int, val peaks: List<Int>)

// [OD-2 A] queue handoff — C1 completion defines it
data class RecordedVoiceDraft(
    val conversationId: String,
    val messageId: String,          // allocated when recording begins; NEVER changes on retry
    val localFile: File,            // cacheDir/voice-drafts/<accountId>/<conversationId>/<messageId>.m4a
    val durationMs: Int,            // 1000..60000
    val startedAtMs: Long,
    val peaks: List<Int>,           // 1..120 x 0..1000
)

// [OD-2 A] persisted draft metadata — C2 completion implements the store
// schemaVersion=1, accountId, conversationId, messageId, localPath (canonical
// private path, no bytes), startedAtMs, durationMs, peaks,
// phase ∈ {FINALIZED, ENQUEUE_PENDING, OUTCOME_UNCERTAIN}.
// objectKey is DERIVED {conversationId}/{messageId}.m4a — never stored as a second identity.

// [proposed-exact, frozen] repository voice branch — C1 completion
data class VoiceMessageInsert(val id: String, val conversationId: String,
    val senderId: String, val audio: VoiceAudio)
suspend fun insertVoiceMessage(message: VoiceMessageInsert): AppResult<Message>
```

## 3. Frozen send/queue contract (implementation = C3, authorized separately)

```kotlin
sealed interface ChatSendCommand {
    data class Text(val draft: MessageDraft) : ChatSendCommand
    data class Voice(val draft: RecordedVoiceDraft) : ChatSendCommand
}
private val sendQueue = Channel<ChatSendCommand>(Channel.UNLIMITED)
fun enqueueVoiceDraft(draft: RecordedVoiceDraft): Boolean  // atomic reservation across queued+active;
                                                           // duplicate ⇒ false, enqueue nothing;
                                                           // release only at terminal result
val voiceSendStates: StateFlow<Map<String, VoiceSendState>> // keyed by stable messageId
// VoiceSendState: Queued | Uploading(bytesSent?=null, totalBytes?=null — always null in V1, OD-5)
//               | Verifying | Inserting | Sent | Failed(reason, retryable)
```

`VoiceSendFlow.send` **as amended (OD-3)**: single-flight key held across upload **and** insert; existing exists-check → plain upload (never upsert) → 409 re-check → SHA-256 verify semantics unchanged.

## 4. Frozen playback/cache/lifecycle contract (C2 completion)

```kotlin
interface VoicePlaybackCache {
    suspend fun resolve(accountId: String, objectKey: String): VoiceCacheResult
    suspend fun evictAccount(accountId: String): VoiceCacheEvictionResult
}
sealed interface VoiceCacheResult {
    data class Ready(val lease: PlaybackFileLease) : VoiceCacheResult
    data class Failed(val reason: VoiceCacheFailure) : VoiceCacheResult
}
interface PlaybackFileLease : Closeable { val file: File }   // close() idempotent
enum class VoiceCacheFailure { SESSION_CLOSED, INVALID_KEY, UNAUTHORIZED, DOWNLOAD_FAILED,
    INVALID_CONTENT, CAPACITY_EXCEEDED, STORAGE_FAILURE }
// binding rule: accountId + current session generation rechecked before publish and before
// lease return; caller ID alone is never authorization; never a public URL.
// OD-10(a): ≤3 concurrent downloads (tested constant). OD-10(d): no verifiedBytes seeding.

interface VoiceLifecycleCoordinator {           // OD-8 fail-closed semantics
    val state: StateFlow<VoiceSessionState>    // Closed | Open(accountId, generation) |
                                               // Closing(accountId, generation) | CleanupPending(accountId)
    suspend fun prepareStartup(): VoiceStartupResult   // Ready | CleanupPending | JournalUnavailable
    suspend fun openSession(accountId: String): Boolean
    suspend fun acquireWriter(accountId: String, worker: Job): VoiceLeaseResult // helper-enforced scope
    suspend fun registerMedia(accountId: String, handle: VoiceMediaHandle): Boolean
    suspend fun unregisterMedia(handle: VoiceMediaHandle)
    suspend fun closeForLogout(accountId: String, timeoutMs: Long): VoiceLogoutBarrierResult
    suspend fun cleanupAndClose(accountId: String): VoiceCleanupResult
}
interface VoiceMediaHandle { suspend fun stopAndJoin() }  // idempotent, platform thread
```

**Branch seam (parallel-work rule):** C2's tree does not contain C1 code. The cache takes its download capability through a C2-owned one-method seam `interface VoiceObjectReader { suspend fun download(path: String): ByteArray }`; at integration the MD binds it to C1's `VoiceStorageGateway.download` (adapter, reviewable in one file). Local cache/account paths only — object keys per §1/OD-1.

## 5. Frozen outcome vocabulary (OD-4 — one table, applied once)

| Failure / outcome | AppResult | `Failed(reason, retryable)` |
|---|---|---|
| `ContentMismatch` | `Unknown` | generic copy, **retryable=false** (OD-6) |
| 409 still-absent after re-check | `Http(409)` | retryable=true |
| `IOException` / transport | `Network` | retryable=true |
| validation failure (pre-network) | `Unknown` | retryable=false |
| `InFlight` seen by direct caller | — | deferred retry, no bubble error (OD-7 B) |

`MessageDraft.audio` is **retired** (OD-2): `MessageDraft` is text-only; voice rows carry `Message.audio` only.

## 6. Branch scopes after this freeze

- **C1 completion (Agent 04, `arena/af14acb5-first-repo`):** `insertVoiceMessage` + `VoiceMessageInsert`; `VoiceSendFlow.send` OD-3 amendment + its test; retire `MessageDraft.audio` + update `VoiceDomainTest`; strengthened UUID key validator (canonical); `toBubbleUi` voice mapping. NOT in scope: queue/`voiceSendStates`/VM outcome mapping (C3).
- **C2 completion (Agent 05, `arena/eccb62ea-first-repo`):** wire recorder sheet → `RecorderController` (start/cancel/lock/send, timer, auto-stop, <1 s discard); **messageId allocated at recording start**, bound to conversationId; draft store → persisted superset + phases per §2, app-scoped (OD-9); wire playback (`ToggleVoicePlayback` real, `recordingPeaks` populated, bubble states); implement §4 cache + coordinator + OD-8 fault-injection tests; `VoiceObjectReader` seam. Her branch tree **predates design v1.2 and all C1 code** — read both from the publication branch read-only (`git fetch` + `git show origin/arena/7c78580b-first-repo:<path>`); **no merging before integration**.
- **Shared files:** both branches may touch `ChatThreadViewModel.kt` / `ChatModels.kt` — keep changes minimal and disjoint (C1: retry guard + voice mapping only; C2: recorder/playback intents only). Merge conflicts resolved by the MD at integration, under review.
- **C3 (Agent 06):** implements §3 + §5 application at the VM — **still requires explicit owner authorization** (sequence step 8).
- **Independent review (step 6):** Agent 01 reviews C1, Agent 02 reviews C2 (authors ≠ reviewers) — issued only after MD confirms both completions.

## 7. Governance (unchanged, restated)

No migration executed (drafts only, owner-gated) · no bucket config change (§14 still pending owner) · **Storage RLS preserved — no policy additions/edits** · **never upsert/`x-upsert`** · PR #17 open/unmerged · `master` untouched · text messaging behavior preserved · tests never below 275 · four evidence categories reported separately; no device claims without device evidence · stop-and-report on any unapproved migration/bucket/RLS/scope expansion.

---

## 8. Amendment A1 — cross-branch validator seam (MD, mechanism-only; 2026-12-19)

**Raised by:** Agent 05 stop-report (commit `7edfcc0`): OD-10(c) requires C2 to reuse C1's canonical strengthened key validator, but C1 domain code must not be copied or merged into the C2 branch (§6).
**Nature:** mechanism only — **no owner-decision content changes.** OD-10(c) stands unchanged: the canonical implementation lives in the C1 domain (`isValidVoiceKey`, strengthened per OD-10(c): exactly one `/`, both segments parse as UUID, `.m4a` suffix) and is what production runs after integration.

**Authorized mechanism (same pattern as the §4 `VoiceObjectReader` seam):**

1. C2 declares a single-method seam in its own tree:
   ```kotlin
   fun interface VoiceKeyValidator { fun isValid(objectKey: String): Boolean }
   ```
   injected into `VoicePlaybackCache` and used wherever the draft store derives or validates an object key.
2. C2 does **not** copy `VoiceDomain.kt` or any other C1 file, and does not merge C1 code (unchanged).
3. Pre-integration runtime binding **on the C2 branch**: a temporary `@Provides` supplying a spec-compliant implementation of the OD-10(c) rules, commented exactly `// TEMP binding — replaced by C1 canonical at integration (freeze §8 Amendment A1)`. Unit tests may inject the same spec as a lambda/fake.
4. **At integration the MD replaces the temporary binding with C1's canonical validator** (one-file, reviewed diff) and deletes the temporary duplicate. The integration diff must show that deletion.
5. Standing rule for future cross-branch pure helpers: seam + temporary spec-compliant binding on the consuming branch; canonical owned by the producing branch; swapped in at integration by the MD under review.

**Scope check:** extends the already-approved §4 seam pattern only. No new production component, no path/policy/governance change, no authorization to copy C1 code, no owner-decision reopen.
