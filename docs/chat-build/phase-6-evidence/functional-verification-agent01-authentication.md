# Functional Verification — Area 01: Authentication, account & profile

**Audit:** Arc Phase 0–5 functional verification (pre-Phase 6) · **Date:** 2026-12-19
**Baseline:** `arena/7c78580b-first-repo` @ `e0c922044f1d83a460f359ce4769c44eb8ef3d0e` (PR #17 OPEN)
**Assigned area:** Agent 01 (Aisha) per audit team mapping.

> **Investigator transparency:** Agents 01–06 sessions were not activated for this audit and no
> self-published agent reports existed at audit time. Agent 07 (MD) performed this investigation
> directly as lead auditor. These are MD's own findings, not agent self-evidence.

**Evidence basis:** static inspection of source/tests at the baseline SHA · executed tests = GitHub
Actions run [`50588425736`](https://github.com/AlkasimDus/First-repo/actions/runs/50588425736)
(SUCCESS @ source commit `6df1452`): `./gradlew :app:compileDebugUnitTestKotlin` exit 0;
`./gradlew :app:testDebugUnitTest` → **275 passed / 0 failed / 0 errors / 0 skipped** (36 XML
files, whole suite). Local re-execution **BLOCKED** (no JDK in audit sandbox). No physical-device
evidence exists except the historical smoke recorded in `docs/12-auth-interlude.md`.

## 1. Session gate (SCR-01)

| Field | Finding |
|---|---|
| Source | `app/src/main/java/com/arc/app/feature/auth/AuthGate.kt`, `AuthGateViewModel.kt`, `MainActivity.kt` |
| Tests | `app/src/test/java/com/arc/app/feature/auth/AuthGateTest.kt` (3 tests) |
| Inspected | `when(status)` branches: Initializing → Splash; Authenticated → `ArcAuthGate`→shell; else → Login/SignUp flow; `ArcAuthGate` observes `repository.sessionStatus`; sign-out via repository |
| Actually tested | Robolectric: `initializingShowsSplashNotTheApp`, `notAuthenticatedShowsAuthFlow`, `authenticatedShowsShellAndSignOutCallbackIsLive` — branch routing + live sign-out callback wiring |
| Result | PASS (within run 50588425736) |
| Limitations | Robolectric only; live session restore/refresh against Supabase not exercised; no on-device evidence |
| **Status** | **PARTIALLY VERIFIED** (routing verified in Robolectric; live session behaviour unverified) |

## 2. Log In (SCR-04, minimal)

| Field | Finding |
|---|---|
| Source | `feature/auth/LoginScreen.kt` (209 L), `LoginViewModel` (in `feature/auth/`), `data/SupabaseAuthRepository.kt` (`signInWith(Email)`), `domain/AuthDomain.kt` |
| Tests | `LoginViewModelTest.kt` (6), `AuthDomainTest.kt` (12, shared) |
| Inspected | inline validation (blank/invalid email), trim-on-submit, banner mapping for invalid credentials / network failure, loading lifecycle, `toAuthError()` mapping (EmailExists, InvalidCredentials, RateLimited, Network, …) |
| Actually tested | fake-repository VM tests: validation blocks, success clears loading, error banners, typing clears banner; domain tests: EMPTY/BAD_EMAIL/SHORT_PASSWORD/MISMATCH/TOS rules incl. 6-char server-minimum parity |
| Result | PASS |
| Limitations | `SupabaseAuthRepository` itself has **no direct unit test** (thin wrapper); live password-grant path not executed in tests. **Forgot password: NOT IMPLEMENTED** — deliberately omitted (`docs/12` "ships a dead end" rationale); no reset deep-link handler |
| **Status** | **PARTIALLY VERIFIED** (client validation/flow verified; live sign-in unverified) |

## 3. Sign Up + email confirmation (SCR-03 / SCR-05-lite)

| Field | Finding |
|---|---|
| Source | `feature/auth/SignUpScreen.kt` (377 L), `SignUpViewModel`, `SupabaseAuthRepository` (`signUpWith(Email)`, `resendEmail(SIGNUP)`) |
| Tests | `SignUpViewModelTest.kt` (9), `AuthDomainTest.kt` (12) |
| Inspected | validation (email/short-password/mismatch/ToS), pending-confirmation step, existing-email banner, continue-before-confirm → EmailNotConfirmed, resend failure handling |
| Actually tested | 9 VM flows against fake repository + domain rules |
| Result | PASS |
| Limitations | Confirmation is the **default email LINK flow** (user decision 2026-12-17), not the spec'd 6-digit OTP (SCR-05 deferred, `docs/08` §4.1) — spec deviation documented, not a regression. Live `signUpWith`/`resendEmail` calls not executed in tests |
| **Status** | **PARTIALLY VERIFIED** (flows verified against fakes; live backend path unverified; spec deviation open) |

## 4. Session persistence & sign-out

| Field | Finding |
|---|---|
| Source | `core/data/SupabaseModule.kt` (explicit `SettingsSessionManager`/`SettingsCodeVerifierCache` on `arc-auth` SharedPreferences), `SupabaseAuthRepository.signOut()` GLOBAL→LOCAL fallback |
| Tests | none direct (covered indirectly by `AuthGateTest`, `SupabaseClientCreationTest` 2 tests) |
| Inspected | fallback logic: GLOBAL failure → LOCAL clear so gate never strands user; exception→`AuthError` mapping |
| Actually tested | nothing for the fallback path |
| Result | n/a — not executed |
| Limitations | No test for GLOBAL→LOCAL sign-out fallback or `toAuthError()` exhaustiveness; session persistence verified only historically (owner device: auth interlude smoke) |
| **Status** | **IMPLEMENTED, NOT FUNCTIONALLY VERIFIED** |

## 5. Profile (SCR-18/19), onboarding (SCR-02), profile setup (SCR-06)

| Field | Finding |
|---|---|
| Source | `feature/profile/ProfileScreen.kt` (48 L) — title + `ArcEmptyState` ("Your profile card arrives with the accounts increment") + **Log out** button |
| Tests | none (no ProfileScreen test file); sign-out path covered by `ArcShellTest.tappingMeOpensProfileTabWithLogout` + `AuthGateTest` |
| Inspected | entire file; strings `profile_title`/`profile_body` |
| Actually tested | only the log-out entry point (Robolectric shell test) |
| Result | PASS for log-out wiring |
| Limitations | No avatar/display-name/username/platform/region/bio/stats; no edit profile; no username availability check |
| **Status** | **NOT IMPLEMENTED** (profile content) / log-out entry **PARTIALLY VERIFIED** |

## 6. Backend dependencies & user journeys

- Backend: Supabase Auth (email+password, confirmation required, JWT 3600 s — config recorded in `docs/08` §1, applied live 2026-12-16); anon key only in APK (`BuildConfig.SUPABASE_ANON_KEY`, publishable by design).
- Journeys: cold start → Splash → session restore → shell; logout → gate flips to Log In; signup → pending-confirm → "I've confirmed" → sign-in; dev identities `alice.dev`/`bob.dev@earna.test` confirmed usable (historical: HTTP 500 fixed data-only, `docs/12`).
- Historical device evidence: **first on-device smoke** (pre-auth build) revealed the app ran anonymously with an empty inbox — a real defect found and later fixed by the auth interlude; APK `ead036df` delivered to owner. No systematic device sign-in/sign-up matrix exists.

## 7. Gaps / defects (area 01)

1. **No physical-device verification** of login/signup/session-restore (PRD §NFR requires real-device acceptance) — BLOCKED (no device in sandbox).
2. Forgot-password absent (documented intentional) vs SCR-04 spec.
3. SCR-05 OTP boxes deferred (link flow) — PO-accepted deviation.
4. SCR-02 onboarding, SCR-06 profile setup, SCR-19 edit profile — not implemented (accounts increment).
5. `SupabaseAuthRepository`/`toAuthError` uncovered by tests; sign-out fallback untested.
