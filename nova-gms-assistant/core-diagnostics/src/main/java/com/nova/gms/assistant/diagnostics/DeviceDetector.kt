package com.nova.gms.assistant.diagnostics

import android.content.Context
import android.os.Build
import android.os.StatFs
import android.os.Environment
import android.provider.Settings
import java.io.File
import com.nova.gms.assistant.model.DeviceProfile

/**
 * Gathers the device/firmware identity of the phone.
 *
 * This deliberately avoids root/recovery queries: everything here is read
 * through the public API plus best-effort `getprop`, and every failure is
 * handled so the app can never crash on an unusual build.
 *
 * Fields that can only be known on a physical device (bootloader state,
 * exact CUST code at runtime) are reported as "Unknown" rather than
 * guessed.
 */
class DeviceDetector(private val context: Context) {

    fun detect(): DeviceProfile {
        val fingerprint = bestEffortGetprop("ro.build.fingerprint") ?: Build.FINGERPRINT ?: "Unknown"
        val display = bestEffortGetprop("ro.build.display.id") ?: "Unknown"
        val softwareVersion = extractSoftwareVersion(fingerprint, display)
        val custCode = extractCustCode(softwareVersion, fingerprint, display)
        val releaseType = extractReleaseType(fingerprint)

        val statFs = runCatching { StatFs(Environment.getExternalStorageDirectory().absolutePath) }.getOrNull()
        val ramTotal = runCatching { Runtime.getRuntime().totalMemory() }.getOrDefault(0L)

        val model = Build.MODEL ?: "Unknown"
        val device = Build.DEVICE ?: "Unknown"
        val product = Build.PRODUCT ?: "Unknown"
        val board = Build.BOARD ?: "Unknown"

        val isNova7i = isNova7i(model, device, product)
        val isKnownSupported = isNova7i || hasKnownSupportedModelToken(model, device, product)

        return DeviceProfile(
            manufacturer = Build.MANUFACTURER ?: "Unknown",
            brand = Build.BRAND ?: "Unknown",
            model = model,
            board = board,
            device = device,
            product = product,
            hardware = Build.HARDWARE ?: "Unknown",
            cpu = Build.CPU_ABI ?: "Unknown",
            androidVersion = Build.VERSION.RELEASE ?: "Unknown",
            androidSdk = Build.VERSION.SDK_INT,
            apiLevelLabel = Build.VERSION.CODENAME ?: "Unknown",
            buildId = Build.DISPLAY ?: "Unknown",
            fingerprint = fingerprint,
            softwareVersion = softwareVersion,
            custCode = custCode,
            releaseType = releaseType,
            ramTotalBytes = ramTotal,
            storageTotalBytes = statFs?.totalBytes ?: 0L,
            storageFreeBytes = statFs?.availableBytes ?: 0L,
            lastKnownUpdate = fingerprint,
            isNova7i = isNova7i,
            isKnownSupportedModel = isKnownSupported,
        )
    }

    private fun extractSoftwareVersion(fingerprint: String, display: String): String {
        // fingerprint shape, e.g.:
        // HUAWEI/JNY-LX2/JNY-LX2:12/12.0.0.242/C636E4R5P4:user/release-keys
        val parts = fingerprint.split('/')
        if (parts.size >= 4) {
            val candidate = parts[3].trim()
            if (candidate.isNotEmpty() && candidate != "Unknown") return candidate
        }
        // fallback to the pretty display string "12.0.0.242"
        val pretty = Regex("(\\d+(\\.\\d+){1,3})").find(fingerprint)?.value
        if (pretty != null) return pretty
        return if (display == "Unknown") "Unknown" else display
    }

    private fun extractCustCode(softwareVersion: String, fingerprint: String, display: String): String {
        val sources = listOf(softwareVersion, fingerprint, display)
        for (source in sources) {
            if (source.isBlank() || source == "Unknown") continue
            val m = Regex("(C[0-9]{3,5})").find(source)
            if (m != null) return m.value
        }
        // legacy CUST via fingerprint split
        val parts = fingerprint.split('/')
        if (parts.size >= 5) {
            val candidate = parts[4].trim()
            val m = Regex("(C[0-9]{3,5})").find(candidate)
            if (m != null) return m.value
        }
        return "Unknown"
    }

    private fun extractReleaseType(fingerprint: String): String {
        // fingerprint shape:
        // HUAWEI/JNY-LX2/JNY-LX2:12/12.0.0.242/C636E4R5P4:user/release-keys
        // split -> index 4 is "C636E4R5P4:user". The part after the colon is the release type.
        val parts = fingerprint.split('/')
        if (parts.size >= 5) {
            val candidate = parts[4].trim()
            val types = candidate.split(':')
            if (types.size >= 2) {
                val t = types.last().trim()
                if (t.isNotEmpty()) return t
            }
        }
        val m = Regex("(userdebug|user|eng)").find(fingerprint)
        return m?.value ?: "Unknown"
    }

    private fun bestEffortGetprop(key: String): String? = runCatching {
        val process = Runtime.getRuntime().exec(arrayOf("getprop", key))
        val out = process.inputStream.bufferedReader().readText().trim()
        process.waitFor()
        if (out.isEmpty()) null else out
    }.getOrNull()

    private fun isNova7i(model: String, device: String, product: String): Boolean {
        val haystack = "$model $device $product".uppercase()
        if (haystack.contains("NOVA 7I") || haystack.contains("NOVA-7I")) return true
        // Huawei internal model family (Global): JNY-LX* / JNY-L2*
        return Regex("JNY-L[0-9]").containsMatchIn(haystack)
    }

    private fun hasKnownSupportedModelToken(model: String, device: String, product: String): Boolean {
        val haystack = "$model $device $product".uppercase()
        // Per the official microG-hw supported-model list (see docs/verified-components.md)
        val tokens = listOf(
            "NOVA 7I", "NOVA 7", "NOVA 7SE", "NOVA 8I", "NOVA 9", "NOVA 9SE", "NOVA 10",
            "NOVA 11", "NOVAY", "P40", "P40E", "P50", "P60", "P60PRO", "MATE 30", "MATE40",
            "MATEXS2", "MATEX3", "MATE 50", "MATE 60", "MATEPAD", "Y90", "Y70", "Y72", "Y91", "Y61"
        )
        return tokens.any { haystack.contains(it) }
    }
}
