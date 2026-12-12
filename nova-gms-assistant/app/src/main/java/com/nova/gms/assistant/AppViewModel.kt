package com.nova.gms.assistant

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nova.gms.assistant.data.AppState
import com.nova.gms.assistant.data.VerifyFileResult
import com.nova.gms.assistant.installer.ExpectedHashes
import com.nova.gms.assistant.model.CompatibilityStatus
import com.nova.gms.assistant.model.LogEntry
import com.nova.gms.assistant.model.LogLevel
import com.nova.gms.assistant.diagnostics.SignatureVerifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Single source of truth for the UI.
 *
 * The view-model NEVER installs, flashes, uninstalls, or modifies the
 * system. It:
 *   - reads device/package state,
 *   - runs readiness/tests,
 *   - verifies file signatures the user explicitly selected,
 *   - and logs the result locally.
 */
class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as NovaGmsAssistantApp).container

    private val _uiState = MutableStateFlow(AppState())
    val uiState: StateFlow<AppState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        _uiState.update { it.copy(isLoading = true) }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val device = container.deviceDetector.detect()
                val inventory = container.packageInventory.inventory()
                val readiness = container.readiness(device, inventory)

                val prevSteps = _uiState.value.steps
                val steps = container.defaultSteps().map { step ->
                    prevSteps.find { it.id == step.id }?.let { step.copy(status = it.status) } ?: step
                }

                _uiState.update {
                    it.copy(
                        isLoading = false,
                        device = device,
                        inventory = inventory,
                        readiness = readiness,
                        steps = steps,
                        logs = container.logStore.load().sortedByDescending { e -> e.timestampMs },
                    )
                }
            }.onFailure {
                log(LogLevel.ERROR, "refresh", "Refresh failed: ${it.message}")
                _uiState.update { it.copy(isLoading = false) }
            }
        }
    }

    fun runTests() {
        _uiState.update { it.copy(isExecutingTests = true) }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val device = _uiState.value.device
                val inventory = _uiState.value.inventory
                val results = container.testEngine.runAll(device, inventory)
                val accepted = results.count { it.status == CompatibilityStatus.SUPPORTED }
                _uiState.update { it.copy(testResults = results, isExecutingTests = false) }
                log(LogLevel.INFO, "tests", "Compatibility tests finished: $accepted/${results.size} reported Supported.")
            }.onFailure {
                log(LogLevel.ERROR, "tests", "Tests failed: ${it.message}")
                _uiState.update { it.copy(isExecutingTests = false) }
            }
        }
    }

    fun markStepDone(stepId: String) {
        _uiState.update { state ->
            state.copy(steps = state.steps.map { if (it.id == stepId) it.copy(status = CompatibilityStatus.SUPPORTED) else it })
        }
        log(LogLevel.SUCCESS, "install", "Step marked done: $stepId")
    }

    fun undoStep(stepId: String) {
        _uiState.update { state ->
            state.copy(steps = state.steps.map { if (it.id == stepId) it.copy(status = CompatibilityStatus.NOT_TESTED) else it })
        }
        log(LogLevel.INFO, "install", "Step reset: $stepId")
    }

    fun resetSteps() {
        _uiState.update { state ->
            state.copy(steps = state.steps.map { it.copy(status = CompatibilityStatus.NOT_TESTED) })
        }
        log(LogLevel.INFO, "install", "All install steps reset.")
    }

    fun verifyFile(bytes: ByteArray, filename: String) {
        // Verify off the main thread; sha256 of large APKs is CPU-bound.
        viewModelScope.launch(Dispatchers.IO) {
            val gms = SignatureVerifier.verifyFileDigest(bytes, ExpectedHashes.MICROG_SERVICES_HW_SHA256)
            val vending = SignatureVerifier.verifyFileDigest(bytes, ExpectedHashes.MICROG_COMPANION_HW_SHA256)
            val result = when {
            gms.matches -> VerifyFileResult(filename, bytes.size.toLong(), gms.sha256Hex, true, ExpectedHashes.MICROG_SERVICES_HW, ExpectedHashes.MICROG_SERVICES_HW_SHA256)
            vending.matches -> VerifyFileResult(filename, bytes.size.toLong(), vending.sha256Hex, true, ExpectedHashes.MICROG_COMPANION_HW, ExpectedHashes.MICROG_COMPANION_HW_SHA256)
                else -> VerifyFileResult(filename, bytes.size.toLong(), gms.sha256Hex, false, null, ExpectedHashes.MICROG_SERVICES_HW_SHA256)
            }
            _uiState.update { it.copy(verifyFileResult = result) }
            log(
                if (result.matchesExpected) LogLevel.SUCCESS else LogLevel.ERROR,
                "verify",
                if (result.matchesExpected)
                    "APK verified: $filename (${result.whichExpected})"
                else
                    "APK digest mismatch: $filename",
            )
        }
    }

    fun clearLogs() {
        container.logStore.clear()
        _uiState.update { it.copy(logs = emptyList()) }
        log(LogLevel.INFO, "logs", "Log cleared.")
    }

    private fun log(level: LogLevel, source: String, message: String) {
        val entry = LogEntry(System.currentTimeMillis(), level, source, message)
        container.logStore.append(entry)
        _uiState.update { it.copy(logs = container.logStore.load().sortedByDescending { e -> e.timestampMs }) }
    }
}
