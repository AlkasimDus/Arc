# M1 — Device & firmware diagnosis (Huawei Nova 7i)

**Status: partially verifiable.** No physical Nova 7i is attached to this
build environment, so this document is based on public sources plus the
device's runtime detection code shipped in this project. The app re-detects
every field at runtime — **trust the in-app Device screen over anything in
this file**. Where the public record is unclear, it says so.

## 1. Target device

| Field | Value | Source |
|---|---|---|
| Model | Huawei Nova 7i (Global) / Nova 6 SE (China) | gsmarena.com, devicespecifications.com |
| Internal model numbers | JNY-LX1, JNY-LX2 (and variants JNY-L21X/L22X) | ministryofsolutions.com, GSMARENA, microG GitHub issue #4080 |
| Family | JNY (Nova 7i) | internal |
| SoC | HiSilicon Kirin 810 (7 nm) — 2× Cortex-A76 @ 2.27 GHz + 6× Cortex-A55 @ 1.88 GHz | gsmarena.com |
| GPU | ARM Mali-G52 MP6 | gsmarena.com |
| RAM | 8 GB LPDDR4X | gsmarena.com |
| Storage | 128 GB UFS 2.1, expandable via Nano Memory (shared slot, up to ~256 GB) | gsmarena.com |
| Display | 6.4" IPS LCD, 1080×2310 px (~398 ppi) | gsmarena.com |
| Battery | 4200 mAh, 40 W Huawei SuperCharge | gsmarena.com |
| 4G | LTE Cat13 400/75 Mbps | gsmarena.com |

## 2. Firmware / software baseline

| Field | Value | Notes |
|---|---|---|
| Launch OS | Android 10, EMUI 10 | gsmarena.com |
| Late-2020/2022 state | EMUI 10.1 → **EMUI 12** (global) | huaweicentral.com; confirmed build 12.0.0.234 (C636E4R5P4) Aug 2022 |
| China market | HarmonyOS 2 (Nova 6 SE) | huaweicentral / mymobilereviewer |
| Latest global build | EMUI 12.0.0.242 (C636E4R5P4) reported Aug 2022; EMUI 12.0.0.292 (March 2024) is the last major security rollout | huaweicentral.com, grokipedia.com |
| Security patch cadence | Monthly through 2022, then quarterly; no confirmed 2025 patches | grokipedia.com |
| No EMUI 13/14 | Correct — the device was never rolled to EMUI 13 or 14 | multiple sources |

**No 5G**. The Nova 7i is 4G LTE only.

## 3. GMS / HMS status

- Huawei Nova 7i shipped **without Google Mobile Services** due to the
  May 2019 U.S. sanctions. It ships with **Huawei Mobile Services (HMS)** +
  **AppGallery** instead of the Play Store. (gsmarena.com, simple.wikipedia.org)
- The `-hw` microG build is explicitly documented in the official Huawei
  FAQ as supporting **Nova 7i / Nova 7se / Nova 7** — but **only on EMUI
  firmware with a CUST code starting with `C636`**, and only the models on
  the official supported list. (consumer.huawei.com FAQ, "microG Service and
  microG Companion")
- Official GMS (Google Play Services, Google Play Store) cannot be
  installed as-designed: Google does not certify post-May-2019 HMS devices
  and never intended such installs to work. (teuter.io /itechguides.com —
  see M2 for citations)

## 4. Bootloader / root state

Not readable from an app in a reliable way. The bootloader of a Nova 7i is
**locked** on factory state; unlocking it requires Huawei's unlock request
and will wipe the device. This project **never** instructs that.

## 5. Storage / existing Google-related packages

On the Nova 7i as shipped: no `com.google.android.gms`, no
`com.android.vending`, no `com.google.android.gsf`, no microG packages.
If a user previously tried a third-party "GMS installer", stale packages may
remain — the `legacy-gms` readiness check detects this (see
`docs/M2-architecture.md`).

## 6. What this means for M4+

The installer will:
- Detect Nova 7i + C636 CUST → **SUPPORTED** for microG-hw installation.
- Emit **PARTIAL** for EMUI 12 (signature spoofing expected to fail;
  notifications and some apps may still work) with an explicit note rather
  than a green light.
- Refuse to install when conflicting legacy/official-looking packages are
  present — they must be uninstalled first.

## 7. Not verifiable in this sandbox

- Exact CUST code at runtime (detected by the in-app Device screen instead).
- Exact EMUI build at runtime (detected in-app; estimates here).
- Bootloader state (not detectable from an app).
- Actual storage free space for this device class (see in-app Device screen).

## 8. Sources

- gsmarena.com — Nova 7i spec/model list (https://www.gsmarena.com/huawei_nova_7i-10058.php)
- ministryofsolutions.com — EMUI 12 build 12.0.0.220 (C636E4R5P4) details (https://ministryofsolutions.com/huawei-nova-7i-jny-lx2-emui-12-firmware-220-c636/)
- huaweicentral.com — EMUI 12 June/Aug 2022 builds (12.0.0.234/242, C636E4R5P4) (https://www.huaweicentral.com/)
- grokipedia.com — Nova 7i firmware history and EMUI/HarmonyOS status (https://grokipedia.com/page/Huawei_Nova_7i)
- simple.wikipedia.org — Nova 7i / Nova 6 SE / HarmonyOS 2 (https://simple.wikipedia.org/wiki/Huawei_Nova_7i)
- Huawei consumer FAQ — microG-hw support list + conditions (https://consumer.huawei.com/my/community/details/topicId-166413/)
- microG GitHub issue #4080 (2026-12-09) — EMUI 12 -hw signature-spoofing failure on a Nova 7i (JNY-LX1) (https://github.com/microg/GmsCore/issues/4080)
