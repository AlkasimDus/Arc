# P6 C1 — Agent 01 independent foundation pre-review

**Status: PRE-REVIEW ONLY; completion and final C1 verdict pending.** No fixes, implementation, database queries, or tests were performed by this reviewer. Part B is a future checklist, not a review of unpublished work.

## Inputs and scope

- Publication branch `arena/7c78580b-first-repo` at `f8099615e07963f98449332c1a9de968b8e253c0`: `docs/chat-build/phase-6-interface-freeze.md` lines 11–24, 26–51, 118–128 and 132–145; `phase-6-design.md` v1.2 line 4 and §§5, 6, 10. Accessed using fetched Git objects, without checking out either branch.
- C1 branch `arena/af14acb5-first-repo` tip reviewed: **`0332451ad5b05bac9fbcfcd764b17208bf5e0864`**. Paths and line numbers below refer to this exact tree. Source paths below are relative to `app/src/main/java/com/arc/app/feature/chat/`; test paths relative to `app/src/test/java/com/arc/app/feature/chat/`.
- The CI-tested code commit is `40b391f0b282899cfa3e687adaa88bd87e319d90`; `git diff --name-status 40b391f..0332451` contains only `docs/chat-build/phase-6-evidence/P6-C1-slices-2-3.md`, `phase-6-interface-freeze.md`, and `phase-6-progress.md`. Thus the reviewed app source tree matches the CI-tested tree; the CI result is not a new run at the documentation-only tip.

## Part A — foundation pre-review

### Evidence category 1: static source and repository diff

| Check | Result and direct evidence |
|---|---|
| Realtime voice mapping and XOR | **PASS for inspected cases:** `data/RealtimeChatSource.kt:315–342` extracts body and audio fields, checks expected conversation/message key, validates audio and requires exactly one of body/audio. The collector skips a null mapping at `:170–176`. Tests exist at `data/RealtimeChatSourceTest.kt:132–180`. UUID strengthening remains pending below. |
| Poison-skip | **PASS for inspected malformed/incomplete examples:** `data/RealtimeChatSource.kt:315–333,345–355` returns null on missing/invalid parsed fields and arrays; collector skips null at `:175`. Tests at `data/RealtimeChatSourceTest.kt:182–219`. This is not a proof for all malformed payloads; with no audio URL, stray duration/peaks are not separately checked in `:319–332`. |
| Nullable body / text retry guard | **PASS:** `domain/ChatDomain.kt:35–48` defines nullable `Message.body` and audio; `ChatThreadViewModel.kt:261–267` returns before constructing a text retry if body is null. This does not implement a voice retry path. |
| History, backfill, retry-by-ID columns | **PASS for selection/mapping:** `data/SupabaseChatRepository.kt:138–161,264–275,341–362` uses `MESSAGE_COLUMNS` for history/backfill and conflict fetch-by-ID, with all three audio columns mapped. `data/SupabaseMessageMappingTest.kt:28–55` contains mapping and column-selection tests. The row mapper uses `requireNotNull` for incomplete audio metadata; this review does not claim history poison-skip. |
| Inbox label | **PASS for specified duration-less behavior:** `domain/ChatDomain.kt:212–220` treats a null preview with a last-message timestamp as voice and sets duration label null; `ChatInboxContent.kt:169–181` chooses `chat_voice_message`, `app/src/main/res/values/strings.xml:116` = `Voice message`; tests at `domain/ChatDomainTest.kt:248–276`. This relies on the RPC convention, not independent live verification. |
| C1 Hilt singletons | **PASS for C1 gateway and flow:** `data/ChatDataModule.kt:10–12,27–35` installs singleton-scoped providers for `VoiceStorageGateway` and `VoiceSendFlow`. This does not verify C2's separate singleton obligations. |
| Strengthened key validator | **EXPECTED TODO, not completion PASS:** `domain/VoiceDomain.kt:68–75` checks slash/suffix/length but does not parse UUIDs; freeze §1 OD-10(c) and §8 require both UUID segments. Realtime uses this weaker validator (`data/RealtimeChatSource.kt:324–325`). Existing realtime test uses non-UUID IDs (`data/RealtimeChatSourceTest.kt:133–140`), so completion must update fixtures as needed. |
| `MessageDraft.audio` retirement | **EXPECTED TODO, not completion PASS:** still present at `domain/ChatDomain.kt:51–58`; freeze §1 OD-2 and §6 require retirement in completion. |
| OD-3 flow gap | **EXPECTED TODO, not completion PASS:** `data/VoiceSendFlow.kt:81–97,112–115` calls `ensureObject` then insert; its in-flight key is removed by `ensureObject` before insert begins. Freeze §1 OD-3 requires the guard to span both. |
| Governance diff | **PASS for repository diff only:** `git diff --name-status 90153dd..0332451` covers the foundation from the parent of C1 slice 1 through reviewed tip: no migration, bucket-config, RLS/policy or upsert-named file changed. It includes the head-gate workflow `.github/workflows/phase6-head-gate.yml`, so the broader range is not workflow-free; `git diff --name-status 1e09959..0332451` contains no workflow changes. `data/SupabaseVoiceStorage.kt:17–34` calls plain `bucket.upload(path, bytes)` without explicit upsert, and describes the pinned client default as false (`:7–11`); this is static evidence, not a network trace. A diff cannot establish that no out-of-band server change occurred. |

### Evidence category 2: automated CI

GitHub Actions [run 50629865935](https://github.com/AlkasimDus/First-repo/actions/runs/50629865935), job/check run `156227244922`, reports success at `40b391f0b282899cfa3e687adaa88bd87e319d90`. The job's **annotations** report `compile=0 test=0` and `files=39 total=301 passed=301 failed=0 errors=0 skipped=0`; another annotation verifies the checked-out SHA. These are annotation-reported aggregate outcomes, not separately verified individual test executions. No CI result is claimed for future completion changes.

### Evidence category 3: live backend / scripted integration

**NOT RUN by Agent 01.** No Supabase access, policy queries, object uploads, realtime probe or cross-account integration tests were performed. Source and diff findings do not establish live backend state or actual wire behavior.

### Evidence category 4: physical device

**NOT RUN.** No emulator or physical-device behavior is claimed.

## Part B — completion delta checklist (leave results empty)

When `docs/chat-build/phase-6-evidence/P6-C1-completion.md` is published, fetch and record the new exact C1 tip and completion commit; diff `0332451..new-tip`, check publication and trace every item to exact files/lines and relevant run annotations. Do not infer completion from this foundation review.

| Future PASS/FAIL check | Result |
|---|---|
| `VoiceMessageInsert` and repository `insertVoiceMessage(...): AppResult<Message>` match freeze §2/OD-4; voice-only payload, stable identity, validation, error and 409 fetch/reconciliation covered by source and tests. |  |
| OD-3: same-key single-flight reservation held throughout upload/verification **and insert**, released on all terminal/error/cancellation paths; test blocks first insert and proves second send during insert ignored. |  |
| `MessageDraft.audio` removed; `MessageDraft` text-only; slice-1 `VoiceDomainTest` updated without deleting meaningful XOR/voice coverage; voice uses the frozen handoff. |  |
| Canonical C1 `isValidVoiceKey` enforces exactly one slash, UUID-parsable conversation and message segments and `.m4a`; positive/negative tests and dependent fixtures/call sites updated. |  |
| `toBubbleUi` maps voice data to the correct `ChatVoiceUi` (duration/waveform, outgoing and incoming) while text and status behavior remain correct; tests cover both. |  |
| Text path untouched in behavior: review baseline-to-completion diff, text retry guard, text send/409 path, and regression tests; no C3 queue/VM outcome integration slipped into C1. |  |
| Governance and evidence: inspect full completion delta for migration/bucket/RLS/upsert changes and no unapproved scope expansion; obtain exact-head CI run annotations, compile/test exit codes, ≥275 passing and zero failures/errors, and separate source, CI, live/scripted and device evidence. |  |

**Next action:** stop and wait for MD verdict/instructions; completion re-review only after publication and authorization.

## Stage-1 integration audit — Agent 01 C1-side slice (ALK-16 Part A)

**Scope:** read-only audit of publication merge `f4a5c67a2699bfecebd1ff67f150d97b1981161e` (parents `164e719ab815e548f9bc568a6f9d8904a6da4e85` + C1 `0332451ad5b05bac9fbcfcd764b17208bf5e0864`) followed by `1d72a1a32dfdd50686def37bd420804c2d830116` (parents `f4a5c67` + C2 `502fd8348897a8408cbe98ed31f76e7b596bbb56`). Tracker record `a333d6b2c9807bba6d730b345f5f6c804b87c1dc` follows the merge; findings below refer to `1d72a1a`, not later publication commits. This is a foundation integration audit, not a C1 completion review.

### Static source and diff evidence

| Check | Result / direct evidence |
|---|---|
| Progress tracker conflict | **PASS for the examined preservation:** `git diff --unified=0 164e719..1d72a1a -- docs/chat-build/phase-6-progress.md` shows one 60-line insertion and no deletions: all publication first-parent tracker text preserved. The C2-unique appended block relative to merge base `dfe61e81755673c0e7a50d0566b901bb657afc1b` occurs in the merged tracker exactly and in order (`phase-6-progress.md:177–234`). C2's older base tracker rows differ from updated first-parent rows; using the updated first-parent copy instead of duplicating stale historical state is supported by this diff. This establishes preservation of the complete unique C2 appended text, not that every semantic claim in the tracker is correct. Historical C2 statements remain historical, not present-day completion assertions. |
| Models | **PASS, presence only:** `app/src/main/java/com/arc/app/feature/chat/ChatModels.kt:54–55,92–95,127` retains C1 preview, C2 recording peaks and playback intent. |
| Thread VM | **PASS, presence only:** `app/src/main/java/com/arc/app/feature/chat/ChatThreadViewModel.kt:262–268` retains nullable-body text retry guard; `:144–150` retains C2 playback intent. **Limitation:** that intent is still in the `Unit` no-op group; no working playback is claimed. |
| Strings | **PASS:** `app/src/main/res/values/strings.xml:116,165–168` retains durationless voice label and all four permission strings. |
| Governance | **PASS for path diff, limited:** `git diff --name-status 164e719..1d72a1a` has no migration, RLS/policy, bucket configuration or upsert-named file; no database or server-state conclusion follows. A filename-only diff cannot prove absence of prohibited operations inside changed files; no live request trace was inspected. |

### Automated CI evidence (GitHub Actions annotations)

- Head gate [50682879784](https://github.com/AlkasimDus/First-repo/actions/runs/50682879784), job/check `156392237933`, checks out `1d72a1a32dfdd50686def37bd420804c2d830116`; annotations report `files=46 total=329 passed=329 failed=0 errors=0 skipped=0`, `compile=0 test=0`, and `test-rerun=0(was 1)`. Run/job conclusion is success. **Qualification:** there are multiple failure-level annotations from the initial failed test invocation (including exit code 1 and Gradle failure), not merely one stray annotation; the recorded rerun and final result are green. Initial failure is not erased and no cause has been independently established here.
- Pinned gate [50682879752](https://github.com/AlkasimDus/First-repo/actions/runs/50682879752), job/check `156392237162`, is triggered by the integration commit but its annotation verifies checkout of **`6df1452f0c7614ce8329b27e13cf5e0ed3550450`**, not `1d72a1a`; annotations report `files=36 total=275 passed=275 failed=0 errors=0 skipped=0`, `compile=0 test=0`. It is a baseline gate, not an integration-code test.
- No tests were run by this reviewer; counts are final annotation-reported aggregates, not individually re-executed tests.

### Live/scripted backend evidence

**NOT RUN:** no Supabase/Storage queries, network tests, live RLS checks or backend modifications.

### Physical-device evidence

**NOT RUN:** no device/emulator verification or functional playback/recording claim.

**Part A conclusion:** examined preservation checks pass with the CI rerun and governance limitations above. **Part B remains staged:** C1 branch still at `0332451` at this audit; no completion report or completion verdict is asserted. Await MD confirmation of publication before executing the existing delta checklist.
