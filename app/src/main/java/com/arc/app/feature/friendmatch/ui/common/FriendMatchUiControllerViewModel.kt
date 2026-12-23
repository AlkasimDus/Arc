package com.arc.app.feature.friendmatch.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arc.app.feature.auth.data.AuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Activity-scoped owner for the production Friend Match controller. Auth
 * identity comes from the same repository that gates Arc's signed-in routes;
 * the injected gateway sends its calls with the shared Supabase session.
 */
@HiltViewModel
class FriendMatchUiControllerViewModel @Inject constructor(
    gateway: FriendMatchUiGateway,
    authRepository: AuthRepository,
) : ViewModel() {

    val controller: FriendMatchUiController = DefaultFriendMatchUiController(
        gateway = gateway,
        scope = viewModelScope,
        initialState = FriendMatchUiState(isAuthenticated = false),
    )

    init {
        viewModelScope.launch {
            authRepository.sessionStatus.collect { status ->
                val userId = (status as? SessionStatus.Authenticated)?.session?.user?.id
                controller.onIntent(
                    FriendMatchIntent.SetAuth(
                        userId = userId,
                        isAuthenticated = userId != null,
                    ),
                )
            }
        }
    }
}
