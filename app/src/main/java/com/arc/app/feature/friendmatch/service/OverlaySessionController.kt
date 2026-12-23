package com.arc.app.feature.friendmatch.service

import android.os.Build
import com.arc.app.core.config.FriendMatchFlags
import com.arc.app.feature.friendmatch.data.session.FriendMatchSessionRepository
import com.arc.app.feature.friendmatch.data.session.GameCodeVault
import com.arc.app.feature.friendmatch.domain.session.SharedSessionState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch

enum class OverlayStopReason {
    /** Ended, expired, left, replaced or logged out. */
    SESSION_OVER,
    DISABLED_BY_CONFIG,
    PERMISSION_REVOKED,
    WINDOW_REFUSED,
    IDLE,
}

/**
 * Decides when the overlay is visible and when its service must stop. It holds no Android types,
 * so every path can be tested without a device.
 */
class OverlaySessionController(
    private val sessionId: String,
    private val repository: FriendMatchSessionRepository,
    private val vault: GameCodeVault,
    private val flags: StateFlow<FriendMatchFlags>,
    private val canDrawOverlays: Flow<Boolean>,
    private val isArcInForeground: StateFlow<Boolean>,
    private val window: OverlayWindow,
    private val idleTimeoutMs: Long = IDLE_TIMEOUT_MS,
    private val sdkInt: Int = Build.VERSION.SDK_INT,
) {
    private val _state = MutableStateFlow<SharedSessionState?>(null)

    /** For the overlay content; null until the server has answered. */
    val state: StateFlow<SharedSessionState?> = _state.asStateFlow()

    private val interactions = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val isOver = MutableStateFlow(false)

    fun onUserInteraction() {
        interactions.tryEmit(Unit)
    }

    /** Runs until the service has no reason to exist. Cancelling it cleans up the same way. */
    suspend fun run(): OverlayStopReason = try {
        coroutineScope {
            launch {
                repository.observe(sessionId).collect {
                    _state.value = it
                    if (it.isFinished) isOver.value = true
                }
                // The flow only completes on logout or when another session took over.
                isOver.value = true
            }
            val reason = combine(isOver, _state, flags, canDrawOverlays, isArcInForeground, ::decide)
                .distinctUntilChanged()
                .map { if (it == Decision.Show && !window.show()) Decision.Stop(OverlayStopReason.WINDOW_REFUSED) else it }
                .onEach { if (it != Decision.Show) hide() }
                .let { decisions -> merge(decisions, idleStop()) }
                .first { it is Decision.Stop } as Decision.Stop
            currentCoroutineContext().cancelChildren()
            reason.reason
        }
    } finally {
        hide()
        _state.value = null
    }

    private fun decide(
        isOver: Boolean,
        state: SharedSessionState?,
        flags: FriendMatchFlags,
        canDrawOverlays: Boolean,
        isArcInForeground: Boolean,
    ): Decision {
        if (isOver) return Decision.Stop(OverlayStopReason.SESSION_OVER)
        // Before the first snapshot the session is only assumed; keep running, show nothing.
        return when (overlayGate(flags, canDrawOverlays, hasActiveSession = true, sdkInt)) {
            OverlayGate.ALLOWED ->
                if (state?.isActive == true && !isArcInForeground) Decision.Show else Decision.Hide
            OverlayGate.PERMISSION_MISSING -> Decision.Stop(OverlayStopReason.PERMISSION_REVOKED)
            else -> Decision.Stop(OverlayStopReason.DISABLED_BY_CONFIG)
        }
    }

    /**
     * Every timed stage ends within 15 minutes, so a longer silence means a dispute waiting for a
     * moderator or a phone that is offline. Neither needs a foreground service.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun idleStop(): Flow<Decision> = merge(
        interactions,
        isArcInForeground.map { },
        _state.map { it?.server }.distinctUntilChanged().map { },
    )
        .onStart { emit(Unit) }
        .mapLatest {
            delay(idleTimeoutMs)
            Decision.Stop(OverlayStopReason.IDLE)
        }

    private fun hide() {
        window.hide()
        vault.clear()
    }

    private sealed interface Decision {
        data object Show : Decision
        data object Hide : Decision
        data class Stop(val reason: OverlayStopReason) : Decision
    }

    companion object {
        const val IDLE_TIMEOUT_MS = 20 * 60_000L
    }
}
