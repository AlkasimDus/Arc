# Phase 6 — Voice Messaging Integration Plan (send-queue gating)

**Status:** PLAN ONLY — no code changed by this document. In particular, the
send queue in `ChatThreadViewModel` (`sendQueue`, its single-consumer worker,
`transmitNow`, and the `retry` enqueue path) is **not modified** by this plan
and must **not be modified until the interface freeze in §4 is signed off**
(MD review, with owner decisions where marked).
**Review update 2026-12-20 (Agent 06 — Aslam):** §0 below supersedes the
§2/§4 assessments where they conflict. It reconciles Balkisu's C1 branch
(`arena/af14acb5-first-repo` @ `2dacbf5…`) and Mary's C2 branch
(`arena/eccb62ea-first-repo` @ `6765ea9…`) at their actual tips. Review only —
no integration, queue, or application-source change is made or authorised by
this update; Agent 07's explicit freeze decision is still required.
**Final reconciliation (§0.10):** additionally reconciles Mary's new
cache/lifecycle proposal on `arena/eccb62ea-first-repo` @ `7cdba80…` against
Balkisu's unchanged C1 proposal @ `2dacbf5…`. Recommendations in §0.10 are
inputs to Agent 07 only — **Agent 07 retains final freeze authority; nothing
here is a freeze approval.**
**Owner-decision register (§0.11):** concise consolidated register of the
canonical proposed interfaces, remaining owner decisions (OD-1…OD-10),
recommended post-approval ownership, freeze readiness, and exact text-regression
tests. Still documentation-only; **Agent 07 retains the freeze decision.**
**Prepared for:** P6-C3 message integration (blocked on C1+C2 interfaces) and
as input to P6-D1 end-to-end integration verification.
**Inputs:** `phase-6-design.md` v1.2 (owner-approved), `phase-6-plan.md`,
`phase-6-assignments.md`, `phase-6-evidence/P6-A1.md`, `P6-A2.md`, `P6-C1.md`,
`phase-6-progress.md` — all read at the source tip below.
**Source baseline inspected:** publication branch `arena/7c78580b-first-repo`
tip `1e099596906308c0fc32c17f5d7e7b2661c78f2f`
("Phase 6 C1 slice 1 evidence: P6-C1 report + tracker green (293/293)").
C1 slice 1 code = `ce17931`, head-gate workflow = `5cbd40b`, evidence = `1e09959`.
Recorded CI for slice 1: run `50624885893` SUCCESS at `5cbd40b`,
`files=38 total=293 passed=293 failed=0` (per `P6-C1.md`; not re-run here).
All `file:line` citations below are at that tip, verified by direct
inspection of the fetched tree. This session's working branch is based on
`master` and does not contain the Arc tree in its working copy; citations
were taken from the fetched source objects, exactly as in the earlier
access-verification report.

---

## 0. Review update — 2026-12-20 (Agent 06, Aslam): C1/C2 reconciliation

Management/technical review only. **No application source, queue, database,
bucket, or production configuration was changed by this review.** Proposed
APIs are labelled proposal-only wherever they do not exist in source
(verified by symbol search over both branch trees).

### 0.1 Latest branch tips and commits inspected

| Branch | Tip inspected | Role / lineage |
|---|---|---|
| `arena/af14acb5-first-repo` (Balkisu, C1) | `2dacbf50d85df0da0a4b43200cfb1a448608bec8` "Clarify C1 C2 duplicate and insertion guarantees" | Based directly on shared tip `1e09959` (merge-base = `1e09959…`). C1 work: `f55ab78` voice mapping, `40b391f` test fix, `c893931` slices 2–3 evidence, `14c2492`/`0ff1e1a`/`2dacbf5` contract-proposal docs. |
| `arena/eccb62ea-first-repo` (Maryam, C2) | `6765ea9a68189a7416b20750b93e273c83eb104f` "Review C2 contract and prepare recording UI" | **Diverged earlier:** merge-base with the shared branch is `31137bce83db870192b561b09affb179696dabce` — *before* design v1.2 (`90153dd`), C1 slice 1 (`ce17931`), and the progress updates at `1e09959`. Her tree therefore contains **no** `phase-6-design.md`, `VoiceDomain.kt`, `VoiceSendFlow.kt`, or `VoiceStorageGateway`. C2 work: `c9adfdb`, `2f1f2de`, CI commits `d59eb98`/`75ef06f`, `9af6154` logout cleanup + contract request, `6765ea9` contract review. |
| `arena/7c78580b-first-repo` (shared publication) | `1e099596906308c0fc32c17f5d7e7b2661c78f2f` | Unchanged since the original plan. **Not** the latest implementation — superseded for C1 by `af14acb5` and for C2 by `eccb62ea`. |
| `arena/4e5e1f03-first-repo` (this session) | starting `2385064fbbe1dda42c4c619fe1bab3b4c07c4325` | Only this plan document is updated here. |

C1–C2 merge-base is `dfe61e8…` (an early access-evidence commit). **The two
implementations have never been combined or tested together.** Any statement
below about "compatibility" is a static contract comparison, not a merged-tree
test result. Static test inventories (grep `@Test`, this review): shared
293/38 files; C1 tip 301/39; C2 tip 301/43 (275-base + 26). Recorded (not
re-executed here) gates: C1 run `50629865935` SUCCESS at `40b391f`,
`files=39 total=301 passed=301` (`P6-C1-slices-2-3.md`; later C1 commits are
docs-only); C2 run `50632376024` at `9af6154` reported "final recovery rerun
298 passed" (`P6-C2-contract-review-agent05.md`) — **no recorded gate at the
C2 tip `6765ea9`** in the repository. No live-Supabase or physical-device
verification is recorded on either branch, and none is claimed here.

### 0.2 Current source implementation inventory (actual vs proposal)

**Implemented in source on Balkisu's C1 branch** (diff vs `1e09959`, reviewed):
nullable persisted `Message.body` (`domain/ChatDomain.kt:39`); realtime voice
mapping with XOR/key/duration/peaks validation and poison-skip
(`data/RealtimeChatSource.kt:315-325`); `MessageRow` audio columns + explicit
`MESSAGE_COLUMN_NAMES` selection for history/backfill/retry-by-id
(`data/SupabaseChatRepository.kt:62-64,358-362`); duration-less voice inbox
preview (`ChatDomain.kt:220`, `ChatModels.kt:55`, `ChatInboxContent.kt:170,180`,
`strings.xml:116`); text-retry null-body guard (`ChatThreadViewModel.kt:264`);
singleton Hilt providers for `VoiceStorageGateway` + `VoiceSendFlow`
(`data/ChatDataModule.kt:29,34`). **Not** implemented there: any voice send
path, `insertVoiceMessage`, bubble voice mapping (`toBubbleUi` still
`voice = null`, `ChatDomain.kt:306`), or any change to `VoiceSendFlow`
(byte-identical to the shared branch).

**Implemented in source on Mary's C2 branch** (diff vs `31137bc`, reviewed):
`RECORD_AUDIO` manifest entry (`AndroidManifest.xml:4`); `voice/` package —
`MediaRecorderVoiceEngine` (MPEG_4/AAC, 60 s `setMaxDuration`, `voice/MediaRecorderVoiceEngine.kt`),
`RecorderController` state machine (`voice/RecorderController.kt:36,56,73`),
`WaveformSampler` (120×0.5 s buckets, 0..1000), microphone permission
decision + Compose gate (`voice/MicrophonePermission.kt`,
`voice/MicrophonePermissionGate.kt:27`), `AudioPlaybackController` +
`MediaPlayerAudioEngine` (focus/noisy handling, async prepare),
`VoiceDraftStore` (`save`/`restore`/`clear`/`clearForLogout`,
`voice/VoiceDraftStore.kt:22,52,59,75,82`); UI touches: `recordingPeaks`
state field (`ChatModels.kt:93`), real waveform peaks in `RecordingStrip`
(`ChatThreadContent.kt:630`), play button wired to a new
`ToggleVoicePlayback` intent (`ChatModels.kt:125`, `ChatThreadContent.kt:126`);
logout-time best-effort cleanup (`AuthGateViewModel.signOut`,
`AuthGateViewModel.kt:30-35`).
**Written but unwired** on C2 (defined, never called from production code —
verified by usage search): `RecorderController`, both engines,
`WaveformSampler`/`sampleRecordingAmplitude`, `AudioPlaybackController`,
`rememberMicrophonePermissionRequest`, `VoiceDraftStore.save/restore/clear`
(only `clearForLogout` is called, via a fresh `VoiceDraftStore(context)` in
`AuthGateViewModel.kt:35`). `ToggleVoicePlayback` is handled as `Unit`
(`ChatThreadViewModel.kt:145`, same stub group as the recording intents);
`recordingPeaks` is never populated, so the strip waveform renders empty.

**Proposal-only — do not exist in source on either branch** (symbol search
`enqueueVoiceDraft|voiceSendStates|RecordedVoiceDraft|VoiceMessageInsert|
insertVoiceMessage|ChatSendCommand|VoiceSendState` → no hits in `app/src`):
`enqueueVoiceDraft(draft): Boolean`, `voiceSendStates:
StateFlow<Map<String, VoiceSendState>>`, sealed `ChatSendCommand`
queue type, `RecordedVoiceDraft`, `VoiceMessageInsert` /
`insertVoiceMessage`, and C2's proposed `VoicePlaybackCache`
(`resolve`/`evictAccount`/LRU) and lifecycle-coordinator/lease barrier.
These appear only in `P6-C1-slices-2-3.md` (Balkisu, "Revised C2/C3 contract
proposal") and `P6-C2-contract-review-agent05.md` (Maryam). Balkisu's own
evidence states the position correctly: "`enqueueVoiceDraft` does not exist
yet… no voice-row insert API exists today".

#### Explicit verification of the mandated contract points

- **Stable message ID:** *Absent.* C2's `CapturedRecording(file, durationMs: Long)`
  (`RecorderController.kt:6`) and `LocalVoiceDraft(file, durationMs: Long, peaks)`
  (`VoiceDraftStore.kt:22`) carry no messageId/conversationId; nothing allocates,
  persists, or binds an ID at capture start or finalisation. Mary's review
  agrees ("not satisfied"). Without it, object key `{conv}/{id}.m4a` and
  idempotent retry have no identity to retain. **Unresolved.**
- **`enqueueVoiceDraft(draft): Boolean`:** *Proposal only* (above). Proposed
  semantics (C1 evidence): queue-acceptance only; atomic reservation of
  `messageId` across queued+active work; `false` + enqueue nothing if already
  reserved; release at terminal result; outcome reported separately via
  `voiceSendStates[messageId]`. None of this exists.
- **`voiceSendStates` vs C2 UI state:** *Proposal only.* C2 instead has three
  disconnected state holders — `RecorderController.state` (plain `var`, not a
  `Flow`), `AudioPlaybackController.state` (plain `var`), and
  `ChatThreadUiState.isRecording/recordSeconds/recordingPeaks` (ints/lists,
  never updated by the recorder). No mapping between them, the proposed
  keyed `StateFlow`, or the existing `MessageStatus` optimistic-bubble model
  is defined in source. **Unresolved** — freeze must name the single source
  of truth (proposed: VM-owned `voiceSendStates` overlay + optimistic
  `Message` rows, fed by C2 controller transitions).
- **Draft ownership / metadata / recovery:** *Partially implemented (C2
  store), contract-incompatible with C1's proposal.* Actual: one draft per
  (account, conversation), DataStore key Base64(account)+conversation
  (`VoiceDraftStore.kt:36`), JSON metadata `{file, duration, peaks}` (never
  bytes — good), `save` validates file/duration/peaks/media-duration before
  writing, `restore` re-validates and deletes corrupt *metadata* (not
  arbitrary paths), `clear()` removes metadata only (**not the file** —
  orphan-file leak). No production caller of `save`/`restore`; recovery is
  never invoked on thread open. C1's proposal instead defines
  `RecordedVoiceDraft(conversationId, messageId, localFile, durationMs: Int,
  startedAtMs, peaks)` at `voice-drafts/{conversationId}/{messageId}.m4a`.
  **Unresolved** (see conflicts, §0.6).
- **Playback retrieval via `VoiceStorageGateway.download(path)`:** Gateway
  side exists on C1 (`download` → authenticated `downloadAuthenticated`);
  C2 playback accepts only a pre-supplied local `File`
  (`AudioPlaybackController.kt:30`). **No download caller exists.** Proposal
  only on both sides for the integration.
- **Playback cache:** *Does not exist.* C1 evidence assigns the wrapper to
  C2 at `cacheDir/chat-audio/{conversationId}/{messageId}.m4a`; Mary's review
  proposes account-scoped `resolve(accountId, objectKey)` / `evictAccount` /
  bounded LRU with encoded segments, temp-file + atomic rename, and
  single-flight per key. These two path/API proposals differ (no account
  segment vs account-scoped). No eviction, cap, or account isolation is
  implemented; only `clearForLogout` deletes a `chat-audio` tree that
  nothing populates yet.
- **Logout coordination:** *Best-effort only.* Implemented: `signOut` clears
  drafts + both voice cache trees (symlink-guarded) *before* `signOut()`,
  logs failure, and still signs out (`AuthGateViewModel.kt:35`). Absent:
  quiescing/stopping active capture/playback/writers, admission leases,
  cancellation+join of outstanding writers, timeouts, a persistent
  cleanup-needed marker, startup cleanup retry, and session-expiry coverage
  (only the explicit button path). Maryam's coordinator design in her review
  is proposal-only. A writer racing `clearForLogout` can recreate files.
- **Confirmed insertion before draft deletion:** *Correctly specified,
  not implemented.* C1 proposal: only the insert callback's
  `AppResult.Success` authorises C2 to delete the local draft; upload,
  reuse, queue acceptance, optimistic UI, or realtime echo do not. In
  source there is no voice insert, so no deletion is (or can be) linked to
  it. C2's `cancel()` deleting the current file is the pre-send user-cancel
  path, a different event.
- **Duplicate enqueue/retry:** *Not implemented for voice.* Existing text
  defences (FAILED-only `retry()` guard, serial FIFO, flow single-flight
  over the upload phase, server-PK 409→fetch) remain. The proposal's
  reservation map + `false`-on-duplicate does not exist; C1's slices 2–3
  deliberately left the FIFO untouched (text-only queue at
  `ChatThreadViewModel.kt` unchanged apart from the retry null-guard).

### 0.3 Updated F1–F9 freeze checklist

| Item | Status | Evidence (actual source) | Remaining decision / dependency | Responsible |
|---|---|---|---|---|
| F1 Domain nullability | **Partially resolved** | `Message.body: String?` implemented (C1 `ChatDomain.kt:39`); `MessageDraft.body` deliberately stays `String` (`:56`) under the revised separate-draft proposal; `MessageDraft.audio` (slice 1) currently unused by any code path | Ratify `Message` nullability (design §6-conformant) **and** decide the fate of `MessageDraft.audio` vs proposed `RecordedVoiceDraft` — one canonical draft model must be chosen | Agent 07 (ratify); Balkisu (model cleanup) |
| F2 Staged-bytes / draft ownership | **Unresolved** | Two incompatible artefacts: C1 *proposal* `RecordedVoiceDraft` + per-message path vs C2 *actual* `VoiceDraftStore`/`LocalVoiceDraft` (one-per-account+conversation, direct-child file, no messageId — `VoiceDraftStore.kt:22,32,36,52`) | Freeze one store API: identity fields, keying, path layout, `clear` file+metadata semantics, conversion `Long→Int` duration; then amend the losing side. Bytes handoff (File→`ByteArray` at transmit) also undefined | Agent 07 (decide); Maryam (store amendment); Balkisu (proposal alignment) |
| F3 Retry reconstruction | **Partially resolved** | Text guard implemented (C1 `ChatThreadViewModel.kt:264`); voice retry intentionally returns early — the "audio send path" it defers to does not exist | Voice retry semantics under the frozen queue design (same ID/key/file; interaction with `RetrySend` intent vs re-enqueue) | Agent 07 (design); Aslam/C3 (implement post-freeze) |
| F4 Outcome mapping + flow amendments | **Unresolved** | `VoiceSendFlow` byte-identical to shared branch — FA1 (single-flight across insert, `VoiceSendFlow.kt:86-114`) **not** adopted; no repository voice branch, no `insertVoiceMessage`; gateway has no progress | Decide: upload-progress (D1), FA1 vs queue-reservation-only (D2), outcome→`AppResult`/`voiceSendStates` mapping incl. `ContentMismatch`/`InFlight` (D3/D4) | Agent 07 (decide); Balkisu (flow/insert implementation) |
| F5 Wire mapping | **Partially resolved** | Implemented C1: realtime strict mapping + poison-skip (`RealtimeChatSource.kt:315-325`), explicit columns (`SupabaseChatRepository.kt:358-362`), 8 tests, recorded gate 301 green. Inconsistencies: history mapper `requireNotNull` (`:351-352`) fails the *whole page* on one incomplete voice row instead of poison-skipping; validation logic duplicated (realtime `validateVoice(duration, 0L, …)` vs row mapper throwing); voice-insert null-encoding untested (no insert API yet) | Ratify poison policy per path (skip vs fail-page) and unify the mapper; probe insert encoding when the insert API lands | Agent 07 (ratify); Balkisu (harmonise) |
| F6 UI/mapper contracts | **Partially resolved** | Inbox duration-less preview **implemented** (C1, §0.2). Bubble mapping **not** implemented on either branch (`voice = null`, C1 `ChatDomain.kt:306`); C2 play button emits intent handled as `Unit`; no playback-state overlay defined | `toBubbleUi` voice mapping + who owns live playback progress overlay; `copyMessage` voice guard (still unguarded — C1 did not touch it) | Balkisu (mapper); Maryam (playback overlay) |
| F7 Intent & identity | **Unresolved** | No ID allocation/persistence anywhere (§0.2); `SendRecording`/`StartRecording`/… still `Unit` stubs on both branches; C2 added `ToggleVoicePlayback` intent + button wiring, still `Unit` in VM | Allocate `messageId` at capture start (Maryam review's own proposal), persist through store metadata, freeze intent payloads (object vs data-carrying) and `StartRecording` guards | Maryam (allocation/store); Agent 07 (freeze); Aslam/C3 (VM wiring) |
| F8 Strings / errors | **Partially resolved** | `chat_voice_message` plain string added (C1 `strings.xml:116`); C2 permission strings added but composable never called (`MicrophonePermissionGate.kt:27` has zero call sites) | Error-string reuse vs new copy for mismatch/failed-draft states (with D3); wire or remove dead permission UI | Maryam (permission wiring); Agent 07 (copy decisions) |
| F9 Hilt / lifetimes | **Partially resolved** | C1: singleton gateway + flow providers landed (`ChatDataModule.kt:29,34`), but **nothing injects them** (repository/VM unchanged). C2: no voice DI bindings; `VoiceDraftStore(context)` constructed ad-hoc in `AuthGateViewModel.kt:35`; engines/controllers unbound | Bind store/engines/controller as singletons (or VM-scoped with stated lifetime) in one module; prove single-instance semantics for in-flight set + draft store | Balkisu + Maryam (bindings on their files); Agent 07 (lifetime ruling) |

### 0.4 Updated D1–D7 decisions

Classification key: **Owner** = approved in `phase-6-design.md` v1.2 (§12/§5,
repo-verifiable). **Agent-07-in-principle** = recorded only as reported in
Balkisu's evidence ("approved in principle by Agent 07… still proposal-only")
and echoed in Mary's review ("management decisions received") — these are
*reports* of management direction, not independently verifiable owner
approvals in the repository. **Recommendation** = this plan's earlier
proposal. Nothing below marked Agent-07-in-principle or Recommendation may
be treated as frozen until Agent 07 issues the explicit freeze decision.

| # | Decision | Classification | Current state |
|---|---|---|---|
| D1 | Upload progress in V1 | Recommendation (defer) + Agent-07-in-principle state shape with optional unknown counters | Gateway unchanged, no progress anywhere. **Unresolved.** |
| D2 | FA1 single-flight spans insert | Recommendation, **not adopted** (flow unchanged) | Queue-reservation proposal would mitigate at VM level only; flow window (`VoiceSendFlow.kt:86-114`) remains. **Unresolved — Agent 07.** |
| D3 | `ContentMismatch` UX / discard affordance | Proposal adds `Failed(reason, retryable)` shape only | No decision recorded. **Unresolved — owner/MD.** |
| D4 | `InFlight` mapping | Superseded in part by enqueue-reservation/`false` proposal | Flow-level `InFlight` outcome mapping still undefined. **Unresolved — Agent 07.** |
| D5 | Per-message staged path | Agent-07-in-principle (C1 proposal) vs C2 actual store (direct-child, per-conversation) | Direct conflict (§0.6 #3). **Unresolved until store amended.** |
| D6 | `body: String?` | **Owner** (design §6) + implemented C1 for `Message` | Resolved for persisted model; draft-model deviation (F1) needs ratification. |
| D7 | Inbox plain "Voice message" | Recommendation, **implemented** by Balkisu | Resolved in C1 source + tests; pending Agent 07 slice ratification only. |

Unchanged owner decisions (design §12): Q1 no-deletion retention, Q2 1 MB cap,
Q3 M4A/AAC, Q4 duration-less inbox label/no RPC migration, plus the v1.2 §5
corrections (no upsert, 409 re-check, SHA-256 proof, single-flight intent).

### 0.5 C1/C2 compatibility matrix

| Area | Balkisu C1 (`af14acb5`) | Maryam C2 (`eccb62ea`) | Compatible? |
|---|---|---|---|
| Base / design version | Shared `1e09959`, design v1.2 present | Base `31137bc`, **no design v1.2 / slice-1 code in tree** | ⚠️ Divergent bases; merge + conflict resolution required (both touch `ChatModels.kt`, `ChatThreadViewModel.kt`, `strings.xml`, `phase-6-progress.md`, head-gate workflow) |
| Persisted model | `Message.body?` + `VoiceAudio` key/duration/peaks | Old model (no audio field), `ChatVoiceUi` only | ⚠️ C2 code compiles only because it never touches `Message.audio` |
| Draft model | Proposal: `RecordedVoiceDraft` (doc only); slice-1 `MessageDraft.audio` unused | Actual: `CapturedRecording` + `LocalVoiceDraft(file, durationMs: Long, peaks)` | ❌ Three draft shapes, no conversion defined |
| Draft store | Proposal: by messageId, per-message file | Actual: by (account, conversation), JSON metadata, direct-child file validation | ❌ Keying/path/identity conflict (F2) |
| Identity | Proposal: ID retained in draft + key derivation | Actual: **no ID anywhere** | ❌ Blocking |
| Queue | Proposal: sealed `ChatSendCommand`, `enqueueVoiceDraft`, reservation | Actual: text queue untouched; voice intents `Unit` | ❌ Proposal only; also supersedes §3 Option A of the original plan |
| Send state | Proposal: `voiceSendStates` keyed flow | Actual: `RecorderState`/`PlaybackState` vars + stale UI fields | ❌ No shared state contract |
| Insert | Proposal: `insertVoiceMessage` (callback-confirmed) | Absent (correctly deferred) | ❌ API does not exist |
| Upload flow | `VoiceSendFlow` unchanged, Hilt-bound, unused | Absent from tree | ⚠️ Available after merge; FA1 window intact |
| Realtime/history | Implemented + tested (recorded 301) | Old strict-body parser (voice rows dropped) | ⚠️ C1 version must win on merge |
| Inbox | Implemented (plain voice label + tests) | Old duration-only rendering | ⚠️ C1 version must win |
| Bubble/playback UI | `voice = null` (no mapping) | Play button → intent → `Unit`; `recordingPeaks` wired but never fed | ❌ End-to-end playback impossible until mapping + cache + overlay land |
| Playback cache | Proposal assigned to C2 (conv/msg path) | Proposal: account-scoped `resolve/evictAccount/LRU` | ❌ Path/API proposals differ; neither implemented |
| Recorder/permission | Not C1 scope | Engines + permission UI implemented, **unwired** (zero call sites) | ⚠️ Usable after VM/screen wiring (C2) |
| Logout | Proposal: quiesce-then-clean (C2 owner) | Actual: best-effort pre-sign-out clear, no barrier/marker | ❌ Proposal ≠ implementation |
| Hilt | Gateway/flow singletons bound | Store constructed ad-hoc; engines unbound | ⚠️ Inconsistent lifetimes |

### 0.6 Contract conflicts and integration risks

1. **Queue ownership conflict (decision-critical).** Original plan §3
   recommended keeping `Channel<MessageDraft>` and branching in the
   repository. The Agent-07/C1 revised proposal instead changes the queue
   element to a sealed `ChatSendCommand`, adds reservation + `voiceSendStates`,
   and has C3 orchestrate `VoiceSendFlow.send(key, bytes) { insertVoiceMessage }`.
   These are materially different: who reads the staged `File` into bytes,
   who calls the flow, and how failures surface. **Agent 07 must pick one
   authoritatively**; implementing both readings is impossible.
2. **Triple draft models** (`MessageDraft.audio` unused, `RecordedVoiceDraft`
   proposal, `LocalVoiceDraft`/`CapturedRecording` actual) with no conversion
   contract — the exact seam where ID/key/file identity can be lost.
3. **Store path conflict:** C1 proposal
   `voice-drafts/{conversationId}/{messageId}.m4a` is *rejected* by C2's
   `valid()` parent-equality check (`VoiceDraftStore.kt:43-50` requires the
   file directly under `voice-drafts/`), and C2's one-draft-per-conversation
   keying cannot represent two queued drafts. One side must amend.
4. **FA1 window:** flow single-flight ends before `insert()` runs
   (`VoiceSendFlow.kt:114` vs `:88`). Queue reservation (if adopted) closes
   it for queue-driven sends only; direct flow callers remain exposed.
   Server PK idempotency bounds the damage (duplicate insert → 409 → fetch).
5. **History poison inconsistency:** one incomplete voice row fails an entire
   history page via `requireNotNull` (C1 `SupabaseChatRepository.kt:351-352`,
   caught as page-level `Failure`), while realtime poison-skips the row.
   Freeze must ratify one policy.
6. **Recorder 60 s boundary:** `MediaRecorderVoiceEngine.stop()` returns
   *elapsed wall time*; `RecorderController.stop()` deletes the file if that
   exceeds 60 000 ms (`RecorderController.kt:56-68`). A recording stopped by
   the native limit callback can measure slightly over 60 s and be silently
   discarded instead of becoming a draft. Needs media-duration-based
   finalisation (the store already does this check) — flag for C2.
7. **Store clean-up asymmetry:** `clear()` removes metadata only, leaving the
   file; `cancel()` deletes the file only, leaving metadata. Until wired
   together, either path orphans one half. `restore()` removes corrupt
   metadata without deleting the (possibly valid) file.
8. **Logout race + lifetime:** `AuthGateViewModel` builds a *new*
   `VoiceDraftStore(context)` per sign-out; no barrier stops a recorder or
   writer mid-clear, and failure is logged-and-continued with no marker or
   startup retry. Session expiry bypasses the button path entirely.
9. **FIFO/text risk (if proposal adopted):** changing the channel element
   type touches the consumer loop and `retry()` — precisely the regression
   surface §7 of the original plan exists to protect. Mitigation is the
   Phase-2 diff checklist + text tests, not avoidance.
10. **Branch reconciliation risk:** C2 must be rebased/merged onto the C1
    base (or vice versa) before any combined gate means anything; shared-file
    conflicts (`ChatModels`, `ChatThreadViewModel`, `strings.xml`,
    `phase-6-progress.md`, `.github/workflows/phase6-head-gate.yml` — C2
    carries its own edited copy) need owner-by-owner resolution, and the
    combined test tally (≈301 + 26 by static count, *predicted*, unverified)
    must be earned by an actual merged-tree gate run.

### 0.7 Remaining blockers (responsible agent)

| # | Blocker | Responsible | Blocks |
|---|---|---|---|
| B1 | Authoritative freeze decision (queue architecture §0.6#1, FA1, D1/D3/D4, F1 draft fate, poison policy) | **Agent 07** (owner where marked) | All integration |
| B2 | Stable ID allocation at capture start + persistence through store metadata; `CapturedRecording`/`LocalVoiceDraft` schema + `Long→Int` duration | Maryam (C2) | F2/F7, key derivation, retry |
| B3 | Store amendment: messageId keying, per-message path, `clear` = file+metadata, save/restore callers wired | Maryam (+Balkisu contract check) | Draft lifecycle, recovery |
| B4 | `insertVoiceMessage` + flow orchestration ownership + outcome mapping (incl. FA1 if decided) | Balkisu (API), Agent 07 (ownership ruling) | C3 queue wiring |
| B5 | `enqueueVoiceDraft` + reservation + `voiceSendStates` + optimistic/retry VM integration | Aslam (C3, post-freeze only) | End-to-end send |
| B6 | Bubble voice mapping (`toBubbleUi`) + playback-state overlay definition | Balkisu (mapper) + Maryam (overlay) | Visible/playable voice rows |
| B7 | Playback cache (account-scoped API/path decision, LRU, single-flight download, atomic rename) + controller resume/position state | Maryam | Playback retrieval |
| B8 | Logout barrier/coordinator: leases, writer quiesce, marker, startup retry, session-expiry path | Maryam | Logout safety |
| B9 | Recorder/permission/sampler wiring into thread VM/screen (currently zero call sites) | Maryam | Any real recording |
| B10 | Branch reconciliation (C2 onto C1 base) + combined-tree gate | Maryam/Balkisu per MD direction; MD ruling on target branch | Any combined claim |
| B11 | Live payload probe (A1 O2) + device checks | Stage D/E owners, post-integration | Live/device claims (currently none) |

### 0.8 Recommended sequence after freeze (no step starts before B1)

0. **Freeze issuance (Agent 07):** record decisions for §0.6#1, F1–F9, D1–D7
   in the design/progress record; mark superseded parts of original §3/§4.
1. **Branch reconciliation:** C2 onto C1 base; resolve shared-file conflicts
   owner-by-owner; gate the merged tree (predicted ≈327 static tests —
   actual count from the run annotation only). *Text paths re-verified here
   first, before any new wiring.*
2. **Identity + store schema (Maryam):** ID at capture start, store
   keying/path/clear semantics per freeze; unit tests incl. save→restore
   ID round-trip and clear-removes-both-halves.
3. **Recorder wiring (Maryam):** permission composable call site, sampler
   job lifecycle, `save` on finalise (never enqueue on persistence failure),
   restore-on-open, 60 s media-duration finalisation fix (§0.6#6).
4. **Insert + flow (Balkisu):** `insertVoiceMessage`, FA1 if decided,
   outcome mapping tests (validation-before-network, mismatch, 409, 429).
5. **Queue integration (Aslam/C3):** per frozen architecture only; text
   diff checklist (original §7) applies unchanged; duplicate/reservation
   and retry tests (same ID/key/immutable file).
6. **Playback (Maryam):** cache + `download(path)` retrieval, resume/seek/
   position, logout barrier (B8) — parallelisable with 5 after its API freeze.
7. **Gate + Stage D input:** head-gate at integration head (actual counts),
   regression markers for text/realtime/pagination, defects filed — live
   probe and device checks only as separately authorised Stage D/E work.

Required regression tests (in addition to each branch's existing suites):
merged-tree full gate; text send/retry/reconnect-sweep unchanged;
realtime text+voice payloads; history with a poison voice row (policy per
freeze); ID/key/file identity across retry after failed insert;
duplicate-enqueue rejection; confirmed-insert-before-delete ordering
(fault injection at insert); store save/restore/clear round-trips;
logout during active recording/download (barrier + marker + startup retry);
cache account-isolation + eviction; 60 s boundary finalisation.

### 0.9 Text-messaging protection — explicit confirmation

Existing text messaging remains protected **on each branch separately**,
by diff inspection in this review: C1 changed the text insert not at all
(`MessageInsert` untouched, still `body: String`), kept the text realtime
test passing with an added `audio == null` assertion, limited its VM diff
to the null-body retry guard, and recorded a 301/301 gate including all
pre-existing text tests. C2 changed the VM only by adding `ToggleVoicePlayback`
to the existing `Unit` stub group, left all text intents/queue behaviour
untouched, and its recorded 298-run at `9af6154` covered the 275-base text
suite. **No combined-tree claim is made**: text protection for the merged
tree must be re-earned at reconciliation step 1 above, and the original
§7 diff checklist remains mandatory for the queue-touching step.
**This review changed no application code, no queue code, no database or
bucket configuration, and made no live/device claim.** Tests executed in
this review: **none** (no Gradle build was run); checks were git
fetch/log/diff, tree archival, symbol/usage search, and static `@Test`
counts, with recorded CI runs cited as reported evidence only (§0.1).

### 0.10 Final reconciliation — Mary's cache/lifecycle proposal (`7cdba80…`) vs Balkisu's C1 proposal (`2dacbf5…`)

**Evidence inspected:** Mary's new docs-only commit
`7cdba80368135f75da555fdeb406053506cf1225` on `arena/eccb62ea-first-repo`
(2 files, +309: new `phase-6-evidence/P6-C2-api-lifecycle-definition-agent05.md`
(300 lines) + progress append; **zero `app/src` changes** — verified by diff).
Balkisu's branch tip is unchanged at
`2dacbf50d85df0da0a4b43200cfb1a448608bec8`; her proposal text is in
`P6-C1-slices-2-3.md` §§"Revised C2/C3 contract proposal" (lines 26-111 of her
tree). Mary's document states its own status correctly: *"PROPOSAL for
Agent 07 review; not implemented or interface-frozen"* — and symbol search
confirms none of its proposed types (`VoicePlaybackCache`,
`PlaybackFileLease`, `VoiceLifecycleCoordinator`, `prepareStartup`,
`evictAccount`, …) exist in `app/src` on her branch. **Every "definition"
below is therefore proposed, except where marked implemented.** Recorded-gate
note: Mary's document reports the *previous* source head `6765ea9` passed
gate `50633241938` on a recovery rerun (301/0, initial attempt failed); no
gate run for the docs-only `7cdba80` commit itself is recorded in the
repository. No tests were executed in this review.

For each conflict: **both definitions → recommended canonical → reason →
approval needed? → proposed/implemented.** Recommendations are for Agent 07.

#### R-1 Playback-cache path

- **Balkisu/C1 (proposal):** `cacheDir/chat-audio/{conversationId}/{messageId}.m4a`
  (`P6-C1-slices-2-3.md:111`, attributed "Per Agent 07"; matches design v1.2
  §5, `phase-6-design.md:108`). No account segment, no cache API defined.
- **Mary/C2 (proposal):** `cacheDir/chat-audio/<account>/<conversation>/<message>.m4a`
  with safely encoded ID segments, canonical-path/symlink rejection
  (proposal §1). She explicitly flags this as a change Agent 07 must resolve.
- **Recommended canonical:** Mary's account-scoped path, with the last segment
  pinned literally to `{messageId}.m4a` (her `<message>` shorthand should be
  frozen to the full UUID filename so draft/cache/object-key derivation stays
  one rule).
- **Reason:** account isolation is a stated owner requirement for the cache
  (prior assignment + her §1 session binding). Without the segment, a cache
  hit on the next account's session is authorised by path alone — the file
  would be played with no account check, and `evictAccount` could not delete
  one account's tree atomically. UUID collision risk is negligible either
  way; the segment is about *authorisation scope*, not collision.
- **Approval:** Agent 07 (deviates from design v1.2 §5's literal path, so it
  needs an explicit freeze amendment; escalate to owner only if Agent 07
  treats §5 paths as owner-locked). **Status: proposed only.**

#### R-2 Cache API shape, leases, typed failures

- **Balkisu:** no API — "C2 owns the playback-cache wrapper… The exact C2
  cache/cleanup API remains pending Maryam's compatibility confirmation"
  (`P6-C1-slices-2-3.md:111`).
- **Mary (proposal §1):** `VoicePlaybackCache.resolve(accountId, objectKey):
  VoiceCacheResult` / `evictAccount(accountId): VoiceCacheEvictionResult`;
  `Ready(PlaybackFileLease)` (`Closeable`, file usable only while lease +
  session active); `VoiceCacheFailure` enum (`SESSION_CLOSED, INVALID_KEY,
  UNAUTHORIZED, DOWNLOAD_FAILED, INVALID_CONTENT, CAPACITY_EXCEEDED,
  STORAGE_FAILURE`); results `Cleared|Busy|Failed`.
- **Recommended canonical:** adopt Mary's shape as the freeze candidate — it
  is the only concrete definition and Balkisu's text explicitly defers to it.
  Two freeze clarifications: (a) `UNAUTHORIZED` only when the gateway exposes
  a reliable distinct auth error, else map to `DOWNLOAD_FAILED` (Mary's own
  caveat — adopt it verbatim so tests don't assert a distinction the gateway
  cannot make); (b) raw `File` escapes revocation — freeze must state the
  lease is internal to the controlled playback owner (Mary already states
  this), never handed to arbitrary consumers.
- **Approval:** Agent 07. **Status: proposed only** (no source).

#### R-3 Authenticated download boundary & account binding

- **Balkisu/C1 (implemented gateway):** `VoiceStorageGateway.download(path):
  ByteArray` (`data/VoiceSendFlow.kt:23`) → `SupabaseVoiceStorage.download`
  → `bucket.downloadAuthenticated(path)` (`data/SupabaseVoiceStorage.kt:34`).
  JWT + member-read RLS is the server boundary; no account parameter exists.
- **Mary (proposal):** same gateway, explicitly "does not invent a second
  gateway"; cache layer additionally requires `accountId` == coordinator's
  current authenticated account **and session generation** — caller-supplied
  ID alone is not authorization; recheck generation before publishing and
  before returning a lease.
- **Recommended canonical:** Mary's layering — gateway stays the single
  transport boundary (no gateway signature change, no new C1 API needed for
  playback); coordinator session identity is the cache-layer authority.
  This is compatible with Balkisu's definition, not competing.
- **Approval:** Agent 07 (API binding rule). **Status: gateway implemented;
  cache binding proposed only.** No RLS/bucket change is proposed by either side.

#### R-4 Object-key validation strength

- **Balkisu/C1 (implemented):** `isValidVoiceKey` (`domain/VoiceDomain.kt:69-75`)
  checks: `.m4a` suffix, exactly one `/`, non-blank segments. Segments like
  `..` would pass that check.
- **Mary (proposal §1):** key must match `{conversationId}/{messageId}.m4a`
  *with validated IDs*; reject separators, traversal, malformed keys,
  unsupported extensions; encoded segments; canonical-path checks.
- **Recommended canonical:** Mary's rule, implemented as **one shared**
  domain validator (strengthened `isValidVoiceKey` / `validateVoice` key
  check: segment charset/UUID shape, no `.`/`..` segments) reused by cache,
  store, and row mappers — not a second C2-only validator that can drift.
- **Approval:** Agent 07 (validator semantics); Balkisu owns the domain
  helper. **Status: C1 shape-check implemented; strengthened ID validation proposed only.**

#### R-5 Atomic publication, capacity, single-flight, cancellation (cache)

- **Balkisu:** silent (no cache-write semantics defined).
- **Mary (proposal §1):** coalesce in-flight per `(sessionGeneration,
  accountId, objectKey)`; never hold the global lock over download; unique
  temp file in target dir → flush/sync → atomic same-filesystem rename;
  never publish partials; temp cleanup on cancel/error/startup; 100 MiB
  completed-entry LRU excluding pinned leases/temps, capacity reserved
  before publication (`CAPACITY_EXCEEDED` if it cannot fit); separate
  transient in-flight budget; `CancellationException` propagates (shared
  download cancelled only when no waiter remains or session closes);
  lease release in `finally`.
- **Recommended canonical:** adopt Mary's semantics as the freeze candidate,
  with two recorded gaps for Agent 07 to close at freeze: (a) the
  simultaneous-download bound is "define and test a small bound" — freeze
  must pick the number or explicitly delegate it as a tested constant;
  (b) durability wording — atomic *visibility* after rename is the
  guarantee; power-loss durability varies by filesystem (Mary states this;
  keep the caveat in the frozen text, do not upgrade it to a guarantee).
- **Approval:** Agent 07. **Status: proposed only** (no cache code exists).

#### R-6/R-7 Draft model, identity, path, recovery metadata

- **Balkisu (proposal, `P6-C1-slices-2-3.md:32-48`):**
  `RecordedVoiceDraft(conversationId: String, messageId: String, localFile:
  File /* voice-drafts/{conversationId}/{messageId}.m4a */, durationMs: Int,
  startedAtMs: Long, peaks: List<Int>)`; DataStore holds path + metadata
  (message ID, duration, start time minimum), never bytes; `VoiceAudio` is
  the separate persisted-row type. No accountId, schemaVersion, or phase.
- **Mary (proposal §3):** persisted record scoped by authenticated account +
  conversation, versioned JSON with `schemaVersion=1`, `accountId`,
  `conversationId`, `messageId` (**UUID allocated when recording begins**,
  never changed on retry), `localPath` = `voice-drafts/<conversationId>/
  <messageId>.m4a` *or approved account-scoped equivalent*, `startedAtMs`
  (epoch ms), `durationMs: Int` 1000–60000, `peaks` 1–120 × 0..1000,
  `phase ∈ {FINALIZED, ENQUEUE_PENDING, OUTCOME_UNCERTAIN}`; `objectKey`
  derived `{conversationId}/{messageId}.m4a`, never stored as a second
  mutable identity; at most one recoverable draft per account+conversation
  unless management approves otherwise; incomplete-capture marker separate
  and never enqueue-eligible. (Her §5 explicitly accepts Balkisu's
  `RecordedVoiceDraft` field list and requires persisting all of it *plus*
  account/recovery state "without creating a competing send type".)
- **Current C2 source (implemented, incompatible):** `LocalVoiceDraft(file,
  durationMs: Long, peaks)` (`voice/VoiceDraftStore.kt:22`), metadata
  `{file, duration, peaks}` only, file must be a direct child of
  `voice-drafts/` (`valid()` parent-equality, `:43-50`) — i.e. *both*
  proposals' sub-directory paths are rejected by today's validator.
- **Recommended canonical (two layers, one identity):**
  1. *Handoff type:* Balkisu's `RecordedVoiceDraft` unchanged (it is the
     Agent-07-in-principle C3 input and matches `VoiceAudio.durationMs: Int`).
  2. *Persisted record:* Mary's superset — all `RecordedVoiceDraft` fields
     plus `accountId`, `schemaVersion`, `phase`. Conversion happens only at
     the store boundary; `durationMs` is `Int` everywhere after migration
     from today's `Long`.
  3. *Path:* freeze **one** literal: account-scoped
     `voice-drafts/<account>/<conversationId>/<messageId>.m4a` (encoded
     segments, canonicalised under the private root) — mirroring R-1 so
     logout can evict one account's drafts+caches as trees and account
     mistakes fail closed. This amends both proposals' literal paths;
     Mary's "or approved account-scoped equivalent" already anticipates it.
  4. *ID timing:* allocate at actual capture start (Mary), persist in the
     incomplete marker, promote to `FINALIZED` on stop; never reallocate on
     retry/restore.
  5. *Start time:* epoch milliseconds (persistable across reboot;
     `elapsedRealtime` is not) — both proposals use `Long startedAtMs`;
     freeze should state epoch explicitly.
  6. *Cardinality:* retain Mary's at-most-one recoverable draft per
     account+conversation for V1 (recorder refuses/queues nothing while a
     `FINALIZED` draft awaits send) — simplest recovery semantics; revisiting
     needs a separate management decision.
  7. *Orphan model fate:* `MessageDraft.audio` (slice 1, unused) should be
     retired or explicitly converted at enqueue — freeze must not leave two
     draft-carrying types live (see §0.3 F1).
- **Reason:** Balkisu's type already fits the C1/C3 handoff and `VoiceAudio`
  typing; Mary's additions (account, version, phase) are exactly what
  recovery, logout, and uncertain-insert reconciliation need and what her
  actual store already partially does (account-keyed, no bytes). Neither
  side alone is sufficient; the layered reading is the one Mary herself
  proposes in her §5.
- **Approval:** Agent 07 (draft/path/identity freeze; path also amends
  design §4). **Status: proposed only on both sides** — today's C2 store
  implements neither (no messageId/conversationId/start-time/phase fields).

#### R-8 Recovery & uncertain-insert reconciliation

- **Balkisu (proposal):** failed/uncertain insert retains same draft/ID/key
  for retry; only callback-confirmed insertion authorises local deletion
  (`P6-C1-slices-2-3.md:107`).
- **Mary (proposal §3):** `OUTCOME_UNCERTAIN` drafts must be reconciled with
  the approved C3 path before retry-or-clean; never silently delete a
  possibly-sent draft; never fabricate `Sent` from queue acceptance;
  metadata-without-file fails closed (discard metadata, don't follow
  untrusted paths); file-without-metadata swept only when quiescent and
  strictly recognised; persistence failure ⇒ retain file, surface retryable
  error, **zero queue calls**; deletion only under the barrier after
  confirmed insertion (`voiceSendStates` backed by server confirmation).
- **Recommended canonical:** Mary's recovery rules + Balkisu's
  confirmed-insertion rule (they agree; Mary is more complete). One missing
  link neither proposal specifies: *who* reconciles `OUTCOME_UNCERTAIN`
  (server-row lookup by messageId exists privately as
  `fetchMessageById` in `SupabaseChatRepository`) and through which frozen
  API. Freeze should name it (recommendation: the C3 insert path's existing
  insert-409→fetch convergence handles it — re-enqueue with same ID is safe
  — provided the phase is cleared only on confirmed success/duplicate-fetch).
- **Approval:** Agent 07 (reconciliation ownership). **Status: proposed only.**

#### R-9 Logout writer barrier, startup recovery, failure behaviour

- **Balkisu (proposal, one paragraph):** C2 draft owner removes recording +
  metadata on cancel/confirmed insertion; logout must "first quiesce active
  local writers, then clean"; exact API pending Mary (`P6-C1-slices-2-3.md:111`).
- **Mary (proposal §2):** app-scoped `VoiceLifecycleCoordinator` —
  `VoiceSessionState` (`Closed/Open(account,generation)/Closing/
  CleanupPending`), writer leases bound to *dedicated child Jobs* (never a
  long-lived VM or logout job), media handles with idempotent
  `stopAndJoin()`, `closeForLogout(timeoutMs) → SafeToClean|TimedOut|
  JournalUnavailable|StopFailed`, `cleanupAndClose` legal only after
  `SafeToClean`, marker persisted before drain and deleted only after
  verified deletion + durable metadata commit, timeout/failure ⇒ admission
  stays closed + marker kept + retry (never delete under live writers),
  `prepareStartup()` retries all accounts' markers before voice access,
  corrupt journal ⇒ fail-closed conservative cleanup, session-identity
  mismatch ⇒ cleanup before access. Honest limits stated: permanent storage
  failure defeats any marker; OS-level durability cannot be guaranteed.
- **Current C2 source (implemented, superseded by her own proposal):**
  `AuthGateViewModel.signOut` calls a fresh `VoiceDraftStore(context).
  clearForLogout()` (best-effort, log-and-continue, no barrier/marker) —
  Mary states this "must change before the owner logout guarantees can be
  claimed" (her §5).
- **Recommended canonical:** adopt Mary's coordinator design as the freeze
  candidate (it completes Balkisu's one-paragraph requirement and both
  authors converge on quiesce-then-clean). Risks Agent 07 should close in
  the freeze text / require as tests:
  1. *Deadlock:* the design correctly drains **outside** the admission mutex
     and forbids suspend-stop under lock. Residual: `acquireWriter(accountId,
     worker: Job)` cannot structurally enforce "dedicated child Job" — a
     caller passing a VM-scoped job makes join wait on VM lifetime (bounded
     only by `timeoutMs`). Recommend the frozen API acquire the lease inside
     a coordinator-owned scope/helper so misuse is unrepresentable, or at
     minimum mandate a misuse test. Likewise forbid blocking waits inside
     `stopAndJoin()` implementations (suspend-only; a `runBlocking` stop on
     the main thread would deadlock against main-thread callbacks).
  2. *Cancellation:* marker-before-drain ordering must be explicit — if the
     logout coroutine is cancelled mid-drain, admission stays `Closing` with
     a durable marker (safe); if cancelled *before* the marker commits,
     startup's identity check is the fallback. Freeze should pin the order
     (persist marker → snapshot → leave mutex → stop/cancel/join) and require
     a fault-injection test at the pre-marker point. Lease acquisition must
     roll back on cancellation (Mary states this; test it — her matrix does).
  3. *Process death:* committed marker ⇒ startup retry (idempotent re-clean);
     death before marker ⇒ identity-mismatch conservative cleanup (may drop
     a valid same-session draft — safe bias, correct direction); death
     mid-cleanup ⇒ marker survives, restart re-cleans. Corrupt journal ⇒
     fail-closed cleanup of *all* accounts (privacy-safe, availability cost
     accepted). These are sound; the residual un-guaranteeable case
     (permanent storage failure) is correctly disclosed, not hidden.
  4. *Cleanup races:* TOCTOU on canonical/symlink checks inside app-private
     `cacheDir` is low-risk (no other app can write there); deletion must be
     idempotent for restart-retry; `evictAccount` must return `Busy` (not
     delete) while writers are active — Mary's rule, adopt verbatim.
  5. *Timeout semantics:* `TimedOut` correctly withholds deletion permission;
     sign-out may proceed best-effort but must not claim cleanup (Mary) —
     freeze should also state the visible consequence: voice admission stays
     closed (`CleanupPending`) until a retry succeeds, so a later session
     cannot silently inherit residue.
- **Approval:** Agent 07 (lifecycle API + fail-closed policy).
  **Status: proposed only** — no coordinator/lease/marker code exists; the
  current best-effort `clearForLogout` remains the only implemented behaviour
  and does not satisfy the proposal.

#### R-10 The 1 MiB object limit (consistency check)

- **Owner-approved design:** Q2 — "**1 MB maximum, client-side and
  server-side**" (`phase-6-design.md:17,199`); bucket
  `file_size_limit = 1048576` is *proposed, NOT applied* (§14, separate owner
  approval). Client constant already implemented:
  `VOICE_MAX_BYTES = 1_048_576L` (`domain/VoiceDomain.kt`, slice 1).
- **Mary (proposal §1):** "Maximum accepted object is **1 MiB**
  (`1_048_576` bytes), per design"; cache budget **100 MiB**
  (`104_857_600` bytes) across accounts.
- **Verdict: consistent.** 1 MiB ≡ 1 048 576 bytes ≡ the approved cap and
  the implemented constant — no conflict, no new approval needed for the
  number itself. The 100 MiB cache cap sits inside design §5's "soft cap
  100 MB" (design `:109`) — Mary's MiB pinning is a clarification, not a
  change of intent (Agent 07 freeze note suffices).
- **Residual risk (both proposals share it):** the gateway returns a whole
  `ByteArray`, so the 1 MiB check runs *after* allocation (Mary §1 states
  this plainly). Until the §14 bucket limit is owner-approved and applied,
  the server does not enforce the cap — a misconfigured/hostile object
  larger than 1 MiB is fully downloaded before rejection. Accept for V1
  only as a recorded risk (private bucket + member-write RLS bound who can
  upload); a streaming/limit-aware gateway is a separate C1 authorisation,
  not part of this freeze. **Do not claim server-side enforcement.**

#### R-11 No competing send queue / C3 contract introduced — confirmed

Mary's proposal introduces **no** send queue: her §5 adopts Balkisu's
`enqueueVoiceDraft` as "queue acceptance only", calls `voiceSendStates`
proposal-only, notes the existing FIFO is "private and text-only", and
instructs "Do not implement a competing send API". The cache/coordinator
APIs are lifecycle/retrieval surfaces, not a send contract; the only
send-adjacent reference is the confirmed-insertion deletion rule, which
*reuses* Balkisu's `voiceSendStates` definition. The commit itself is
docs-only (above). **Confirmed: no competing queue or C3 contract.**

#### Updated F1–F9 after this proposal (specification vs implementation)

Mary's proposal genuinely resolves *specification* ambiguity for the cache
and lifecycle surfaces (previously undefined). It implements nothing. For
Agent 07's freeze decision the statuses become:

| Item | Status after `7cdba80` | What the proposal settles / what remains |
|---|---|---|
| F1 | Partially resolved (spec converged) | Canonical draft layered definition proposed (R-6); `MessageDraft.audio` retirement + ratification remain (Balkisu) |
| F2 | Partially resolved (spec) | Store fields/identity/path candidates defined (R-6/R-7); path literal + implementation remain (Mary; Agent 07 picks path) |
| F3 | Partially resolved (unchanged core) | Retry identity rules reaffirmed (R-8); `RetrySend`-vs-reenqueue mechanics still C3-domain |
| F4 | **Unresolved** | Proposal touches download only; FA1/progress/outcome mapping untouched (R-10 caveat recorded) |
| F5 | Partially resolved (unchanged core) | Key-validation strengthening proposed (R-4); poison-policy harmonisation remains (Balkisu) |
| F6 | Partially resolved (advanced) | Playback retrieval/cache/lease spec now exists (R-2/R-3/R-5); bubble mapping + overlay wiring remain |
| F7 | Partially resolved (spec) | ID allocation point + metadata fields proposed (R-6#4); implementation absent (Mary) |
| F8 | Partially resolved (advanced) | Typed cache failures proposed (R-2); UI copy/mapping + `UNAUTHORIZED` rule remain |
| F9 | Partially resolved (advanced) | Coordinator-as-singleton lifetime proposed (R-9); bindings for gateway/flow exist-unused, coordinator unbound |

**Blockers genuinely removed by this proposal:** the undefined cache API,
cache path, download-boundary binding, atomic-publication/capacity rules,
draft metadata field set, and logout-barrier shape — all moved from
"unresolved question" to "concrete candidate definition awaiting Agent 07".
**Blockers it does not remove:** every implementation item (cache,
coordinator, store migration, recorder wiring), the queue-ownership and
FA1/progress/outcome decisions (F4, D1/D2/D4), draft-path literal choice,
`OUTCOME_UNCERTAIN` reconciliation ownership, branch reconciliation, and
all live/device verification. **Recommendation to Agent 07 (not an
approval):** the proposal is internally consistent with Balkisu's C1
proposal at every point checked except the two literal paths (R-1/R-6#3),
which this section recommends resolving in Mary's account-scoped direction;
subject to those rulings and the R-9 clarifications, it is fit to be taken
as the freeze *candidate* for the cache/lifecycle/draft-metadata surfaces.
Final authority remains Agent 07's.

Tests executed in this final reconciliation: **none** (documentation review;
no build run). Checks: branch fetch/log/diff for `7cdba80` (docs-only
confirmed), proposal symbol search in `app/src` (none present), verbatim
definition comparison against `P6-C1-slices-2-3.md` @ `2dacbf5` and design
v1.2 §§5/6/12/14. No live-Supabase or device claim is made.

### 0.11 Final owner-decision register (Agent 06 — for Agent 07's decision)

Concise register consolidating §§0.2–0.10. Status labels: **[implemented]** =
exists in source at the inspected tip; **[proposed-exact]** = exact Kotlin
signature published by its author, not in source; **[proposed-prose]** =
described in prose only (no exact declaration published — none is invented
here); **[absent]** = does not exist. Evidence tips unchanged in this pass:
C1 `arena/af14acb5-first-repo` @ `2dacbf5…`, C2
`arena/eccb62ea-first-repo` @ `7cdba80…`, shared `1e09959…`. **This register
makes no freeze decision; Agent 07 retains that authority.**

#### 1. Canonical proposed interfaces

**1.1 `RecordedVoiceDraft` [proposed-exact — Balkisu `P6-C1-slices-2-3.md:32-48`]:**

```kotlin
data class RecordedVoiceDraft(
    val conversationId: String,
    val messageId: String,
    val localFile: File, // cacheDir/voice-drafts/{conversationId}/{messageId}.m4a
    val durationMs: Int,
    val startedAtMs: Long,
    val peaks: List<Int>,
)
data class VoiceAudio( // [implemented, slice 1] persisted-row type, distinct from draft
    val url: String, // object key, not a public URL
    val durationMs: Int,
    val peaks: List<Int>,
)
```

**1.2 Persisted draft metadata [proposed-prose — Mary §3; no Kotlin store/record signature published by either author, and none is invented here].**
Required fields: `schemaVersion` (int, currently 1), `accountId`,
`conversationId`, `messageId` (UUID allocated when recording begins, never
changed on retry), `localPath` (canonical private path, no bytes),
`startedAtMs` (epoch ms), `durationMs: Int` (1000–60000), `peaks` (1–120 ×
0..1000), `phase ∈ {FINALIZED, ENQUEUE_PENDING, OUTCOME_UNCERTAIN}`.
`objectKey` is derived `{conversationId}/{messageId}.m4a`, never stored as a
second identity. For contrast, the *current* C2 store API [implemented, non-canonical]:
`LocalVoiceDraft(val file: File, val durationMs: Long, val peaks: List<Int>)`
with `save(accountId, conversationId, draft)` / `restore(accountId,
conversationId)` / `clear(accountId, conversationId)` / `clearForLogout()`
(`voice/VoiceDraftStore.kt:22,52,59,75,82`).

**1.3 Playback cache API [proposed-exact — Mary §1]:**

```kotlin
interface VoicePlaybackCache {
    suspend fun resolve(accountId: String, objectKey: String): VoiceCacheResult
    suspend fun evictAccount(accountId: String): VoiceCacheEvictionResult
}
sealed interface VoiceCacheResult {
    data class Ready(val lease: PlaybackFileLease) : VoiceCacheResult
    data class Failed(val reason: VoiceCacheFailure) : VoiceCacheResult
}
interface PlaybackFileLease : Closeable { val file: File } // close() idempotent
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

**1.4 Authenticated download boundary [implemented gateway; proposed binding rule]:**

```kotlin
// [implemented] data/VoiceSendFlow.kt:14-23; adapter data/SupabaseVoiceStorage.kt:34
suspend fun exists(path: String): Boolean
suspend fun upload(path: String, bytes: ByteArray)   // plain upload, upsert=false default
suspend fun download(path: String): ByteArray        // -> downloadAuthenticated(path)
// [proposed-exact] retrieval/insert entry points (Balkisu):
suspend fun send(key: String, localBytes: ByteArray, insert: suspend () -> Unit): VoiceSendOutcome [implemented]
suspend fun insertVoiceMessage(message: VoiceMessageInsert): AppResult<Message> [proposed-exact]
data class VoiceMessageInsert(val id: String, val conversationId: String,
    val senderId: String, val audio: VoiceAudio) [proposed-exact]
```
Binding rule (Mary §1, proposed): cache `resolve` requires `accountId` ==
coordinator's current authenticated account + session generation (caller ID
alone is not authorization); generation rechecked before publish and before
lease return; never a public URL.

**1.5 Logout coordinator [proposed-exact — Mary §2]:**

```kotlin
sealed interface VoiceSessionState {
    data object Closed : VoiceSessionState
    data class Open(val accountId: String, val generation: Long) : VoiceSessionState
    data class Closing(val accountId: String, val generation: Long) : VoiceSessionState
    data class CleanupPending(val accountId: String) : VoiceSessionState
}
interface VoiceWriterLease : Closeable // close() idempotent, any thread
sealed interface VoiceLeaseResult {
    data class Granted(val lease: VoiceWriterLease) : VoiceLeaseResult
    data object SessionClosed : VoiceLeaseResult
}
interface VoiceMediaHandle { suspend fun stopAndJoin() } // idempotent, platform thread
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
    val state: StateFlow<VoiceSessionState>
    suspend fun prepareStartup(): VoiceStartupResult
    suspend fun openSession(accountId: String): Boolean
    suspend fun acquireWriter(accountId: String, worker: Job): VoiceLeaseResult
    suspend fun registerMedia(accountId: String, handle: VoiceMediaHandle): Boolean
    suspend fun unregisterMedia(handle: VoiceMediaHandle)
    suspend fun closeForLogout(accountId: String, timeoutMs: Long): VoiceLogoutBarrierResult
    suspend fun cleanupAndClose(accountId: String): VoiceCleanupResult
}
```

**1.6 Queue handoff & send-state observation [proposed-exact core — Balkisu; state type prose-only]:**

```kotlin
sealed interface ChatSendCommand {
    data class Text(val draft: MessageDraft) : ChatSendCommand
    data class Voice(val draft: RecordedVoiceDraft) : ChatSendCommand
}
private val sendQueue = Channel<ChatSendCommand>(Channel.UNLIMITED)
fun enqueueVoiceDraft(draft: RecordedVoiceDraft): Boolean =
    sendQueue.trySend(ChatSendCommand.Voice(draft)).isSuccess // queue acceptance only
val voiceSendStates: StateFlow<Map<String, VoiceSendState>> // keyed by stable messageId
```
`VoiceSendState` is **not** given as a Kotlin declaration by Balkisu; her
prose lists values `Queued`, `Uploading(bytesSent?, totalBytes?)`,
`Verifying`, `Inserting`, `Sent`, `Failed(reason, retryable)` (counters
unknown — no progress callback today). Reservation rule (prose): atomically
reserve `messageId` across queued+active; duplicate → `false`, enqueue
nothing; release only at terminal result. Existing text entry points
[implemented]: `ChatThreadViewModel.onIntent(intent)`,
`ChatRepository.sendMessage(MessageDraft): AppResult<Message>` (text-only).

#### 2. Owner decisions required (recommendations are Agent 06's; Agent 07 decides)

| ID | Decision | Alternatives + consequences | Recommendation |
|---|---|---|---|
| OD-1 | **Canonical cache path** | (A) Mary: `chat-audio/<account>/<conv>/<messageId>.m4a` — account-isolated hit authorisation, atomic per-account eviction; deviates from design §5 literal path. (B) Balkisu/design: `chat-audio/{conv}/{msg}.m4a` — matches v1.2 text; cache hit has no account scope, next account on device could reuse files by path; eviction must scan/index. | **A** (freeze amendment recorded). |
| OD-2 | **Final draft model + path + `MessageDraft.audio` disposition** | (A) Layered: `RecordedVoiceDraft` handoff + Mary persisted superset (account/schemaVersion/phase), draft path `voice-drafts/<account>/<conv>/<msgId>.m4a`, retire `MessageDraft.audio`, one recoverable draft per account+conv. (B) Single `MessageDraft.audio` model (slice-1 shape, repository-resolved bytes): fewer types, but loses phase/account/recovery semantics and reopens queue-element questions. (C) Keep today's C2 `LocalVoiceDraft`: lacks ID/conv/start/phase — cannot derive object key or retry identity. | **A.** B/C consequences: B needs a second recovery redesign; C cannot integrate at all. |
| OD-3 | **FA1: single-flight lifetime across insertion** | (A) Amend `VoiceSendFlow.send` to hold the key across upload+insert (+ test `second send during insert is ignored`). (B) Queue reservation only (Balkisu proposal): closes the window for queue-driven sends; direct flow callers stay exposed; duplicate insert still bounded by server-PK 409→fetch. (C) Status quo (flight ends after upload phase): smallest change, documented window remains. | **A** (defence in depth; B alone leaves the flow's own KDoc claim false for direct callers). |
| OD-4 | **Voice outcome → `AppResult` / send-state mapping** | (A) Central mapping in repository voice branch (my §0.3 F4 table: mismatch→`Unknown`, 409-still-absent→`Http(409)`, IOException→`Network`, validation→`Unknown` pre-network). (B) VM/coordinator mapping flow outcomes into `voiceSendStates.Failed(reason, retryable)`, repository only exposes `insertVoiceMessage`. Consequences: A keeps `AppResult` the single error boundary (existing tests/fakes patterns) but contradicts the Balkisu queue-orchestration sketch; B fits that sketch but risks two error vocabularies. | **B with A's table as the vocabulary** — i.e. freeze one mapping table whoever executes it; do not run both. Agent 07 must also name the `OUTCOME_UNCERTAIN` reconciler (recommend: re-enqueue converges via insert-409→fetch; clear phase only on confirmed success). |
| OD-5 | **Upload progress policy** | (A) V1 no byte progress: `Uploading` with unknown counters; PENDING/FAILED presentation only. (B) Progress-capable gateway now (flow upload + fake rewrite): determinate UI, larger C1 change + new tests, delays freeze. (C) Optional counters in state type, always null in V1: shape ready, honesty risk if UI implies progress. | **A for V1**, record B as post-V1 amendment. (C) acceptable only if UI never renders counters. |
| OD-6 | **`ContentMismatch` user-facing behaviour** | (A) FAILED bubble, generic send-failed copy, `retryable=false`, draft retained, no discard affordance in V1 (known dead-end until follow-up). (B) Same + discard/re-record affordance in C3 scope (extra UI/state, contradicts no-redesign constraint). (C) Treat as retryable (consequence: infinite manual mismatch loop). | **A**, with defect signal in tests/logs; B as tracked follow-up. |
| OD-7 | **`InFlight` user-facing behaviour** | (A) Queue reservation: duplicate enqueue returns `false`, no state change, no bubble error (proposal). (B) Flow-level `InFlight` → `Failed(Network)` deferred retry (my earlier table). (C) `Unknown` manual retry. Consequences: A is silent/correct for double-taps; B/C only reachable if reservation is bypassed — freezing A without a flow-level fallback leaves direct callers unspecified. | **A at queue + B as flow-level fallback**, stated explicitly so neither path is accidental. |
| OD-8 | **Logout: marker ordering, cancellation, cleanup-failure policy** | Sub-decisions: (i) marker ordering — persist logout-pending marker *before* drain (recommended) vs after snapshot (window where death leaves no marker; startup identity check is fallback). (ii) `Job` misuse — coordinator-owned lease scope/helper (recommended, unrepresentable misuse) vs raw `acquireWriter(worker: Job)` + documentation. (iii) Timeout/failure — admission stays closed, marker kept, sign-out may proceed best-effort but cleanup never claimed, voice blocked until retry succeeds (recommended, Mary's design) vs current best-effort delete-and-continue (unsafe under live writers). Corrupt journal ⇒ fail-closed conservative cleanup (recommended) vs treat as clean (rejected: leaks drafts/caches across accounts). | Adopt Mary's fail-closed design with (i) marker-first ordering and (ii) helper-enforced leases pinned in freeze text; require fault-injection tests (cancel pre-marker, cancel mid-drain, timeout, corrupt journal). |
| OD-9 | **Hilt / lifecycle ownership** | (A) App-scoped singletons: gateway + flow (already provided, unused), draft store, cache, coordinator; engines/controller bound once. (B) VM-scoped store/engines: simpler lifetimes, but logout/startup cleanup then has no app-scoped owner and `AuthGate` ad-hoc construction repeats. (C) Status quo mix (ad-hoc store in `AuthGateViewModel`): proven race-prone. | **A** for store/cache/coordinator (single instance owns in-flight sets, leases, markers); VM owns only queue/state observation. |
| OD-10 | **Residual constants & rules** | Pin at freeze: simultaneous-download bound (number or delegated tested constant); `UNAUTHORIZED` only-if-reliable rule (R-2a); shared strengthened key validator (R-4); `Reused.verifiedBytes` cache seeding on/off (deferring costs one download on sender replay; seeding couples C3→cache); `<message>` segment literal = `{messageId}.m4a` (R-1). Leaving any unpinned re-opens the exact ambiguities this register closes. | Pin all five in the freeze record; seeding **off** for V1 (simpler, cache resolves via download). |

#### 3. Implementation ownership (recommended owners for Agent 07 to assign — not assigned here)

| Responsibility | Recommended owner | Spec/code author today |
|---|---|---|
| Strengthened shared key validator; `MessageDraft.audio` disposition; bubble `voice` mapping in domain mapper | Balkisu (Agent 04) | Balkisu |
| `insertVoiceMessage`; FA1 flow amendment (if OD-3=A); outcome mapping (per OD-4 locus) | Balkisu (Agent 04) | Balkisu (proposal) |
| Draft store migration: ID allocation, metadata schema/path/phase, save/restore/clear semantics, recorder wiring + sampler job, 60 s media-duration finalisation | Maryam (Agent 05) | Maryam (proposal + current incompatible store) |
| Playback cache implementation + download binding; playback controller resume/position + UI overlay | Maryam (Agent 05) | Maryam (proposal) |
| Logout coordinator, startup recovery, `AuthGate` barrier replacement | Maryam (Agent 05) | Maryam (proposal) |
| Queue handoff (`enqueueVoiceDraft`, reservation), `voiceSendStates`, optimistic voice rows, retry integration | Aslam (Agent 06 / C3) — **only after freeze** | Balkisu (proposal) |
| Hilt bindings for store/cache/coordinator/engines | Maryam (voice files) + Balkisu (`ChatDataModule`) | — |
| Branch reconciliation (C2 onto C1 base) + combined-tree gate | Maryam/Balkisu per Agent 07 target-branch ruling | — |
| End-to-end verification (Stage D) and QA (Stage E) | Agent 01 / Agent 02 per assignments board | — |

#### 4. Freeze readiness

| Interface | Class | Basis |
|---|---|---|
| `RecordedVoiceDraft` (+ `VoiceAudio` distinction) | **Ready for owner approval** | Exact signature published and cross-cited by both authors; fits `Int` duration/server model |
| Persisted draft metadata | **Requires clarification** | Field set complete, but draft-path literal (OD-2), store Kotlin API (unpublished), and `OUTCOME_UNCERTAIN` reconciler (OD-4) are open |
| Playback cache API | **Requires clarification** | Exact API/leases/failures published; simultaneous-download bound unpinned (OD-10) — one constant, then ready |
| Authenticated download boundary | **Ready for owner approval** | Gateway implemented and recorded-tested (slice 1); Mary's session-binding rule is cache-layer only, no gateway change |
| Logout coordinator | **Requires clarification** | Full API published; Job-misuse enforcement, marker ordering, and timeout consequence need freeze pinning (OD-8) |
| Queue handoff & send-state | **Requires clarification** | Core signatures exact, but `VoiceSendState` declaration, outcome mapping locus (OD-4), FA1 (OD-3), and `RetrySend` interaction are undefined |

No interface is classed "requires implementation evidence" *instead of* the above:
implementation evidence is a **post-freeze integration precondition for all of
them**, listed next. **Before C3 (queue integration) is authorised, all of
the following must be true:** (1) Agent 07 has issued the freeze covering
OD-1…OD-10 (or explicitly deferred items with recorded consequences);
(2) draft-store migration (ID/metadata/path) and `insertVoiceMessage`
(+FA1 if decided) are implemented on their owners' branches with green
branch gates; (3) C2 is reconciled onto the C1 base and the **combined tree**
passes the head gate with actual counts (§5); (4) the §5 text-regression
tests pass unmodified (except listed type adaptations) at that head.

#### 5. Regression protection (text messaging)

**Preservation rules:** text queue dispatch (`sendCurrentDraft` →
optimistic → `transmitNow` text branch → ack/fail/snackbar), `prepareDraft`
validation, `retry()` text reconstruction, reconnect sweep
(`networkFailedIds`), realtime text mapping, and the text insert payload
(`MessageInsert` body, 429/409 handling) must remain behaviourally identical;
if `ChatSendCommand` is adopted, the text dispatch branch is reviewed
line-by-line against today's `transmitNow` semantics.

**Exact tests that must pass (all exist today; names verbatim):**
`ChatThreadViewModelTest`: `send flows optimistic bubble to acked SENT and clears input`;
`whitespace-only draft never reaches the repository`;
`over-cap draft is rejected with inline feedback`;
`failed send keeps a failed bubble and rate limit maps to snackbar`;
`rapid sends are serialized through the queue in order`;
`network-failed send auto-retries when the connection returns LIVE`;
`server errors are not auto-retried on reconnect`;
`remote insert appends once and duplicate uuids are ignored`;
`remote echo reconciles a failed optimistic send`;
`loadOlder prepends the previous page and flips hasMore when short`;
`LIVE transition backfills from the newest known row`.
`RealtimeChatSourceTest`: `insert record maps to a sent domain message`
(with `audio == null` on C1), `incomplete insert records are skipped instead of crashing the stream`.
`SupabaseMessageMappingTest`: `text backfill row keeps body and has no voice model`.
`ChatDomainTest`: `newMessageDraft carries a fresh uuid and payload`,
`emoji-only body renders large`, `strips control characters but keeps emoji and text`.
`VoiceSendFlowTest` (9 existing): first-upload, reuse-after-upload,
reuse-after-failed-insert, 409 re-check ×2, SHA match/mismatch,
single-flight — must stay green unchanged (or be amended only for OD-3).

**Gate:** combined-tree head gate SUCCESS with `compile=0 test=0`,
`failed=0`, and the **actual** annotation count reported (static prediction
301 C1 + 26 C2-new ≈ 327 is not a result). The pinned `6df1452` gate remains
historical baseline evidence only. No live-device or live-backend claim is
made or required for C3 authorisation.

Tests executed for this register: **none** (documentation consolidation;
no build run). No freeze decision is made here — **Agent 07 retains that
authority.**

---

## 1. Purpose and hard rules

1. **Freeze before queue.** No edit to the send queue (`Channel<MessageDraft>`
   at `ChatThreadViewModel.kt:77`, consumer loop `:96`, `transmitNow` `:275`,
   `retry` enqueue `:261-268`, `retryFailedAfterReconnect` `:309-312`) until
   every freeze item in §4 that touches it (F1, F2, F3, F4, F7) is signed.
   Work in §5 Phases 1A/1B/1C is sequenced so it can proceed **without**
   touching the queue; Phase 2 is the first and only queue-touching step.
2. **Text is the regression contract.** Text send/receive/retry/realtime
   behaviour must remain byte-for-byte equivalent in behaviour; every phase
   ends with the full suite green at head gate and a diff review against the
   baseline (§7). Current actual baseline is **293 tests / 38 files**; the
   assignments' "≥275" is the legacy floor — the integration acceptance bar
   in this plan is **no test lost: ≥293, plus the new tests named in §6**.
3. **No scope expansion:** no migration, no `chat-audio` bucket config
   (design §14 remains unexecuted, separate approval), no RLS/policy change,
   no `x-upsert` ever (structurally impossible in `VoiceStorageGateway`),
   no new dependencies, no playback/recorder implementation in C3 (C2 owns
   those), no message/audio deletion (design §9/Q1), no `master`/PR change.
4. **Evidence honesty:** implementation, automated tests, live integration,
   and physical-device results are reported separately (P6-C1 convention).
   This plan claims none of the four; it only sequences how each will be earned.

## 2. Current state (verified at `1e09959`)

### 2.1 What C1 slice 1 already delivered

| Piece | Location | State |
|---|---|---|
| `VoiceAudio(url, durationMs, peaks)`, limits, `validateVoice`, `validateExclusiveContent` | `domain/VoiceDomain.kt:13-82` | Done, 9 tests green |
| `Message.audio`, `MessageDraft.audio` (default `null`) | `domain/ChatDomain.kt:48,58` | Done — but see gap G1 |
| `VoiceStorageGateway` (exists/upload/download, no upsert param), `VoiceSendFlow` (single-flight over upload phase, 409 re-check, SHA-256 verify), `VoiceUploadConflict`, outcomes | `data/VoiceSendFlow.kt:12-126` | Done, 9 tests green — see gaps G4/G5 |
| `SupabaseVoiceStorage` (pinned supabase-kt 3.9.0; 409 → `VoiceUploadConflict`) | `data/SupabaseVoiceStorage.kt:17-39` | Done; **not bound in Hilt yet** (`data/ChatDataModule.kt` has no voice providers) |
| Head-gate CI | `.github/workflows/phase6-head-gate.yml` (`5cbd40b`) | Done; 293/293 recorded |

### 2.2 The send path today (the thing we must not break)

- Queue: `Channel<MessageDraft>(UNLIMITED)` (`ChatThreadViewModel.kt:77-79`);
  single consumer `for (draft in sendQueue) transmitNow(draft)` (`:92-98`) —
  strict FIFO, one transmit at a time.
- Text send: `sendCurrentDraft()` `:234-259` — `prepareDraft` → `newMessageDraft`
  → optimistic `Message(PENDING)` → `sendQueue.trySend(draft)`.
- Retry: `retry(id)` `:261-268` — only acts on `FAILED` rows, flips to
  `PENDING`, enqueues `newMessageDraft(conv, sender, failed.body).copy(id = failed.id)`.
- Transmit: `transmitNow(draft)` `:275-307` — sole caller is the queue worker;
  `Success` → canonical `upsertMessage`; `Failure` → `AppError.Network` adds to
  `networkFailedIds` (auto-retry on reconnect), HTTP 429 gets the rate-limit
  string, everything else the generic string; row → `FAILED`.
- Reconnect sweep: `retryFailedAfterReconnect()` `:309-312` re-enqueues
  `FAILED ∩ networkFailedIds` via `retry()` — re-entrancy safe via the
  status guard.
- Repository contract: `ChatRepository.sendMessage(draft): AppResult<Message>`
  (`data/ChatRepository.kt:44`); `SupabaseChatRepository.sendMessage`
  (`data/SupabaseChatRepository.kt:238-264`) inserts `MessageInsert(id, conv,
  sender, body)` and, on insert-409 (lost ack), fetches the row by id as an
  idempotent success. All throwables map to `AppError` at this edge
  (429 for `rate_limit_exceeded`, otherwise `toAppError()`).

### 2.3 Gaps that block integration (why a freeze is needed first)

| # | Gap | Evidence |
|---|---|---|
| G1 | **Content nullability mismatch.** Design §6 says `body: String?` + `audio`. Actual: `Message.body: String` (`ChatDomain.kt:39`), `MessageDraft.body: String` (`:56`), `MessageRow.body: String` and `MessageInsert.body: String` (`SupabaseChatRepository.kt:60,70`). A voice row (`body = NULL`, audio set) cannot be represented or inserted faithfully today; `""` as a sentinel would violate the server XOR check if sent. | Design §6 vs code |
| G2 | **Draft carries no staged bytes.** `VoiceSendFlow.send(key, localBytes, insert)` (`VoiceSendFlow.kt:81-85`) needs the immutable local recording bytes; `MessageDraft` carries only `VoiceAudio` metadata (key/duration/peaks). Nothing defines who reads the staged file, when, or who clears it. | `ChatDomain.kt:52-59` vs `VoiceSendFlow.kt:81` |
| G3 | **Realtime drops every voice row.** `insertToMessage` returns `null` when `body` is absent (`RealtimeChatSource.kt:317`) — voice inserts (NULL body) are silently skipped; same for history/backfill decoding (`MessageRow.toDomain()` `:334-341` has no audio columns at all). | Known C1 slice-2 scope (`P6-C1.md` "Next") |
| G4 | **No upload-progress seam.** `VoiceStorageGateway.upload(path, bytes)` is a plain suspend call; there is no progress channel to the UI. Design §5 wants byte progress — adding it later changes the gateway interface and its fake. | `VoiceSendFlow.kt:20` |
| G5 | **Single-flight does not span the insert.** `send()` releases the in-flight key in `ensureObject`'s `finally` (`VoiceSendFlow.kt:114`) *before* `insert()` runs (`:86-88`). A duplicate `send()` in that window re-verifies and inserts again (bounded by server PK idempotency → insert-409 → fetch-success, but not the "insert exactly once per successful attempt" the KDoc claims). Existing test only covers duplication *during upload*. | `VoiceSendFlow.kt:81-114`, `VoiceSendFlowTest.kt:188-207` |
| G6 | **Voice outcomes have no `AppResult` mapping.** `ContentMismatch`/`InFlight`/`VoiceUploadConflict`/storage exceptions must map to `AppError` values whose `transmitNow` consequences (FAILED vs reconnect auto-retry, snackbar string) are decided, not accidental. `AppError` has only `Network`/`Http`/`Serialization`/`Unknown` (`core/domain/AppError.kt`). | `VoiceSendFlow.kt:28-42` |
| G7 | **UI mapper ignores audio; inbox label trap.** `Message.toBubbleUi` hardcodes `voice = null` (`ChatDomain.kt:305`) and computes emoji-large from `body` (`:319`); `toInboxRowUi` hardcodes `voiceDurationLabel = null` (`:219`). The existing inbox string is `"Voice message (%1$s)"` (`strings.xml:115`), i.e. it expects a *duration* label — passing the Q4-decided duration-less text "Voice message" as that label would render "Voice message (Voice message)". | `ChatDomain.kt:212-222,296-322`, `ChatInboxContent.kt:169-177` |
| G8 | **C2 contracts don't exist yet.** `SendRecording`/`StartRecording`/`CancelRecording`/`LockRecording` are stub intents handled as `Unit` (`ChatThreadViewModel.kt:145-149`, intents `ChatModels.kt:123-126`); `ChatThreadUiState` has only `isRecording`/`recordSeconds` (`ChatModels.kt:90-91`); `RECORD_AUDIO` is absent from the manifest; the play button in `VoiceBubbleBody` is a no-op comment ("playback wiring — Phase 6"). | Assignments P6-C2 (ASSIGNED, not in tree) |
| G9 | **Retry reconstruction is text-only.** `retry()` rebuilds via `newMessageDraft(..., failed.body)` — for a voice row it would drop `audio` (and, under G1, has no valid body to pass). | `ChatThreadViewModel.kt:265-267` |
| G10 | **`copyMessage` assumes text.** It copies `body` to the clipboard (`:321-328`); a voice message must not copy an empty/whitespace string. | `ChatThreadViewModel.kt:321` |

## 3. Integration shape (recommended, to be frozen)

Recommended shape, minimising queue risk: **the queue element type and the
`ChatRepository.sendMessage` signature do not change.** Voice branching lives
inside the repository (data layer), behind the existing `MessageDraft.audio`
field added in slice 1. The ViewModel changes in Phase 2 are confined to
(a) building voice drafts + optimistic rows, (b) the `retry()` reconstruction
branch, (c) real handlers for the voice intents, (d) the `copyMessage` guard.

```kotlin
// PROPOSED — not implemented. Queue element (unchanged):
private val sendQueue = Channel<MessageDraft>(Channel.UNLIMITED)   // :77 today

// PROPOSED — ChatRepository unchanged:
suspend fun sendMessage(draft: MessageDraft): AppResult<Message>   // ChatRepository.kt:44
// draft.audio == null  -> existing text path, byte-for-byte behaviour
// draft.audio != null  -> voice path (below), still returns AppResult<Message>
```

Voice path inside `SupabaseChatRepository.sendMessage` (proposed sequence):

1. `validateExclusiveContent(body != null, audio != null)`; failure →
   `Failure(Unknown)` with **no** storage/network call.
2. Resolve staged bytes via the frozen `VoiceDraftStore` (F2) by `draft.id`;
   store miss, conversation/id mismatch, or derived-key mismatch
   (`draft.audio.url` must equal `{conversationId}/{draft.id}.m4a`, recomputed —
   never trusted) → `Failure(Unknown)`, no network call.
3. `validateVoice(durationMs, sizeBytes, peaks, key)`; failure →
   `Failure(Unknown)`, no network call. (Realtime/history mapping uses the
   partial checks that don't need size — see F5.)
4. `voiceSendFlow.send(key, bytes) { insertVoiceRow(...) }` where the insert
   lambda performs today's insert-then-select logic adapted to the F5 row
   shape (`body = null`, `audio_url = key`, `audio_duration_ms`, `audio_peaks`),
   returning the mapped server `Message`.
5. Outcome mapping per F4. On `Success` only: `voiceDraftStore.clear(draft.id)`
   (repository-owned; a crash between insert-ack and clear is safe — a resend
   reuses the verified object and the insert-409/fetch path converges, then clears).

Optimistic voice row (Phase 2, VM): `Message(id = draft.id, body = null,
audio = draft.audio, status = PENDING)` — the staged draft's `messageId`
(assigned by C2 at recording finalisation, F7) is the optimistic id, the
object key's messageId, and the row PK: one identity end to end.

## 4. Interface freeze gate (sign-off required before Phase 2)

Each item: current state → **proposed frozen form** → MD/owner sign-off.
Items marked ◆block Phase 2 (queue-touching). Phase 1 items (F5, F6-domain)
also require sign-off of their row before they land, but do not touch the queue.

- **F1 ◆ Domain nullability.** `Message.body: String?`, `MessageDraft.body: String?`;
  text factory `newMessageDraft(conv, sender, body: String)` unchanged signature;
  new `newVoiceDraft(conv, sender, id, audio)` with `body = null`.
  Compile-ripple inventory (verified call sites): `sendCurrentDraft`
  (optimistic build), `retry()` `:266`, `copyMessage` `:322`, `toBubbleUi`
  emoji check `:319`, `FakeRepository` echo in `ChatThreadViewModelTest.kt:123-141`,
  `ChatDomainTest`. Landing F1 includes null-safety compile adaptations only —
  no behaviour change for text (see §5 Phase 1B).
- **F2 ◆ Staged-bytes ownership.** Queue element stays `MessageDraft`; bytes
  never enter the domain draft or the ViewModel. Frozen seam (data layer):
  ```kotlin
  // PROPOSED — not implemented
  interface VoiceDraftStore {
      suspend fun save(draft: VoiceStagedDraft)               // C2 finalisation writes
      suspend fun staged(messageId: String): VoiceStagedDraft? // null if absent/corrupt-id
      suspend fun clear(messageId: String)                     // ack-success / cancel only
      suspend fun restore(conversationId: String): VoiceStagedDraft? // thread-open (C2)
  }
  data class VoiceStagedDraft(val messageId: String, val conversationId: String,
      val bytes: ByteArray, val durationMs: Int, val peaks: List<Int>, val startedAtMs: Long)
  ```
  Staged file layout **amended** from design §4's one-per-conversation file to
  per-message: `cacheDir/voice-drafts/{conversationId}/{messageId}.m4a` +
  DataStore metadata keyed by messageId — because the FIFO can hold a second
  voice draft while the first transmit (≤1 MB upload) is still in flight;
  a single per-conversation path could be overwritten under a queued draft.
  Reads return an immutable byte snapshot (matches `VoiceSendFlow`'s existing
  `localBytes` contract). Android impl (file + DataStore; dep already present,
  `libs.versions.toml:15,43`, `app/build.gradle.kts:121`) is C1/C2-boundary work
  in Phase 1 — the *semantics above* are what's frozen here.
- **F3 ◆ Retry reconstruction.** `retry(id)`: text rows keep today's exact
  reconstruction; voice rows rebuild as
  `MessageDraft(id = failed.id, conversationId, senderId, body = null, audio = failed.audio)`
  (no new UUID, no store access in the VM; `failed.audio == null && body == null`
  → no-op). `retryFailedAfterReconnect` code unchanged.
- **F4 ◆ Voice outcome → `AppResult` mapping + `VoiceSendFlow` amendments.**
  Frozen mapping inside the repository voice branch:

  | Flow result | `AppResult` | `transmitNow` consequence |
  |---|---|---|
  | `Uploaded`/`Reused` + insert OK | `Success(server Message)` | ack upsert; draft cleared (repo) |
  | Insert throws 429 (`rate_limit_exceeded`) | `Failure(Http(429))` (existing rule) | FAILED, rate-limit string, manual retry reuses object |
  | Insert throws other | mapped by existing rules (incl. insert-409 → fetch-by-id success) | as today |
  | `ContentMismatch` | `Failure(Unknown)` — **not** Network | FAILED, generic string, *no* reconnect sweep; draft retained (see D3) |
  | `InFlight` | `Failure(Network)` (deferred retry) (see D4) | FAILED + sweep-eligible; unreachable via the serial queue by construction |
  | `VoiceUploadConflict` (409, still absent) | `Failure(Http(409))` | FAILED, generic string, manual retry |
  | `IOException` from storage | `Failure(Network)` via existing `toAppError` | FAILED + sweep-eligible |
  | Validation/store/key failure (step 1–3) | `Failure(Unknown)`, zero network calls | FAILED, generic string |

  Amendments to freeze with it (both are `VoiceSendFlow`-internal, **not**
  queue edits, but still gated):
  - **FA1 (recommended yes):** single-flight spans upload **and** insert —
    restructure `send()` to hold the key across both phases; new test
    `second send during insert is ignored (single-flight spans insert)`.
  - **FA2 (recommended):** V1 has **no byte-progress**; `VoiceStorageGateway`
    stays as-is; bubble shows existing PENDING/enqueued presentation, failure
    shows FAILED + retry. Determinate progress is a post-V1 amendment that
    would change the gateway + fake together (see D1).
  - Lifetimes: `VoiceSendFlow`, `SupabaseVoiceStorage`, `VoiceDraftStore` are
    `@Singleton` (their in-flight/staged state is instance state); bindings in
    `ChatDataModule`. `SupabaseChatRepository` has no direct constructions in
    tests (Hilt `@Inject` only), so constructor growth is compile-safe if the
    bindings land in the same commit.
  - `CancellationException` propagates (existing repository pattern); the
    flow's `finally` releases the key on cancel.
- **F5 Wire mapping (C1 slice 2; no queue touch).**
  ```kotlin
  // PROPOSED — not implemented
  @Serializable private data class MessageRow(
      ..., @SerialName("body") val body: String? = null,
      @SerialName("audio_url") val audioUrl: String? = null,
      @SerialName("audio_duration_ms") val audioDurationMs: Int? = null,
      @SerialName("audio_peaks") val audioPeaks: List<Int>? = null, ...)
  @Serializable private data class MessageInsert( /* same four fields, nullable */ ...)
  ```
  - One pure shared mapper (domain-level helper, JVM-testable) converts
    columns → `VoiceAudio?` with the checks that don't need size: XOR,
    duration ∈ 1000..60000, peaks 1..120 each 0..1000, `isValidVoiceKey`.
    Used by `MessageRow.toDomainOrNull()`, `fetchMessageById`, and
    `insertToMessage` (parsing `audio_peaks` as a JSON array of ints).
  - Poison policy frozen: realtime → skip (`null`, today’s behaviour);
    history/backfill → drop the row, but `hasMore` must use the **raw** row
    count before dropping (today it uses `page.data.size`). `fetchMessageById`
    poison → `Failure(Unknown)`.
  - `getMessages` selects all columns by default (no explicit column list in
    `SupabaseChatRepository.kt:133-158`) — verify, don't assume; no change needed.
  - Null-encoding probe (unit-level, Phase 1): encode text & voice
    `MessageInsert` under the app's serialization config and record whether
    nulls are explicit or omitted; if the live Stage-D probe (A1 O2) shows
    omission breaks the XOR/CHECK, add `@EncodeDefault` on the four fields as
    the frozen fallback. Not asserted either way in this plan.
  - Existing realtime tests keep passing: text payload maps identically;
    a record with neither body nor audio still returns `null`.
- **F6 UI/mapper contracts (C2/C3 boundary).**
  - `mapThread`/`toBubbleUi` (pure): `audio != null` →
    `ChatMessageUi(body = null, voice = ChatVoiceUi(durationLabel = m:ss(durationMs),
    peaks = peaks.map { it / 1000f }, progress = 0f, isPlaying = false), isEmojiLarge = false)`;
    text output unchanged. Duration formatting as a pure domain helper with
    tests (the existing `formatClock` is recorder-UI-local,
    `ChatThreadContent.kt:710`). Playback `progress`/`isPlaying` are **not**
    mapper-owned — C2's playback controller overlays live state in the UI
    layer; C3 does not wire the play button.
  - Inbox: add `isVoicePreview: Boolean = false` to `ChatConversationUi`;
    `toInboxRowUi` sets it when `preview == null && lastMessageAt != null`
    (the Q4 duration-less signal; empty conversations have `lastMessageAt == null`
    and stay normal). `ChatInboxContent` renders mic icon + a new plain string
    `chat_voice_preview_plain = "Voice message"` for that case, keeping the
    existing duration rendering (`strings.xml:115`) for a future duration field.
    Passing "Voice message" through `voiceDurationLabel` is explicitly rejected (G7).
  - `copyMessage`: voice rows (`audio != null`) return without touching the
    clipboard (VM guard; hiding Copy in the sheet is C2's alternative).
- **F7 ◆ Intent & identity contract (with C2).** `SendRecording` stays a
  `data object` — no paths/bytes through the UI layer (state→intent contract).
  The `messageId` is assigned **once**, when C2 finalises a recording into the
  draft store, and is preserved in its metadata (design §4); optimistic id =
  staged id = object-key id = row PK. `StartRecording` is a no-op while a
  voice draft is already staged/awaiting send in this thread or the recorder
  is already recording (prevents overwrite races; per-message files in F2 are
  the second line of defence). Restored-after-process-death drafts reappear
  as C2's DRAFT strip (same messageId), **not** as a FAILED bubble — the
  in-memory FAILED bubble does not survive process death, the staged draft does.
- **F8 Error/UX strings.** Reuse `chat_send_failed` / `chat_rate_limited` via
  today's `transmitNow` mapping. New strings only where F6/C2 require them
  (inbox plain preview; C2 recorder/playback copy). No new `AppError` variant in V1.
- **F9 Hilt bindings.** `ChatDataModule`: provide `VoiceStorageGateway`,
  `VoiceSendFlow`, `VoiceDraftStore` as singletons; repository constructor
  grows accordingly, same commit (F4 lifetime rule).

### Open decisions for MD/owner (recommendations are mine; sign-off is theirs)

| # | Decision | Recommendation | Blocks |
|---|---|---|---|
| D1 | Byte-level upload progress in V1? | **Defer** (FA2): ship PENDING/FAILED semantics first; progress amendment later | F4 |
| D2 | FA1: single-flight spans insert? | **Yes** — matches design §5 wording | F4/Phase 1A |
| D3 | `ContentMismatch` UX: FAILED bubble whose manual retry mismatches again, draft retained | **Accept for V1**, record as known defect-path; a discard/re-record affordance is a follow-up ticket, not C3 scope creep | F4/F8 |
| D4 | `InFlight` → `Network` (auto-retry) vs `Unknown` (manual) | **`Network`** — the message is by definition not yet transmitted by anyone acked; retry is safe (same key/id) | F4 |
| D5 | Per-message staged path (amends design §4 filename) | **Yes** — queue-safety (F2) | F2 |
| D6 | `body: String?` domain-wide (design §6-conformant, compile ripple) | **Yes** — the `""` sentinel breaks server XOR at the wire | F1 |
| D7 | Inbox plain-preview field + string (F6) | **Yes** — mechanical, avoids the G7 trap | F6 |

**Freeze rule:** Phases 1A–1C may start once their F-rows are signed.
**Phase 2 (any send-queue edit) additionally requires F1+F2+F3+F4+F7 signed**
and D2/D4/D6 decided. Sign-off is recorded by MD in `phase-6-progress.md`
(and a design-v1.2 amendment note for D5/D6/FA1/FA2 deviations); this plan
file itself is not edited by implementers after sign-off — amendments go to
the design/progress record.

## 5. Sequenced implementation plan (after freeze)

### Phase 1A — C1 slice 2: wire mapping + repository voice branch (no queue touch)
Files: `data/SupabaseChatRepository.kt`, `data/RealtimeChatSource.kt`,
`domain/VoiceDomain.kt` (shared mapper helper), `data/ChatDataModule.kt`,
tests (`RealtimeChatSourceTest`, new `SupabaseChatRepository` voice tests with
fakes, `ChatProjectionTest` neighbours). Implements F5 + F4 mapping + F9 +
FA1/FA2 + F2 seams (interface + slim Android store impl if assigned here).
Text insert path: `body` field becomes nullable-typed but text drafts always
send non-null body — behaviour-preserving, verified by existing tests.
Acceptance: §6 rows R3/R5(partial)/R9(repo half); zero storage calls on
validation failure; suite ≥293 green at head gate.

### Phase 1B — F1 nullability landing (compile adaptations only)
`body: String?` in `Message`/`MessageDraft`/`MessageRow`/`MessageInsert`
(1A may carry the row part), null-safe adaptations at the §F1 inventory sites,
`toBubbleUi` voice mapping + inbox domain mapping (F6 pure parts).
Text behaviour provably unchanged: existing tests pass with only
type-driven adaptations; the deliberate exception is
`RealtimeChatSourceTest`'s incomplete-record case (still `null`-skip).

### Phase 1C — C2 capture/playback (parallel, existing assignment P6-C2)
Manifest `RECORD_AUDIO`, `PermissionGate`, recorder engine + state machine,
draft persistence against the frozen F2 store semantics, playback controller
behind interface + fake. **C3 depends only on:** finalised-draft identity
(F7), store semantics (F2), and the `RecorderUiState` shape replacing
`isRecording`/`recordSeconds` in `ChatThreadUiState` (C2 migrates
`ChatThreadContent` + its tests; C3 does not redesign the strip/bubble).

### Phase 2 — C3 ViewModel integration ◆ queue-touching, gated on F1+F2+F3+F4+F7
Human/lead review of the diff against §2.2 before and after. Changes, and only these:
1. `sendVoiceRecording()`: read staged draft (via VM-held recorder state from
   Phase 1C), build `newVoiceDraft(..., id = staged.messageId, audio)`,
   append optimistic `Message(body = null, audio, PENDING)`, `withMappedMessages()`,
   `sendQueue.trySend(draft)` — mirroring `sendCurrentDraft()` step for step.
2. `retry()` voice branch (F3); text branch untouched.
3. Voice intent handlers: `StartRecording` (F7 guard), `SendRecording`
   (→ step 1), `CancelRecording`/`LockRecording` per C2 state machine.
4. `copyMessage` guard (F6). `transmitNow`, the consumer loop, the channel
   declaration, and `retryFailedAfterReconnect` **do not change** — the diff
   must show zero lines changed in `:77-79`, `:92-98`, `:275-307` (except, if
   unavoidable, a comment), which is itself reviewable evidence.
Acceptance: §6 rows R4/R9(VM half)/R11; text regression suite green.

### Phase 3 — C3 UI integration bits
Inbox plain-preview rendering + string (F6 UI part). Playback wiring remains
C2's (button currently no-op by design). No layout redesign.

### Phase 4 — Regression gate & C3 evidence
Head-gate run at the phase head (actual JUnit counts from annotations, never
assumed; ≥293 + new tests, 0 failures). Diff review vs `1e09959` using the
§7 checklist. `P6-C3.md` evidence in the four separate categories
(implementation / automated / live = NOT PERFORMED / device = NOT PERFORMED,
unless separately authorised runs happen — claimed nowhere else).

### Phase 5 — Stage D input (P6-D1, Agent 01; after C1–C3 COMPLETED-MD-verified)
This plan becomes D1's checklist: alice↔bob scripted flow, realtime payload
live probe (A1 O2, closes the F5 peaks-shape assumption), read-only SQL
object-key evidence, text/realtime regression markers, defect list filed to
C-owners (D1 fixes nothing itself, per assignments).

## 6. Test matrix (design §10 → integration tests)

| # | Requirement | Test (file) | Phase |
|---|---|---|---|
| R3 | Secure upload, idempotent retry | Existing `VoiceSendFlowTest` (9) stays green; repository-level: `voice send validates before any storage call`, `content mismatch fails without insert and without network class`, `409-still-absent maps to Http 409`, `storage IOException maps to Network`, `insert 429 after upload retries with same key and inserts once`, `second send during insert is ignored (single-flight spans insert)` (FA1) | 1A |
| R4 | Recipient sees voice | `voice message maps into recipient ui state with duration label` — VM test via fake repo echo + `toBubbleUi` domain tests (`voice bubble maps duration and normalised peaks`, `text bubble unchanged`) | 1B/2 |
| R5 | Realtime continues | `voice insert payload maps through insertToMessage` (body null + audio fields → `Message.audio`; body+audio both → skip; neither → skip) in `RealtimeChatSourceTest`; full existing suite green | 1A |
| R9 | Failures handled | VM tests: `voice network failure is swept on reconnect with same id and audio`, `voice non-network failure is not swept`, `double retry while pending is ignored`, `voice draft keeps same key across retry` (assert draft id/audio at fake repo boundary); queue-order test extends existing Step-7 ordering test with a text→voice→text FIFO sequence | 2 |
| R11 | Text unaffected | Whole suite at head gate; existing text expectations in `ChatThreadViewModelTest`/`RealtimeChatSourceTest` unmodified except F1 type adaptations listed in Phase 1B | all |
| — | Inbox (Q4) | `inbox row shows plain voice preview when preview is null with a last message`, `empty conversation shows no voice preview` (domain mapper tests) | 1B/3 |
| — | Poison rows | `history drops poison row but pagination uses raw count`, `incomplete voice realtime record is skipped` | 1A |

## 7. Diff-review checklist (text-preservation evidence, per phase)

- `sendQueue` declaration, consumer loop, `transmitNow` text branch: unchanged
  except Phase-2-reviewed lines (target: none).
- `prepareDraft`, `newMessageDraft` text factory, `mergeMessages`/`upsertMessage`,
  backfill/paging cursors, typing, mark-read: unchanged.
- `SupabaseChatRepository` text insert: same table, same id assignment, same
  429/409 handling; voice branch reachable only when `draft.audio != null`.
- No `upsert`/`x-upsert` string anywhere new (grep evidence); no migration SQL;
  no policy/bucket change; no new dependency in `libs.versions.toml`.
- Rollback per phase = revert that phase's commit(s): Phases 1A–1C never touch
  the queue, and Phase 2's isolation (audio-gated branch, unchanged channel
  type) means reverting it restores text-only behaviour with no data repair.
  No feature-flag infrastructure exists in the codebase and none is invented here.

## 8. Risks specific to integration

- **Head-of-line blocking:** the serial FIFO means a ≤1 MB voice upload delays
  text queued behind it. Accepted (design §7, one-transmit-at-a-time); note in
  C3 evidence, do not parallelise in V1.
- **Retry downloads stored bytes** for SHA verification on every reuse (≤1 MB,
  authenticated, by design) — bounded, no streaming/hash-of-streaming in V1.
- **`audio_peaks` wire shape** is assumed (JSON int array) until the Stage-D
  probe; unit tests must not be cited as live evidence.
- **Draft-store orphans:** per-message files accumulate if clear paths are
  missed (cancel before send, logout) — C2 owns cancel/logout clearing
  (design §4); C3 evidence lists the clear call-sites reviewed.
- **`ContentMismatch` dead-end** (D3): FAILED bubble + retained draft; manual
  retry converges to the same outcome until the follow-up discard affordance.

---

**Stopping condition:** this plan is delivered for MD review. No implementation
step above — and specifically no send-queue modification — starts until the
§4 freeze is signed. After sign-off, Phase 1A/1B/1C proceed in parallel;
Phase 2 remains gated as stated.
