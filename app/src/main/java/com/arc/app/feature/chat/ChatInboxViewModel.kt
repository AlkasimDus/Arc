package com.arc.app.feature.chat

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arc.app.R
import com.arc.app.core.domain.AppError
import com.arc.app.core.domain.AppResult
import com.arc.app.core.domain.ScreenEvent
import com.arc.app.feature.chat.data.ChatRealtimeSource
import com.arc.app.feature.chat.data.ChatRepository
import com.arc.app.feature.chat.domain.Conversation
import com.arc.app.feature.chat.domain.TimeLabels
import com.arc.app.feature.chat.domain.toInboxRowUi
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * SCR-16 inbox (docs/04 §E, FR-CH-03): loads `chat_inbox()`, applies the
 * V1-lite query/filter client-side, navigates rows to the thread route.
 * Refresh on every entry keeps the unread badge accurate (docs/09 §6).
 */
@HiltViewModel
class ChatInboxViewModel @Inject constructor(
    private val repository: ChatRepository,
    private val realtimeSource: ChatRealtimeSource,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private var raw: List<Conversation> = emptyList()

    private val _uiState = MutableStateFlow(ChatInboxUiState(isLoading = true))
    val uiState: StateFlow<ChatInboxUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<ScreenEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<ScreenEvent> = _events.asSharedFlow()

    /** Step 7 (scope 3): single-flight loads — bursts coalesce to one trailing run. */
    private var loadInFlight = false
    private var pendingLoad: Boolean? = null // null = none, else the requested silent flag

    init {
        load(silent = false)
        // Step 7 (scope 3): live `messages` INSERT signal → coalesced refresh.
        // Cancelled with viewModelScope — leaving the inbox tears it down.
        viewModelScope.launch {
            realtimeSource.observeInboxUpdates().collect { load(silent = true) }
        }
    }

    fun onIntent(intent: ChatInboxIntent) {
        when (intent) {
            ChatInboxIntent.Retry -> load(silent = false)
            ChatInboxIntent.Refresh -> load(silent = true)
            is ChatInboxIntent.OpenConversation ->
                _events.tryEmit(ScreenEvent.Navigate(ChatRoutes.thread(intent.id)))
            is ChatInboxIntent.QueryChanged -> _uiState.update {
                applyFilter(it.copy(query = intent.query))
            }
            is ChatInboxIntent.FilterChanged -> _uiState.update {
                applyFilter(it.copy(filter = intent.filter))
            }
            ChatInboxIntent.ClearSearch -> _uiState.update {
                applyFilter(it.copy(query = ""))
            }
        }
    }

    /**
     * Step 6 — app resume (docs/09 §5): silent `chat_inbox()` refresh so the
     * unread badge catches anything missed while backgrounded — on any device.
     * Skipped while the initial load is still in flight (it just fetched).
     */
    fun onResumed() {
        if (_uiState.value.isLoading) return
        load(silent = true)
    }

    /**
     * Single-flight loader (Step 7): one fetch at a time; a request that
     * arrives mid-flight is remembered and runs once afterwards (with its
     * own silent flag) — event storms can never stack concurrent RPCs.
     */
    private fun load(silent: Boolean) {
        if (loadInFlight) {
            // Non-silent wins: a queued Retry must not be downgraded to silent.
            pendingLoad = if (pendingLoad == false || !silent) false else true
            return
        }
        loadInFlight = true
        viewModelScope.launch {
            try {
                performLoad(silent)
            } finally {
                loadInFlight = false
                val pending = pendingLoad
                if (pending != null) {
                    pendingLoad = null
                    load(pending)
                }
            }
        }
    }

    private suspend fun performLoad(silent: Boolean) {
        if (!silent) _uiState.update { it.copy(isLoading = true, error = null) }
        when (val result = repository.getInbox()) {
            is AppResult.Success -> {
                raw = result.data
                _uiState.update {
                    applyFilter(
                        it.copy(isLoading = false, error = null),
                    )
                }
            }
            is AppResult.Failure -> if (silent) {
                // Silent refresh keeps stale rows (offline banner is Phase 5).
            } else {
                _uiState.update {
                    it.copy(isLoading = false, error = result.error, conversations = emptyList())
                }
            }
        }
    }

    /** V1-lite: filter list by username/name + Unread chip (docs/04 SCR-16). */
    private fun applyFilter(state: ChatInboxUiState): ChatInboxUiState {
        val labels = timeLabels()
        val query = state.query.trim()
        val rows = raw
            .filter { conversation ->
                val matchesQuery = query.isEmpty() ||
                    conversation.peerName.contains(query, ignoreCase = true) ||
                    conversation.peerUsername.contains(query, ignoreCase = true)
                val matchesFilter = state.filter != ChatInboxFilter.UNREAD ||
                    conversation.unreadCount > 0
                matchesQuery && matchesFilter
            }
            .map { it.toInboxRowUi(labels) }
        return state.copy(conversations = rows)
    }

    private fun timeLabels(): TimeLabels = TimeLabels(
        today = context.getString(R.string.chat_today),
        yesterday = context.getString(R.string.chat_time_yesterday),
        now = System.currentTimeMillis(),
    )
}
