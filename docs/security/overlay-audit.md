# Friend Match overlay — permission & privacy audit

**Date:** 2026-12-23 · **Branch:** `arena/4e5e1f03-first-repo` · **Contract:** `docs/contracts/friend-match.md` v1 §8 (freeze commit `2cccdf6`, cherry-picked `37d19e6`)
**Issue:** ARC-39 (task #24) — Agent 7 adversarial QA
**Method:** static source + manifest audit against the frozen contract. No overlay implementation exists yet (ARC-28/32/33 pending), so runtime lifecycle tests are blocked on implementation; this audit pins the current posture and the requirements the implementation must satisfy. Executable tripwires live in `app/src/test/java/com/arc/app/feature/friendmatch/ManifestPrivacyAuditTest.kt`.

> **FLAG_SECURE is not absolute.** It blocks screenshots/recents capture on
> standard Android paths, but rooted/compromised devices, external capture,
> and some OEM paths can bypass it. The contract (§8) says the same. Nothing
> in this audit claims screenshot-proofing.

## 1. Manifest audit (current state)

| Surface | Finding |
|---|---|
| `uses-permission` (complete set) | `RECORD_AUDIO`, `INTERNET`, `ACCESS_NETWORK_STATE` only |
| `SYSTEM_ALERT_WINDOW` | **Absent** — no overlay permission requested (correct today; required later, see §3) |
| AccessibilityService / `BIND_ACCESSIBILITY_SERVICE` | **Absent** — contract forbids needing one; must stay absent |
| MediaProjection | **Absent** — no screen capture anywhere; must stay absent (§10: no OCR/screen capture) |
| Foreground service | **Absent** — no `<service>` declared at all |
| `POST_NOTIFICATIONS` | **Absent** — needed later for push (ARC-21); tripwired |
| Deep-link intent-filters | **Absent** — contract §7 `arc://friend-match/…` links not yet registered |

Declared-permission changes are tripwired: `ManifestPrivacyAuditTest` fails if
the permission set deviates from the allowlist above, forcing a deliberate
audit update (this document) in the same change.

## 2. Window-flag audit

No overlay `WindowManager` windows, WebViews, or code-entry surfaces exist
today (source scan for `TYPE_APPLICATION_OVERLAY`, `FLAG_SECURE`,
`filterTouchesWhenObscured` is empty — tripwired in the same test class).
When ARC-32/33 land, the implementation **must**:

- Set `FLAG_SECURE` on the code-card/code-entry window (defense-in-depth
  against screenshots and recents thumbnails) — explicitly *not* treated as
  a guarantee (see residual risks).
- Set `filterTouchesWhenObscured = true` on sensitive overlay views
  (code entry, reveal/code-card actions) so touches obscured by untrusted
  windows are dropped (tapjacking resistance). The contract does not name
  this flag; recorded here as an audit requirement for ARC-32.
- Expose no overlay outside an authorized active session (contract §8):
  service start only from a user-initiated active-session flow; a push or
  remote event never starts the service or launches an Activity.

## 3. Permission lifecycle requirements (implementation-pending)

Contract §8 effective-enablement formula, to be enforced by ARC-28/33:

```
friend_match_overlay_enabled && !friend_match_overlay_kill_switch
  && SYSTEM_ALERT_WINDOW granted && active session
```

| Scenario | Required behavior | Status |
|---|---|---|
| Permission denied at onboarding | In-app fallback (`MANUAL` join method); no retry nag loop | **Blocked on implementation** |
| Permission revoked mid-session | Overlay hides immediately; secret strings cleared from memory; session continues via in-app fallback; no crash, no orphan window | **Blocked on implementation** |
| Permission restricted (OEM battery/apm restrictions) | Graceful degradation to fallback; safe state on unsupported OS versions | **Blocked on implementation** |
| Rapid foreground/background + repeated start/stop | Single overlay window instance (no duplicates); idempotent start/stop | **Blocked on implementation** |
| App/process restart | No overlay resurrects without a live authorized session; no secret restored from storage | **Blocked on implementation** |
| Notification permission denied | Push silently absent; in-app state remains correct (contract §3 suppression model) | **Blocked on implementation** |

## 4. Secret persistence audit

Contract §8: *hide/background clears secret strings from memory; reveal
auto-hides after 30 s; no secrets in saved state, Room, DataStore, clipboard
history intentionally, notification, or logs.*

Current storage surfaces in the app (none Friend-Match related — the feature
does not exist yet):

| Surface | What it holds today | FM-secret risk |
|---|---|---|
| SharedPreferences `arc-auth` (`SupabaseModule`) | Supabase auth session tokens (MODE_PRIVATE) | Pre-existing Arc posture; FM codes must never be added here |
| DataStore voice journals (`VoiceDraftStore`, `VoiceCleanupJournal`) | Chat voice draft metadata (file paths/ids) | None today; FM codes must never enter DataStore |
| `android.util.Log` call sites | 7 in chat feature code | None today; FM codes/passwords must never be logged (§3/§8) |
| `android:allowBackup="true"` (manifest) | Whole-app backup includes prefs/files | **Watch item:** overlay secrets must never reach backup-eligible
  storage; review backup rules with ARC-28 before overlay storage exists |

Source tripwires (`TYPE_APPLICATION_OVERLAY`/`MediaProjection`/
`AccessibilityService`/`FLAG_SECURE`/`filterTouchesWhenObscured` absent from
main sources) fail the build when these surfaces appear, forcing this audit
to be extended with runtime tests.

## 5. Residual platform risks (accepted, documented)

- **FLAG_SECURE bypass:** rooted devices, external HDMI/camera capture, and
  some OEM screenshot implementations can defeat it. Treat the code card as
  shoulder-surfable: 30 s auto-hide and explicit reveal only.
- **Accessibility capture by other apps:** a user's own accessibility service
  (or malware with that permission) can read overlay view hierarchies.
  Mitigation is minimization (short-lived secrets), not prevention.
- **Tapjacking:** obscured-touch filtering (§2) mitigates, but the overlay
  itself over a trusted app is inherently sensitive UI; keep destructive
  actions (end session, code correction) behind explicit in-overlay confirm.
- **Recents/screenshots of the host app:** FLAG_SECURE on the code surface
  covers thumbnails; other screens show no secrets by design (§3 DTOs).
- **Permission social engineering:** overlay onboarding must show the
  in-app fallback equally prominently; never dark-pattern the grant.

## 6. Acceptance mapping (ARC-39)

| Acceptance item | Evidence | Verdict |
|---|---|---|
| Denied/revoked/restricted permission behavior | §3 requirements; runtime **blocked on ARC-28/33** | Open (documented) |
| Notification denial | §3; blocked on ARC-21 | Open (documented) |
| Restart / rapid fg-bg / repeated start-stop | §3; blocked on ARC-33 | Open (documented) |
| No overlay outside authorized active session | §2 requirement + manifest has no service to start | Static ✓ / runtime blocked |
| No duplicate windows | §3; blocked on ARC-33 | Open (documented) |
| No secret persistence after hide/stop | §4 audit of current surfaces + contract §8 | Static ✓ / runtime blocked |
| No code in notifications/logs/screenshots | §4 + `PushRoutingContractTest`; FLAG_SECURE caveat §5 | Static ✓ (not absolute) |
| Fallback on unsupported devices/OS | §3; blocked on ARC-28 | Open (documented) |
| Tapjacking / untrusted-window edge cases | §2 requirements (`filterTouchesWhenObscured`) | Documented requirement |
| No AccessibilityService/MediaProjection | Manifest + source tripwires (CI-enforced) | **Verified (static)** |
| Residual risks documented; FLAG_SECURE not claimed absolute | This doc §5 | **Done** |
