# Verified component source list — Nova GMS Assistant

This file documents every component this project uses, its official source,
its identity (sha256, where published), and its verification prerequisites.

## 1. microG (open-source Google Play Services replacement)

| Field | Value |
|---|---|
| Project | microG / GmsCore |
| License | Apache 2.0 |
| Latest stable release | v0.3.18.252432 (2026-11-12) — latest release as of this report |
| Huawei-specific builds | `com.google.android.gms-252432036-hw.apk` (≈91 MB) and `com.android.vending-84022636-hw.apk` (≈4 MB) |
| Mirrored in | Huawei AppGallery (C636 devices with microG-hw support) |
| Source URL | https://github.com/microg/GmsCore/releases/tag/v0.3.18.252432 |
| In-app expected sha256 |  |
| Signatures | Each `.apk` ships with a matching `.asc` detached GPG signature. Verify in the PC with `gpg --verify <apk>.asc <apk>`. |

### 1.1 microG Services (`com.google.android.gms`) — sha256

```
6707c9e124bd81c073d701028fcfe86ce6a6a444ddd1b33c46979bbafbb99959
```
(Published on the microG release page, 2026-11-12; re-verify before install.)

### 1.2 microG Companion (`com.android.vending`) — sha256

```
290a86f23e51cd9dabc3dd23270fa3251434b890c5a11825c728bf21abfe7969
```
(Published on the microG release page, 2026-11-12.)

> Note: these values correspond to the specific v0.3.18.252432 release.
> If the release page is updated, re-check the sha256 and update
> `core-installer/ExpectedHashes.kt` BEFORE installing.

## 2. Aurora Store (Play Store replacement)

| Field | Value |
|---|---|
| Project | Aurora Store |
| License | GPL v3 |
| Source | https://aurora.needrom.dev/ |
| Package | `ch.fairplay.aurora` |
| Source of truth | Aurora Store's own download page and AppGallery; do NOT download from random "GMS" bundles |

Verification: the project page shows build signatures; check the release
notes and APK source for each build before installing.

## 3. Huawei AppGallery

| Field | Value |
|---|---|
| Project | Huawei AppGallery (built-in on Nova 7i) |
| License | Huawei's proprietary — EULA |
| Package | `com.huawei.clientservices.appstore` (or `com.huawei.appmarket` — model-specific) |
| Note | Used only to install microG and Aurora Store when available; this project never modifies AppGallery or HMS. |

## 4. What this project does NOT distribute

- Official Google Play Services APKs — rejected (see M2).
- Official Google Play Store APKs — rejected (same).
- Unmodified Google account or push-services — rejected.
- Modified WhatsApp (e.g. Green, Blue, Split) — rejected.
- Root, bootloader unlock, firmware flash — rejected.

## 5. Signature and integrity policy

- APK file digests verified before install, at every install.
- GPG detached signatures verified when available (detached .asc files
  published alongside the -hw APKs).
- Runtime signature check is performed at every refresh: the app captures
  installed-package signature hashes and displays them; they are never
  fabricated.
- No auto-download: downloads happen only in the user's browser, only when
  the user clicks through.

## 6. Known gaps in the verification list

- In-app APK file-digest verification verifies the APK file, not the
  install-time signature. Install-time verification happens inside the
  OS install wizard; the app displays the current installed signature
  digest for sanity.
- Bootloader/OEM-unlock status cannot be verified from an app — documented
  as a manual step.
