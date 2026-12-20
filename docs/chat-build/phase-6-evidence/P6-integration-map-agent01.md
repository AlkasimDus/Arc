# Agent 01 — Phase 6 integration conflict map and regression prep

**FACT — static preparation, not integration or a merge verdict.** Compared C1 `0332451ad5b05bac9fbcfcd764b17208bf5e0864` and C2 `502fd8348897a8408cbe98ed31f76e7b596bbb56`, fetched read-only. Their merge base is `dfe61e81755673c0e7a50d0566b901bb657afc1b`. Contract: publication `b44791034cb2f13fb60b22346122bed8174e2846`, `docs/chat-build/phase-6-interface-freeze.md` §§1, 2, 4, 6–8 and `phase-6-activation-prompts.md:96–120`. No merge was attempted. These are specified foundation snapshots, not completed C1/C2 deliverables.

## 1. Static source / Git evidence — integration hotspots

**FACT:** `git diff --name-only <base> <side>` intersection has **7 paths changed on both sides**, of which **5 have different blobs** and 2 are identical. Shared changes are hotspots, not proof Git will report textual conflicts. Lines below are at the indicated side SHA; paths abbreviated relative to repository root.

| Both-side path | Observed difference / TODO resolution for MD |
|---|---|
| `.github/workflows/phase6-head-gate.yml` | Different add/add blobs: C2 `:33–42` adds its branch trigger and per-ref concurrency; C1 has publication trigger and global group. Retain authorized head-gate behavior, exact-head verification, `contents: read`, and intended triggers/concurrency; validate integration branch gate separately. |
| `app/src/main/java/com/arc/app/feature/chat/ChatModels.kt` | C1 `:48–55` adds inbox voice preview; C2 `:89–93,119–129` adds recorder peaks and playback intent. Preserve both; ensure existing text models remain compatible. |
| `app/src/main/java/com/arc/app/feature/chat/ChatThreadViewModel.kt` | C1 `:261–267` guards null body on text retry; C2 `:144–150` adds a playback intent to an existing no-op voice group. Preserve guard and integrate **completed** C2 wiring under freeze, not the current stub; preserve text send behavior. |
| `app/src/main/res/values/strings.xml` | C1 `:116` adds durationless voice label; C2 `:164–167` adds four permission strings. Retain all unique resources, resolve names without duplicates. |
| `docs/chat-build/phase-6-progress.md` | Both modify tracker from base; differing history/branch-local entries. MD reconciles without dropping either record or mistaking older C2 status for current state. |
| `docs/chat-build/phase-6-interface-freeze.md` | Both add identical blob `57ea39e43bd1a133a39a39dd3ea5f2542db16136`: preserve authoritative freeze, including §8; no content difference at these SHAs. |
| `docs/chat-build/phase-6-evidence/access-verification-agent05-maryam.md` | Identical blob `dbc891b263ee1e9f988b86c002ceb9efcbc37fe6`; preserve without duplicating or rewriting evidence. |

**FACT, not both-side changes:** C1 alone modifies `feature/chat/domain/ChatDomain.kt` and `feature/chat/data/ChatDataModule.kt`; C2 alone modifies `app/src/main/AndroidManifest.xml` (adds RECORD_AUDIO at `:4`) and `ChatThreadContentTest.kt`; C1 alone modifies `RealtimeChatSourceTest.kt` and `ChatDomainTest.kt`. No test file is changed by both relative to this base. Future completion deltas may introduce further overlaps. Freeze wins in any integration resolution; text path must remain intact (`phase-6-interface-freeze.md:118–128`).

## 2. Test union estimate — static, not a CI result

**FACT:** Kotlin test-path inventory via `git ls-tree -r --name-only <SHA> app/src/test`, filtered to `.kt`: base 36 files; C1 39, C2 43; shared 36; union **46**. The 36 shared files are exactly the Kotlin test files in the merge base, obtainable with that command. In addition:

- C1-only (`app/src/test/java/com/arc/app/feature/chat/`): `data/SupabaseMessageMappingTest.kt`, `data/VoiceSendFlowTest.kt`, `domain/VoiceDomainTest.kt`.
- C2-only (same prefix): `RecordingWaveformTest.kt`, `voice/AudioPlaybackControllerTest.kt`, `voice/MicrophonePermissionTest.kt`, `voice/MicrophoneSettingsIntentTest.kt`, `voice/RecorderControllerTest.kt`, `voice/VoiceDraftStoreTest.kt`, `voice/WaveformSamplerTest.kt`.
- **FACT:** a static scan of Kotlin `@Test` method identities `(path, method name)` gives base 275, C1 301 (26 additional), C2 303 (28 additional), overlap 275 and union **329**. Both side identity sets contain every base identity and no base test file disappears: no path/name test deletion or rename observed in these snapshots. This does not prove unchanged test bodies or detect all parameterized/generated tests; completion deltas require a fresh deletion/body review.
- **TODO estimate:** 275 + 26 + 28 = **329** if all named tests survive and execute exactly once after integration. This exceeds baseline ≥275 and branch floors ≥301/≥303, but is not a measured integrated run and is not a fixed guarantee. Check exact XML/annotations and zero deletion at integration.

## 3. Amendment A1 and integration seam — FACT vs TODO

- **FACT:** publication freeze `phase-6-interface-freeze.md:132–146` requires a C2 `VoiceKeyValidator` interface, injected into playback cache and draft-key use; C2 temporary `@Provides` carries the exact TEMP comment; MD later replaces binding with C1 canonical `isValidVoiceKey` and deletes the temporary duplicate. C1 snapshot `app/src/main/java/com/arc/app/feature/chat/domain/VoiceDomain.kt:68–75` has only structural validation, not the required strengthened UUID validation.
- **FACT:** `git grep -n -i -E 'VoiceKeyValidator|TEMP binding|isValidVoiceKey|voiceKey' 502fd83 -- app/src` returns no match. At C2 snapshot `app/src/main/java/com/arc/app/feature/chat/voice/VoiceDraftStore.kt:53–68` instead contains a private `canonicalUuid` helper used for account/conversation/message metadata; it is not the freeze-required temporary object-key binding. `voice/VoiceObjectReader.kt:3–5` exists, but no cache/coordinator or A1 binding location is evidenced in this snapshot.
- **TODO for completion/integration:** first obtain and inspect published C1/C2 completion SHAs. At **those** exact SHAs, locate the actual `VoiceKeyValidator` interface, its `@Provides` TEMP implementation and duplicate, playback-cache and draft call sites; the future filenames/lines cannot honestly be given yet. MD verifies C1 `domain/VoiceDomain.kt` canonical UUID validator, replaces C2 TEMP binding with adapter to it, deletes the temporary **object-key validator duplicate**, and checks final diff and tests. Do not blindly delete C2 `canonicalUuid`: account-ID validation and local path checks are distinct responsibilities. Bind `VoiceObjectReader` to the authenticated C1 gateway as required by freeze §4; no public URL. No A1 swap was performed.

## 4. Completion deltas required before integration — TODO, not verified

From publication `phase-6-activation-prompts.md:96–120` and freeze §§1–2, 4, 6, 8:

- **C1:** `VoiceMessageInsert`/`insertVoiceMessage`; OD-3 lock across upload and insert plus second-send-during-insert test; remove `MessageDraft.audio` while retaining `Message.audio`; canonical UUID key validator; `toBubbleUi` voice mapping. Preserve text path.
- **C2:** recorder sheet start/cancel/lock/send, timer, 60s stop and <1s discard; message ID at recording start, stable on retry; persisted account-scoped draft metadata and phases; singleton store and removal of ad-hoc logout construction; playback and peaks wiring; §4 playback cache/coordinator and seams; OD-8 cancel-before-marker, cancel-mid-drain, timeout and corrupt-journal tests; OD-5 null counters. Current C2 `ChatThreadViewModel.kt:144–150` is still a no-op for voice intents.
- **Gate:** require both completion reports, independent reviews and MD decision; C3 remains separately authorized. Recompute all changed-file intersections and test inventories using actual completion and integration bases.

## 5. Automated CI evidence — existing branch gates only

- [50629865935](https://github.com/AlkasimDus/First-repo/actions/runs/50629865935), check `156227244922`, annotation: `files=39 total=301 passed=301 failed=0 errors=0 skipped=0`, `compile=0 test=0`; checked out `40b391f0b282899cfa3e687adaa88bd87e319d90`. `git diff --name-only 40b391f..0332451` shows only documentation changes.
- [50650228461](https://github.com/AlkasimDus/First-repo/actions/runs/50650228461), check `156289892254`, annotation: `files=43 total=303 passed=303 failed=0 errors=0 skipped=0`, `compile=0 test=0`; checked out `502fd8348897a8408cbe98ed31f76e7b596bbb56`.
- No tests were run by this reviewer; neither gate proves integration. The static 329 estimate is not an annotation or a test result.

## 6. Live / scripted integration evidence

**NOT RUN.** No Supabase, network upload/download, realtime probe, account isolation or cross-branch integration execution performed; no claim about live RLS or bucket state.

## 7. Physical-device evidence

**NOT RUN.** No device or emulator checks performed; no recording, permission, playback or OEM claims.

## 8. Future integration regression checklist — results intentionally blank

| Check | Result |
|---|---|
| Record integration base, both completion SHAs and final integration SHA; recompute changed-file overlap, resolve freeze-first and retain text behavior. |  |
| Verify both completion deltas and A1 TEMP duplicate deletion/canonical binding; verify both seams and account isolation. |  |
| Full compile + unit suite at exact integration SHA; record CI annotation counts and test deletion/rename/body review against both sides, ≥275 and ≥301/≥303 floors. |  |
| Verify both established gates at intended SHA/semantics; cite run IDs and annotations separately (pinned baseline gate is not a substitute for head gate). |  |
| Inspect complete integration diff for unauthorized migration, bucket/RLS, upsert and scope changes; stop and report violations. |  |
| Record separate source, automated CI, live/scripted and physical-device evidence; leave unperformed categories explicitly unverified. |  |
