# Phase 6 — Voice Messaging Technical Design (P6-B1)

**Author:** Agent 07 (MD), on the P6-B1 assignment · **Date:** 2026-12-19
**Status:** REVISED v1.2 (owner final §5 correction 2026-12-19 — concurrent-retry/409, SHA-256 integrity, single-flight applied) — **STOP: Stage C requires separate owner approval**
**Inputs:** `phase-6-plan.md`, `phase-6-assignments.md`, A1 evidence (`phase-6-evidence/P6-A1.md`), A2 evidence (`phase-6-evidence/P6-A2.md`), docs/04 SCR-23, docs/05 §6, docs/09, docs/11.
**Baseline:** `e0c922044f1d83a460f359ce4769c44eb8ef3d0e` · tests baseline **275 / 36 classes / 0 failures**.
**Traceability rule:** every element below cites an A-evidence fact (A1/A2) or an owner doc. No invented APIs.

---

## 1. Audio format & size strategy (answers Q3, Q2)

| Parameter | Decision | Basis |
|---|---|---|
| Container/codec | **`.m4a` — MPEG_4 container + AAC encoder via `MediaRecorder`** | A2 §2: supported API 24+, native `setMaxDuration`, ~240 KB/60 s; docs/04 SCR-23; plan Q3 proposal confirmed |
| Duration | **1 000–60 000 ms** — client-enforced *and* server-enforced | A1 §1 `messages_audio_duration_check` (LIVE); docs/04 SCR-23 floor/auto-stop |
| Size cap | **≤ 1 MB — client-side pre-upload check AND server-side bucket limit** (Q2, owner-confirmed 2026-12-19) | A1 §6 + LIVE buckets: `chat-audio` has `file_size_limit = null` today; exact proposed config + verification steps in **§14** (config NOT applied — separate owner approval). 60 s AAC ≈ 240 KB ≪ 1 MB |
| MIME | client emits `audio/mp4` (`.m4a`); bucket currently has no MIME filter — **server-side restriction proposed (§14), not applied** | A1 §2 (LIVE) |
| Peaks | client-sampled amplitude array → `audio_peaks smallint[]` | A1 §1 column exists; renderer `VoiceWaveform` (`ChatComponents.kt:101`) |
| Encoding of metadata | `audio_url` = **object key** (not a public URL) | A1 §2 private bucket; member-read policy |

## 2. Recorder engine & microphone permission (A2 §2–§3)

- **Engine:** `MediaRecorder` (MPEG_4/AAC) behind interface `VoiceRecorderEngine { start(), stop(): RecordedFile?, cancel(), amplitude(): Int, setOnAutoStop(cb) }` + `MediaRecorderVoiceEngine` (prod) + `FakeVoiceRecorderEngine` (tests). Native 60 s auto-stop via `setMaxDuration(60_000)`/`OnInfoListener`. Amplitude polled ~50 ms → peaks.
- **OEM variance** (Huawei JNY-LX1 Android 10) = device-checklist item (plan R3), engine swappable.
- **Permission:** add `android.permission.RECORD_AUDIO` to manifest (C2). Flow = SCR-23 (:89): mic tap → `RequestPermission` → granted ⇒ start; denied ⇒ **rationale dialog** → “Open settings” ⇒ `Settings.ACTION_APPLICATION_DETAILS_SETTINGS` deep link. First runtime-permission flow in this codebase — logic behind a `PermissionGate` seam (fake in unit tests; real contract on device).

## 3. Recording state machine (SCR-23 exact)

```
IDLE ──tap mic──► PERMISSION ──granted──► RECORDING ──(60 s auto-stop | stop tap)──► DRAFT
  ▲                   │denied                  │ cancel                          │ duration < 1000 ms
  └───────────────────┘ (rationale→settings)   └──► IDLE (file deleted) ──────────► silent discard → IDLE
DRAFT ──send──► UPLOADING(progress) ──ok──► (message row) ──► IDLE
   │                  └──fail──► FAILED(draft+file kept, retry)
   ├──cancel──► confirm if content (SCR-25 pattern) ──► delete file ──► IDLE
   └──back-with-content──► discard-confirm (SCR-25) ──► IDLE
```
- `< 1 s` recordings discarded silently on stop (SCR-23; floor 1000 ms matches server CHECK).
- `LOCK` (hands-free) = stay in RECORDING after finger-lift (UI affordance only; same engine).
- State lives in `ChatThreadUiState` (`recorder: RecorderUiState`) so `ChatThreadContent` stays
  state→intent only (its KDoc contract, `:73–74`).

## 4. Draft persistence & process-death recovery (A2 §5)

- **File:** `context.cacheDir/voice-drafts/{conversationId}.m4a` (one active draft per conversation).
- **Metadata:** DataStore Preferences (dep present, `libs.versions.toml:15,43`; `app/build.gradle.kts:121`), key `voice_draft_{conversationId}` → `{path, durationMs, startedAtMs, messageId}`.
- **Recovery:** on thread open, if draft exists and file present → restore DRAFT strip with preview; if file missing/corrupt or `startedAt` shows the recorder died mid-capture (file duration unprovable) → **discard silently** (never send a broken file). Send path always re-validates duration/size (§8).
- Upload-failed state persists too (retry after reopen). Draft cleared only on: successful send, cancel/discard, logout (cache cleared with session).
- **No text-draft interference:** text draft state already exists in the VM; voice draft is a separate key.

## 5. Secure upload/download, order of operations, retry, orphans (A1 §3/§5)

**Object key:** `{conversationId}/{messageId}.m4a` where `messageId` is the client UUID the message
row will use (idempotent by construction).

**Send order (decided): UPLOAD → INSERT**
1. validate (§8) → **single-flight guard on `messageId`** (in-flight set in the thread VM — a
   second send/retry for an id already transmitting is **ignored**, not queued twice; the FIFO
   worker loop remains the only executor, `ChatThreadViewModel.kt:96`, and retries re-enter only
   from FAILED, `:261`) →
2. **authenticated existence check** `exists(path)` / `info(path)` (`BucketApi.kt:292/:283`, pinned
   3.9.0 — served by the existing `chat_audio_read_member` SELECT policy):
   - **absent →** `uploadAsFlow` (progress → UPLOADING) with default `upsert = false` — **`x-upsert`
     is never sent**. **If the upload returns HTTP 409 “The resource already exists”** (ambiguous
     timeout: the server committed an earlier attempt whose response the client never received —
     docs standard-uploads §2) it is **not an unconditional failure**: **re-run the existence
     check** — **present ⇒ treat as a concurrent successful upload** and continue to integrity
     verification below; **still absent ⇒ genuine failure** → FAILED (retryable).
   - **present → content-integrity verification (size alone is NOT proof — owner correction):**
     `downloadAuthenticated(path)` (`BucketApi.kt:228`, existing SELECT policy) the stored bytes and
     compare **SHA-256** (`java.security.MessageDigest`, platform — no new dependency) against the
     SHA-256 of the immutable local draft file. **Match ⇒ reuse** the object (the downloaded bytes
     are written to the local play-cache as a by-product; insert proceeds). **Mismatch ⇒ reject:**
     FAILED + content-mismatch defect signal — never overwrite (would require an UPDATE policy we
     do not have) and never insert a row pointing at unverified bytes. `info().size` may be logged
     only as a fast-fail hint, never as identity proof: pinned `FileObjectV2` exposes
     `size`/`etag`/`metadata` but **no content hash** (`FileObject.kt:56–74`, tag 3.9.0 — the etag
     algorithm is server-defined and not comparable to a locally computed SHA-256).
   → 3. insert row with `audio_url = key`, `audio_duration_ms`, `audio_peaks`, `body = NULL`
   → 4. clear draft.
- Why not insert-first: no UPDATE policy on `messages` exists to repair a row whose upload later
  fails, and a row pointing at a missing object renders a permanently broken bubble (acceptance §10.9
  “no orphan message row”). Upload-first orphans at most an **object** (A1 §5), which is invisible,
  private, and bounded.
- **Retry protocol (owner correction 2026-12-19 — resolves the upsert/RLS conflict):** retries
  **never use upsert**. Evidence chain: (a) pinned client 3.9.0 — `UploadOptionBuilder(upsert = false)`
  default and `UPSERT_HEADER = "x-upsert"` (`UploadOptionBuilder.kt`, `BucketApi.kt:356–358`);
  (b) Supabase Storage docs, “Replace the file” §overwriting-files
  (`supabase/supabase` · `apps/docs/content/guides/storage/uploads/standard-uploads.mdx`, accessed
  2026-12-19): an upload to an occupied path without upsert fails **HTTP 409 “The resource already
  exists”**, and any overwrite-capable (upsert) upload under a user session requires **`SELECT` and
  `UPDATE` policies alongside `INSERT` — “With only an `INSERT` policy, Storage refuses any upload
  that can overwrite a file, even to an empty path”**; (c) live `pg_policies` (2026-12-19):
  `chat-audio` = `chat_audio_read_member` (SELECT) + `chat_audio_write_self` (INSERT), **no UPDATE,
  no DELETE** ⇒ `x-upsert` retries would be refused by the server and are **removed from this
  design**. The existence-check + same-key reuse above needs only the policies that already exist —
  the no-client-UPDATE / no-client-DELETE boundary is preserved with **zero policy changes**.
  (Supersedes A1 §5’s upsert-reuse sentence.)
- **Orphan handling:** none client-side (no DELETE policy — A1 §2; client `delete()` would 403).
  Invariant: orphans only occur when INSERT fails after upload (rate-limit/block/network);
  existence-check reuse means a re-send never creates a second object. Optional server cleanup
  script = **owner-approved, out of V1** (Q1).
- **Progress UI:** byte-level determinate via `UploadStatus.Progress(bytesSent, contentLength)`
  (A1 §3) → progress bar on the FAILED/DRAFT send row; download progress via
  `downloadAuthenticatedAsFlow` → buffering spinner on first play.
- **Download:** `downloadAuthenticated(path)` (JWT + RLS member-read, A1 §2) → local cache
  `cacheDir/chat-audio/{conversationId}/{messageId}.m4a`. Never `publicUrl` (bucket is private).
- **Cache policy:** LRU by last-play, soft cap 100 MB (config constant); **cleared on logout**
  (peer can no longer be read after membership changes; no stale audio leaves the session).

## 6. Message model & validation (mirror the server)

```kotlin
data class VoiceAudio(val url: String, val durationMs: Int, val peaks: List<Int>)
// Message:  body: String?  + audio: VoiceAudio?   — XOR enforced exactly like
//           messages_body_audio_exclusive (A1 §1); text path keeps body != null
// MessageDraft: gains audio: VoiceAudio? (file staged locally before upload)
```
**Domain rules (ChatDomain, new `validateVoice`):**
| Rule | Value | Basis |
|---|---|---|
| duration | 1000..60000 ms | server CHECK (A1 §1) |
| size | ≤ 1 MB pre-upload | Q2 (§1) |
| peaks | ≤ 120 samples, each 0..1000 | renderer + payload sanity (docs/05 §6) |
| key shape | `{conversationId}/{messageId}.m4a` | §5 |
| text+audio both | impossible — draft is either/or | XOR CHECK |

## 7. Send/receive integration points

- **Send:** new enqueue branch beside `ChatThreadViewModel.sendQueue` (:74–77): voice draft goes
  through the same FIFO (one transmit at a time preserved — plan §2) but `transmitNow` gains a
  `stage = UPLOAD then INSERT` path; failure classification reuses the existing network-failure
  auto-retry list (:81, :309–312); `RetrySend` intent (:109) re-drives upload with the same key.
- **Realtime:** extend `insertToMessage` (`RealtimeChatSource.kt:313–318`): `body` becomes optional
  **when `audio_url` present**; parse `audio_url`, `audio_duration_ms`, `audio_peaks`; map to
  `Message.audio`. Poison-skip behaviour preserved for genuinely incomplete records. (A1 §4; NULL
  encoding to be probe-confirmed in Stage D — A1 O2.)
- **Backfill/paging:** `SupabaseChatRepository` selects must request the three audio columns
  (`:139` region); `ChatMerge` order/dedup logic untouched (uuid-keyed — audio-agnostic).
- **Inbox preview:** if last row is voice, `chat_inbox().preview` is NULL (A1 O4).
  **V1 (no migration):** NULL preview + non-null `last_message_at` ⇒ label **“Voice message”**
  (duration-less) in `ChatInboxContent` (`:169–177`). **Optional (owner Q4):** draft migration
  extending `chat_inbox()` with `preview_audio_duration_ms` for exact `Voice message (m:ss)` —
  executed only on explicit approval (governance rule 4).

## 8. Playback controller

- `AudioPlaybackController` interface: `play(msgId, file), pause(), seekTo(ms), state(msgId),
  release()` — prod wraps `MediaPlayer`; tests use `FakeAudioPlayer` (plan: interface + fake).
- Invariants (docs/05 §6, acceptance §10.6): **single-active** (new play resets previous);
  **no autoplay** (only user tap); `pause on dispose/thread-exit`; completion → reset to idle;
  error → bubble inline error + retry (re-download if cache miss).
- Focus: `requestAudioFocus(GAIN_TRANSIENT)`; pause on `AUDIOFOCUS_LOSS_TRANSIENT`;
  **`ACTION_AUDIO_BECOMING_NOISY` → pause** (headset/Bluetooth disconnect) (A2 §4).
- First play: download with progress → cache → play; subsequent plays read cache (§5).

## 9. Retention & deletion policy (Q1 recommendation)

- **V1: no automatic deletion; users cannot delete audio** — matches the live invariant “no
  DELETE/UPDATE policy on chat-audio” (A1 §2, acceptance §10.10). Deleting a message = out of scope
  (no message DELETE path exists today).
- Orphans: retained; bounded (§5); optional owner-run cleanup later.
- Cache: local-only, evicted on logout + LRU (§5) — server objects unaffected.
- **Owner options:** approve V1 as-is, or set a retention period (would require an owner-approved
  scheduled job — not in V1).

## 10. Measurable test cases (plan §10 → test names)

| # | Requirement | Automated test (name → file, Stage) | Device check |
|---|---|---|---|
| 1 | record 1–60 s | `voice recording produces file duration and peaks` · `auto stop fires at 60 seconds` · `recording under 1000 ms discarded silently` — `VoiceRecorderViewModelTest` (C2, fake engine) | record 5 s + record 65 s → auto-stop |
| 2 | cancel discards | `cancel deletes draft file and emits no send` — `VoiceRecorderViewModelTest` (C2) | cancel → no bubble, no object (`storage.objects` count) |
| 3 | secure upload | **required by owner review:** `first upload posts object when path is absent` · `retry after successful upload reuses existing object without re-uploading` · `retry after failed insert reuses existing object and inserts exactly once` — plus `upload failure leaves path absent so retry re-uploads`, `no request ever sets upsert/x-upsert` — **owner final review:** `upload 409 after absent check re-checks and treats present as concurrent success` · `matching SHA-256 reuses object and inserts once` · `mismatched SHA-256 rejects reuse and fails without overwrite` · `second retry for an in-flight message id is ignored (single-flight)` — all `VoiceSendFlowTest` (C1, fake storage) | SQL: object at `{conv}/{msg}.m4a`, bucket private (A1 §2) |
| 4 | recipient sees it | `voice message maps into recipient ui state with duration label` — `ChatThreadViewModelTest` (C3) | alice→bob scripted: bubble + `Voice message` preview |
| 5 | realtime continues | `all existing tests stay green` (tally ≥275) + `voice insert payload maps through insertToMessage` — `RealtimeChatSourceTest` (C3) | run suite; live probe (A1 O2) |
| 6 | playback | `play pause seek completion single active no autoplay pause on dispose` — `AudioPlaybackControllerTest` (C2, fake player) | device: play/pause/seek, switch bubbles |
| 7 | download + cache | `second play serves cached file` · `logout clears cache` — `VoiceCacheTest` (C1) | airplane mode → re-open → cached plays |
| 8 | unauthorized denied | non-member `downloadAuthenticated` → 403/400; cross-conversation key denied — **connector deny-test script** (D1, executed by MD) | n/a |
| 9 | failures handled | `upload failure keeps draft and retry resumes same key` · `insert failure after upload does not create row` — `VoiceSendFlowTest` (C1) | airplane-mode mid-upload |
| 10 | retention | `no client delete path exists` (policy assertion from A1 evidence) + suite | SQL evidence (A1 §2) |
| 11 | text unaffected | **full suite ≥ 275 green every commit** (CI gate) | text smoke alice↔bob |
| 12 | multi-account/network | alice↔bob scripted matrix (D1) + owner checklist: airplane mode, background→foreground, headset unplug during play, process-kill mid-record | Huawei JNY-LX1 Android 10 (minSdk 24) |

## 11. Implementation sequence (small, non-overlapping commits)

**C1 — backend/repo (Agent 04):**
1. `VoiceAudio` model + XOR mapping + `validateVoice` in domain (+ tests) — text untouched.
2. Storage helpers in `SupabaseChatRepository` (uploadAsFlow/downloadAuthenticated/cache) (+ fake-based tests).
3. Voice send path in repo (upload→insert) + realtime/backfill column mapping (+ `insertToMessage` voice tests).
4. Draft migration file **as draft only** (`P6-C1-migration.sql`) if Q4 approved — never executed without approval.
**C2 — capture/playback UI (Agent 5):** 5. manifest + `PermissionGate` + rationale/Settings flow (+ seam tests). 6. recorder sheet state machine + DataStore draft persistence (+ tests). 7. `VoiceBubbleBody` wiring + `AudioPlaybackController` (+ tests).
**C3 — message integration (Agent 6, after C1+C2 interfaces frozen):** 8. thread VM voice send/upload/retry integration. 9. realtime/backfill/inbox preview end-to-end (+ payload probe). 10. regression pass: suite ≥ 275, text diff review.
**Then:** D1 integration+deny-tests → E1/E2 independent QA → F1 evidence pack (per plan §3).

## 12. Answers to plan §6 — OWNER DECISIONS (confirmed 2026-12-19)

- **Q1 Retention — DECIDED (owner, 2026-12-19):** V1 has **no automatic deletion and no user deletion**; orphan cleanup script deferred.
- **Q2 Size cap — DECIDED (owner, 2026-12-19):** **1 MB maximum, client-side and server-side**; exact bucket configuration + verification steps in **§14** (configuration NOT applied — separate owner approval required).
- **Q3 Format — DECIDED (owner, 2026-12-19):** **M4A/AAC** (A2 §2 evidence).
- **Q4 Inbox label — DECIDED (owner, 2026-12-19):** duration-less **“Voice message”** inbox preview; **no RPC migration in V1**.
- **Q5 Gates:** revised design delivered — **STOP; Stage C receives separate owner approval.**

## 13. Risks (updated)

| Risk | Status |
|---|---|
| R1 upload→insert orphans | designed: exists-check + same-key reuse (**no upsert** — RLS conflict resolved), bounded, no client delete (§5) |
| R2 storage progress API | **closed** — Flow progress exists (A1 §3) |
| R3 OEM MediaRecorder variance | engine behind interface + device checklist |
| R4 process death | designed: draft file+DataStore recovery, silent discard if unprovable (§4) |
| R5 build box limits | unchanged (ENV-SETUP + d8 v2) |
| R6 scope creep | commit sequence touches only `feature/chat` + manifest (C2) + evidence files |
| R7 evidence honesty | every claim above cites A1/A2/docs; device items remain explicitly unverified |

## 14. Server-side file restrictions — PROPOSED, NOT APPLIED (separate owner approval required)

Live state (2026-12-19): `chat-audio` → `file_size_limit = null`, `allowed_mime_types = null`.
`avatars` proves both fields are active, working bucket configuration (5242880 / image types — A1 §2).

**Proposed configuration (config-only — no schema change, no policy change):**
- `file_size_limit = 1048576` (1 MB — Q2 decision)
- `allowed_mime_types = {"audio/mp4"}` (`.m4a` MIME; if the Huawei test device declares a different
  MIME for MediaRecorder output — e.g. `audio/x-m4a` — add it only after observed device evidence)

**Exact configuration steps (owner or owner-authorized agent, ONLY after explicit approval):**
- Dashboard: Storage → bucket `chat-audio` → *File size limit* = `1048576` → *Allowed MIME types* = `audio/mp4` → Save; **or**
- SQL equivalent (config DML only): `UPDATE storage.buckets SET file_size_limit = 1048576, allowed_mime_types = ARRAY['audio/mp4'] WHERE id = 'chat-audio';`

**Verification steps (output to be recorded; run after configuration):**
1. `SELECT id, file_size_limit, allowed_mime_types FROM storage.buckets WHERE id = 'chat-audio';` → expect `1048576` and `{audio/mp4}`.
2. Compliant upload with a member JWT (≤ 1 MB, `audio/mp4`) → success.
3. Over-limit upload (> 1 MB) → rejected by file-size validation.
4. Wrong MIME (e.g. `image/png`) → rejected by MIME validation.
5. Negative control: the same attempts with a non-member JWT → still denied by RLS (policy behaviour unchanged).

**Nothing in §14 has been executed** — recorded for separate owner approval (governance rule 4).

**Revised design (v1.1) delivered per owner technical review 2026-12-19 → STOP. Stage C requires separate owner approval.**
