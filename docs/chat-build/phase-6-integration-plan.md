# Phase 6 — Voice Messaging Integration Plan (send-queue gating)

**Status:** PLAN ONLY — no code changed by this document. In particular, the
send queue in `ChatThreadViewModel` (`sendQueue`, its single-consumer worker,
`transmitNow`, and the `retry` enqueue path) is **not modified** by this plan
and must **not be modified until the interface freeze in §4 is signed off**
(MD review, with owner decisions where marked).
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
