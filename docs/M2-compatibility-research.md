# M2 — Compatibility research & technical architecture

## 1. What GMS is, and what is achievable

**Official GMS (Google Play Services, Google Play Store, Google account)**
is Google's proprietary, certified software. Google never certified HMS-only
devices made after May 16, 2019 (the sanctions-loaded days). This is a hard,
non-negotiable boundary. **This project does not, and cannot, produce an
official-Google experience.** The closest legitimate experiences are:

| Approach | What it provides | Status on this device |
|---|---|---|
| Official GMS APK install | Would risk sign/cert problems; officially not supported since May 2019 | **Not feasible** without bypassing protections — never attempted |
| microG + Aurora Store | Opensource reimplementation of Google Play Services APIs; Aurora Store as Play Store replacement | **Supported path** |
| GBox / GSpace | Virtualized Google environment | Not recommended here (no certification, adds an extra environment and more moving parts) |
| AppGallery-only apps | Huawei's HMS-native apps | Functional for HMS apps; most Google-dependent apps absent |

## 2. microG — what it is and what the Nova 7i needs

microG (github.com/microg/GmsCore) is an Apache-2.0, open-source
reimplementation of Google Play Services. Per its own project wiki it
implements:
- Opt-in to Google Services and extends application support
- On/offline network location
- FCM / push messaging
- Auth, licensing, ML Kit, Vision, camera low-light service

Important global facts from its project wiki and README:

- microG requires **signature spoofing** at the ROM level so that apps can
  "believe" Play Services is installed.
- On AOSP ROMs this works out of the box. On **Huawei original firmware** the
  `-hw` builds are required.
- microG is **not** Google Play Services and grants **no Play Protect /
  device certification**. Play Integrity checks will fail.

## 3. The Huawei-specific path — microG-hw

The official Huawei FAQ (consumer.huawei.com, topicId-166413) is the
authoritative statement of the `-hw` build:

- `-hw` is an AppGallery-listed build that is the upgrade of the older
  `-lh` (Lighthouse) build.
- **Supported models** include Nova 7i/7se/7, Nova 8i, Nova 9/9SE, Nova 10
  series, Nova 11 series, P40/P50 series, Mate 30/40/50, MatePad 11/11.5/
  SE, P60 Pro, Mate Xs 2, Mate X 3, Nova Y90/Y70/Y72/Y91/Y61.
- **Condition 1**: only modes with official builds on `-hw` (C636 CUST).
- **Condition 2**: C636 CUST with firmware XX.X.X.XXX.
- **Condition 3**: firmware must be at/above the required EMUI version.
- **Condition 4**: any pre-existing legacy GMS ("Google Mobile Services",
  "Google Services Framework") must be uninstalled first; otherwise microG
  cannot install cleanly. Applies to all Huawei devices.

### 3.1 Specific known failure for the Nova 7i (EMUI 12)

On **EMUI 12 (the Nova 7i's newest firmware)** the `-hw` build fails the
microG Self-Check "system spoofs signature" check:

> microG Services 0.3.16 (= com.google.android.gms-252432036-hw.apk) is
> using the Huawei-specific SignatureService, and EMUI 12 requires the app
> to hold a proprietary permission
> `huawei.android.permission.HW_SIGNATURE_OR_SYSTEM`. The -hw build does
> not declare this permission, so the check fails.
> (source: github.com/microg/GmsCore issue #4080 — 2026-12-09 — opened on
> exactly a Nova 7i, JNY-LX1, EMUI 12, microG -hw 252432036)

Real-world community reports agree: on EMUI 12, microG notifications work
but full signature spoofing does not. On EMUI 13.1+ (Nova 7i never reached)
full spoofing is expected.

**Engineering conclusion for the Nova 7i**: the legitimate, honest path is
microG `-hw` **with partial functionality**:
- Works: FCM push notifications, some Google apps calling Play Services APIs,
  WhatsApp-related location thumbnails (per Huawei FAQ).
- Limited/unknown: Play Store sign-in via official Play Store-like UI (use
  Aurora Store instead), Play-Integrity dependent apps, Maps with full
  certification, payment/banking apps.

## 4. Aurora Store

Aurora Store (`ch.fairplay.aurora`, https://aurora.needrom.dev/) is a
GPLv3, open-source alternative to the Google Play Store that can install
apps via microG. It is the closest legitimate experience to a "Google
Play Store" for HMS devices. Not to be confused with the Play Store
itself; it never removes the absent framework and never fakes certification.

## 5. Verified source list (see docs/verified-components.md for sha256)

- microG `-hw` builds: `com.google.android.gms-252432036-hw.apk` and
  `com.android.vending-84022636-hw.apk` (v0.3.18.252432, 2026-11-12).
  Both are mirrored in Huawei AppGallery.
  Each APK ships with a detached GPG signature (.asc) for gpg verification.
- Aurora Store: https://aurora.needrom.dev/
- AppGallery: installed on device by default (no download)

## 6. Alternatives deliberately NOT chosen

| Approach | Reason |
|---|---|
| Official Play Services APKs | Google made no official signed builds for post-May-2019 HMS devices; installing unofficial "GMS" bundles is unverified, interferes with microG, and cannot be trusted → rejected |
| GBox/GSpace | Virtualized environment; adds another framework on top of microG; no certification; heavy to set up and harder to roll back → not the default for this project |
| Root / LSposed FakeGApps | Requires root, which voids warranty and applies changes outside this app's scope → not proposed |
| Bootloader unlock / firmware flashing | Wipes user data; voids warranty; is the thing microG does not need → hard stop, never attempted |
| Modified WhatsApp (e.g. Green/Blue) | Unmodified WhatsApp is the policy → never install modified builds |

## 7. Components of the solution (architecture summary)

See `docs/M2-architecture.md` for the module graph. In one paragraph:

- `:core-model` — pure data model (enums, `DeviceProfile`, `PackageInventory`,
  `ReadinessReport`, `CompatibilityTestResult`, `InstallStep`).
- `:core-diagnostics` — `DeviceDetector`, `PackageInventory`,
  `SignatureVerifier`, `RootDetection`.
- `:core-installer` — `ReadinessChecker`, `InstallSteps`, `ExpectedHashes`.
- `:core-testing` — `CompatibilityTestEngine`.
- `:app` — Compose UI (Material 3), `AppViewModel`, `AppRoot`, screens.

## 8. Out of scope, by explicit rule

- Bootloader unlocking, firmware flashing, system mods, root flashing.
- Any re-creation or repackaging of Google's proprietary signed services.
- Any modification of WhatsApp.
- Automated installs without user consent.
- Anything that bypasses Android signature verification.

## 9. Sources

- microG project wiki — Installation, Prerequisites, Signature spoofing:
  https://github.com/microg/GmsCore/wiki/Home
- microG release page v0.3.18.252432 (2026-11-12):
  https://github.com/microg/GmsCore/releases/tag/v0.3.18.252432
- Huawei microG FAQ (supported list + conditions):
  https://consumer.huawei.com/my/community/details/topicId-166413/
- microG issue #4080 (EMUI 12 -hw signature failure on a Nova 7i):
  https://github.com/microg/GmsCore/issues/4080
- microG issue #2667 (signature spoofing / Huawei, 2024):
  https://github.com/microg/GmsCore/issues/2667
- Aurora Store project (needrom.dev): https://aurora.needrom.dev/
- itechguides.com — Huawei Play Store compatibility (beginner-level synthesis,
  sourced from community/official data): https://www.itechguides.com/install-play-store-on-huawei-devices-in-2026-what-works-and-what-doesnt/
