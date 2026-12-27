package com.arc.app.feature.home.domain

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arc.app.core.domain.AppResult
import com.arc.app.feature.auth.data.AuthRepository
import com.arc.app.feature.home.data.HomeRepository
import com.arc.app.feature.home.data.cache.HomeFeedCache
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Home feed state (ARC-51). Cold start: [HomeUiState.Loading] → [HomeUiState.Populated]
 * (or [HomeUiState.Error] with retry). On failure with a cached snapshot for
 * the current user, emits the cache with `isStale = true` so the UI can show a
 * retry banner. Sign-out evicts the cache and resets state.
 */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repository: HomeRepository,
    private val cache: HomeFeedCache,
    private val auth: AuthRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow<HomeUiState>(HomeUiState.Loading)
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private var refreshJob: Job? = null
    private var lastUserId: String? = null

    init {
        viewModelScope.launch {
            auth.sessionStatus.collect { status ->
                when (status) {
                    is SessionStatus.Authenticated -> {
                        val uid = status.session.user?.id
                        if (uid != null && uid != lastUserId) {
                            lastUserId = uid
                            refresh()
                        }
                    }
                    is SessionStatus.NotAuthenticated -> {
                        lastUserId = null
                        cache.evictAll()
                        _uiState.value = HomeUiState.Loading
                    }
                    else -> Unit // Initializing / RefreshFailure: keep current state.
                }
            }
        }
    }

    /** Pull-to-refresh / retry entry point. Concurrent calls are single-flight. */
    fun refresh() {
        if (refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch {
            val uid = currentUserId()
            when (val result = repository.loadFeed(forceRefresh = true)) {
                is AppResult.Success -> {
                    if (uid != null) cache.write(uid, result.data)
                    _uiState.value = result.data.toHomeUiState(isStale = false)
                }
                is AppResult.Failure -> {
                    val cached = uid?.let { cache.read(it) }
                    _uiState.value = if (cached != null) {
                        cached.toHomeUiState(isStale = true)
                    } else {
                        HomeUiState.Error(message = result.error.userMessage()) {
                            refresh()
                        }
                    }
                }
            }
        }
    }

    private fun currentUserId(): String? =
        (auth.sessionStatus.value as? SessionStatus.Authenticated)?.session?.user?.id
}
