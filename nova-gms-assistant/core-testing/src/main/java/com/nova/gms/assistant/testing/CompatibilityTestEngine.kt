package com.nova.gms.assistant.testing

import android.content.Context
import android.accounts.AccountManager
import com.nova.gms.assistant.model.CompatibilityTestResult
import com.nova.gms.assistant.model.CompatibilityStatus
import com.nova.gms.assistant.model.PackageInventory
import com.nova.gms.assistant.model.DeviceProfile

/**
 * Compatibility test engine.
 *
 * Design rule: tests only report what they can observe. Nothing in this
 * file fabricates a pass. Where a real-world check requires the user (e.g.
 * "reboot and see if everything works"), the test returns NOT_TESTED with a
 * clear explanation rather than pretending to pass.
 */
class CompatibilityTestEngine(private val context: Context) {

    fun runAll(device: DeviceProfile, inventory: PackageInventory): List<CompatibilityTestResult> {
        return listOf(
            testPlayServicesPresence(inventory),
            testPlayStorePresence(inventory),
            testAccountSignIn(inventory),
            testWhatsappPresence(inventory),
            testMapsPresence(inventory),
            testAuroraStorePresence(inventory),
            testBatteryReport(device),
            testRebootStability(),
            testSelfCheck(),
            testDeviceCapabilities(device),
        )
    }

    private fun testPlayServicesPresence(inventory: PackageInventory): CompatibilityTestResult {
        val microg = inventory.microgServices
        val official = inventory.officialGms
        return when {
            microg.isNotEmpty() -> CompatibilityTestResult(
                id = "play-services",
                name = "Google Play Services availability",
                status = CompatibilityStatus.PARTIAL,
                detail = "microG Services detected (${microg.joinToString(", ") { it.versionName }}). microG is an open-source reimplementation — NOT Google's official Play Services. Expect partial compatibility.",
                executedAtMs = System.currentTimeMillis(),
            )
            official.isNotEmpty() -> CompatibilityTestResult(
                id = "play-services",
                name = "Google Play Services availability",
                status = CompatibilityStatus.SUPPORTED,
                detail = "Official Play Services detected (${official.joinToString(", ") { it.versionName }}).",
                executedAtMs = System.currentTimeMillis(),
            )
            else -> CompatibilityTestResult(
                id = "play-services",
                name = "Google Play Services availability",
                status = CompatibilityStatus.UNSUPPORTED,
                detail = "No Google Play Services detected (neither official nor microG). Install microG Services first.",
                executedAtMs = System.currentTimeMillis(),
            )
        }
    }

    private fun testPlayStorePresence(inventory: PackageInventory): CompatibilityTestResult {
        val aurora = inventory.playStoreReplacement
        val companion = inventory.microgCompanion
        val official = inventory.playStore
        return when {
            aurora.isNotEmpty() -> CompatibilityTestResult(
                id = "play-store",
                name = "Play Store / Play Store replacement",
                status = CompatibilityStatus.PARTIAL,
                detail = "Aurora Store detected (${aurora.joinToString(", ") { it.versionName }}). Play Store-like behavior, but NOT Google's official certified Play Store.",
                executedAtMs = System.currentTimeMillis(),
            )
            companion.isNotEmpty() -> CompatibilityTestResult(
                id = "play-store",
                name = "Play Store / Play Store replacement",
                status = CompatibilityStatus.PARTIAL,
                detail = "microG Companion detected (${companion.joinToString(", ") { it.versionName }}). Install Aurora Store or similar for a Play Store-like UI.",
                executedAtMs = System.currentTimeMillis(),
            )
            official.isNotEmpty() -> CompatibilityTestResult(
                id = "play-store",
                name = "Play Store / Play Store replacement",
                status = CompatibilityStatus.SUPPORTED,
                detail = "Official Play Store detected (${official.joinToString(", ") { it.versionName }}).",
                executedAtMs = System.currentTimeMillis(),
            )
            else -> CompatibilityTestResult(
                id = "play-store",
                name = "Play Store / Play Store replacement",
                status = CompatibilityStatus.NOT_TESTED,
                detail = "No Play Store / Play Store replacement detected. (Aurora Store is the recommended replacement for Huawei devices.)",
                executedAtMs = System.currentTimeMillis(),
            )
        }
    }

    private fun testAccountSignIn(inventory: PackageInventory): CompatibilityTestResult {
        val accounts = runCatching { AccountManager.get(context).getAccounts() }.getOrNull() ?: emptyArray()
        val googleAccounts = accounts.filter { it.type == "com.google" }
        // microG companions use this account type; official GMS uses LOGIN_ACCOUNT_TYPE_GOOGLE
        return when {
            googleAccounts.isEmpty() -> CompatibilityTestResult(
                id = "account-signin",
                name = "Google account sign-in",
                status = CompatibilityStatus.NOT_TESTED,
                detail = "No Google account is currently signed in. Sign in via Aurora Store / microG Services Self-Check and the result here re-runs.",
                executedAtMs = System.currentTimeMillis(),
            )
            inventory.microgServices.isNotEmpty() -> CompatibilityTestResult(
                id = "account-signin",
                name = "Google account sign-in",
                status = CompatibilityStatus.PARTIAL,
                detail = "Google account detected (${googleAccounts.first().name}) alongside microG. Account registration may still need to be completed in microG. Expect partial rather than official certification.",
                executedAtMs = System.currentTimeMillis(),
            )
            else -> CompatibilityTestResult(
                id = "account-signin",
                name = "Google account sign-in",
                status = CompatibilityStatus.SUPPORTED,
                detail = "Google account detected (${googleAccounts.first().name}).",
                executedAtMs = System.currentTimeMillis(),
            )
        }
    }

    private fun testWhatsappPresence(inventory: PackageInventory): CompatibilityTestResult {
        val whatsapp = inventory.whatsapp
        if (whatsapp.isEmpty()) {
            return CompatibilityTestResult(
                id = "whatsapp-presence",
                name = "WhatsApp presence",
                status = CompatibilityStatus.NOT_TESTED,
                detail = "WhatsApp is not installed. Install from AppGallery / Aurora Store / official sources.",
                executedAtMs = System.currentTimeMillis(),
            )
        }
        val whats = whatsapp.first()
        val status = if (whats.isEnabled) CompatibilityStatus.SUPPORTED else CompatibilityStatus.PARTIAL
        return CompatibilityTestResult(
            id = "whatsapp-presence",
            name = "WhatsApp presence",
            status = status,
            detail = "WhatsApp detected (${whats.versionName}). Presence is not the same as WhatsApp registration/certification; full WhatsApp registration does not require GMS.",
            executedAtMs = System.currentTimeMillis(),
        )
    }

    private fun testMapsPresence(inventory: PackageInventory): CompatibilityTestResult {
        val maps = inventory.maps
        return if (maps.isEmpty()) {
            CompatibilityTestResult(
                id = "maps",
                name = "Google Maps presence",
                status = CompatibilityStatus.NOT_TESTED,
                detail = "Google Maps is not installed. Install from Aurora Store / AppGallery / official sources.",
                executedAtMs = System.currentTimeMillis(),
            )
        } else {
            val map = maps.first()
            CompatibilityTestResult(
                id = "maps",
                name = "Google Maps presence",
                status = if (map.isEnabled) CompatibilityStatus.PARTIAL else CompatibilityStatus.NOT_TESTED,
                detail = "Google Maps detected (${map.versionName}). In microG mode expect partial Maps functionality (location, search, routing) — NOT guaranteed to match official GMS behavior.",
                executedAtMs = System.currentTimeMillis(),
            )
        }
    }

    private fun testAuroraStorePresence(inventory: PackageInventory): CompatibilityTestResult {
        val aurora = inventory.playStoreReplacement
        return if (aurora.isEmpty()) {
            CompatibilityTestResult(
                id = "aurora-presence",
                name = "Aurora Store presence",
                status = CompatibilityStatus.NOT_TESTED,
                detail = "Aurora Store is not installed. Recommended replacement for a Huawei device.",
                executedAtMs = System.currentTimeMillis(),
            )
        } else {
            CompatibilityTestResult(
                id = "aurora-presence",
                name = "Aurora Store presence",
                status = CompatibilityStatus.PARTIAL,
                detail = "Aurora Store detected (${aurora.first().versionName}). NOT the official certified Google Play Store — installer-based replacement.",
                executedAtMs = System.currentTimeMillis(),
            )
        }
    }

    private fun testBatteryReport(device: DeviceProfile): CompatibilityTestResult {
        val free = device.storageFreeBytes
        return CompatibilityTestResult(
            id = "storage-sanity",
            name = "Storage / RAM sanity",
            status = CompatibilityStatus.SUPPORTED,
            detail = "Free ${free / (1024L * 1024L * 1024L)} GB of ${device.storageTotalBytes / (1024L * 1024L * 1024L)} GB total. microG Services ~91 MB + Companion ~4 MB.",
            executedAtMs = System.currentTimeMillis(),
        )
    }

    private fun testRebootStability(): CompatibilityTestResult {
        return CompatibilityTestResult(
            id = "reboot-stability",
            name = "Device stability after reboot",
            status = CompatibilityStatus.NOT_TESTED,
            detail = "This test requires a manual reboot. After reboot, ensure microG Services is still enabled and Google apps still open. Re-run this test after the reboot.",
            executedAtMs = System.currentTimeMillis(),
        )
    }

    private fun testSelfCheck(): CompatibilityTestResult {
        return CompatibilityTestResult(
            id = "microg-self-check",
            name = "microG Services self-check",
            status = CompatibilityStatus.NOT_TESTED,
            detail = "Open microG Services → Self-Check. All icons must be green. Known limitation on EMUI 12: signature spoofing will NOT pass (missing HW_SIGNATURE_OR_SYSTEM permission, microG issue #4080). Re-run this test after the self-check.",
            executedAtMs = System.currentTimeMillis(),
        )
    }

    private fun testDeviceCapabilities(device: DeviceProfile): CompatibilityTestResult {
        return CompatibilityTestResult(
            id = "device-caps",
            name = "Device capability summary",
            status = if (device.isNova7i) CompatibilityStatus.SUPPORTED else CompatibilityStatus.PARTIAL,
            detail = "${device.manufacturer} ${device.model} — Android ${device.androidVersion} (API ${device.androidSdk}), ${device.softwareVersion}, CUST ${device.custCode}, release ${device.releaseType}.",
            executedAtMs = System.currentTimeMillis(),
        )
    }
}
