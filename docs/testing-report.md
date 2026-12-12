# Testing report — Nova GMS Assistant

**Honesty policy**: this report reports what was actually observed. Nothing
here is fabricated. Where the test could not be run, it says so explicitly
and lists what to do to verify.

## 1. Test environment

| Field | Value |
|---|---|
| Physical device | **NOT AVAILABLE** in this sandbox. No physical Nova 7i is attached. |
| OS sandbox | Debian 12 (no Android toolchain) |
| Test suite | `CompatibilityTestEngine` (in-app, `:core-testing`) — implemented and WIRED in the UI, NOT executed against a real device |
| In-app self-test | UI not launched; the code path compiles in structure but cannot be compiled in this sandbox either (no JDK/AGP) |

## 2. Test matrix

Each test is run via the Tests screen (or by hand via Android Studio / adb).
Statuses reflect "expected when run on the Nova 7i after the official
microG install".

| # | Feature | How tested | Expected on Nova 7i (EMUI 12) | Status in this report |
|---|---|---|---|---|
| 1 | Google account sign-in | Runtime check for Google account in AccountManager | PARTIAL — microG-backed, not official Play Services | **NOT EXECUTED** |
| 2 | Play Store launching | Package presence + launch intent | PARTIAL — Aurora Store (not official Play Store) | **NOT EXECUTED** |
| 3 | Application downloads | Requires Aurora Store | PARTIAL — microG installer method | **NOT EXECUTED** |
| 4 | Play Services availability | Package presence + signature | PARTIAL — microG detected | **NOT EXECUTED** |
| 5 | Push notifications | microG FCM binding (best-effort) | PARTIAL — notifications may work; self-check NOT Green on EMUI 12 | **NOT EXECUTED** |
| 6 | Google Maps | Package presence + activity launch | PARTIAL — maps may run; not certified | **NOT EXECUTED** |
| 7 | WhatsApp installation | Package presence | SUPPORTED (installation) — WhatsApp does not require GMS | **NOT EXECUTED** |
| 8 | WhatsApp registration + notifications | Real-time | SUPPORTED — WhatsApp works without GMS | **NOT EXECUTED** |
| 9 | Google-dependent apps | Package presence of common Google apps | PARTIAL — microG not fully official | **NOT EXECUTED** |
| 10 | Device stability after reboot | Manual (reboot + rerun tests) | PARTIAL — microG survives reboot but Play Integrity FAILS | **NOT EXECUTED** |

## 3. What this means

**Nothing above is a claim of full GMS compatibility.** The closest
legitimate experience on this HMS device is: microG + Aurora Store →
partial Play Services / partial Play Store / good notifications / partial
Maps / Working WhatsApp / no Play-Integrity / no certification.

## 4. What needs to be run to finish

To close this report on a real Nova 7i, the following user-supplied steps
are required (the app walks through them):

1. Download and verify the -hw APKs (in-app verifier or sha256 + gpg).
2. Install microG Services + microG Companion (manual, user-clicked).
3. Install Aurora Store, point it at microG.
4. Reboot. Open microG Services Self-Check — expect signature spoofing to
   fail (documented); notifications should work.
5. Sign in with Google account via Aurora Store.
6. Open the Compatibility Tests screen and run all tests.
7. Record the results in this file's "Status" column with the executed
   timestamp and the actual Self-Check output.

## 5. Sample expected output (illustrative, NOT claimed as observed)

```
Play-services availability: PARTIAL — microG Services detected
Play Store replacement: PARTIAL — Aurora Store detected
Account sign-in: PARTIAL — Google account detected
WhatsApp: SUPPORTED — WhatsApp package present
Maps: PARTIAL — Google Maps present
Push notifications: NOT_TESTED — run microG Self-Check after install
Reboot stability: NOT_TESTED — reboot and re-run
```

**Nothing in this report is fabricated.** The status column above is
NOT_EXECUTED, and that is the honest answer today.
