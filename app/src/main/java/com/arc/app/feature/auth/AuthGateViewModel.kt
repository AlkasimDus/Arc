package com.arc.app.feature.auth

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arc.app.feature.auth.data.AuthRepository
import com.arc.app.feature.chat.voice.VoiceAccountProvider
import com.arc.app.feature.chat.voice.VoiceCleanupResult
import com.arc.app.feature.chat.voice.VoiceLifecycleCoordinator
import com.arc.app.feature.chat.voice.VoiceLogoutBarrierResult
import com.arc.app.feature.chat.voice.VoiceSessionState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Session-state holder for [ArcAuthGate]. Sign-out closes the app-scoped voice
 * lifecycle first; auth still proceeds best-effort when local cleanup is pending.
 */
@HiltViewModel
class AuthGateViewModel @Inject constructor(
    private val repository: AuthRepository,
    private val voiceLifecycle: VoiceLifecycleCoordinator,
    private val voiceAccountProvider: VoiceAccountProvider,
) : ViewModel() {

    val sessionStatus: StateFlow<io.github.jan.supabase.auth.status.SessionStatus> =
        repository.sessionStatus

    fun signOut() {
        viewModelScope.launch {
            try {
                val accountId = voiceAccountProvider.currentAccountId() ?: when (val state = voiceLifecycle.state.value) {
                    is VoiceSessionState.Open -> state.accountId
                    is VoiceSessionState.Closing -> state.accountId
                    is VoiceSessionState.CleanupPending -> state.accountId
                    VoiceSessionState.Closed -> null
                }
                if (accountId != null) {
                    when (val barrier = voiceLifecycle.closeForLogout(accountId, LOGOUT_DRAIN_TIMEOUT_MS)) {
                        VoiceLogoutBarrierResult.SafeToClean -> {
                            when (val cleanup = voiceLifecycle.cleanupAndClose(accountId)) {
                                VoiceCleanupResult.Cleared -> Unit
                                VoiceCleanupResult.NotQuiescent -> Log.w(TAG, "Voice cleanup remains pending after logout")
                                VoiceCleanupResult.Failed -> Log.w(TAG, "Voice cleanup failed; durable marker retained")
                            }
                        }
                        VoiceLogoutBarrierResult.TimedOut -> Log.w(TAG, "Voice logout drain timed out; cleanup deferred")
                        VoiceLogoutBarrierResult.JournalUnavailable -> Log.w(TAG, "Voice cleanup marker unavailable; voice remains fail-closed")
                        is VoiceLogoutBarrierResult.StopFailed -> Log.w(TAG, "Voice stop failed (${barrier.component}); cleanup deferred")
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                // Do not strand the user in the app if local voice cleanup fails.
                Log.w(TAG, "Local voice cleanup failed; signing out best-effort", error)
            } finally {
                // A cancellation or route change must not prevent the best-effort
                // auth sign-out after the lifecycle marker/drain attempt.
                withContext(NonCancellable) { repository.signOut() }
            }
        }
    }

    companion object {
        private const val TAG = "ArcVoiceCleanup"
        private const val LOGOUT_DRAIN_TIMEOUT_MS = 10_000L
    }
}
