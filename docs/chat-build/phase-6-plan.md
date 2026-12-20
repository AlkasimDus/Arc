# Phase 6 — Voice Messaging · Technical Execution Plan

**Author:** Agent 07 (Alkasim, Managing Director) · **Kickoff:** 2026-12-19 · **Status:** PLAN ONLY — no implementation begun.
**Evidence base:** direct inspection of repo, live Supabase (read-only queries), docs 04/05/09/11, `docs/chat-build/phase-6.md`, test tally. Reports were verified, not trusted.

---

## 1. Verified current state (inspection findings)

### 1.1 Backend — ALREADY BUILT (Phase 2, re-verified live today)
| Item | Evidence | State |
|---|---|---|
| `messages.body` nullable + XOR CHECK (`messages_body_audio_exclusive`) | docs/11 §D1, live constraints list | ✅ applied & verified |
| `audio_url text`, `audio_duration_ms` (CHECK **1000–60000** ms), `audio_peaks smallint[]` | docs/11 §D2 | ✅ |
| Bucket **`chat-audio` private** | live `storage.buckets` query today | ✅ `public=false` |
| Policy `chat_audio_read_member` (SELECT): folder1 ∈ conversation ids where I'm a member | live `pg_policies` today | ✅ |
| Policy `chat_audio_write_self` (INSERT): `bucket='chat-audio' AND owner=auth.uid()` | live today | ✅ any path, uploader-owned |
| No UPDATE/DELETE policies on `chat-audio` | live today | ✅ clients cannot delete/modify audio (good default) |
| Server deny-tests (both/neither/short duration/rate/block) | docs/11 §test evidence | ✅ |

**⇒ No new migration is currently expected.** Any schema change must be a DRAFT for owner approval (rule §9).

### 1.2 Client — UI scaffolding exists, engine does not
**Exists (Phase 3/4/5):** `ChatVoiceUi` + `voice` field in `ChatMessageUi`; `ChatMicIcon`/pause glyphs; `SendRecording` intent stub; mic↔send input-bar swap (SCR-16/17); full **SCR-23 Voice Recorder spec** (states, 60 s auto-stop, cancel/lock/send, <1 s silent discard, permission rationale + Settings deep link); docs/05 §6 voice bubble spec; Phase-5 send queue, retry, backfill, realtime (all text-typed).
**Missing (all in `feature/chat`):** `RECORD_AUDIO` manifest+runtime flow; recorder engine; amplitude sampling; draft persistence; storage upload/download (no `storage.` usage anywhere in chat repo); `Message`/`MessageDraft` model audio fields (Kotlin `body: String` non-null); voice send flow; `AudioBubble` composable; playback controller; realtime/backfill payload mapping for audio columns; voice validation (no `MessageValidator` file yet — text validation lives in `ChatDomain.kt`); tests for any of the above.

### 1.3 Environment / conventions
- Tests baseline **275 / 36 classes / 0 failures** — every task ends ≥ baseline, never below.
- Build authority = `ENV-SETUP.md` incl. **d8 ritual v2** (runtime-classpath inputs, direct `d8.jar`, startup-initializer gate) — any APK gate must follow it.
- Single `:app` module, package-by-feature, Hilt, MVVM/UDF, docs-driven (04 §E, 05, 09).
- No emulator/KVM in sandbox → device-manual items use scripted equivalents + owner device checklist (Phase-5 pattern).

## 2. Reuse vs build (Stage A hypothesis → confirmed by A1/A2)

| Reuse as-is | Extend | Build new |
|---|---|---|
| All backend schema/policies (D1/D2/D8) | `Message`/`MessageDraft` (+audio fields), `SupabaseChatRepository` (+storage ops), `ChatDomain` validation (+voice limits), send queue (+upload stage), realtime payload mapping (+audio cols), inbox preview (`Voice message (m:ss)`), ChatModels (`ChatVoiceUi`, `SendRecording`) | Recorder engine (MediaRecorder/AAC → m4a), permission flow, draft persistence, `AudioBubble` + recorder sheet wiring, playback controller, progress/failure states |

## 3. Stage plan (adjustable per §6)

- **Stage A — Requirements & investigation:** A1 (backend/storage/API facts), A2 (client/media/platform facts). Confirms this plan's §1–2 against reality.
- **Stage B — Technical design:** B1 produces `phase-6-design.md`: audio format+limits, recorder architecture, full state machines (recording, upload, playback), storage key/order-of-operations + orphan handling, message integration, draft persistence, retention recommendation, **measurable test cases per acceptance §10**, risk register. → **owner approval gate before Stage C** (design is the last cheap-to-change point).
- **Stage C — Implementation (small, reviewable commits):** C1 backend/repo layer · C2 capture+playback UI · C3 message integration (after C1+C2 interfaces exist).
- **Stage D — Integration:** D1 end-to-end wiring + cross-feature regression (text/realtime must stay green).
- **Stage E — QA:** E1 automated suite · E2 security/failure/retention matrix (independent of implementers).
- **Stage F — Final review:** F1 evidence pack + acceptance matrix → **MD review against criteria → report to owner → STOP for PO review.**

## 4. Acceptance mapping (§10 → measurable cases, defined BEFORE implementation)

| # | Requirement | Measurable case | Type |
|---|---|---|---|
| 1 | Record successfully | 1–60 s recording produces file + duration + peaks; auto-stop at 60 s; floor <1000 ms rejected | unit (fake media) + device |
| 2 | Cancel without sending | cancel discards file+draft; no message row, no storage object | unit + device |
| 3 | Upload securely | object at `{conversationId}/{messageId}.m4a`, private bucket, `owner=uploader` | SQL/connector evidence |
| 4 | Recipient gets it in correct conversation | bob (member) sees bubble in thread; preview = `Voice message (m:ss)` | scripted alice/bob + unit |
| 5 | Realtime continues | existing 275 tests stay green; voice row arrives via same channel/backfill | test tally |
| 6 | Playback works | play/pause/seek/duration; single-concurrent; no autoplay; pause on dispose | unit (fake player) + device |
| 7 | Download + local cache | offline re-open plays cached; cache eviction on logout per design | unit + device |
| 8 | Unauthorized access denied | non-member download with own JWT → 400/403; cross-conversation object key denied (read policy) | connector deny-test |
| 9 | Failures handled | upload fail → FAILED state + retry keeps draft; download fail → inline error + retry; no orphan message row | unit + forced-failure test |
| 10 | Deletion/retention per policy | **policy pending owner decision (Q1)**; invariant: clients cannot delete audio (no DELETE policy) — verified | SQL evidence |
| 11 | Text unaffected | full suite ≥275 green; text send/receive/retry unchanged | test tally |
| 12 | Multi-account + network | alice↔bob scripted matrix + airplane-mode manual checklist (scripted equivalents; no emulator) | report section |

## 5. Risks

| # | Risk | Mitigation |
|---|---|---|
| R1 | Upload-then-insert order can orphan storage objects (insert fails: rate/block/net; clients have no DELETE policy) | B1 designs retry-with-same-key (idempotent) + documents orphan rate; optional server cleanup script = owner-approved only |
| R2 | `supabase-kt` storage progress/callback support unverified | A1 verifies API surface; fallback = determinate-by-stages or indeterminate progress (no invented targets) |
| R3 | MediaPlayer/MediaRecorder device variance (Huawei tested device) | keep engine behind interface + fakes; device checklist item |
| R4 | Process death mid-recording/upload | B1 defines; SCR-23 + Phase-9 draft-restore already spec'd |
| R5 | Host build box (2 GB, FUSE) — slow/OOM builds | ENV-SETUP canonical env + d8 v2; tasks schedule builds accordingly |
| R6 | Scope creep (no UI redesign, no unrelated features) | assignments carry explicit must-not-modify lists; MD review checks diffs |
| R7 | Attribution/evidence honesty (§9) | reports cite file paths, test XML, SQL output, commit hashes; agent claims verified by MD before COMPLETED |

## 6. Unresolved decisions (owner)

1. **Q1 — Retention:** V1 proposal = no automatic deletion, no user deletion (matches no-DELETE policy); orphan cleanup optional script later. Owner to approve or set a retention period.
2. **Q2 — Size cap:** duration is server-enforced (1–60 s); size cap is not. Proposal: client-side ≤1 MB + documented limit (60 s AAC ≪ 1 MB). Server-side cap = separate approved migration if wanted.
3. **Q3 — Format:** proposal **m4a/AAC** (MediaRecorder, API 24+, universal) — B1 to confirm in design.
4. **Q4 — Phase 5 closure:** device-verified ("working perfectly"); README still ◐ pending your formal sign-off.
5. **Q5 — Approval gates:** B1 design + any migration draft + final report each STOP for your review (per pack rules).

## 7. Deliverable index (this kickoff)

| File | Purpose |
|---|---|
| `phase-6-plan.md` | this plan |
| `phase-6-assignments.md` | task board: P6-A1…P6-F1, full assignment specs + status tracker |
| `phase-6-activation-prompts.md` | six copy-ready agent activation prompts |
| `phase-6-progress.md` | central reporting structure + report schema |
| `phase-6-management-report.md` | MD kickoff report |
