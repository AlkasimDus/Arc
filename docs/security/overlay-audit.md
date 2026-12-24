# Friend Match overlay — permission & privacy audit

**Date:** 2026-12-23 · **Branch:** `arena/4e5e1f03-first-repo` · **Contract:** `docs/contracts/friend-match.md` v1 §8 (freeze commit `2cccdf6`, cherry-picked `37d19e6`)
**Issue:** ARC-39 (task #24) — Agent 7 adversarial QA
**Method:** static source + manifest audit against the frozen contract. Executable tripwires live in `app/src/test/java/com/arc/app/feature/friendmatch/ManifestPrivacyAuditTest.kt`.
**Updated 2026-12-23 (ARC-33):** the overlay window and its foreground service now exist. Runtime behavior is tested on the JVM in `feature/friendmatch/service/` (Robolectric, SDK 34; the window flags also on 36). "Tested (JVM)" below means exactly that; nothing here has run on a device yet.
**Updated 2026-12-24 (ARC-45):** re-audited after the overlay UI was restyled to `docs/design/ui.md` §5.6 and §6 and connected to the session. Window flags and secret rules are unchanged; §2, §3 and §4 cover what is new: the size cap, the stored position, text entry, the clipboard and the last minute after a match.

> **FLAG_SECURE is not absolute.** It blocks screenshots/recents capture on
> standard Android paths, but rooted/compromised devices, external capture,
> and some OEM paths can bypass it. The contract (§8) says the same. Nothing
> in this audit claims screenshot-proofing.

## 1. Manifest audit (current state)

| Surface | Finding |
|---|---|
| `uses-permission` (complete set) | `RECORD_AUDIO`, `INTERNET`, `ACCESS_NETWORK_STATE`, `SYSTEM_ALERT_WINDOW`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `POST_NOTIFICATIONS` |
| `SYSTEM_ALERT_WINDOW` | Declared for the match overlay. The user grants it in system settings; the overlay stays off by remote config until then and after (§3) |
| AccessibilityService / `BIND_ACCESSIBILITY_SERVICE` | **Absent** — contract forbids needing one; must stay absent |
| MediaProjection | **Absent** — no screen capture anywhere; must stay absent (§10: no OCR/screen capture) |
| Foreground service | One: `MatchOverlayService`, `exported="false"`, no intent filter, type `specialUse` with a declared subtype, `START_NOT_STICKY` |
| `POST_NOTIFICATIONS` | Declared for the overlay's ongoing notification. If it is denied, the service still works and Android lists it in its task manager |
| Package visibility (`<queries>`) | Launcher activities. This is **broader than one package**: Arc can see which launchable apps are installed. It only looks up the configured game id. The id is unverified (contract §9), so it cannot be named; once verified, replace the entry with one `<package>`. `QUERY_ALL_PACKAGES` stays out |
| Deep-link intent-filters | **Absent** — contract §7 `arc://friend-match/…` links not yet registered |

Declared-permission changes are tripwired: `ManifestPrivacyAuditTest` fails if
the permission set deviates from the allowlist above, forcing a deliberate
audit update (this document) in the same change.

## 2. Window-flag audit

There is one overlay window, in `service/OverlayWindow.kt`. The tripwires fail
if another file uses these APIs. It must keep all of the following, and
`OverlayWindowTest` checks them:

- `TYPE_APPLICATION_OVERLAY` with `FLAG_NOT_TOUCH_MODAL`, so touches outside it
  reach the game. The size is capped at 340 dp (less on narrow phones, which keep
  32 dp free) by 72 % of the screen height, or 60 % in landscape.
- `FLAG_SECURE` (defense-in-depth against screenshots and recents thumbnails),
  explicitly *not* treated as a guarantee (see residual risks).
- `filterTouchesWhenObscured = true` on the root view, which covers every
  control inside it (tapjacking resistance).
- `FLAG_NOT_FOCUSABLE`, except while a text field is open or, for at most a
  second, while *Paste* reads the clipboard. Folding the panel gives focus up.
- No second window. Dialogs, popups and dropdown menus each open a window of
  their own without these flags, so the menu and both confirmations are drawn
  inside the panel (tripwired in `ManifestPrivacyAuditTest`).
- No overlay outside an authorized active session (contract §8). The service
  starts only through `OverlayServiceStarter`, which needs Arc in the
  foreground and an open session. No file in `data/` or `domain/` may refer to
  the starter, the service or the game launcher (tripwired), so a push or a
  realtime event has no path to them.

### Text input

The keyboard and the clipboard both need window focus, which the overlay
normally refuses. `OverlayControls.setTextInputActive(true)` grants it while a
field is open. Keyboards over an overlay behave differently between vendors and
this has not been checked on devices. **Fallback:** the host enters the code in
the Arc lobby, one tap away through `openArc()`; that flow never depends on the
overlay.

## 3. Permission lifecycle requirements

Contract §8 effective-enablement formula, enforced by `overlayGate()` before a start and again while
the service runs:

```
friend_match_overlay_enabled && !friend_match_overlay_kill_switch
  && SYSTEM_ALERT_WINDOW granted && active session
```

| Scenario | Required behavior | Status |
|---|---|---|
| Permission denied at onboarding | In-app fallback (`MANUAL` join method); no retry nag loop | Service refuses to start: **tested (JVM)**. Onboarding UI: ARC-28 |
| Permission revoked mid-session | Overlay hides immediately; secret strings cleared from memory; session continues via in-app fallback; no crash, no orphan window | **Tested (JVM)**: window, code and service gone within 1 s (Android has no callback, so it is polled) |
| Permission restricted (OEM battery/apm restrictions) | Graceful degradation to fallback; safe state on unsupported OS versions | A refused window or service start stops cleanly: **tested (JVM)**. Below Android 8.0 the overlay is off. OEM battery killers: **needs a device** |
| Rapid foreground/background + repeated start/stop | Single overlay window instance (no duplicates); idempotent start/stop | **Tested (JVM)**: 50 start/stop cycles, repeated starts |
| Match over while the player is in the game | The result may stay visible for a moment; nothing secret does | **Tested (JVM)**: the window stays for at most 60 s, with the code already cleared. It closes at once in Arc, or when the permission or the config is withdrawn |
| App/process restart | No overlay resurrects without a live authorized session; no secret restored from storage | **Tested (JVM)**: not sticky; a start without a session id stops at once; state is refetched from the server |
| Notification permission denied | Push silently absent; in-app state remains correct (contract §3 suppression model) | Push: ARC-21. The overlay does not depend on it |

## 4. Secret persistence audit

Contract §8: *hide/background clears secret strings from memory; reveal
auto-hides after 30 s; no secrets in saved state, Room, DataStore, clipboard
history intentionally, notification, or logs.*

Current storage surfaces in the app:

| Surface | What it holds today | FM-secret risk |
|---|---|---|
| SharedPreferences `arc-auth` (`SupabaseModule`) | Supabase auth session tokens (MODE_PRIVATE) | Pre-existing Arc posture; FM codes must never be added here |
| DataStore voice journals (`VoiceDraftStore`, `VoiceCleanupJournal`) | Chat voice draft metadata (file paths/ids) | None today; FM codes must never enter DataStore |
| `android.util.Log` call sites | 7 in chat feature code | None today; FM codes/passwords must never be logged (§3/§8) |
| SharedPreferences `fm_overlay_position` | A side of the screen and two heights | None; `OverlayWindowTest` pins the content |
| `GameCodeVault` (memory only) | The one revealed code | Cleared after 30 s, on hide, when Arc comes to or leaves the foreground, at the next stage or game, on logout and in the service's `onDestroy` |
| `OverlayWidgetController.secrets` (memory only) | The digits and password the host is typing | Dropped on send, collapse, hide, the next stage and when the window goes. Shown as dots after 30 s without a touch. Never in saved state; `toString` is redacted |
| Clipboard | The code or password, only after a tap on *Copy* | Marked `EXTRA_IS_SENSITIVE` on Android 13+, so its preview shows dots. Arc cannot remove it from another keyboard's history. *Paste* reads the clipboard only on a tap and keeps nothing but eight digits |
| `@Preview` functions | Made-up players | The only code is `0000 0000` (tested) |
| `android:allowBackup="true"` (manifest) | Whole-app backup includes prefs/files | The overlay stores its position only. **Watch item:** nothing else from the overlay may reach backup-eligible storage |

Source tripwires fail the build when `MediaProjection` or `AccessibilityService`
appear anywhere, or when overlay window APIs appear outside `OverlayWindow.kt`,
forcing this audit to be extended with runtime tests.

## 5. Residual platform risks (accepted, documented)

- **FLAG_SECURE bypass:** rooted devices, external HDMI/camera capture, and
  some OEM screenshot implementations can defeat it. Treat the code card as
  shoulder-surfable: 30 s auto-hide and explicit reveal only.
- **Accessibility capture by other apps:** a user's own accessibility service
  (or malware with that permission) can read overlay view hierarchies.
  Mitigation is minimization (short-lived secrets), not prevention.
- **String memory:** a cleared code is unreachable, but the JVM frees it when it
  chooses to. A memory dump of a rooted phone could still find it.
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
| Denied/revoked/restricted permission behavior | §3; `MatchOverlayServiceTest`, `OverlaySessionControllerTest` | JVM ✓ / onboarding ARC-28, OEM check on device |
| Notification denial | §3; blocked on ARC-21 | Open (documented) |
| Restart / rapid fg-bg / repeated start-stop | §3; 50-cycle test in `MatchOverlayServiceTest` | JVM ✓ / device open |
| No overlay outside authorized active session | §2; starter and controller tests | JVM ✓ |
| No duplicate windows | §2; `OverlayWindowTest`, `MatchOverlayServiceTest` | JVM ✓ |
| No secret persistence after hide/stop | §4; vault and `onDestroy` tests | JVM ✓ |
| No code in the bubble, on buttons or in the UI state | `OverlayWidgetContentTest`, `OverlayWidgetControllerTest` | JVM ✓ |
| No code in notifications/logs/screenshots | §4 + `PushRoutingContractTest`; FLAG_SECURE caveat §5 | Static ✓ (not absolute) |
| Fallback on unsupported devices/OS | §3; gate tests (OS version, permission, refused window) | JVM ✓ / fallback UI ARC-28 |
| Tapjacking / untrusted-window edge cases | §2 requirements (`filterTouchesWhenObscured`) | Documented requirement |
| No AccessibilityService/MediaProjection | Manifest + source tripwires (CI-enforced) | **Verified (static)** |
| Residual risks documented; FLAG_SECURE not claimed absolute | This doc §5 | **Done** |
