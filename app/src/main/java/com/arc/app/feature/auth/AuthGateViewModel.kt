package com.arc.app.feature.auth

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arc.app.feature.auth.data.AuthRepository
import com.arc.app.feature.chat.voice.VoiceDraftStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Session-state holder for [ArcAuthGate]. The gate renders from
 * [sessionStatus] (single source of truth = supabase-kt Auth), and
 * sign-out goes through the repository so the GLOBAL→LOCAL fallback applies.
 */
@HiltViewModel
class AuthGateViewModel @Inject constructor(
    private val repository: AuthRepository,
    private val voiceDraftStore: VoiceDraftStore,
) : ViewModel() {

    val sessionStatus: StateFlow<io.github.jan.supabase.auth.status.SessionStatus> =
        repository.sessionStatus

    fun signOut() {
        viewModelScope.launch {
            try {
                // Clear local audio while this session still owns the UI and before
                // signOut can replace the screen and cancel this ViewModel's scope.
                voiceDraftStore.clearForLogout()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                // Do not strand the user in the app if local storage fails.
                Log.w("ArcVoiceCleanup", "Local voice cleanup failed", error)
            }
            repository.signOut()
        }
    }
}
