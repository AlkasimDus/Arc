package com.arc.app.feature.friendmatch.ui.history

import com.arc.app.feature.friendmatch.ui.common.FriendMatchFailure
import com.arc.app.feature.friendmatch.ui.common.MatchHistoryItemUi
import com.arc.app.feature.friendmatch.ui.common.PageUi

/** ARC-34 — My Matches history state (server DTOs only; no on-device recalculation). */
data class HistoryUiState(
    val items: List<MatchHistoryItemUi> = emptyList(),
    val nextCursor: String? = null,
    val isLoading: Boolean = false,
    val expandedSessionIds: Set<String> = emptySet(),
    val failure: FriendMatchFailure? = null,
    val announcement: String? = null,
)

sealed interface HistoryIntent {
    data object Load : HistoryIntent
    data object Refresh : HistoryIntent
    data object LoadMore : HistoryIntent
    data class ToggleExpanded(val sessionId: String) : HistoryIntent
    data class Loaded(val page: PageUi<MatchHistoryItemUi>, val append: Boolean) : HistoryIntent
    data class Failed(val failure: FriendMatchFailure) : HistoryIntent
}

fun reduceHistory(state: HistoryUiState, intent: HistoryIntent): HistoryUiState = when (intent) {
    HistoryIntent.Load -> state.copy(isLoading = true, nextCursor = null, failure = null)
    HistoryIntent.Refresh -> state.copy(isLoading = true, nextCursor = null, failure = null)
    HistoryIntent.LoadMore -> if (state.nextCursor == null || state.isLoading) state else state.copy(isLoading = true)
    is HistoryIntent.ToggleExpanded -> state.copy(
        expandedSessionIds = if (sessionIdExpanded(state, intent.sessionId)) {
            state.expandedSessionIds - intent.sessionId
        } else {
            state.expandedSessionIds + intent.sessionId
        },
    )
    is HistoryIntent.Loaded -> state.copy(
        items = if (intent.append) state.items + intent.page.items else intent.page.items,
        nextCursor = intent.page.nextCursor,
        isLoading = false,
        failure = null,
    )
    is HistoryIntent.Failed -> state.copy(isLoading = false, failure = intent.failure)
}

private fun sessionIdExpanded(state: HistoryUiState, sessionId: String): Boolean =
    sessionId in state.expandedSessionIds
