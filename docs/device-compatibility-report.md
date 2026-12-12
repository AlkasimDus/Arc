# Device compatibility report — Huawei Nova 7i

This report states the compatibility verdict for each feature of the target
device, derived from the runtime checks and known firmware behavior.
Statuses are intentionally conservative. **None of these is "official GMS".**

## 1. Device summary

| Field | Value |
|---|---|
| Manufacturer / model | HUAWEI / JNY-LX1/LX2 (Nova 7i) |
| Launch OS | Android 10 (from 2020) |
| Firmware ceiling | EMUI 12 (global, C636) — no EMUI 13+ ever shipped |
| China-market device | HarmonyOS 2 (Nova 6 SE) — out of scope here |
| Hardware | Kirin 810 / Mali-G52 MP6 / 8 GB RAM / 128 GB UFS 2.1 |
| GMS status | Shipped without Google Mobile Services; HMS + AppGallery |

## 2. Feature matrix

| # | Feature | Expected (user-confirmed after install) | Disposition |
|---|---|---|---|
| 1 | Google Play Services (official) | **Not available** — HMS device, no certification | UNSUPPORTED |
| 2 | Google Play Services (microG) | microG Services reimplements required APIs; on EMUI 12 the Self-Check will NOT pass signature spoofing | PARTIAL |
| 3 | Google Play Store (official) | **Not available** | UNSUPPORTED |
| 4 | Google Play Store (Aurora Store) | Aurora Store — legitimate replacement; installs via microG | PARTIAL |
| 5 | Google account sign-in | Via microG — works for sign-in, no certification | PARTIAL |
| 6 | Application downloads | Via Aurora Store — works (via microG installer method) | PARTIAL |
| 7 | Push notifications (FCM) | microG supports FCM; verified only via self-check | PARTIAL |
| 8 | Google Maps | Partial — location/routing may work; not certified | PARTIAL |
| 9 | WhatsApp installation | ✅ WhatsApp works without GMS | SUPPORTED (for install) |
| 10 | WhatsApp registration + notifications | ✅ WhatsApp registration does not require GMS | SUPPORTED |
| 11 | Google-dependent apps | Partial — microG not full official services | PARTIAL |
| 12 | Device stability after reboot | microG survives reboot; Aurora Store resumes | PARTIAL (verify manually) |

## 3. How to read this report

- **SUPPORTED** = observed / expected to work without GMS, plus
  actionable in-app guidance.
- **PARTIAL** = works but not official, not certified, or not fully
  verifiable. Do not promise "full Google experience".
- **UNSUPPORTED** = known to not work or not achievable in this HMS device.
- **NOT_TESTED** = the app cannot observe this reliably; must be re-checked
  after install.

## 4. What can be promised vs. not

**Promised (after the wizard):**
- microG Services runs on this device.
- FCM notifications generally work (verify in Self-Check).
- WhatsApp operates fully (registration, chat, 2FA, notifications) — 
  no GMS required.
- Google apps calling standard APIs may run.

**NOT promised:**
- Google Play Services at certificate level (Play Services certification,
  Play Integrity, Play Protect).
- Google Play Store at certificate level.
- Full Google Maps parity, Google Pay, banking / payment, Google Play Games,
  Android Auto, Wear OS, DRM-protected streaming.

## 5. Re-verification protocol

This matrix must be re-verified after each install with the in-app test
runner. Results are then recorded in docs/testing-report.md with
timestamps. This report is **not a static certification**.
