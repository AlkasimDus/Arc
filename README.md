# Nova GMS Assistant — Huawei Nova 7i GMS compatibility installer

A legitimate Google-services compatibility checker and guided installer for
the **Huawei Nova 7i** (and other C636-supported Huawei models).

> **Honest status:** this repository contains a complete Android Studio
> project (Kotlin + Jetpack Compose + Material 3), a matching documentation
> package, and a careful technical architecture for the legitimate
> microG + Aurora Store path. **No physical device is attached to the build
> sandbox (no JDK, no SDK, no emulator either), so the APK has NOT been
> compiled here and no runtime tests have been executed.** The app reports
> `NOT_TESTED` wherever it cannot observe a real device — never a fake pass.

## What this is (and what it is NOT)

- ✅ A device/firmware detection and readiness check suite
- ✅ A guided, user-driven microG + Aurora Store installer (no root, no
  bootloader unlocking, no firmware flashing, no system partition changes)
- ✅ Signature/digest verification of downloaded `-hw` APKs
- ✅ A compatibility test engine that reports observed state honestly
- ✅ Full documentation: diagnosis, research, architecture, install guide,
  compatibility report, security assessment, recovery & rollback, known
  limitations, future roadmap

- ❌ Official Google Play Services (cannot be installed legitimately on
  this HMS device) — see docs/M2-compatibility-research.md
- ❌ A compiled `.apk` (no toolchain in this sandbox — see README build steps)
- ❌ Root, custom-ROM flashing, bootloader unlock, or any system modification

## Quick start

1. Open `nova-gms-assistant/` in Android Studio (Android Studio Hedgehog /
   Meerkat / Ladybug+ with JDK 17+, Android SDK 35).
2. Let Gradle sync; then **Run** (debug APK) or **Build > Build APK(s)**
3. On a Nova 7i: open the app → follow the wizard → run the tests

Or from a terminal with a working JDK 17+ and Android SDK:

```bash
cd nova-gms-assistant
./gradlew :app:assembleDebug          # → app/build/outputs/apk/debug/app-debug.apk
# After gradle-wrapper has been generated:
gradle :app:assembleDebug
```

Note: this repo deliberately does **not** ship a gradle-wrapper binary (it
is large and platform-specific) — Android Studio will generate one, or run
`gradle wrapper --gradle-version 8.9` from within the project.

## Documentation index

- `docs/M1-device-diagnosis.md` — device/firmware profile (public-source)
- `docs/M2-compatibility-research.md` — research findings and architecture decisions
- `docs/M2-architecture.md` — module graph and data flow
- `docs/installation-guide.md` — human-facing install walkthrough
- `docs/device-compatibility-report.md` — compatibility matrix (honest)
- `docs/verified-components.md` — source list + sha256 + signature policy
- `docs/security-assessment.md` — security review
- `docs/testing-report.md` — test matrix (explicitly NOT EXECUTED — no device)
- `docs/recovery-rollback.md` — uninstall / rollback guide
- `docs/known-limitations.md` — honest known limitations
- `docs/future-roadmap.md` — what comes next
- `docs/final-report.md` — milestone-by-milestone report

## Project screenshots

`app/` exposes the UI: `Dashboard` → `Installer` → `Tests` → `Device` →
`Troubleshoot` → `Logs`, plus `Compatibility`, `Recovery` and `About`.

## License

The author's documentation + code; no licensing of third-party content.
microG is Apache 2.0. Aurora Store is GPLv3. This project is not affiliated
with Google or Huawei.
