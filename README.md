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

## Getting the APK

The APK cannot be produced inside this restricted build environment
(no JDK, no Android SDK, no Gradle distribution — and Google's Maven
repository is unreachable from it). Two legitimate paths get you a working
debug APK, on a machine with a normal connection:

### Path A — locally (recommended)

Requirements: JDK 17+ and the Android SDK (platform android-35 + build-tools).

```bash
export ANDROID_HOME=/path/to/Android/Sdk
./build-apk.sh            # → nova-gms-assistant/app/build/outputs/apk/debug/app-debug.apk
```

or simply open `nova-gms-assistant/` in Android Studio and press Run.
The debug APK is signed with the local debug key — it can be sideloaded.
A **release** APK is intentionally left unsigned; sign it with your own
keystore before distributing.

### Path B — CI artifact

Push this branch (or trigger it manually) and the
`.github/workflows/build-apk.yml` workflow will build the debug APK on
GitHub's runners and upload it as the `nova-gms-assistant-debug-apk`
artifact (debug builds only; unsigned release APKs are not produced).
Download it from the workflow run page.

Note: this repo deliberately does **not** ship a gradle-wrapper binary
(it is platform-specific) — Android Studio generates it automatically, or
run `gradle wrapper --gradle-version 8.9` inside `nova-gms-assistant/`.

### What works where

- **Debug APK**: installable on the Nova 7i via a file manager /
  `adb install -r app-debug.apk` (debug key signing only — not for wider
  distribution).
- **Signature of microG / Aurora components** is separately verified at
  install time via the in-app APK verifier (see docs/installation-guide.md).
- The APK is never bundled into this repository — only the source,
  scripts and CI config are committed.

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
