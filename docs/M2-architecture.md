# M2 — Technical architecture

## Module graph

```
:app                                    (Android application, Compose UI)
  depends on:
    :core-model      (pure Kotlin data model, no Android)
    :core-diagnostics (device + package detection, signature verification)
      depends on:
        :core-model
    :core-installer   (readiness checks, install-step domain model)
      depends on:
        :core-model
        :core-diagnostics
    :core-testing     (compatibility test engine)
      depends on:
        :core-model
        :core-diagnostics
```

## Layers

### `:core-model` — pure Kotlin (zero Android)
- `CompatibilityStatus` (SUPPORTED / PARTIAL / NOT_TESTED / UNSUPPORTED)
- `DeviceProfile`, `PackageInfo`, `PackageInventory`
- `ReadinessCheck`, `ReadinessReport`
- `InstallStep`, `CompatibilityTestResult`, `LogEntry`, `AppState`
- `Format` helpers

The enum's four values are the project's only verdict taxonomy. A package being
installed is never by itself proof of support — every status must be
backed by a runtime observation.

### `:core-diagnostics` — device detection
- `DeviceDetector` — reads Build constants, fingerprint, EMUI/CUST, storage, RAM.
  Best-effort `getprop` with try/catch.
- `PackageInventory` — iterates known Google / microG / WhatsApp / Maps /
  Aurora candidate packages; uses `<queries>` for Android 11+ visibility;
  never tries to read packages not declared.
- `SignatureVerifier` + `SignatureHelper` — sha256 of signatures, APK-file
  digests.
- `RootDetection` — HEURISTIC: known su/magisk marker files.
  Never relied on for security decisions.

### `:core-installer` — guided workflow (NO physical changes)
- `ReadinessChecker` — pure: device+inventory → `ReadinessReport`.
- `InstallSteps` — ordered step definitions with guidance + tests.
- `ExpectedHashes` — official release sha256 values (documented; updates on
  release change only).

### `:core-testing` — test engine
- `CompatibilityTestEngine` — runs tests; returns honest statuses, never a
  fabricated pass.

### `:app` — UI + composition root
- `NovaGmsAssistantApp` — composition root (`AppContainer`).
- `AppViewModel` — single source of truth; `refresh()`, `runTests()`,
  `markStepDone()`, `verifyFile()`, `log()`.
- `AppContainer` — lazy services (DeviceDetector, PackageInventory,
  ReadinessChecker, CompatibilityTestEngine, LogStore).
- `MainActivity`, `AppRoot` (bottom nav + NavHost).
- Screens: Dashboard, Installer, Tests, Device, Compatibility, Troubleshoot,
  Logs, Recovery, About.

## Data flow

```
AppViewModel.refresh()
   │
   ├─ DeviceDetector.detect()  ──► DeviceProfile
   │
   ├─ PackageInventory.inventory() ──► PackageInventory
   │
   ├─ ReadinessChecker.run() ──► ReadinessReport
   │
   └─ AppState(...) ──► UI

AppViewModel.runTests()
   │
   └─ CompatibilityTestEngine.runAll(device, inventory)
        ──► List<CompatibilityTestResult> ──► UI

AppViewModel.verifyFile(bytes, filename)
   │
   └─ SignatureVerifier.verifyFileDigest(bytes, expectedSha256)
        ──► VerifyFileResult ──► UI
```

## Compose + lifecycle

- `AppRoot` hosts the bottom navigation bar and a `NavHost`.
- Screens collect `viewModel.uiState` via `collectAsState()`.
- Long-running work (`refresh`, `runTests`) runs on `Dispatchers.IO` inside
  `viewModelScope`; the UI observes state and shows progress indicators.

## Logging

`LogStore` appends one entry per line to `logs.txt` in the app's private
files directory. No network, no exfiltration. Share via `ACTION_SEND` if the
user wants to export.

## Dependencies

- Android Gradle Plugin 8.7.3, Kotlin 2.0.21, Compose BOM 2024.09.00
- Jetpack: `activityCompose`, `lifecycle-viewmodel`, `navigation-compose`,
  `splashscreen`
- minSdk 26, targetSdk 34, compileSdk 35, Java 17
- **No root-only libraries, no system-modification libraries, no Google
  Play Services (these would be legitimated nonsense on an HMS device).**

## What the architecture deliberately avoids

- No Hilt / Koin / dependency-injection framework (manual composition,
  keeping the build light and auditable).
- No networked APKs inside the app (downloads happen in the user's browser,
  to the user-selected file).
- No persistent system writes. No `root` access. No race-condition-prone
  install listeners.
- No manifest permissions beyond the visibility `<queries>` needed for
  the known package names.
