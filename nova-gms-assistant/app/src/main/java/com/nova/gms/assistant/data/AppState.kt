package com.nova.gms.assistant.data

import com.nova.gms.assistant.model.CompatibilityTestResult
import com.nova.gms.assistant.model.DeviceProfile
import com.nova.gms.assistant.model.InstallStep
import com.nova.gms.assistant.model.PackageInventory
import com.nova.gms.assistant.model.ReadinessReport
import com.nova.gms.assistant.model.LogEntry

/** Verify-result payload stored in state. */
data class VerifyFileResult(
    val filename: String,
    val sizeBytes: Long,
    val sha256Hex: String,
    val matchesExpected: Boolean,
    val whichExpected: String?,
    val expectedSha256: String?,
) {
    fun isHonestOnly(): Boolean = true
}

/** Full UI-facing state. */
data class AppState(
    val isLoading: Boolean = false,
    val device: DeviceProfile = DeviceProfile(),
    val inventory: PackageInventory = PackageInventory(),
    val readiness: ReadinessReport = ReadinessReport(),
    val steps: List<InstallStep> = emptyList(),
    val testResults: List<CompatibilityTestResult> = emptyList(),
    val logs: List<LogEntry> = emptyList(),
    val verifyFileResult: VerifyFileResult? = null,
    val isExecutingTests: Boolean = false,
)
