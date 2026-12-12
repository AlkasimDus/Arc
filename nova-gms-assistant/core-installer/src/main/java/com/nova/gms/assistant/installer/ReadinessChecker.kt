package com.nova.gms.assistant.installer

import com.nova.gms.assistant.model.CompatibilityStatus
import com.nova.gms.assistant.model.DeviceProfile
import com.nova.gms.assistant.model.PackageInventory
import com.nova.gms.assistant.model.ReadinessCheck
import com.nova.gms.assistant.model.ReadinessReport
import com.nova.gms.assistant.diagnostics.RootDetection

/**
 * Runs the pre-installation readiness checks.
 *
 * This is a pure function of the device snapshot. It NEVER performs any
 * install, flash, or system modification; it only produces a ReadinessReport.
 */
class ReadinessChecker(
    private val device: DeviceProfile,
    private val inventory: PackageInventory,
) {
    fun run(): ReadinessReport {
        val checks = mutableListOf<ReadinessCheck>()

        checks += deviceModelCheck()
        checks += custCodeCheck()
        checks += emuiVersionCheck()
        checks += storageCheck()
        checks += sdkCheck()
        checks += legacyGmsConflictCheck()
        checks += microgCheck()
        checks += rootCheck()

        // Bootloader state and background-optimization state cannot be read
        // reliably from an app; we never claim them. The user confirms them.
        checks += ReadinessCheck(
            id = "bootloader-state",
            title = "Bootloader state",
            status = CompatibilityStatus.NOT_TESTED,
            detail = "Apps cannot read bootloader state reliably. Check Settings > About phone > Build number. (You are NOT expected to unlock the bootloader for this project.)",
            howToFix = null,
        )
        checks += ReadinessCheck(
            id = "battery-optimization",
            title = "Background battery optimization",
            status = CompatibilityStatus.NOT_TESTED,
            detail = "microG needs background permission. Check Settings > Apps > microG Services > Battery (set to Unrestricted). This cannot be set programmatically and is never done silently.",
            howToFix = "Settings > Apps & services > microG Services > Battery > Unrestricted",
        )

        return ReadinessReport(checks)
    }

    private fun deviceModelCheck(): ReadinessCheck {
        val detail = "Model ${device.model} (${device.device}/${device.product}) — ${device.manufacturer} ${device.brand}"
        return if (device.isNova7i) {
            ReadinessCheck(
                id = "device-model",
                title = "Nova 7i detected",
                status = CompatibilityStatus.SUPPORTED,
                detail = "$detail — official microG-hw supported model (C636 CUST).",
                howToFix = null,
            )
        } else if (device.isKnownSupportedModel) {
            ReadinessCheck(
                id = "device-model",
                title = "Known supported model",
                status = CompatibilityStatus.PARTIAL,
                detail = "$detail — supported-model family (microG-hw) but not the exact Nova 7i. Verify against the official support list.",
                howToFix = "Confirm the exact model is listed in docs/verified-components.md (microG-hw support list).",
            )
        } else {
            ReadinessCheck(
                id = "device-model",
                title = "Unknown device model",
                status = CompatibilityStatus.UNSUPPORTED,
                detail = "$detail — this model is not on the documented microG-hw supported-model list. Proceed only with the generic microG guide.",
                howToFix = "Confirm the model against the official microG-hw support list before proceeding.",
            )
        }
    }

    private fun custCodeCheck(): ReadinessCheck {
        val cust = device.custCode
        return if (cust == "C636") {
            ReadinessCheck(
                id = "cust-code",
                title = "CUST code (microG-hw condition)",
                status = CompatibilityStatus.SUPPORTED,
                detail = "CUST code detected as C636 — the code required by the official microG-hw builds.",
                howToFix = null,
            )
        } else {
            ReadinessCheck(
                id = "cust-code",
                title = "CUST code (microG-hw condition)",
                status = CompatibilityStatus.PARTIAL,
                detail = "CUST code '$cust' was detected. The official microG-hw builds require a C636 CUST code. Some other regions may still work via AppGallery region switching (AppGallery → Me → Settings → Region) but this is undocumented and not guaranteed.",
                howToFix = "Verify the CUST code detected above. If the device is C636, the official -hw build should install. Otherwise, use the generic microG guide (docs/installation-guide.md).",
            )
        }
    }

    private fun emuiVersionCheck(): ReadinessCheck {
        val version = device.softwareVersion
        val emui = Regex("^(\\d+)(\\.\\d+)*").find(version)?.groupValues?.get(1)?.toIntOrNull()
        val status = when {
            emui == null -> CompatibilityStatus.NOT_TESTED
            emui >= 13 -> CompatibilityStatus.SUPPORTED
            emui >= 12 -> CompatibilityStatus.PARTIAL
            else -> CompatibilityStatus.PARTIAL
        }
        val detail = when {
            emui == null -> "Software version '$version' could not be parsed."
            emui >= 13 -> "EMUI $emui+ — microG-hw performs full signature spoofing (best result)."
            emui >= 12 -> "EMUI $emui — signature spoofing is expected to FAIL for the -hw build on EMUI 12 (missing HW_SIGNATURE_OR_SYSTEM permission, microG issue #4080). Notifications and some Google apps may work; full parity is not achievable."
            else -> "EMUI $emui — verify against the official supported-model list."
        }
        return ReadinessCheck(
            id = "emui-version",
            title = "Firmware version",
            status = status,
            detail = detail,
            howToFix = if (status == CompatibilityStatus.PARTIAL) "EMUI 13.1+ is the recommended baseline for full microG-hw signature spoofing. The Nova 7i will not receive EMUI 13+ — expect partial functionality." else null,
        )
    }

    private fun storageCheck(): ReadinessCheck {
        val freeMb = device.storageFreeBytes / (1024L * 1024L)
        val status = if (freeMb >= 500) CompatibilityStatus.SUPPORTED else CompatibilityStatus.UNSUPPORTED
        return ReadinessCheck(
            id = "storage",
            title = "Storage",
            status = status,
            detail = "${device.storageFreeBytes / (1024L * 1024L * 1024L)} GB free of ${device.storageTotalBytes / (1024L * 1024L * 1024L)} GB total. microG Services is ~91 MB; Companion ~4 MB.",
            howToFix = if (status == CompatibilityStatus.UNSUPPORTED) "Free at least 500 MB of storage before proceeding." else null,
        )
    }

    private fun sdkCheck(): ReadinessCheck {
        val status = if (device.androidSdk >= 26) CompatibilityStatus.SUPPORTED else CompatibilityStatus.UNSUPPORTED
        return ReadinessCheck(
            id = "sdk-level",
            title = "Android level",
            status = status,
            detail = "Android ${device.androidVersion} (API ${device.androidSdk}, level code '${device.apiLevelLabel}'). microG requires Android 8+ (API 26+); the Nova 7i ships API 29.",
            howToFix = if (status == CompatibilityStatus.UNSUPPORTED) "This device is below the documented minimum; do not install microG." else null,
        )
    }

    private fun legacyGmsConflictCheck(): ReadinessCheck {
        val conflicts = inventory.conflictingLegacy
        return if (conflicts.isEmpty()) {
            ReadinessCheck(
                id = "legacy-gms",
                title = "No conflicting legacy Google packages",
                status = CompatibilityStatus.SUPPORTED,
                detail = "No official-looking Google Play Services / Play Store packages were detected.",
                howToFix = null,
            )
        } else {
            ReadinessCheck(
                id = "legacy-gms",
                title = "Conflicting legacy Google packages",
                status = CompatibilityStatus.UNSUPPORTED,
                detail = "Found: ${conflicts.joinToString(", ") { it.label }}. The official microG-hw builds MUST NOT be installed alongside legacy official GMS (the official Huawei FAQ requires uninstalling first).",
                howToFix = "Uninstall the listed packages (Settings > Apps > <package> > Uninstall), then re-run the checks. Do NOT force-stop, disable or remove system partitions for this project.",
            )
        }
    }

    private fun microgCheck(): ReadinessCheck {
        val microg = inventory.microgServices + inventory.microgCompanion
        if (microg.isEmpty()) {
            return ReadinessCheck(
                id = "microg-present",
                title = "microG presence",
                status = CompatibilityStatus.NOT_TESTED,
                detail = "microG is not installed yet (expected). Install microG Services + microG Companion from the official sources.",
                howToFix = "Follow the Installation wizard.",
            )
        }
        return ReadinessCheck(
            id = "microg-present",
            title = "microG presence",
            status = CompatibilityStatus.SUPPORTED,
            detail = "Detected: ${microg.joinToString(", ") { it.label }} (${microg.joinToString(", ") { it.versionName }}). Verify via Settings > Apps > microG Services and run the self-check.",
            howToFix = null,
        )
    }

    private fun rootCheck(): ReadinessCheck {
        val root = RootDetection.detect()
        return if (root) {
            ReadinessCheck(
                id = "root-state",
                title = "Root state",
                status = CompatibilityStatus.PARTIAL,
                detail = "Root indicators detected: ${RootDetection.detectedPaths().joinToString()}. Root is not required for microG. Proceed only with care.",
                howToFix = "Root is not required. Do not modify the system for this project.",
            )
        } else {
            ReadinessCheck(
                id = "root-state",
                title = "Root state",
                status = CompatibilityStatus.SUPPORTED,
                detail = "No root indicators detected (HEURISTIC — absence is not proof).",
                howToFix = null,
            )
        }
    }
}
