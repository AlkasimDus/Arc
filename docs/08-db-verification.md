# Stage 8 Report — Database Implementation & Verification

**Date:** 2026-12-16 · **Backend:** Supabase `eArena` (`krqhbunzsyzooghthhwt`)
**Plan:** `07-database.md` (approved) → **applied & verified**

---

## 1. What Was Applied

| Migration | Content | Status |
|-----------|---------|--------|
| `001_init_schema` | 13 tables, checks, FKs (cascade → `auth.users`), indexes | ✅ applied |
| `002_rls` | RLS enabled on **all 13 tables** + 27 policies + storage policies + notification column grant | ✅ applied |
| `003_functions` | 5 triggers, 7 client RPCs, 2 internal helpers, grants, `avatars` bucket, realtime publication (6 tables) | ✅ applied |
| `004_seed_dev` | 2 disposable test identities (`alice_dev`, `bob_dev`) — never usable for login | ✅ applied |
| Auth config | email+password, confirmation required, JWT 3600 s, refresh rotation, rate limits | ✅ applied |

## 2. Test Results — ALL EXECUTED, REAL RESULTS

### Positive tests (must succeed)

| # | Test | Result |
|---|------|--------|
| P1 | Self profile update, own tournament create, join open tournament, send message, mark notification read (as `alice`) | ✅ PASS — all succeeded |
| P2 | Client direct `UPDATE matches` as non-owner | ✅ PASS — **0 rows affected** (stayed `ready`; no UPDATE policy) |
| P3 | Friendly lifecycle: challenge → accept → both report agree → `completed/requester_wins` | ✅ PASS |
| P4 | Friendly mismatch: reports `opponent_wins` vs `requester_wins` → `disputed` | ✅ PASS |
| P5 | `start_tournament` with valid bracket (n=2) → status `started`, match `ready` | ✅ PASS |
| P6 | `report_match_result` (3–1, valid winner) → match `completed`, winner set, tournament auto-`finished` | ✅ PASS |
| P7 | Notification routing: accept-responses → requester only; results → both players; invites (direct challenge) → target; all counts verified exactly | ✅ PASS (8/8 notifications accounted) |

### Negative tests (must be DENIED — every one was)

| # | Attack / misuse attempt | Actual error returned | Result |
|---|------------------------|----------------------|--------|
| N1 | Insert profile for **another** user id | `42501 … violates row-level security` | ✅ DENIED |
| N2 | Client-insert own notification | `42501 … violates row-level security` | ✅ DENIED |
| N3 | Tamper with notification `title` (only `read_at` granted) | `42501 permission denied for table notifications` | ✅ DENIED |
| N4 | Submit structurally invalid bracket (2 matches for n=2) | `invalid_bracket: expected 1 matches` | ✅ REJECTED |
| N5 | Non-creator starts someone else's tournament | `not_tournament_creator` | ✅ DENIED |
| N6 | Message after being blocked (RLS passes → **trigger** catches) | `blocked_between_users` | ✅ BLOCKED |
| N7 | Direct client update of `matches` | 0 rows (P2) | ✅ NO-OP |

### Structural checks

`0` unsecured public tables · `6` tables in realtime publication · `avatars` bucket present · `7` RPCs granted to `authenticated` only (internal helpers revoked from clients) · **post-test cleanup verified:** 0 test rows remain, 2 seed profiles kept.

## 3. Decisions Taken During Implementation (within approved plan)

1. **Notification for direct challenges** delivered by `AFTER INSERT` trigger (server-side) since clients may never insert notifications — consistent with §4 of the plan.
2. **Block enforcement** implemented as BOTH RLS subquery (primary path) and `BEFORE INSERT` security-definer trigger (catches the case where the *blocker* isn't the sender — test N6 proves the trigger works).
3. **Bye propagation** handled entirely inside `start_tournament` (SQL loops until stable) — Kotlin engine only needs to seat round 0; SQL validates and completes byes.
4. **Report permission** = tournament creator **OR** slot player (reconciles PRD FR-TO-04 "organizer reports" with plan §3 "participant reports").

## 4. Known Limitations / Open Items

| # | Item | Impact | When |
|---|------|--------|------|
| 1 | **Email template is link-based** (`{{ .ConfirmationURL }}`), SCR-05 wants a 6-digit `{{ .Code }}` — **PO decision 2026-12-17: skip for now**, spec frozen below (§4.1) | Auth screen build must apply §4.1 first (or handle link confirmation); connector cannot write templates (no tool; schema blocks `mailer_templates_*`; minted secret keys are redacted on read) | Deferred — apply at auth screen build (SCR-05) |

### 4.1 SCR-05 OTP template — deferred spec (PO skip 2026-12-17)

**Live state re-verified 2026-12-17:** `mailer_autoconfirm=false` ✓ (code flow required) · `mailer_otp_length=8` · `mailer_otp_exp=3600` · `rate_limit_email_sent=2` · confirmation template = link-based, no `{{ .Code }}`.

**Target values (apply all three together):**
- Subject `mailer_subjects_confirmation`: `Your Arc verification code`
- Body `mailer_templates_confirmation_content`:
  ```html
  <h2>Confirm your email address</h2>
  <p>Your Arc verification code:</p>
  <p style="font-size:32px;letter-spacing:8px;font-weight:bold;">{{ .Code }}</p>
  <p>Enter it in the app to finish signing up. The code expires in 1 hour.</p>
  <p>If you didn't request this, you can safely ignore this email.</p>
  ```
- `mailer_otp_length`: `6` (SCR-05 = six OTP boxes)

**Apply paths (either):**
1. Dashboard → Authentication → Emails → *Confirm signup* → paste subject/body; Authentication → Providers → Email → OTP length `6`.
2. Management API with an access token (`sbp_…`, dashboard → Account → Access Tokens): `PATCH https://api.supabase.com/v1/projects/krqhbunzsyzooghthhwt/config/auth` body `{ "mailer_subjects_confirmation": …, "mailer_templates_confirmation_content": …, "mailer_otp_length": 6 }`.

**Verify:** connector `get_auth_config` → `mailer_templates_custom_contents.MAILER_TEMPLATES_CONFIRMATION_CONTENT` flips `false → true` and content contains `{{ .Code }}`.
| 2 | Test identities `alice_dev`/`bob_dev` exist with empty passwords | Safe (cannot log in), removable any time | Optional cleanup |
| 3 | Free plan = no PITR backups | V1 data is low-criticality (no payments) — accepted | Revisit post-V1 |
| 4 | `security_refresh_token_rotation_enabled` echoed `null` but `refresh_token_rotation_enabled: true` confirmed | Rotation is on; no action | — |

## 5. Files / Artifacts

- DB: 4 migrations + auth config on `eArena` (live)
- Docs: `07-database.md` (plan) → this report
- No app code yet (next)
