# Security assessment — Nova GMS Assistant

## 1. Scope & posture

This app is a **guided checker and install walkthrough**, not an installer.
It never modifies the system partition, never flashes firmware, never
bypasses Android's signature-check, never stores or transmits Google account
credentials, and never downloads content without the user clicking through.

**The most important security properties of the project:**

1. **Nothing is installed silently.** Every install step is a manual user
   action with an explicit "Mark done" checkbox in the app. The app never
   calls PackageInstaller or performs root commands.
2. **No credentials anywhere.** Account sign-in happens inside the Google
   account screens (Google's UI), never in this app.
3. **No credential harvesting.** No Google Drive / tokens / refresh tokens
   are collected. The app never requests `READ_EXTERNAL_STORAGE`,
   `INTERNET`, `READ_SMS`, `READ_CONTACTS`, or any other sensitive permission
   beyond the package-visibility `<queries>`.
4. **No system modification.** No root, no bootloader unlocking, no
   system-app replacement. The app also never writes to `/system`.
5. **Signature verification is required before install.** The app captures
   the file digest of every downloaded APK and compares against documented
   values. Mismatch → the app refuses to pretend success.

## 2. Threats and mitigations

| Threat | Mitigation |
|---|---|
| Fake or tampered microG APK | Digest + GPG verification + sha256 documented in `docs/verified-components.md`. Mismatch → hard stop, user-visible. |
| Phishing via in-app sign-in | No sign-in in this app. Credentials are entered only inside Google's own account screens. |
| Over-permissioned app | Manifest uses NO sensitive permissions. `<queries>` only declares the packages the app inspects. |
| Corrupted install / broken package state | microG's own install-time signature check + the app's installed-package signature display. |
| Credential leak through logs | Log store is local, plain-text, only the local device. Share is user-initiated via ACTION_SEND (which the user can inspect before sending). |
| Bootloader unlocking / root | This project never instructs these. Unlocking bootloader wipes the device; it is explicitly out of scope. |
| Unofficial "GMS installer" bundles | Out of scope. The installer only points to the official microG release page (GitHub) / AppGallery / Aurora Store. |

## 3. Dataflow

```
Device → DeviceDetector / PackageInventory → in-memory state → UI
APK file (user-picked) → SignatureVerifier → in-memory result → UI
Status / tests → local log file (app-private, never transmitted)
```

No data leaves the device except when the user explicitly shares the log
via the system share sheet, which is the user's own action.

## 4. What this app is NOT a protection for

- It does not protect against unofficial third-party APK stores. The user
  must install microG from official sources (this app explicitly
  documents them).
- It does not block the Play Store-certified behavior of a real Google
  certified device. This is an uncertified HMS device by design.

## 5. Known security-relevant limitations (see docs/known-limitations.md)

- APK file hash verification does not equal install-time signature
  verification. The OS will still verify the APK's signature at install time
  (this is the OS's responsibility).
- Root-detection is a heuristic; absence is not proof.
- Battery-optimization state is not readable from an app reliably; the app
  records this as NOT_TESTED with manual instructions.

## 6. User-supportability considerations

- The app is usable by a non-engineer who can follow the wizard, with
  plain-language instructions and explicit warning cards.
- The wizard does not demand root, bootloader unlocking, or firmware flash
  at any point.

## 7. No telemetry, no analytics, no account capture — and never (design commitments)
