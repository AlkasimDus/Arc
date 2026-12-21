# ALK-24 — Agent 06 independent review: C2 post-validation delta at f74af15

- **Agent / task:** Agent 06 — ALK-24 (read-only review; no acceptance claim)
- **Date:** 2026-12-21
- **Issued targets:** validated C2 source `191b2e5c1d6b98312d9e5674a40d7cb2f8472dd0`; C2 branch `arena/eccb62ea-first-repo` at `f74af15cb4bcb3fba96b6a8489812e03f92de3bb`; PR #17 head `82664777105efb66b60a42018d27b77a00d47bd8` (context only)
- **Actually reviewed:** pushed trees at `191b2e5…`, `f74af15…`, and the advanced branch tip `31e38723d95296e6c06056e8e027b55f0eef811d`; GitHub runs re-fetched by me (below). Agent 05's separate working tree / uncommitted drafts were **not** inspected.

## 1. Headline finding — f74af15 is not a delta on top of the validated source

`191b2e5…` is **not** an ancestor of `f74af15…`. Merge-base: `502fd8348897a8408cbe98ed31f76e7b596bbb56`. The two are divergent C2 lines. Tree diff `191b2e5… → f74af15…`: **68 files, +186 / −5,936**, dominated by files present on the validated line and absent at `f74af15`:

- Main absent at f74af15: `domain/VoiceDomain.kt` (incl. canonical `isValidVoiceKey`), `data/VoiceSendFlow.kt`, `data/SupabaseVoiceStorage.kt`, `voice/VoiceApplicationScope.kt`, `voice/VoiceLifecycleCoordinator.kt`, `voice/VoicePlaybackCache.kt`, `voice/VoiceRecordingFinalizer.kt`.
- Tests absent at f74af15 (6 files): `SupabaseMessageMappingTest`, `VoiceSendFlowTest`, `VoiceDomainTest`, `VoiceLifecycleCoordinatorTest`, `VoicePlaybackCacheTest`, `VoiceRecordingFinalizerTest`. This reconciles the counts: validated 56 files / 378 tests vs f74af15 50 files / 326 tests.
- Also absent at f74af15: `app/google-services.json` (present on validated line) — integration must not drop it. `.github/workflows/phase6-head-gate.yml` differs by 2 insertions / 1 deletion between lines.

The 12 commits unique to the eccb line (not in PR head `8266477…`): `bef697f` validator seam · `e01ab9f` recorder stale-callback guard · `497eab0` cleanup marker journal · `9beb2f5` account-scoped draft cleanup · `05ac4e4` singleton engine/controller bindings · `cbcec31` writer admission + drain · `3bcb07d` admission stays closed · `76c68fe` media drain registry · `4371945` marker-before-drain ordering · `6e4a4dc` invalid admission fail-closed · `a5ead99` media registered through interrupted drain · `f74af15` temporary fail-closed handoff.

**Implication:** wholesale integration of `f74af15…` would *remove* validated C2 completion. Its unique value is the barrier/admission/registry/journal primitive suite plus the TEMP handoff seam — to be cherry-picked onto the validated tree, then re-reviewed at the integrated SHA (ALK-18).

## 2. Seam verification at f74af15 (statically traced)

- **Fail-closed handoff — verified as specified.** `VoiceDraftHandoff.kt`: `fun interface VoiceDraftHandoff { suspend fun offer(draft: VoiceDraftMetadata): Boolean }`; doc: "False means the persisted draft remains pending"; module binds `VoiceDraftHandoff { false }`. TEMP note at :17 references future C3 binding (comment only — the single "C3 symbol" grep hit in main source). No `.offer(` call site exists in `app/src/main` at f74af15, and `ENQUEUE_PENDING` has no setter in main source: refusal currently leaves the persisted draft untouched, exactly the fail-closed property ALK-22 required. `VoiceDraftHandoffTest` :9 `temporary handoff never claims to enqueue a draft`.
- **Draft store — verified.** Phases `FINALIZED, ENQUEUE_PENDING, OUTCOME_UNCERTAIN` (`VoiceDraftStore.kt:26`); identity guard :115 — a phase transition may not mutate stable ID, path, timestamps, duration or peaks ("Draft identity or content changed"); `save()` requires `valid(draft)`; `restore()` is fail-closed on legacy/corrupt metadata (removes entry, returns null, never follows the path). The key validator is injected into the store (:45, :48).
- **Key validator — seam present, TEMP binding differs from canonical.** `VoiceKeyValidatorModule.kt:16` binds a TEMP impl: two segments, `.m4a` suffix, UUID segments — but with `equals(..., ignoreCase = true)` UUID round-trip, i.e. it **accepts uppercase UUIDs that the validated canonical `isValidVoiceKey` (`VoiceDomain.kt`, absent at f74af15) rejects**. Module comment already states it is "replaced by C1 canonical at integration (freeze §8 Amendment A1)". `VoiceKeyValidatorTest` :12/:16 covers accept-canonical / reject-malformed. Finding: OD-1 enforcement on this line is seam-only; canonical binding still required at integration.
- **Capture limits — verified.** `MediaRecorderVoiceEngine.kt:27` `setMaxDuration(60_000)`; `RecorderController.kt:69` rejects `durationMs < 1_000 || > 60_000`; stale/duplicate-callback guard comments at :46 (state set before start) and :64 (prevents stale callbacks stopping a later capture) — the `e01ab9f` commit.
- **No voice message-ID allocation on this line:** `UUID.randomUUID` in main appears only in text paths (`SupabaseChatRepository.kt:172`, `ChatDomain.kt:95`); the validated line's capture allocation (`ChatThreadViewModel.kt:267-268`) has no counterpart here — consistent with finalizer/handoff not yet wired.
- **Text messaging untouched on this line:** `ChatThreadViewModel.kt` has only 2 voice references (:144 comment, :145 `ToggleVoicePlayback` intent branch); `sendCurrentDraft()` intact (:235); zero `insertVoiceMessage` in main. `ChatDomain.kt` maps `voice = null` (:297), `voiceDurationLabel = null` (:211) — no voice bubble mapping (same as validated line; C1 mapping remains the separate a3a3c83 item from ALK-22).

## 3. Tests and CI (annotations re-fetched by me)

- **`f74af15…` — run `50779067584`** ("Phase 6 head build & test gate", branch `arena/eccb62ea-first-repo`, headSha exactly `f74af15cb4bcb3fba96b6a8489812e03f92de3bb`, success): `files=50 total=326 passed=326 failed=0`, `compile=0 test=0`, recovery `test-rerun=0(was 1)` — first test attempt failed, rerun green (disclosed in annotations). Exact-SHA linkage to ALK-24 verified.
- **Barrier suite present at f74af15** (the line's OD-8-equivalent coverage): `VoiceLogoutBarrierTest` :17 marker-before-stop ordering, :38 cancel-during-marker, :56 cancel-mid-drain keeps marker + admission closed, :76 journal failure/timeout blocks cleanup, :89 invalid admission fail-closed — plus `VoiceWriterAdmissionTest`, `VoiceMediaRegistryTest`, `VoiceCleanupJournalTest`, `VoiceMediaModuleTest`. The validated line's `VoiceLifecycleCoordinatorTest` cases (ALK-22: :145/:192/:227) have **no counterpart at f74af15** because that component is absent on this line.
- Every eccb-line commit has a successful head-gate run (cbcec31 … 31e3872).

## 4. Branch advanced beyond f74af15 — reviewed separately

Current tip `31e38723d95296e6c06056e8e027b55f0eef811d` (= f74af15 + 3 commits):

- `a81c914` — checkpoint commit: f74af15 tree + exactly 3 files (+254): `VoiceLifecycleCoordinator.kt` draft, `VoiceLifecycleOrchestratorTest.kt` (85 lines then), `P6-C2-checkpoint-agent05.md`. The checkpoint doc itself (Agent 05) states the coordinator was then incomplete, unverified and deliberately unbound, with no local test pass (no JDK in that workspace).
- `dea2b88` — docs-only (checkpoint doc, +3/−2).
- `31e3872` "Finish voice lifecycle orchestrator over existing barrier pieces" — adds the finished Coordinator (sealed session states with generation-scoped `Open`, writer leases, barrier/cleanup/startup result types) and grows `VoiceLifecycleOrchestratorTest` to 7 tests (:11 startup→logout marker ordering, :28 raw-job admission + journal failure, :41 lease scope, :60 media-stop query without lock deadlock, :75 startup retry, :90 identity mismatch, :102 unreadable journal conservative block).
- **Run `50909928860`** @ `31e38723d95296e6c06056e8e027b55f0eef811d`, success: `files=51 total=333 passed=333 failed=0`, `compile=0 test=0`, recovery `test-rerun=0(was 1)` (first attempt failed, disclosed).
- **But still unbound:** at the tip, `VoiceLifecycleCoordinator` is referenced only by its own file — no DI binding, no auth/logout wiring. CI-green ≠ integrated.

## 5. Governance checks

- `supabase/` paths in `191b2e5…→f74af15…` delta: **0** — no migrations, bucket or RLS changes.
- Upsert scan: 23 hits for "upsert" in main+test at f74af15, **all** are the pre-existing local in-memory helper `upsertMessage` (`ChatDomain.kt:116`) and `ChatRealtimeEvent.MessageUpsert` — no Supabase `.upsert()` calls introduced.
- C3 excluded and verified absent: no definitions/calls of `RecordedVoiceDraft`, `enqueueVoiceDraft`, `ChatSendCommand`, `voiceSendStates` in main source (one TEMP comment reference only, §2).
- OD mapping (only where previously established): OD-1 seam-only/TEMP (§2); OD-3 `VoiceSendFlow` absent (C1 territory, unchanged by this review); OD-5 `ChatThreadContentTest` present (line-divergent version — body not re-verified here); OD-8 barrier suite verified (§3), lifecycle-coordinator cases absent until tip draft. Other ODs not separately re-derived in this delta review.

## 6. Limitations

Static tracing + GitHub Actions annotations only. No device, live-backend, or local-build evidence (no JDK/Android SDK in this sandbox); test bodies were verified by name/grep and cited ranges, not full reads. Agent 05's uncommitted working-tree drafts were not inspected — pushed trees only.

## 7. Result (no acceptance claim)

The post-validation gap from ALK-22 is **resolved as a lineage finding, not as an integration-ready delta**: `f74af15…` (and tip `31e3872…`) are a divergent, earlier-stage C2 line whose barrier primitives and fail-closed TEMP handoff seam verify cleanly in source + CI, but which lack the validated completion components. Required next steps sit with MD/ALK-18: cherry-pick the barrier suite onto the validated tree, bind the canonical OD-1 validator, bind the handoff to C3 under MD authorization, preserve `google-services.json`, and obtain a fresh review at the resulting integrated SHA. No integration-readiness or acceptance claim is made here.
