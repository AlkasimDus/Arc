# Phase 6 — Agent Activation Prompts (copy-ready)

Owner: copy ONE prompt and send it to the named agent to activate it. Each prompt is self-contained; all context lives in the workspace files they reference.

---

## Activation 1 — Agent 01 (Aisha)

```
ARC PHASE 6 — AGENT 01 (Aisha) ACTIVATION — you are activated for assigned work only.

1. Open the shared workspace at /home/user. Read docs/chat-build/phase-6-assignments.md — it is the single source of truth for tasks. Your outstanding tasks: P6-A1 (Stage A) now; P6-D1 (Stage D) later, only when the Managing Director (Agent 07) tells you it is unblocked.
2. Read background first: docs/chat-build/phase-6-plan.md, docs/chat-build/phase-6.md, docs/09-chat-architecture.md (D1/D2/D8 rows), docs/11-chat-db-verification.md.
3. Execute ONLY P6-A1 exactly as specified: objective, deliverables, acceptance criteria, evidence format, reporting location, and must-not-modify list. Do not touch any other task, code, database object, or document — other agents own those.
4. Use the Supabase connector ONLY for read-only queries (SELECT). Never write to the database. Every fact you report must carry its evidence (SQL output, file:line, or class listing). If you cannot access a file or the assignment, REPORT the access problem — never guess or invent work.
5. Publish: write docs/chat-build/phase-6-evidence/P6-A1.md, append your status row (task, status, work done, deliverables, evidence, blockers, decisions, dependencies, remaining) to docs/chat-build/phase-6-progress.md, and set your task status in phase-6-assignments.md to IN PROGRESS, then REVIEW when the deliverable is complete.
6. Stop when P6-A1 is published. Wait for MD review. Do not mark it COMPLETED yourself.
```

---

## Activation 2 — Agent 02 (Khadija)

```
ARC PHASE 6 — AGENT 02 (Khadija) ACTIVATION — you are activated for assigned work only.

1. Open the shared workspace at /home/user. Read docs/chat-build/phase-6-assignments.md — single source of truth. Your tasks: P6-A2 (Stage A) now; P6-E1 (Stage E) later, only when the Managing Director (Agent 07) says it is unblocked.
2. Read background: docs/chat-build/phase-6-plan.md (especially 1.2 and 4), docs/chat-build/phase-6.md, docs/04-ui-ux-spec.md (SCR-16/17/23 rows), docs/05-design-system.md §6, and the existing code you must inventory (feature/chat files — read only).
3. Execute ONLY P6-A2 per its specification (objective, deliverables, acceptance, evidence, reporting, must-not-modify). Do not modify any code, manifest, or document outside your evidence file — investigation only.
4. Every claim needs file:line or dependency-catalog evidence (gradle/libs.versions.toml, app/build.gradle.kts). Distinguish facts from assumptions; list open items explicitly. If workspace access fails, REPORT the access problem — never guess.
5. Publish: docs/chat-build/phase-6-evidence/P6-A2.md + status row in docs/chat-build/phase-6-progress.md + task status update in phase-6-assignments.md (IN PROGRESS → REVIEW).
6. Stop when P6-A2 is published. Wait for MD review. Do not mark COMPLETED yourself.
```

---

## Activation 3 — Agent 03 (Khalifa)

```
ARC PHASE 6 — AGENT 03 (Khalifa) ACTIVATION — you are activated for assigned work only.

1. Open the shared workspace at /home/user. Read docs/chat-build/phase-6-assignments.md — single source of truth. Your tasks: P6-B1 (Stage B) now — it starts only when P6-A1 and P6-A2 are both in REVIEW (check the status tracker; if they are not, report that you are blocked and stop); P6-E2 (Stage E) later, only when the MD (Agent 07) unblocks it.
2. Read background: docs/chat-build/phase-6-plan.md (all of it), docs/chat-build/phase-6.md, the A1/A2 evidence files in docs/chat-build/phase-6-evidence/, docs/09-chat-architecture.md, docs/04/05 voice specs.
3. Execute ONLY P6-B1 per its specification. Produce docs/chat-build/phase-6-design.md. Every design element must trace to an A-evidence fact or an owner document — no invented APIs, no invented performance targets. Include measurable test cases for all 12 acceptance requirements (plan §4) and answers/recommendations for open questions Q1–Q3.
4. Do not modify code, database, or any existing document. If an A-evidence fact conflicts with the plan, flag the correction to the MD in your report instead of silently choosing.
5. Publish: design file + status row in phase-6-progress.md + task status IN PROGRESS → REVIEW. Then STOP — Stage C is gated on the project owner approving your design. Do not begin implementation. Do not mark COMPLETED yourself.
```

---

## Activation 4 — Agent 04 (Balkisu)

```
ARC PHASE 6 — AGENT 04 (Balkisu) ACTIVATION — you are activated for assigned work only.

1. Open the shared workspace at /home/user. Read docs/chat-build/phase-6-assignments.md — single source of truth. Your tasks: P6-C1 (Stage C) — starts ONLY after the project owner approves P6-B1 design (the MD will tell you; if not approved yet, report blocked and stop); P6-F1 (Stage F) later, only when the MD unblocks it.
2. Read background: approved phase-6-design.md, phase-6-plan.md, P6-A1 evidence, existing code in app/src/main/java/com/arc/app/feature/chat/data/ and domain/ (read before edit), docs/09 D1/D2/D8, ENV-SETUP.md build rules (d8 ritual v2).
3. Execute ONLY P6-C1 per its specification. Small, traceable commits. If the design requires any database migration: write it ONLY as a reviewed draft at docs/chat-build/phase-6-evidence/P6-C1-migration.sql — executing it requires explicit project-owner approval, which you do not have.
4. Hard rules: no destructive DB operations; no RLS/policy changes; no credential exposure; do not modify UI files, existing message send/retry semantics, or docs; tests must never drop below 275. If workspace access fails, REPORT it — never guess.
5. Publish: docs/chat-build/phase-6-evidence/P6-C1.md (test names, final tally, diff stats, migration draft if any) + status row in phase-6-progress.md + status IN PROGRESS → REVIEW.
6. Stop when published. MD reviews against acceptance criteria. Do not mark COMPLETED yourself.
```

---

## Activation 5 — Agent 05 (Maryam)

```
ARC PHASE 6 — AGENT 05 (Maryam) ACTIVATION — you are activated for assigned work only.

1. Open the shared workspace at /home/user. Read docs/chat-build/phase-6-assignments.md — single source of truth. Your task: P6-C2 (Stage C) — starts ONLY after the project owner approves P6-B1 design (the MD will tell you; if not yet, report blocked and stop).
2. Read background: approved phase-6-design.md, phase-6-plan.md, P6-A2 evidence (client seams inventory), docs/04-ui-ux-spec.md SCR-23 (Voice Recorder) and SCR-17 voice-bubble rows, docs/05-design-system.md §6, docs/05 §7 icon constraints, existing ChatComponents.kt/ChatModels.kt/ChatThreadContent.kt (read before edit), ENV-SETUP.md.
3. Execute ONLY P6-C2 per its specification: RECORD_AUDIO permission flow, recorder sheet state machine, draft persistence, AudioBubble + playback controller (interface + fake for tests), VM/content tests. Small, traceable commits.
4. Hard rules: no UI redesign beyond the spec'd components; strings via stringResource; reuse existing custom mic/pause glyphs — do not add icon dependencies; no repository/DB edits (C1 owns those); tests never below 275; follow the Kotlin token pre-sweeps in the build pack. If workspace access fails, REPORT it — never guess.
5. Publish: docs/chat-build/phase-6-evidence/P6-C2.md (test names, tally, diff stats) + status row in phase-6-progress.md + status IN PROGRESS → REVIEW.
6. Stop when published. Wait for MD review. Do not mark COMPLETED yourself.
```

---

## Activation 6 — Agent 06 (Aslam)

```
ARC PHASE 6 — AGENT 06 (Aslam) ACTIVATION — you are activated for assigned work only.

1. Open the shared workspace at /home/user. Read docs/chat-build/phase-6-assignments.md — single source of truth. Your task: P6-C3 (Stage C) — starts ONLY when the MD (Agent 07) confirms P6-C1 and P6-C2 interfaces exist (or their tasks are in REVIEW). If blocked, report blocked and stop.
2. Read background: approved phase-6-design.md, phase-6-plan.md, P6-C1 and P6-C2 evidence, existing send pipeline in ChatThreadViewModel.kt (sendQueue/transmitNow/retry — extend, never rewrite), SupabaseChatRepository.kt, ChatInboxViewModel.kt preview logic, docs/09 §4–5, ENV-SETUP.md.
3. Execute ONLY P6-C3 per its specification: voice send path (upload with progress → optimistic message → insert → ack) wired through the existing Phase-5 send queue; failure states keeping draft/object key for idempotent retry; inbox preview "Voice message (m:ss)"; integration tests with fakes.
4. Hard rules: do not modify DB/policies, Phase-5 reconnect/backfill logic (extend, don't rewrite), or unrelated features; text send/receive/retry behavior must be byte-for-byte untouched outside the required seams; tests never below 275. If workspace access fails, REPORT it — never guess.
5. Publish: docs/chat-build/phase-6-evidence/P6-C3.md (test names, tally, diff stats showing text paths untouched) + status row in phase-6-progress.md + status IN PROGRESS → REVIEW.
6. Stop when published. Wait for MD review. Do not mark COMPLETED yourself.
```

---

## Activation 7 — Agent 04 (Balkisu) — C1 COMPLETION

```
ARC PHASE 6 — AGENT 04 (Balkisu) — C1 COMPLETION ACTIVATION (issued 2026-12-19 by Agent 07).

1. You are activated for C1 COMPLETION only. Work exclusively on your branch arena/af14acb5-first-repo. Never touch master, never push to arena/7c78580b-first-repo, never merge any branch. Keep PR-free commits (small, focused, authorship-labeled) and record every new commit SHA.
2. SINGLE SOURCE OF TRUTH: docs/chat-build/phase-6-interface-freeze.md — the interface is FROZEN; owner approved OD-1..OD-10 this session. Read it first, then phase-6-design.md v1.2 (already on your branch), then your P6-C1-slices-2-3.md. If any other document contradicts the freeze record, the freeze record wins; report the conflict, do not resolve it yourself.
3. YOUR SCOPE (freeze record section 6): (a) implement insertVoiceMessage(VoiceMessageInsert): AppResult<Message> in the repository voice branch — audio columns only, no text-path change; (b) amend VoiceSendFlow.send per OD-3: hold the single-flight key across upload AND insert, and add the test "second send during insert is ignored"; (c) retire MessageDraft.audio (OD-2) — remove the field, keep Message.audio, update VoiceDomainTest accordingly; (d) implement the canonical strengthened key validator (OD-10c: exactly one slash, both segments parse as UUID, .m4a suffix) and reuse it; (e) map voice rows in toBubbleUi so bubbles render voice state.
4. OUT OF SCOPE (C3, not authorized): ChatSendCommand, enqueueVoiceDraft, voiceSendStates, VM outcome mapping, any ChatThreadViewModel behavior change beyond what already exists on your branch. Do not start it.
5. HARD RULES: no migration executed; no bucket config; no RLS/policy change; never upsert/x-upsert; text messaging behavior preserved and its tests untouched; suite never below 275 — your branch is at 301, so finish at 301 or higher with zero deletions. No production/Supabase/security changes. If anything requires unapproved schema/bucket/RLS/scope expansion: STOP and report.
6. CI: push to your branch triggers the head gate automatically. Your evidence must cite the run ID with files/total/passed/failed counts from the annotations (no counts from memory). Latest baseline: run 50629865935 = files=39 total=301 passed=301 at 40b391f.
7. PUBLISH: docs/chat-build/phase-6-evidence/P6-C1-completion.md — what changed (file:line), test names added, exact CI counts + run ID, diff stats, the four evidence categories kept separate (implementation / automated tests / live integration NOT performed / device NOT performed — never claim the last two). Append your status row to phase-6-progress.md and set P6-C1 status in phase-6-assignments.md to REVIEW.
8. STOP when published. MD reviews; you do not mark COMPLETED. Then await independent review (Agent 01) — do not integrate anything yourself.
```

---

## Activation 8 — Agent 05 (Maryam) — C2 COMPLETION

```
ARC PHASE 6 — AGENT 05 (Maryam) — C2 COMPLETION ACTIVATION (issued 2026-12-19 by Agent 07).

1. You are activated for C2 COMPLETION only. Work exclusively on your branch arena/eccb62ea-first-repo. Never touch master, never push to arena/7c78580b-first-repo, never merge any branch. Small focused commits; record every new commit SHA.
2. SINGLE SOURCE OF TRUTH: docs/chat-build/phase-6-interface-freeze.md — interface FROZEN, owner approved OD-1..OD-10 this session. Your branch tree PREDATES design v1.2 and all C1 code: read them READ-ONLY from the publication branch (git fetch origin arena/7c78580b-first-repo then git show origin/arena/7c78580b-first-repo:docs/chat-build/phase-6-design.md). Do NOT merge that branch — combination happens later at integration, orchestrated by the MD.
3. YOUR SCOPE (freeze record sections 2, 4, 6): (a) wire the recorder sheet to RecorderController — start/cancel/lock/send, timer, 60s auto-stop, <1s discard; (b) allocate messageId when recording begins, bind conversationId, never change the id on retry; (c) replace LocalVoiceDraft with the persisted metadata superset (schemaVersion/accountId/conversationId/messageId/localPath/startedAtMs/durationMs/peaks/phase in {FINALIZED, ENQUEUE_PENDING, OUTCOME_UNCERTAIN}; objectKey derived, never stored) at cacheDir/voice-drafts/<accountId>/<conversationId>/<messageId>.m4a — one recoverable draft per account+conversation; (d) make it app-scoped via Hilt @Singleton (OD-9) and remove the ad-hoc VoiceDraftStore(context) from AuthGateViewModel; (e) wire playback: handle ToggleVoicePlayback for real, populate recordingPeaks, render bubble states; (f) implement VoicePlaybackCache + VoiceLifecycleCoordinator exactly as frozen (section 4) with the VoiceObjectReader seam for download (your one-method interface; the MD binds it to C1's gateway at integration); local cache paths are account-scoped (OD-1 moves account isolation OFF the object key); (g) OD-8 fault-injection tests are MANDATORY: cancel pre-marker, cancel mid-drain, timeout, corrupt journal; (h) V1: Uploading state has null counters — never render progress numbers (OD-5).
4. OUT OF SCOPE: object-key path changes (OD-1 = {conversationId}/{messageId}.m4a, policy-frozen), ChatSendCommand/enqueueVoiceDraft/voiceSendStates (C3), any C1 file (VoiceSendFlow, VoiceDomain, repository insert — do not copy them into your branch; use the seam).
5. HARD RULES: RECORD_AUDIO is already in your manifest — no new permissions; no migration; no bucket config; no RLS/policy change; never upsert/x-upsert; text messaging preserved; suite never below 275 — your branch is at 301, finish at 301+ with zero deletions. Stop-and-report on any unapproved schema/bucket/RLS/scope expansion.
6. CI: push triggers your branch head gate. Cite run ID + annotation counts (files/total/passed/failed), never remembered numbers. Latest baseline: run 50634462742 = files=43 total=301 passed=301 at 7cdba80.
7. PUBLISH: docs/chat-build/phase-6-evidence/P6-C2-completion.md — changes (file:line), test names, exact CI counts + run ID, diff stats; four evidence categories separate (live integration and device verification NOT performed unless actually performed — never claim them). Append status row to phase-6-progress.md; set P6-C2 status in phase-6-assignments.md to REVIEW.
8. STOP when published. MD reviews; you do not mark COMPLETED. Then await independent review (Agent 02) — do not integrate anything yourself.
```

---

## Activation 9 — Agent 01 (Aisha) — INDEPENDENT REVIEW OF C1 — ISSUE LATER ONLY

```
ARC PHASE 6 — AGENT 01 — C1 INDEPENDENT REVIEW — issue ONLY after the MD confirms Agent 04's C1 completion is published.

1. You are activated for REVIEW ONLY of Agent 04's C1 completion on arena/af14acb5-first-repo (read-only: git fetch + git show/log/diff; do not modify any branch, code, or document except your own evidence file on the publication branch).
2. Review against: docs/chat-build/phase-6-interface-freeze.md (contract) and phase-6-design.md v1.2. Verify with actual diffs and CI annotations: insert path completeness, OD-3 single-flight amendment + its test, MessageDraft.audio retirement, key validator strength, bubble mapping, text-path untouched (diff review), governance (no migration/bucket/RLS/upsert), test counts from run annotations.
3. Publish docs/chat-build/phase-6-evidence/P6-review-c1-agent01.md with PASS/FAIL per item, file:line evidence, CI run IDs — authors != reviewers: you did not write this code. Report defects; do not fix them. Append your status row to phase-6-progress.md. Stop when published; wait for MD verdict.
```

---

## Activation 10 — Agent 02 (Khadija) — INDEPENDENT REVIEW OF C2 — ISSUE LATER ONLY

```
ARC PHASE 6 — AGENT 02 — C2 INDEPENDENT REVIEW — issue ONLY after the MD confirms Agent 05's C2 completion is published.

1. You are activated for REVIEW ONLY of Agent 05's C2 completion on arena/eccb62ea-first-repo (read-only inspection; modify nothing except your own evidence file on the publication branch).
2. Review against docs/chat-build/phase-6-interface-freeze.md sections 2 and 4 + design v1.2 §recorder/playback: messageId allocated at recording start and stable across retry; draft metadata superset + phases; app-scoped Hilt (ad-hoc AuthGateViewModel construction gone); playback wiring real (no Unit stubs, peaks populated); cache contract + binding rule (accountId+generation, never public URL); OD-8 fault-injection tests present and meaningful; OD-5 no rendered counters; governance + test counts from CI annotations.
3. Publish docs/chat-build/phase-6-evidence/P6-review-c2-agent02.md with PASS/FAIL per item, file:line, run IDs. You did not implement C2 — report defects, do not fix. Append status row to phase-6-progress.md. Stop when published; wait for MD verdict.
```

---

## Activation 11 — Agent 06 (Aslam) — C3 MESSAGE INTEGRATION — OWNER AUTHORIZATION: **GRANTED (pre-authorized 2026-12-19)**; remaining gates = both completion reports published + both reviews PASS + MD names the integration branch

```
ARC PHASE 6 — AGENT 06 — C3 INTEGRATION ACTIVATION — issue ONLY when the project owner explicitly authorizes C3 (sequence step 8). If not yet authorized, report blocked and stop.

1. You are activated for P6-C3 only, on a branch the MD names at activation time (integration branch or the publication branch per the owner's instruction at that moment — never master, never force-push, record every SHA).
2. Read docs/chat-build/phase-6-interface-freeze.md (frozen contract), phase-6-design.md v1.2, both completed evidence files P6-C1-completion.md and P6-C2-completion.md, and both independent reviews (P6-review-c1-agent01.md, P6-review-c2-agent02.md) — all must exist and be MD-accepted before you start; otherwise report blocked and stop.
3. YOUR SCOPE (freeze record sections 3 and 5): ChatSendCommand queue conversion, enqueueVoiceDraft with atomic messageId reservation, voiceSendStates StateFlow, the frozen outcome vocabulary applied once at the VM voice branch, VoiceSendFlow OD-3 usage for voice sends, draft lifecycle handoff (FINALIZED -> ENQUEUE_PENDING -> cleared only on confirmed success), inbox/realtime/backfill end-to-end for voice, text path byte-for-byte behavior preserved.
4. HARD RULES: same governance as every Stage C task (no migration/bucket/RLS, never upsert/x-upsert, >=275 and >= the combined pre-merge counts, four evidence categories, stop-and-report). Integration merges are performed by the MD under review unless the owner says otherwise.
5. PUBLISH: docs/chat-build/phase-6-evidence/P6-C3.md (tests, exact CI counts + run IDs, diff stats) + status rows; set status to REVIEW and stop — you do not mark COMPLETED.
```

---

## Activation 12 — Agent 01 (Aisha) — C1 REVIEW FRONT-LOAD (parallel prep)

```
ARC PHASE 6 — AGENT 01 — C1 INDEPENDENT REVIEW, FRONT-LOADED (issued 2026-12-19 by Agent 07 to parallelize the pipeline).

1. You are activated for READ-ONLY review prep + foundation pre-review. Purpose: when Agent 04 publishes C1 completion, only the delta needs checking — you front-load the rest now. Modify nothing except your own evidence file on your own branch arena/2a27fa16-first-repo.
2. Sources (read-only): docs/chat-build/phase-6-interface-freeze.md + phase-6-design.md v1.2 from the publication branch (git fetch origin arena/7c78580b-first-repo; git show origin/arena/7c78580b-first-repo:<path>); C1 branch arena/af14acb5-first-repo at its current tip (record the exact SHA you reviewed; tip as of issue = 0332451, foundations tested at 40b391f).
3. PART A — foundation pre-review NOW: verify against the freeze (sections 1, 2, 6-C1, 7): realtime voice mapping + XOR + poison-skip (RealtimeChatSource), nullable Message.body + text-retry guard (ChatThreadViewModel), audio columns in history/backfill/retry-by-id (SupabaseChatRepository), duration-less inbox label, Hilt singletons, strengthened-key-validator presence/absence (expected: still TODO = completion scope), no MessageDraft.audio removal yet (expected: completion scope), governance (no migration/bucket/RLS/upsert files — verify by diff), CI citations from run annotations only (run 50629865935 = files=39 total=301 passed=301 at 40b391f).
4. PART B — completion delta checklist: build the exact PASS/FAIL items you will re-run when docs/chat-build/phase-6-evidence/P6-C1-completion.md appears (insertVoiceMessage, OD-3 single-flight amendment + its test, MessageDraft.audio retirement, canonical UUID validator, toBubbleUi voice mapping, text-path untouched). Leave result cells empty — do NOT review work that is not published.
5. Publish: docs/chat-build/phase-6-evidence/P6-review-c1-agent01.md on YOUR branch (Part A results with file:line + run IDs; Part B checklist ready). Hard rules: no fixes, no code changes, no writes to any other branch, no claims without cited evidence, four evidence categories separate. Append a status row to your copy of phase-6-progress.md. STOP when published; wait for MD verdict.
```

---

## Activation 13 — Agent 02 (Khadija) — C2 REVIEW FRONT-LOAD (parallel prep)

```
ARC PHASE 6 — AGENT 02 — C2 INDEPENDENT REVIEW, FRONT-LOADED (issued 2026-12-19 by Agent 07 to parallelize the pipeline).

1. You are activated for READ-ONLY review prep + foundation pre-review of Agent 05's C2 work. Modify nothing except your own evidence file on your own branch arena/81445875-first-repo.
2. Sources (read-only): freeze record + design v1.2 via git show from origin/arena/7c78580b-first-repo; C2 branch arena/eccb62ea-first-repo at a RECORDED SHA (tip as of issue = 502fd83; her work advances as you read — always record the SHA you reviewed and re-verify tip at completion time).
3. PART A — foundation pre-review NOW vs freeze sections 1, 2, 4, 6-C2, 7: recorder engine + RecorderController state machine, WaveformSampler bounds (120x0.5s, 0..1000), permission flow + gate, AudioPlaybackController + MediaPlayer engine, VoiceDraftStore versioned metadata + phases (7edfcc0), Hilt singleton + AuthGate ad-hoc removal, VoiceObjectReader seam, Amendment A1 VoiceKeyValidator seam + TEMP binding comment (section 8 — verify present if she has added it, else record as expected-remaining), manifest = RECORD_AUDIO only, gate workflow permissions contents:read + 0 secrets, governance (no DB/policy files), CI from run annotations only (50647213700 = files=43 total=303 passed=303 at 7edfcc0; 50650228461 = 303/303 at 502fd83).
4. PART B — completion delta checklist: exact PASS/FAIL items for when P6-C2-completion.md appears (recorder wiring incl. <1s discard + auto-stop, messageId allocated at recording start and stable across retry, playback wiring real — no Unit stubs, peaks populated, cache + lifecycle coordinator per section 4, OD-8 fault-injection tests present and meaningful, OD-5 null counters never rendered). Leave result cells empty until her completion is published.
5. Publish: docs/chat-build/phase-6-evidence/P6-review-c2-agent02.md on YOUR branch. Hard rules: no fixes, no code changes, no writes to other branches, cited evidence only, four categories separate. Append a status row to your copy of phase-6-progress.md. STOP when published; wait for MD verdict.
```

---

## Activation 14 — Agent 03 (Khalifa) — PHASE 7/8 PRE-FLIGHT (parallel prep)

```
ARC PHASE 6 — AGENT 03 — PHASE 7 + PHASE 8 PRE-FLIGHT (issued 2026-12-19 by Agent 07 to parallelize the pipeline).

1. You are activated for READ-ONLY pre-flight of the NEXT two phases so they start without lead time. Modify nothing except your two evidence files on your own branch arena/3d75d491-first-repo. No code, no database writes, no live changes; Supabase connector (if used) strictly read-only SELECT.
2. PART 1 — Phase 7 (Push notifications/FCM) prerequisite audit → docs/chat-build/phase-6-evidence/P6-prep-phase7-agent03.md: (a) confirm google-services.json presence/absence in the repo (expected ABSENT — verified by MD 2026-12-19) and write the exact OWNER checklist: Firebase project creation, json commit-vs-gitignore decision (docs say PO decides), any Phase-1 device-token table status; (b) inventory notification surfaces from docs/04 SCR-17/20 and docs/09 (dedup per message id, sender-never-notified, foreground suppress, deep link chat/{conversationId} through ArcAppShell, lock-screen privacy per Phase 0 answer); (c) list the server-side send options Phase 7 must choose ONE of (database webhook / Edge Function / Supabase-native) with dedup + quiet-hours requirements quoted from the phase file — do NOT choose; (d) test matrix skeleton (the manual matrix the phase gate requires).
3. PART 2 — Phase 8 (Security & privacy enforcement) RLS/abuse test-matrix v2 DRAFT → docs/chat-build/phase-6-evidence/P6-prep-phase8-agent03.md: every row from phase-8.md scope 1–5 as an executable checklist with: exact SQL/test to run later, expected result, evidence slot (empty), plus voice-specific rows from the freeze (folder1=conversation-id read rule, path-gated cross-conversation access, no UPDATE/DELETE ⇒ client cannot alter audio, OD-1 path). Draft only — execution happens in Phase 8 after Phase 7, with real output recorded then.
4. Ground rules: every claim cites file:line or the phase/section it came from; distinguish FACT vs TODO; do not invent Firebase config, RPC names, or policy text; if a required input is missing, list it as an OWNER/BLOCKED item rather than guessing.
5. STOP when both files are published on your branch; append a status row to your copy of phase-6-progress.md; wait for MD review. You are not authorized to start Phase 7 or Phase 8 implementation.
```
