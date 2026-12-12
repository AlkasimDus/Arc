# Installation guide — Nova GMS Assistant (Huawei Nova 7i)

This guide is the human-facing companion to the in-app Installer wizard.
The app never performs these installs itself.

## 0. Prerequisites

- Huawei Nova 7i (any HMS-firmware variant).
- Wi-Fi and a browser or AppGallery on the device.
- ~1 GB of free storage.
- No root, no bootloader unlocking, no firmware flashing is required or
  permitted for this project.

## 1. Before anything: backup

Back up photos, contacts and documents (Huawei Cloud, AppGallery backup,
or Google Drive — anything that works). The install below is reversible,
but a backup never hurts.

## 2. Check the device (in-app)

Open the app → Device screen → confirm:

- Manufacturer: HUAWEI
- Model: JNY-LX1 / JNY-LX2 (Nova 7i)
- Firmware: EMUI 12 (or 13+, though the Nova 7i is stuck at EMUI 12)
- CUST code: C636 (REQUIRED for the official `-hw` builds)
- Android: 10 (API 29)
- No existing official-looking Google packages in Settings > Apps

If the CUST code is NOT `C636`, stop here and read
`docs/known-limitations.md`.

## 3. Uninstall legacy/conflicting Google packages (if any)

The official Huawei microG-hw FAQ requires that no legacy GMS packages
exist. In AppGallery or Settings > Apps, uninstall:

- "Google Mobile Services" / "Google Play Services" (com.google.android.gms, if present)
- "Google Services Framework" (com.google.android.gsf, if present)
- "Google Play Store" (com.android.vending, if present)

The app's `legacy-gms` readiness check reports these. Do not uninstall
AppGallery, system tools, HMS components or third-party apps.

## 4. Download microG `-hw` APKs

You have two official sources:

**Option A — Huawei AppGallery** (recommended)
- Open AppGallery → Me → Search → "microG".
- Search for and install **microG Services** and **microG Companion**.
- Both appear in AppGallery for C636 devices.

**Option B — official microG release page** (recommended for verification)
- Open https://github.com/microg/GmsCore/releases/tag/v0.3.18.252432
- Download `com.google.android.gms-252432036-hw.apk` and
  `com.android.vending-84022636-hw.apk`.
- Note the sha256 values documented in `docs/verified-components.md`.
- Optionally verify the GPG detached signature:
  `gpg --verify <apk>.asc <apk>`

Choose Option A if it works. Option B is the authoritative path for
verification and audits.

## 5. Verify signatures (ALWAYS)

Either:
- **In-app**: Dashboard → "Verify APK file" → pick the APK → compare vs the
  documented sha256. Stop if anything mismatches.
- **Or via terminal (PC)**: `sha256sum <apk>` should match the documented
  values. Verify GPG signature if you have the maintainer's key.

Do not proceed with the install if the digest or GPG does not match.

## 6. Install microG Services

- Allow "install unknown apps" ONLY to the browser or file manager that
  downloaded the APK.
- Install `com.google.android.gms-…​-hw.apk`.

## 7. Install microG Companion

- Install `com.android.vending-…​-hw.apk`.
- If Android asks to confirm the install because the APK is unverified,
  confirm — its sha256 was verified in step 5.

## 8. Configure microG

- Open **microG Services** (in AppGallery app drawer).
- Enable the background-services checkboxes ("Background services").
- Disable battery optimization for microG Services:
  Settings → Apps & services → microG Services → Battery → Unrestricted.
- Restart the device (when prompted).

## 9. Install Aurora Store (Play Store replacement)

From the Aurora Store website or AppGallery:
- Install Aurora Store.
- Open it → Settings → Installer method → "microG installer".

## 10. Sign in and verify

- Open microG Services → Self-Check → expect **partially green**
  (signature spoofing will NOT pass on EMUI 12; notifications should work).
- Sign in with Google account via Aurora Store or any Google app.
- Open the Compatibility screen in this app and run the compatibility
  tests. The tests report what can be observed — never a fake pass.

## 11. Expected outcome on this firmware

- Expected: microG services run, FCM notifications work, some Google apps
  work, WhatsApp registration works, some Google Maps functionality.
- NOT expected: full Google Play Services parity, Play-Store sign-in via
  official Play Store, Play Integrity, certificate-based banking/payment.

## 12. If something fails

Read `docs/known-limitations.md` and `Troubleshooting` in the app. If the
official self-check fails badly, the honest answer is to stop.

## 13. Rollback / uninstall

In the app: open Recovery → uninstall microG Services, microG Companion and
Aurora Store via Settings > Apps. Reboot. Everything else returns to normal.
