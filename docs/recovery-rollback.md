# Recovery and rollback guide — Nova GMS Assistant

This guide covers undoing the steps the installer instructs, without
flashing firmware or unlocking bootloaders.

## 1. Detection

Open the app → Device screen to confirm the device and the firmware.
Open the App → Recovery screen for the exact in-app steps.

## 2. Step-by-step rollback

### 2.1 Uninstall microG Companion and microG Services

1. Settings → Apps & services → microG Services → Uninstall
2. Settings → Apps & services → microG Companion → Uninstall
3. Optionally uninstall Aurora Store (Settings → Apps → Aurora Store → Uninstall)
4. Reboot

The rollback is a normal package uninstall. No mod flashing, no system
writes, no data loss beyond the package's own data.

### 2.2 Logs

Delete the app's logs if desired. Settings → Apps → Nova GMS Assistant →
Storage → Clear storage. (Or open the Logs screen → Clear logs.)

### 2.3 Restore the official state

- If legacy official-looking Play Store packages had been uninstalled and
  the device genuinely needs them restored, they must be re-installed
  through AppGallery or the browser (note: there is no legal path to
  reinstall official GMS for this HMS device).
- Everything else returns to stock.

## 3. Last resort (do NOT do this)

**Factory reset** is the only way back to a pristine state after
untested system-level modifications. This project never causes system-level
modifications, so this step is never required — and if used, it should be
done only with explicit backup, and is a destructive action.

## 4. What is impossible to undo from this app

- System-level mods, firmware flashes, bootloader unlocks — none of these
  are performed by this project.
- The user's own Sign-In / account sign-out state inside Google Apps —
  user-managed.

## 5. Rollback difference table

| State before | Safe action | Undoable | Data loss? |
|---|---|---|---|
| No microG (before install) | n/a | n/a | none |
| microG installed | Settings uninstall | yes | packages' data only (backed up) |
| Conflicting legacy GMS removed | re-install official via AppGallery | partial | none |
| Firmware/bootloader state | DO NOT CHANGE | n/a | n/a |

## 6. Recovery log

Open the app → Logs to view the local installation history (on-device
plain-text log, never transmitted).
