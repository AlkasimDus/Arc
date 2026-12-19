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
