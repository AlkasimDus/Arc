# Auth Interlude — Minimal Working Sign-In (2026-12-18)

**Status:** implemented · 233/233 tests green · APK `ead036df` delivered
**Approved via ask_user:** "Auth interlude — minimal working" (option chosen after the
first on-device smoke revealed the app had no authentication at all).

## Why

`docs/04` specifies SCR-01…06 (Splash → Onboarding → Sign Up → Log In → Verify Email →
Profile Setup), but none of that code existed — the app opened the tab shell directly and
ran **anonymously**. Chat is unusable without a signed-in user: with `auth.uid()` null,
`chat_inbox()` correctly returns zero rows, which is what the first device smoke showed
(empty inbox, no error). Even the `alice_dev`/`bob_dev` identities had empty passwords
and could never log in (docs/11 §P2).

## What is in (minimal scope)

| Piece | Notes |
|---|---|
| `AuthRepository` + `SupabaseAuthRepository` | auth-kt 3.9.0 (already installed in SupabaseModule): `signUpWith(Email)`, `signInWith(Email)`, `resendEmail(SIGNUP)`, `signOut` GLOBAL→**LOCAL fallback**, `sessionStatus` flow |
| `AuthError` model + `AuthValidation` | pure domain (6-char min = server parity); core `AppError` untouched |
| **AuthGate** (`ArcAuthGate` in MainActivity) | Initializing → Splash (brand + spinner, SCR-01 core) · Authenticated → shell · else → Log In/Sign Up flow. Stateless gate + seams = Robolectric-tested |
| Log In screen (SCR-04 minimal) | email + password, inline validation, banner mapping (credentials / unconfirmed / rate-limit / network) |
| Sign Up screen (SCR-03 minimal) | email + password + confirm + ToS; success → pending-confirmation step |
| Pending confirmation (SCR-05-lite) | **link flow**, not 6-digit OTP — per the approved decision to keep the default email template ("Skip for now", 2026-12-17). UI: body with email, *I've confirmed → continue* (attempts sign-in), *Open email app*, *Resend* (server caps at 2/hour) |
| Session persistence | `arc-auth` SharedPreferences (SettingsSessionManager) — restored on Splash automatically |
| Log out | Me tab → **Log out** button (`ProfileScreen`); gate flips back to Log In |
| Dev identities usable | `alice.dev@earna.test` / `[REDACTED-PASSWORD]` · `bob.dev@earna.test` / `[REDACTED-PASSWORD]` — passwords set + confirmed (2026-12-18) |

## What is OUT (follow-ups)

- **SCR-02 Onboarding pager** and **SCR-06 Profile setup** (username/avatar/platform/region) — the approved "accounts increment".
- **SCR-05 as 6-digit OTP boxes** — needs the custom email template (`{{ .Code }}`) which we agreed not to touch yet.
- **Forgot password** — recovery is a link to the site URL with no app deep-link handler yet; the Login screen intentionally omits the link rather than shipping a dead end.
- Full SCR-18/19 profile editing (placeholder + log out only).

## Verification

- Tests: **233/233** (34 classes) — +30 auth: `AuthDomainTest` 12, `LoginViewModelTest` 6,
  `SignUpViewModelTest` 9, `AuthGateTest` 3 (gate branches + live sign-out callback).
- `ArcShellTest` Me-tab assertion updated: "Sign in to Arc" → "Player profile" + "Log out"
  (the gate makes signed-out shells unreachable).
- APK gate: dex contains `AuthGateViewModel`, `LoginViewModel`, `SignUpViewModel`,
  `SupabaseAuthRepository` (and chat's classes) — copied to `/home/user/Arc-0.1.0-debug.apk`.

## Post-delivery fix — dev login HTTP 500 (2026-12-18, Phase 5 Step 1)

Symptom: password grant for `alice`/`bob` → `unexpected_failure` "Database error querying
schema", while an unknown email → clean `400 invalid_credentials` — i.e. the find-query was
fine; only **found** user rows failed (GoTrue scans them after the match). Root cause:
seed-inserted `auth.users` rows carried NULLs in columns GoTrue's scanner reads as
non-null Kotlin `String`/`time.Time` — `updated_at`, `recovery_token`,
`email_change_token_new`, `email_change` (plus NULL timestamps on the manually inserted
`auth.identities` rows). Fix applied **data-only — no schema, no policy changes**:

```sql
update auth.users set updated_at = coalesce(updated_at, created_at, now()) where updated_at is null;
update auth.users set recovery_token = coalesce(recovery_token, ''),
       email_change_token_new = coalesce(email_change_token_new, ''),
       email_change = coalesce(email_change, '')
 where recovery_token is null or email_change_token_new is null or email_change is null;
update auth.identities set created_at = coalesce(created_at, now()), updated_at = coalesce(updated_at, now())
 where created_at is null or updated_at is null;
```

Re-verified E2E (2026-12-18): alice + bob password grants → access tokens (830/827 chars);
`chat_inbox()` as alice returns the alice↔bob conversation under RLS; `messages` select →
`[]`. Device smoke below is valid again.

## Device smoke (two accounts, one phone)

1. Install `Arc-0.1.0-debug.apk` → Splash → Log in as `alice.dev@earna.test` / `[REDACTED-PASSWORD]`.
2. Chat tab → (inbox empty until a conversation exists) → Me → **Log out**.
3. Log in as `bob.dev@earna.test` / `[REDACTED-PASSWORD]` — or sign up with your own email and
   **click the confirmation link** in the email, then *I've confirmed → continue*.
4. Existing conversation (`alice↔bob`, seeded in Phase 2) should appear for both dev accounts
   once messages exist; send from one side → the other sees it after reopening the thread
   (reload-on-open, Phase 5 adds live push).
