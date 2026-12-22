# Phase 6 — Specialist Assignments (task board)

**Created:** 2026-12-19 by Agent 07 (Alkasim, MD) · **Source of truth for all Phase-6 agents.**
**Status flow:** ASSIGNED → PENDING → IN PROGRESS → REVIEW → REVISION → COMPLETED.
A task is COMPLETED only after **MD review against its acceptance criteria** — owner claims are never sufficient.

**Reporting:** append your status row to `phase-6-progress.md`; write deliverables + evidence exactly where each task specifies (evidence root: `docs/chat-build/phase-6-evidence/`).
**Global rules (every task):** no destructive DB ops · no RLS weakening · no credential exposure · no unreviewed migrations (drafts only) · no unrelated features/redesigns · tests never below **275** · build gate per `ENV-SETUP.md` (authority) · inspect before modifying · if workspace access fails, REPORT the access problem — never guess work.

---

## Stage A — Requirements & investigation (parallel)

### P6-A1 · Agent 01 (Aisha) — Backend & storage investigation
- **Status:** COMPLETE (MD-reviewed 2026-12-19; executed by MD — agent session not activated)
- **Objective:** Establish verified facts for every backend/storage/API assumption in `phase-6-plan.md` §1.
- **Background:** Phase 2 built D1/D2/D8 (see plan §1.1). Live state re-verified by MD 2026-12-19: bucket `chat-audio` private; `chat_audio_read_member` (SELECT, folder1 = member conversation); `chat_audio_write_self` (INSERT, `owner=auth.uid()`); no UPDATE/DELETE policies; `audio_duration_ms` CHECK 1000–60000.
- **Deliverables:** `docs/chat-build/phase-6-evidence/P6-A1.md` covering: (1) exact `messages` voice columns/constraints (live SQL output); (2) both storage policies verbatim incl. `with_check`; (3) supabase-kt storage API surface actually available in the pinned version (upload/download/delete, **progress callbacks yes/no**, auth headers) — from the cached AAR/jar, not the internet; (4) realtime payload: which columns `postgres_changes` insert payloads carry for `messages` (verify from Phase-5 code/docs, cite file+line); (5) orphan-object analysis + recommended handling; (6) size-limit options available (bucket config vs client-only) — facts, not decisions.
- **Dependencies:** none.
- **Acceptance criteria:** every claim carries evidence (SQL result, file:line, or `javap`/class listing); no assumptions marked as facts; open items listed explicitly.
- **Evidence:** the P6-A1.md file itself; raw SQL transcripts inside it.
- **Must not modify:** any code, any DB object, any doc outside your evidence file.
- **Reporting location:** `phase-6-progress.md` row + evidence file.

### P6-A2 · Agent 02 (Khadija) — Client/media/platform investigation
- **Status:** COMPLETE (MD-reviewed 2026-12-19; executed by MD — agent session not activated)
- **Objective:** Establish verified facts for the client side (plan §1.2).
- **Background:** UI scaffolding exists (`ChatVoiceUi`, `ChatMicIcon`, `SendRecording`, SCR-23 spec in docs/04, voice bubble spec docs/05 §6); no permission/recorder/player/storage code; minSdk 24, targetSdk 36; tested device = Huawei JNY-LX1 Android 10.
- **Deliverables:** `docs/chat-build/phase-6-evidence/P6-A2.md` covering: (1) exact existing scaffolding inventory (file:line for each: `ChatVoiceUi`, `voice`, `SendRecording`, mic icons, input-bar swap, SCR-23 rows); (2) recorder engine options on API 24+ (MediaRecorder AAC vs AudioRecord) with concrete file-format/output facts; (3) runtime permission mechanics needed (RECORD_AUDIO, rationale, Settings deep link — pattern already spec'd); (4) playback options (MediaPlayer) incl. headphone/Bluetooth focus handling facts; (5) draft persistence options already in deps (DataStore present? verify in gradle); (6) integration seams: where voice attaches to `ChatThreadViewModel` send queue / intents / `ChatThreadContent` (file:line); (7) gap list vs plan §1.2.
- **Dependencies:** none.
- **Acceptance criteria:** every claim carries file:line or dependency-catalog evidence; gap list matches plan (corrections flagged to MD).
- **Evidence:** the P6-A2.md file.
- **Must not modify:** any code, manifest, or doc outside your evidence file.
- **Reporting location:** `phase-6-progress.md` row + evidence file.

---

## Stage B — Design (after A1+A2 in REVIEW)

### P6-B1 · Agent 03 (Khalifa) — Phase 6 technical design
- **Status:** REVIEW — delivered 2026-12-19, STOPPED at owner approval gate
- **Objective:** Produce the implementation-ready design; the owner approval gate before Stage C.
- **Deliverables:** `docs/chat-build/phase-6-design.md` containing: audio format + limits (confirm/refute m4a/AAC, ≤1 MB, 1–60 s); recorder engine choice + permission flow; recording state machine (idle→recording→draft→send, cancel, <1 s discard, 60 s auto-stop); draft persistence design (keying per-conversation, process-death survival); upload/download flow with **order of operations**, idempotent retry (same object key), progress presentation (constrained by A1's API facts), orphan handling; `Message`/`MessageDraft` model changes; send/receive integration points (sendQueue stage, realtime payload, backfill, inbox preview); playback controller (single-active, seek, dispose, cache policy); validation rules (voice limits in domain); **measurable test cases per acceptance §10 (plan §4)** mapped to test names; commit-by-commit implementation sequence for C1/C2/C3; answers to plan §6 Q1–Q3 as recommendations.
- **Dependencies:** A1, A2 deliverables; plan.
- **Acceptance criteria:** every design element traceable to an A-evidence fact or an owner doc (04/05/09); no invented APIs; test cases measurable; risks addressed.
- **Must not modify:** code, DB, existing docs (design file only).
- **Reporting:** `phase-6-progress.md` row; **STOP → owner approval** before Stage C.

---

## Stage C — Implementation (B1 design v1.2 APPROVED — owner authorized 2026-12-20)

### P6-C1 · Agent 04 (Balkisu) — Backend/repo layer
- **Status:** FOUNDATIONS MD-REVIEWED PASS (2026-12-19) — **COMPLETION ISSUED: Activation 7** per `phase-6-interface-freeze.md` §6 (slice 1 by MD; slices 2–3 by 04 on `af14acb5`)
- **Objective:** Implement the data/repo half of the approved design.
- **Background:** `SupabaseChatRepository` = Postgrest+RPC only today; schema/policies live (plan §1.1).
- **Deliverables (commits):** storage upload/download helpers (per B1); `Message`/`MessageDraft` audio mapping in repo + domain validation (voice limits); realtime/backfill/inbox payload mapping for audio columns; any migration **as a reviewed draft file only** (`docs/chat-build/phase-6-evidence/P6-C1-migration.sql`) — **execution requires explicit owner approval**; unit tests for new repo/domain logic (fakes, no network).
- **Dependencies:** B1 approved; A1 facts.
- **Acceptance criteria:** all new tests green; full suite ≥275; no schema executed; no existing behavior change (text paths untouched — diff review).
- **Must not modify:** existing policies, existing message send/retry semantics, UI files, docs.
- **Evidence:** `docs/chat-build/phase-6-evidence/P6-C1.md` (test names, tally, diff stats).

### P6-C2 · Agent 05 (Maryam) — Capture & playback UI
- **Status:** COMPLETED — C2 implementation and evidence verified at head `191b2e5c1d6b98312d9e5674a40d7cb2f8472dd0` (head-gate run `50810445527`; final test count 378/378 after documented Robolectric recovery); C3 remains behind its separate owner gate. See `phase-6-evidence/P6-C2-completion.md`.
- **Objective:** Recorder + player client features per design + docs/04 SCR-23 + docs/05 §6.
- **Deliverables (commits):** RECORD_AUDIO manifest + runtime permission flow (rationale + Settings deep link); recorder sheet state machine (start/cancel/lock/send, timer, live amplitude, 60 s auto-stop, <1 s discard); draft persistence; `AudioBubble` (play/pause, scrubber, duration, waveform from peaks, single-concurrent playback, pause-on-dispose, no autoplay); playback controller behind an interface with a fake for tests; VM tests + content state tests.
- **Dependencies:** B1 approved; C1 model fields (or B1-defined contract).
- **Acceptance criteria:** suite ≥275 incl. new VM/content tests; no UI redesign outside spec'd components; strings via `stringResource`; icons = existing custom glyphs (no new icon deps).
- **Must not modify:** repository/DB files, existing bubble/input-bar layouts beyond the spec'd mic↔voice states, docs.
- **Evidence:** `docs/chat-build/phase-6-evidence/P6-C2-completion.md`.

### P6-C3 · Agent 06 (Aslam) — Message integration
- **Status:** ASSIGNED — interfaces FROZEN 2026-12-19 (`phase-6-interface-freeze.md`); **execution requires separate OWNER AUTHORIZATION** (Activation 11 staged, do not issue yet)
- **Objective:** Voice flows through the existing message system end to end.
- **Deliverables (commits):** voice send path (record draft → upload with progress → optimistic message → insert → ack, wired through the Phase-5 send queue with retry semantics preserving the draft/object key); failure states (upload fail = FAILED + retry; download fail = inline retry); inbox preview `Voice message (m:ss)`; integration tests (fake storage + fake repo).
- **Dependencies:** C1 (repo/storage), C2 (intents/UI states).
- **Acceptance criteria:** text send/receive/retry untouched (diff review); suite ≥275; acceptance §10 items 3/4/9 covered by named tests or scripted checks.
- **Must not modify:** DB/policies, Phase-5 reconnect/backfill logic (extend, don't rewrite), unrelated features.
- **Evidence:** `docs/chat-build/phase-6-evidence/P6-C3.md`.

---

## Stage D — Integration

### P6-D1 · Agent 01 (Aisha) — End-to-end integration verification
- **Status:** PREP ISSUED — Activation 12 (C1 review front-load: foundation pre-review + completion delta checklist, read-only) runs NOW in parallel; full D1 stays blocked on C1–C3
- **Objective:** Prove the whole feature coexists with everything else.
- **Deliverables:** `docs/chat-build/phase-6-evidence/P6-D1.md`: full suite run (≥275, XML path + class count); scripted alice↔bob flow notes (send voice, receive, preview, read state); regression proof for text/realtime/pagination markers (grep evidence); APK gate per ENV-SETUP d8 v2 (md5 + initializer gate output) **only if** a build is required at this stage; list of any integration defects filed back to C-owners with IDs.
- **Dependencies:** C1–C3 COMPLETED (MD-verified).
- **Acceptance criteria:** no claim without attached evidence; defects tracked, not hidden.
- **Must not modify:** fix nothing yourself — report defects to MD (avoids overlapping edits).

## Stage E — Quality assurance (independent; parallel)

### P6-E1 · Agent 02 (Khadija) — Automated QA suite
- **Status:** PREP ISSUED — Activation 13 (C2 review front-load: foundation pre-review + completion delta checklist, read-only) runs NOW in parallel; full E1 stays blocked on D1
- **Objective:** Independent test authorship (not the implementer's own tests).
- **Deliverables:** `docs/chat-build/phase-6-evidence/P6-E1.md` + test files: recording state machine incl. auto-stop/floor; draft save/restore/discard; upload progress + failure retry (fake storage); playback controller (single-active, dispose, no autoplay); validator voice limits (1–60 s, size, XOR body/audio at domain level); content states (recorder sheet, draft preview, audio bubble) — names listed upfront against plan §4.
- **Acceptance criteria:** suite ≥275 + all new E-tests green; zero flakiness in 2 consecutive runs (evidence: two XML tallies).
- **Must not modify:** production code (file defects to MD instead).

### P6-E2 · Agent 03 (Khalifa) — Security/failure/retention matrix
- **Status:** PREP ISSUED — Activation 14 (Phase 7 prerequisite audit + Phase 8 RLS/abuse matrix v2 DRAFT, read-only) runs NOW in parallel; full E2 stays blocked on D1
- **Objective:** Attack and fail the feature independently.
- **Deliverables:** `docs/chat-build/phase-6-evidence/P6-E2.md`: cross-conversation/cross-user audio read deny-test via connector (raw SQL/API transcripts); write-ownership test (`owner` enforcement); "clients cannot delete audio" verification; upload/download failure injection results; permission-denial path result; offline/airplane scripted checks; retention conformance vs approved policy (Q1) or explicit "pending owner decision"; test-count evidence for suite runs.
- **Acceptance criteria:** every §10 security item (4,8,10) has raw evidence; no production data modified (read-only + throwaway test objects only, cleaned up).
- **Must not modify:** policies, code, non-test data.

## Stage F — Final review

### P6-F1 · Agent 04 (Balkisu) — Delivery evidence pack
- **Status:** ASSIGNED (blocked on E1+E2)
- **Objective:** Assemble the acceptance matrix for MD review (does NOT author the final report).
- **Deliverables:** `docs/chat-build/phase-6-evidence/P6-F1.md`: §10 matrix (12 rows) → test name / evidence file / result; final suite tally; APK md5 + gate outputs; commit list with stats; deviation log; explicit list of anything incomplete.
- **Acceptance criteria:** every row cites retrievable evidence; no row asserted without it.
- **MD final step:** Agent 07 reviews F1 against acceptance criteria, publishes `phase-6-management-report.md` final section → **STOP for PO review** (no deployment, no claim of completion before owner approval).

---

## Status tracker (MD-maintained)

| Task | Agent | Stage | Status | MD review |
|---|---|---|---|---|
| P6-A1 | 01 Aisha | A | COMPLETE (MD-reviewed 2026-12-19) | `phase-6-evidence/P6-A1.md` |
| P6-A2 | 02 Khadija | A | COMPLETE (MD-reviewed 2026-12-19) | `phase-6-evidence/P6-A2.md` |
| P6-B1 | 03 Khalifa | B | REVIEW — awaiting owner approval (STOP) | `phase-6-design.md` |
| P6-C1 | 04 Balkisu | C | ASSIGNED (blocked: B1 approval) | — |
| P6-C2 | 05 Maryam | C | COMPLETED (C2 implementation + evidence; C3/Phase 6 gates separate) | `phase-6-evidence/P6-C2-completion.md` |
| P6-C3 | 06 Aslam | C | ASSIGNED — execution blocked on explicit owner `execute` or `skip`; no C3 work authorized | `phase-6-interface-freeze.md` §6 |
| P6-D1 | 01 Aisha | D | ASSIGNED (blocked: C1–C3) | — |
| P6-E1 | 02 Khadija | E | ASSIGNED (blocked: D1) | — |
| P6-E2 | 03 Khalifa | E | ASSIGNED (blocked: D1) | — |
| P6-F1 | 04 Balkisu | F | ASSIGNED (blocked: E1+E2) | — |
