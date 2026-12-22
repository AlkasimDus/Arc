# Arc Phase 0–5 — Functional Verification Audit (consolidated)

**Date:** 2026-12-19 · **Lead auditor:** Agent 07 (MD) · **Status:** DELIVERED — awaiting project-owner decision
**Baseline:** `arena/7c78580b-first-repo` @ `e0c922044f1d83a460f359ce4769c44eb8ef3d0e` · PR #17 **OPEN, NOT MERGED**
**Scope:** read-only verification audit of Phase 0–5 features before Phase 6 (voice messaging). No source, dependency, workflow, database, or Supabase changes were made; no Phase 6 work was started.

**Team mapping (per audit assignment):** 01 Aisha — authentication/account/profile · 02 Khadija — chat inbox/conversations/messaging · 03 Khalifa — chat architecture/DB/security/RLS · 04 Balkisu — tournaments/competitions · 05 Maryam — friendlies/match · 06 Aslam — home navigation/shared components/integration/stability.

> **Authorship transparency:** the Agents 01–06 sessions were **not activated** for this audit and no
> self-published agent reports existed at audit time. Agent 07 performed all six investigations
> directly as lead auditor and produced the six area reports under
> `docs/chat-build/phase-6-evidence/functional-verification-agent0X-*.md`. Those are MD's findings,
> **not** agent self-evidence. If the owner activates agents 01–06 independently, their reports can
> cross-check or supersede these.

---

## 1. Executive summary

Phase 0–5 delivered a Compose Android app (77 main source files) with **275 automated tests passing
in CI** (run [`50588425736`](https://github.com/AlkasimDus/First-repo/actions/runs/50588425736),
SUCCESS @ tested source commit `6df1452…`, compile exit 0, 275 passed / 0 failed / 0 errors /
0 skipped across 36 XML files), a **live-verified Supabase backend** (RLS deny/allow probes and chat
behaviour tests executed and recorded in `docs/08` / `docs/11`), and a chat text path that is by far
the most thoroughly engineered feature.

However:

- **Not a single feature has been functionally verified on a physical Android device** — the only
  device observation on record is the historical pre-auth smoke (`docs/12`), which found a defect
  (app ran anonymously) that was later fixed. The PRD itself requires acceptance "on a real Android
  device (not just emulator)" (`docs/03` §NFR).
- **Automated tests mostly exercise fakes/Robolectric**, not the live backend; live behaviour is
  covered only by recorded SQL-session probes (DB-side), never by the app itself in automation.
- Large parts of the documented spec are **placeholders**: Home dashboard (SCR-07), the entire
  friendlies increment (SCR-12…15), and profile content (SCR-18) are empty states; onboarding,
  profile setup/edit, notifications and settings screens do not exist.
- Tournaments and the Champion League run on **in-memory mock data by explicit product decision**
  (`mock_flip`, 2026-12-17) — demo-able in-app, but not live/persistent/shared.

Headline: **the chat text path + database security layer are strong and mostly verified (tests +
recorded live SQL); most other features are implemented-but-unverified or not implemented at all;
device verification is entirely outstanding.**

## 2. Feature-by-feature verification matrix

Statuses: `VERIFIED` · `PARTIALLY VERIFIED` · `IMPLEMENTED, NOT FUNCTIONALLY VERIFIED` · `NOT IMPLEMENTED` · `BLOCKED`.

| # | Feature (spec ref) | Source | Tests (count) | Executed result | Status |
|---|---|---|---|---|---|
| 1 | Session gate / splash (SCR-01) | `AuthGate.kt`, `AuthGateViewModel.kt` | AuthGateTest (3) | CI PASS (Robolectric) | PARTIALLY VERIFIED |
| 2 | Log In (SCR-04 minimal) | `LoginScreen.kt`, VM, `SupabaseAuthRepository` | LoginViewModelTest (6) + AuthDomainTest (12) | CI PASS | PARTIALLY VERIFIED (live path untested) |
| 3 | Sign Up + link confirmation (SCR-03/05-lite) | `SignUpScreen.kt`, VM | SignUpViewModelTest (9) | CI PASS | PARTIALLY VERIFIED (live path untested; OTP deferred vs spec) |
| 4 | Forgot password (SCR-04) | — | — | — | **NOT IMPLEMENTED** (documented intentional, `docs/12`) |
| 5 | Onboarding (SCR-02), Profile setup (SCR-06), Edit profile (SCR-19) | — | — | — | **NOT IMPLEMENTED** |
| 6 | Profile screen (SCR-18) | `ProfileScreen.kt` (48 L, placeholder + log out) | ArcShellTest/ AuthGateTest cover log-out | CI PASS (log-out only) | **NOT IMPLEMENTED** (content) |
| 7 | Chat inbox (SCR-16/22) | `ChatScreen/InboxViewModel/InboxContent`, `chat_inbox` RPC | InboxVM (9) + InboxContent (6) | CI PASS | PARTIALLY VERIFIED |
| 8 | Chat thread text path (SCR-17) | `ChatThread*` (601+714 L), `SupabaseChatRepository` | ThreadVM (36) + Content (14) + Domain (16) + Merge (8) + Projection (4) + Dialogs (3) | CI PASS | PARTIALLY VERIFIED (fakes; strongest surface in app) |
| 9 | Long-press menu / dialogs (SCR-24/25) | `ChatDialogs.kt`, thread VM | DialogsTest (3) + VM tests | CI PASS | PARTIALLY VERIFIED |
| 10 | Voice message **UI** (SCR-23 UI row) | voice bubble, mic FAB, recording strip | Content tests (4 voice-related) | CI PASS | VERIFIED (render-only) |
| 11 | Voice recorder/playback (SCR-23 logic) | — (no RECORD_AUDIO in manifest) | — | — | **NOT IMPLEMENTED** — Phase 6 scope |
| 12 | Realtime sync/recovery (Phase 5) | `RealtimeChatSource.kt` | RealtimeSourceTest (7) + ThreadVM realtime tests | CI PASS (fakes) | PARTIALLY VERIFIED (no two-client live run) |
| 13 | DB schema + RLS + functions (docs/07/08) | migrations live (001–004 not in repo; 005 in repo) | recorded SQL probes P1–P7, N1–N7 | recorded PASS/DENIED (executed 2026-12-16) | **VERIFIED** (recorded executed evidence) |
| 14 | Chat DB D1–D8 + behaviour (docs/11) | `005_chat_v1.sql` | recorded Test A/B | recorded PASS (executed 2026-12-18) | **VERIFIED** (recorded executed evidence) |
| 15 | Tournament list/detail/bracket (SCR-08/10/11) | `feature/tournaments/*` (**mock-backed in prod**) | 9+7+10+8+8+6 VM/content + MockRepo (17) + generators (21) | CI PASS | PARTIALLY VERIFIED (UI) / **IMPLEMENTED, NOT FUNCTIONALLY VERIFIED vs live backend** (data) |
| 16 | Bracket engine (winner advance, guards) | `BracketGenerator/Reducer.kt` | Generator (9) + Reducer (12) | CI PASS | **VERIFIED** (pure-function scope) |
| 17 | Arc Champion League (SCR-09) | `feature/championleague/*` (**in-memory mock, spec'd V1**) | 5+7+3+4+4 | CI PASS | PARTIALLY VERIFIED (spec-conformant mock) |
| 18 | Home dashboard (SCR-07) | `HomeScreen.kt` (32 L placeholder) | — | — | **NOT IMPLEMENTED** |
| 19 | Friendlies board (SCR-12) | `FriendliesScreen.kt` (32 L placeholder) | ArcShellTest (tab renders empty state) | CI PASS (placeholder) | **NOT IMPLEMENTED** |
| 20 | Create friendly / match room / challenge (SCR-13/14/15) | — | — | — | **NOT IMPLEMENTED** |
| 21 | Friendlies **backend** (FR-FR lifecycle) | live Supabase (not in repo) | recorded SQL P3/P4 | recorded PASS (lifecycle + dispute) | **VERIFIED** (DB-level only; unreachable from app) |
| 22 | Navigation shell, 5 tabs (docs/04 §1) | `ArcAppShell.kt`, `MainActivity.kt` | ArcNavigationTest (5) + ArcShellTest (5) | CI PASS | PARTIALLY VERIFIED |
| 23 | Design tokens / contrast / empty states | `core/designsystem/*` | Tokens (4) + Contrast (4) + ThemeColors (5) + EmptyState (2) | CI PASS | **VERIFIED** (deterministic scope) |
| 24 | Error mapping (AppError) | `core/domain/AppError.kt` | AppErrorTest (3) | CI PASS | **VERIFIED** (pure scope) |
| 25 | Notifications (SCR-20), Settings (SCR-21) | — | — | — | **NOT IMPLEMENTED** |
| 26 | FCM push | — | — | — | NOT IMPLEMENTED (explicitly out of Phases 0–5) |
| 27 | Any feature on physical device | — | — | only historical pre-auth smoke (`docs/12`) | **BLOCKED** — no device evidence |

## 3. Automated test coverage findings

- **Suite:** 275 tests / 36 classes, **all passing** in GitHub Actions run 50588425736 (Temurin JDK 21, Gradle 9.9.4, AGP 9.5.3, Kotlin 2.4.21, SDK 37.2). Documented baseline was 142/23 — suite has nearly doubled. Commands: `./gradlew :app:compileDebugUnitTestKotlin` (exit 0, first attempt) then `./gradlew :app:testDebugUnitTest`.
- **Execution this audit:** local re-execution **BLOCKED** — no JDK (`java: not found`, `JAVA_HOME` unset) and artifact hosts unreachable in this sandbox; CI run is the sole executed-test evidence (re-confirmed SUCCESS during this audit).
- **Split:** 16 Robolectric classes (UI/state) + 20 plain JUnit (pure domain/data). Voice-adjacent UI states, dialogs, inbox/thread states, shell navigation are covered; **design-system contrast/tokens** verified by computation.
- **Strengths:** chat thread (36 VM tests incl. realtime recovery/backfill/dedup/ordering), bracket engine (exhaustive guards + full simulations), auth validation rules, inbox filtering.
- **Coverage gaps (no tests at all):** `ProfileScreen`, `HomeScreen`, `FriendliesScreen`, `SupabaseAuthRepository` (incl. sign-out GLOBAL→LOCAL fallback), `SupabaseChatRepository` live calls (only projection parsing), release/R8 build, navigation of nested routes (thread/bracket deep back-stack).
- **Fidelity gap:** most VM tests use fake repositories/event sources — they verify client logic, **not** client↔Supabase behaviour. The workflow contains no secrets (charter §8), so no credentialed integration test can run in CI by design.

## 4. Backend and security findings

- **Supabase project** `eArena` (anon-key-only client in APK; service-role never in process — `SupabaseModule` KDoc; publishable anon key is the only credential shipped).
- **Applied live (recorded in `docs/08`):** 13 tables, RLS on **all 13** + **27 policies**, storage policies, 5 triggers, 7 client RPCs (internal helpers revoked), realtime publication (6 tables), auth config (email+password, confirmation required, JWT 3600 s, refresh rotation). **All positive P1–P7 PASSED; all negative N1–N7 DENIED** — including cross-user profile insert, notification tampering, non-creator tournament start, and **send-after-block** (dual RLS + security-definer trigger).
- **Chat deltas (005, in repo):** voice columns + exclusive payload CHECKs (1–1000 body / 1000–60000 ms audio), read markers, `notifications_private` default hidden, **≤30 msgs/60 s server rate limit**, `mark_conversation_read`, `chat_inbox()` (blocked pairs excluded), private `chat-audio` bucket with member-read/owner-write. **D1–D8 structure + behaviour verified live (`docs/11`, PASS)** incl. rate-limit firing and read-marker side isolation.
- **Evidence-location caveat:** foundation migrations `001–004` are **not in the repo** (applied via SQL editor) — reproducibility relies on docs/07+08, not versioned SQL.
- **App↔backend security path:** RLS enforced server-side; client maps rate-limit/credential/network errors to UX (tested); no secrets in `.github/workflows` (verified earlier); git history clean of credentials (docs/12 sweep).
- **Observations:** `android:allowBackup="true"` with sessions in SharedPreferences (backup exposure — see defect D7); dev-account passwords remain in shared archives pending owner-side rotation (tracked, PENDING OWNER ACTION).

## 5. Functional verification gaps

1. **Zero physical-device verification** of auth, chat, tournaments, navigation, or stability (PRD requires real-device acceptance).
2. **No executed two-account end-to-end messaging run** — `phase-4.md` gate ("two-account manual smoke") and `phase-5.md` manual checklist (two devices, background→foreground, airplane mode, rapid-fire) have **no recorded results** in the repo.
3. **No live app↔Supabase integration test** anywhere (CI is credential-free by charter; SQL probes cover DB only).
4. **Mock-backed features presented without in-app labelling risk:** tournaments + Champion League use seeded demo data (`mock_flip` / spec'd mock V1) — cross-user journeys cannot be exercised.
5. **Friendlies backend verified but unreachable** — no app path to FR-FR-01..05.
6. **Placeholders vs spec:** SCR-07 home, SCR-12 board, SCR-18 profile content, SCR-02/06/19/20/21 absent.
7. **Release build (R8/minify) never executed** (Phase 10 scope) — shrink/obfuscation risk untested.
8. **Accessibility claim** (docs/04 §5 "verified at Stage 10") has only partial automated evidence (labels/contrast), no TalkBack run recorded.

## 6. Physical-device testing requirements

No device evidence exists beyond one historical smoke; **none was fabricated for this audit.**

| Item | Required device/environment | Procedure |
|---|---|---|
| Baseline smoke | Owner's Android phone, **API ≥ 24** (minSdk 24; targetSdk 36), sideloaded debug APK `com.arc.app` 0.1.0 (build from `e0c9220`) | Install → cold start → Splash → sign up (link confirm) → sign in → kill/relaunch (session restore) → log out |
| Two-account chat matrix | **Two devices or device + second device/emulator**, two confirmed accounts, live Supabase | A↔B: inbox load, send/receive, unread badge, read ticks, typing, block/report, background→foreground refresh, airplane-mode toggle + resend, rapid-fire sends (phase-5 checklist verbatim) |
| Tournaments demo | one device | list→detail→join→start (organizer)→bracket report→champion; note mock-data expectations |
| Navigation/stability | one device | all 5 tabs + thread/bracket back-stack, rotation, process death (recents kill), offline banner |
| Accessibility | one device with TalkBack | empty states, tabs, thread labels |
| Voice (Phase 6 gate) | one device **API ≥ 24** with microphone | RECORD_AUDIO rationale/deny/allow, 60 s auto-stop, <1 s discard, playback with/without headset — Phase 6 scope, listed here as the upcoming requirement |

Sandbox constraints: no emulator/KVM, no JDK locally — device runs must happen on owner hardware
(`docs/02` hybrid strategy: workspace builds + owner device / Termux sideload).

## 7. Prioritized defect list

| ID | Sev | Defect | Evidence |
|---|---|---|---|
| D1 | **High** | No physical-device verification of any feature (PRD NFR unmet) | only `docs/12` historical smoke |
| D2 | **High** | Production tournament/Champion-League data is mock — no live, shared, persistent competition data; `SupabaseTournamentRepository` compiled but unbound | `TournamentDataModule.kt` KDoc (mock_flip), `ChampionLeagueRepository.kt` KDoc |
| D3 | **High** | Friendlies increment (SCR-12…15) not implemented although its backend is live-verified — largest spec gap | `FriendliesScreen.kt` (32 L) vs `docs/08` P3/P4 |
| D4 | **Med** | Home dashboard + profile content are placeholders (start destination and Me tab are empty states) | `HomeScreen.kt`, `ProfileScreen.kt`, strings `profile_body` |
| D5 | **Med** | Phase-4/5 gate reports + manual checklists (two-account, airplane mode) never recorded | `phase-4.md`/`phase-5.md` gates, no results in repo |
| D6 | **Med** | No live app↔backend integration test; realtime typing/read-receipt verified only via fakes | test inventory; credential-free workflow by charter |
| D7 | **Low** | `allowBackup=true` + session in SharedPreferences → session tokens included in device backups | `AndroidManifest.xml`, `SupabaseModule.kt` |
| D8 | **Low** | Release/R8 build never executed (shrink risk) | `build.gradle.kts`, `phase-10.md` |
| D9 | **Low** | Forgot-password absent; SCR-05 link-flow ≠ 6-digit OTP spec (both PO-documented) | `docs/12`, `docs/08` §4.1 |
| D10 | **Info** | Placeholder CTA copy ("Post a match request…") has no action behind it (dead-end) | `FriendliesScreen.kt` |
| D11 | **Info** | No crash/ANR telemetry — device stability regressions undetectable | no tooling in manifest/deps |

## 8. Recommended remediation sequence (for owner approval — not started)

1. **Device baseline run (D1, D5):** build APK from `e0c9220`, execute §6 smoke + two-account chat matrix, record results in a new evidence report — cheapest step that converts the largest PARTIALLY-VERIFIED set into VERIFIED (or exposes real defects).
2. **Label demo data in-app (D2):** until admin-phase flip, show a "demo data" indicator on tournaments/Champion League; schedule the live-binding flip (already spec'd) — no code this audit.
3. **Decide friendlies/home/profile increments (D3, D4):** implement next increment or formally descope in docs/04 — owner decision.
4. **Record phase-4/5 gate reports retroactively (D5)** from the device run.
5. **Integration strategy (D6):** keep CI credential-free; use owner-run scripted two-account matrix (phase-9 suite) as the live-path test vehicle.
6. **Harden (D7, D8):** consider `allowBackup=false` or encrypted session storage; execute release build in Phase 10.
7. **Defer D9/D10/D11** to their spec'd increments (auth recovery, friendlies UI, telemetry).

## 9. Final readiness assessment for Phase 6

**CONDITIONALLY READY to begin Phase 6 — subject to explicit owner approval (not granted by this report).**

Rationale:
- **In place:** chat text path (client) with 275/275 green tests; live chat DB with recorded executed verification (D1–D8 ready for voice: `audio_url`/`audio_duration_ms`/`audio_peaks` columns, exclusive-payload CHECKs, 1000–60000 ms duration rule, rate limit, private `chat-audio` bucket + member-read/owner-write policies); voice **UI scaffolding** (voice bubble, mic FAB, recording strip) render-tested; realtime recovery machinery tested.
- **Missing before voice can be called working:** recorder engine + `RECORD_AUDIO` permission flow, playback with audio-focus handling (all Phase 6 scope per `docs/04` SCR-23), and — critically — **device execution**, since every Phase 6 acceptance path (record, play, background, headset) is inherently on-device. Phase 6's plan must therefore embed the §6 device checklist pattern; **no Phase 0–5 feature may be described as device-verified today**, and this report does not do so.
- **Explicit non-claims:** compilation + unit tests passing ≠ functional/e2e/physical-device verification; DB SQL probes ≠ app-path verification; mock-backed screens ≠ live features.

**Stop point:** consolidated audit delivered; six area reports published under
`docs/chat-build/phase-6-evidence/`. No remediation, no Phase 6 implementation, no PR merge —
awaiting the project owner's decision.
