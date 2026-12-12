package com.nova.gms.assistant.model

/**
 * The shared data model for the whole project.
 *
 * Everything in this module is pure data / pure functions. No Android
 * platform dependencies are allowed here on purpose (this module must stay
 * usable from Kotlin-only unit tests and from future headless tooling).
 */

/**
 * Verdict attached to a single check, a feature, or a whole install state.
 *
 * Semantics (the same four values are used everywhere in the app):
 *  - SUPPORTED    : verified at runtime or confirmed present/configured.
 *  - PARTIAL      : present and functional, but with limitations that must
 *                    be disclosed to the user.
 *  - UNSUPPORTED  : requirement unmet; full functionality is blocked.
 *  - NOT_TESTED   : the device state does not allow us to know the answer.
 *
 * IMPORTANT: a package being installed is never, by itself, proof of
 * support. This status must only be SUPPORTED after the runtime check
 * actually passes, and must never be guessed.
 */
enum class CompatibilityStatus(val title: String, val multiplier: Int) {
    SUPPORTED("Supported", 3),
    PARTIAL("Partially supported", 2),
    NOT_TESTED("Not tested", 1),
    UNSUPPORTED("Unsupported", 0);

    companion object {
        /** Worst-of combination used for aggregate rollups. */
        fun worst(a: CompatibilityStatus, b: CompatibilityStatus): CompatibilityStatus =
            if (a.multiplier <= b.multiplier) a else b

        fun worstOf(list: List<CompatibilityStatus>): CompatibilityStatus =
            list.minByOrNull { it.multiplier } ?: NOT_TESTED
    }
}

/** Immutable snapshot of the device / firmware. */
data class DeviceProfile(
    val manufacturer: String = "Unknown",
    val brand: String = "Unknown",
    val model: String = "Unknown",
    val board: String = "Unknown",
    val device: String = "Unknown",
    val product: String = "Unknown",
    val hardware: String = "Unknown",
    val cpu: String = "Unknown",
    val androidVersion: String = "Unknown",
    val androidSdk: Int = -1,
    val apiLevelLabel: String = "Unknown",
    val buildId: String = "Unknown",
    val fingerprint: String = "Unknown",
    val softwareVersion: String = "Unknown",  // EMUI / HarmonyOS version, best effort
    val custCode: String = "Unknown",          // CUST code, best effort
    val releaseType: String = "Unknown",       // user / eng / userdebug, best effort
    val ramTotalBytes: Long = 0L,
    val storageTotalBytes: Long = 0L,
    val storageFreeBytes: Long = 0L,
    val lastKnownUpdate: String = "Unknown",
    val isNova7i: Boolean = false,
    val isKnownSupportedModel: Boolean = false,
)

/** One installed-package record. */
data class PackageInfo(
    val packageName: String,
    val label: String = "Unknown",
    val versionName: String = "Unknown",
    val versionCode: Long = 0L,
    val isSystem: Boolean = false,
    val isEnabled: Boolean = false,
    val signatureSha256: List<String> = emptyList(),
    val category: PackageCategory = PackageCategory.UNKNOWN,
)

enum class PackageCategory {
    OFFICIAL_GMS,       // org.google... official-looking package
    MICROG_SERVICES,    // microG Services (com.google.android.gms-hw)
    MICROG_COMPANION,   // microG Companion / "FakeStore" (com.android.vending)
    PLAY_STORE,         // Play Store (official or Aurora)
    PLAY_STORE_REPLACEMENT,
    WHATSAPP,
    GOOGLE_MAPS,
    OTHER,
    UNKNOWN,
}

/** Snapshot of Google-related package activity on the device. */
data class PackageInventory(
    val packages: List<PackageInfo> = emptyList(),
) {
    val officialGms: List<PackageInfo> get() = packages.filter { it.category == PackageCategory.OFFICIAL_GMS }
    val microgServices: List<PackageInfo> get() = packages.filter { it.category == PackageCategory.MICROG_SERVICES }
    val microgCompanion: List<PackageInfo> get() = packages.filter { it.category == PackageCategory.MICROG_COMPANION }
    val playStore: List<PackageInfo> get() = packages.filter { it.category == PackageCategory.PLAY_STORE }
    val playStoreReplacement: List<PackageInfo> get() = packages.filter { it.category == PackageCategory.PLAY_STORE_REPLACEMENT }
    val whatsapp: List<PackageInfo> get() = packages.filter { it.category == PackageCategory.WHATSAPP }
    val maps: List<PackageInfo> get() = packages.filter { it.category == PackageCategory.GOOGLE_MAPS }
    val conflictingLegacy: List<PackageInfo>
        get() = packages.filter {
            it.category == PackageCategory.OFFICIAL_GMS || it.category == PackageCategory.PLAY_STORE || it.category == PackageCategory.PLAY_STORE_REPLACEMENT
        }
}

/** A single readiness check (readiness report). */
data class ReadinessCheck(
    val id: String,
    val title: String,
    val status: CompatibilityStatus = CompatibilityStatus.NOT_TESTED,
    val detail: String = "",
    val howToFix: String? = null,
)

/** The full readiness report. */
data class ReadinessReport(
    val checks: List<ReadinessCheck> = emptyList(),
) {
    val supported: Int get() = checks.count { it.status == CompatibilityStatus.SUPPORTED }
    val partial: Int get() = checks.count { it.status == CompatibilityStatus.PARTIAL }
    val unsupported: Int get() = checks.count { it.status == CompatibilityStatus.UNSUPPORTED }
    val notTested: Int get() = checks.count { it.status == CompatibilityStatus.NOT_TESTED }

    val overall: CompatibilityStatus get() =
        CompatibilityStatus.worstOf(checks.map { it.status })
}

/** One step of the guided installation workflow. */
data class InstallStep(
    val id: String,
    val title: String,
    val description: String,
    val required: Boolean = true,
    val manual: Boolean = false,
    val guidance: String = "",
    val status: CompatibilityStatus = CompatibilityStatus.NOT_TESTED,
)

/** One compatibility test. The status MUST never be faked. */
data class CompatibilityTestResult(
    val id: String,
    val name: String,
    val status: CompatibilityStatus = CompatibilityStatus.NOT_TESTED,
    val detail: String = "",
    val executedAtMs: Long = 0L,
)

enum class LogLevel(val label: String) {
    INFO("INFO"),
    WARN("WARN"),
    ERROR("ERROR"),
    SUCCESS("OK");
}

data class LogEntry(
    val timestampMs: Long,
    val level: LogLevel,
    val source: String,
    val message: String,
) {
    fun formatted(): String =
        "[${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getDefault() }.format(java.util.Date(timestampMs))}] " +
            "[${level.label}] $source: $message"
}

/** The overall install-state summary used by the dashboard. */
data class InstallationStatus(
    val device: DeviceProfile,
    val inventory: PackageInventory,
    val readiness: ReadinessReport,
    val steps: List<InstallStep>,
    val testResults: List<CompatibilityTestResult>,
) {
    val stepsDone: Int get() = steps.count { it.status == CompatibilityStatus.SUPPORTED }
    val stepsTotal: Int get() = steps.size
    val testsPassed: Int get() = testResults.count { it.status == CompatibilityStatus.SUPPORTED }
    val testsTotal: Int get() = testResults.size

    val overall: CompatibilityStatus get() =
        CompatibilityStatus.worstOf(
            listOf(
                readiness.overall,
                aggregate(testResults.map { it.status }),
            )
        )

    private fun aggregate(statuses: List<CompatibilityStatus>): CompatibilityStatus =
        if (statuses.isEmpty()) CompatibilityStatus.NOT_TESTED
        else if (statuses.all { it == CompatibilityStatus.SUPPORTED }) CompatibilityStatus.SUPPORTED
        else CompatibilityStatus.worstOf(statuses)
}

/** Tiny format helpers shared by UI and logs. */
object Format {
    fun bytes(b: Long): String = when {
        b >= 1L shl 40 -> "%.1f TB".format(b / (1L shl 40).toDouble())
        b >= 1L shl 30 -> "%.1f GB".format(b / (1L shl 30).toDouble())
        b >= 1L shl 20 -> "%.1f MB".format(b / (1L shl 20).toDouble())
        else -> "%d B".format(b)
    }

    fun shortDate(ms: Long): String = if (ms <= 0) "-" else
        java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).format(java.util.Date(ms))
}
