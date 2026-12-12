# Known limitations — Huawei Nova 7i GMS compatibility

## 1. Official Play Services / Store is NOT installable on this device

Official Google services require Google certification. HMS-only devices made
after May 16, 2019 are not certified; Google never licensed officially
signed Play Services / Play Store APKs for these devices. No legitimate
method exists today to deliver a certified experience.

**Correct mitigation:** microG + Aurora Store is the documented,
legitimate, open-source replacement. The app is explicit about the
difference and reports from this framework as "partial", not "full parity".

## 2. EMUI 12 (firmware ceiling for Nova 7i) — the signature-spoofing failure

On EMUI 12 (the Nova 7i's latest firmware):
- microG `-hw` **fails** the Self-Check "signature spoofing" check. This is
  expected on EMUI 12 per the microG community (microG issue #4080, 2026-12-09,
  opened on a Nova 7i / JNY-LX1).
- The root cause is a proprietary permission requirement
  (`huawei.android.permission.HW_SIGNATURE_OR_SYSTEM`) that EMUI 12 grants
  to system-privileged apps only; the -hw build does not request it.
- The Self-Check may stay amber/red on the signature section. Notifications
  and some Google apps may still work.

**Correct mitigation:** install microG `-hw` anyway (documented); expect
partial functionality; do not promise full Play Services parity.

## 3. App-specific limitations

| App | Status on Nova 7i via microG | Note |
|---|---|---|
| Google Play Store (official) | NOT AVAILABLE | Use Aurora Store |
| Play Services (full) | PARTIAL — only microG-substituted APIs | Banking/payment will fail |
| Google account sign-in | PARTIAL — microG-backed, not official | microG registration flow |
| Google Maps | PARTIAL — may work for some features | Not certified; location/routing may vary |
| WhatsApp | SUPPORTED — works without GMS | Registration does not require GMS |
| Push notifications (FCM) | PARTIAL — notifications may work; verified only via self-check | MicroG FCM |
| Banking / payment apps | UNSUPPORTED | Play Integrity / device certification required |
| Streaming DRM apps | PARTIAL | No certified DRM environment |
| Google Pay / Wallet | UNSUPPORTED | Certification required |
| Google Play Games | UNSUPPORTED / PARTIAL | Certification-dependent |
| Android Auto / Wear OS | UNSUPPORTED | Certified-device requirement |

## 4. Reliability limits

- Battery optimization / Doze behavior can kill microG's background
  connection — the app instructs the user to disable optimization.
- Aurora Store's default behavior may install via microG even if the
  spoof check fails — expect installs to work in many cases, but do not
  treat the install as a success certificate.

## 5. In-app limitation

- No physical device in this build environment, and no Android Studio /
  emulator / toolchain is available here either. The app structure is
  complete; the APK cannot be built in this sandbox. See README.md for
  build instructions.

## 6. Skills / knowledge required

- The wizard is user-driven and intentionally jargon-light, but some
  steps (verification, signature checks) require the user to copy / paste
  documented values or use the in-app file picker (recommended).
