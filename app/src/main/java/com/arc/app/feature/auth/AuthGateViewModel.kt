package com.arc.app.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arc.app.feature.auth.data.AuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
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
) : ViewModel() {

    val sessionStatus: StateFlow<io.github.jan.supabase.auth.status.SessionStatus> =
        repository.sessionStatus

    fun signOut() {
        viewModelScope.launch { repository.signOut() }
    }
}
