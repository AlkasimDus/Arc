package com.arc.app.feature.friendmatch.data.session

import com.arc.app.feature.friendmatch.domain.session.RevealedCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The only place in the process that holds a revealed room code (contract §8), so the app and the
 * overlay cannot keep diverging copies. A code goes away after 30 s, and immediately on hide,
 * background, stage change, session end or logout.
 *
 * Clearing drops the reference; it does not wipe memory. The JVM may keep the string's bytes until
 * the garbage collector reuses them, which is why reveals are short and explicit.
 */
class GameCodeVault(
    private val scope: CoroutineScope,
    private val autoHideMs: Long = AUTO_HIDE_MS,
) {
    private val _revealed = MutableStateFlow<RevealedCode?>(null)
    val revealed: StateFlow<RevealedCode?> = _revealed.asStateFlow()

    private var generation = 0L
    private var hideJob: Job? = null

    /** Take this before requesting a code; [show] refuses the answer if [clear] ran in between. */
    @Synchronized
    fun ticket(): Long = generation

    @Synchronized
    fun show(ticket: Long, code: RevealedCode): Boolean {
        if (ticket != generation) return false
        hideJob?.cancel()
        _revealed.value = code
        hideJob = scope.launch {
            delay(code.visibleForMs.coerceIn(0L, autoHideMs))
            clearIfStill(code)
        }
        return true
    }

    @Synchronized
    fun clear() {
        generation++
        hideJob?.cancel()
        hideJob = null
        _revealed.value = null
    }

    @Synchronized
    private fun clearIfStill(code: RevealedCode) {
        if (_revealed.value === code) clear()
    }

    companion object {
        const val AUTO_HIDE_MS = 30_000L
    }
}
