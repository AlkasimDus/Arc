package com.arc.app.feature.friendmatch.ui.stats

import com.arc.app.feature.friendmatch.ui.common.FriendMatchFailure
import com.arc.app.feature.friendmatch.ui.common.HeadToHeadUi
import com.arc.app.feature.friendmatch.ui.common.PlayerStatsUi

/** ARC-34 — Stats & Head-to-Head state. Stats always come from server DTOs. */
data class StatsUiState(
    val stats: PlayerStatsUi? = null,
    val isLoading: Boolean = false,
    val failure: FriendMatchFailure? = null,
)

sealed interface StatsIntent {
    data object Load : StatsIntent
    data object Refresh : StatsIntent
    data class Loaded(val stats: PlayerStatsUi) : StatsIntent
    data class Failed(val failure: FriendMatchFailure) : StatsIntent
}

fun reduceStats(state: StatsUiState, intent: StatsIntent): StatsUiState = when (intent) {
    StatsIntent.Load, StatsIntent.Refresh -> state.copy(isLoading = true, failure = null)
    is StatsIntent.Loaded -> state.copy(stats = intent.stats, isLoading = false, failure = null)
    is StatsIntent.Failed -> state.copy(isLoading = false, failure = intent.failure)
}

data class HeadToHeadUiState(
    val opponentId: String = "",
    val data: HeadToHeadUi? = null,
    val isLoading: Boolean = false,
    val failure: FriendMatchFailure? = null,
)

sealed interface HeadToHeadIntent {
    data class Load(val opponentId: String) : HeadToHeadIntent
    data class Loaded(val data: HeadToHeadUi) : HeadToHeadIntent
    data class Failed(val failure: FriendMatchFailure) : HeadToHeadIntent
}

fun reduceHeadToHead(state: HeadToHeadUiState, intent: HeadToHeadIntent): HeadToHeadUiState = when (intent) {
    is HeadToHeadIntent.Load -> state.copy(opponentId = intent.opponentId, isLoading = true, failure = null)
    is HeadToHeadIntent.Loaded -> state.copy(data = intent.data, isLoading = false, failure = null)
    is HeadToHeadIntent.Failed -> state.copy(isLoading = false, failure = intent.failure)
}

/** Defined win rate only (wins / (wins + losses)); draws excluded, null shown as "—". */
fun formatWinRate(rate: Double?): String = if (rate == null) "—" else "${(rate * 100).toInt()}%"

fun formatStreak(current: Int, best: Int): String {
    val currentLabel = when {
        current > 0 -> "W$current"
        current < 0 -> "L${-current}"
        else -> "None"
    }
    return "Current: $currentLabel · Best win streak: $best"
}
