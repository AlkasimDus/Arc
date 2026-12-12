# Future development roadmap — Nova GMS Assistant

## 1. Immediate (next release)

- Verify APK digest in-app with UI-side feedback on mismatch (done —
  continues).
- Add a "GMS comparison table" UI screen to show what is NOT provided.
- Add a "Firmware check" step that compares the detected build against
  the documented state (e.g. "C636 12.0.0.242 (C636E4R5P4)").
- Add "Install status" timeline log view (done — currently a plain list).
- Add AppGallery-native region switch check (documented in the install
  guide; UX-polish).

## 2. Short term

- Expose a "Build fingerprint" export that copies the device snapshot to a
  share sheet, so a user can report the device status for issues
  (privacy-aware: no credentials, no account data).
- Add "Emergency rollback" button that opens Settings deep links for
  microG packages.
- Make the compatibility test suite extendable (add a new test in one
  file: `core-testing/Tests/<name>.kt`).
- Add an Aurora Store presence check with version + signature display.

## 3. Medium term

- Expansion to the Nova 9 / 10 / 11 line, MatePad and other C636-supported
  Huawei models — same app, new device-detection support (it's the same
  architecture; only the supported-model list changes).
- Split-package support — guide installation based on app-enforced
  splits vs. full -hw APKs.
- Add a "What's new in the install" info screen driven by a versioned
  config (e.g. `v0.3.x.y` tag).
- Optional "sandboxed" mode — READ-ONLY view that does not collect any
  device state, just shows the steps.

## 4. Long term

- Support for HarmonyOS devices (same architecture, different microG
  build (`-zh`, if supported by Huawei) and a re-validated supported-model
  list).
- A signed release pipeline with keystore verification documentation.
- A telemetry-free, opt-in, privacy-conscious analytics path.
- Localization (Korean, Japanese, Arabic, Chinese, Portuguese-BR).
