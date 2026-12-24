package com.arc.app.feature.friendmatch.ui.roomboard

import com.arc.app.feature.friendmatch.ui.common.FriendMatchFailure
import com.arc.app.feature.friendmatch.ui.common.FriendMatchFilters
import com.arc.app.feature.friendmatch.ui.common.PageUi
import com.arc.app.feature.friendmatch.ui.common.RoomListingCardUi
import com.arc.app.feature.friendmatch.ui.common.SeriesFormatUi
import com.arc.app.feature.friendmatch.ui.common.TeamTypeUi

/** ARC-25 — room board state and pure reducer. */
data class RoomBoardUiState(
    val filters: FriendMatchFilters = FriendMatchFilters(),
    val rooms: List<RoomListingCardUi> = emptyList(),
    val nextCursor: String? = null,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val realtimeConnected: Boolean = false,
    val joiningListingId: String? = null,
    val joinIdempotencyKey: String? = null,
    val inlineFailure: FriendMatchFailure? = null,
    val staleNotice: Boolean = false,
    val announcement: String? = null,
)

sealed interface RoomBoardIntent {
    data object Load : RoomBoardIntent
    data object Refresh : RoomBoardIntent
    data object LoadMore : RoomBoardIntent
    data class SetFormat(val format: SeriesFormatUi?) : RoomBoardIntent
    data class SetTeamType(val teamType: TeamTypeUi?) : RoomBoardIntent
    data class SetRegion(val region: String?) : RoomBoardIntent
    data class SetLanguage(val language: String?) : RoomBoardIntent
    data class SetFilters(val filters: FriendMatchFilters) : RoomBoardIntent
    data object ClearFilters : RoomBoardIntent
    data class RealtimeRooms(val rooms: List<RoomListingCardUi>, val stale: Boolean = false) : RoomBoardIntent
    data class Join(val listingId: String, val idempotencyKey: String) : RoomBoardIntent
    data object JoinFinished : RoomBoardIntent
    data class JoinFailed(val failure: FriendMatchFailure) : RoomBoardIntent
    data class RoomsLoaded(val page: PageUi<RoomListingCardUi>, val append: Boolean) : RoomBoardIntent
    data class LoadFailed(val failure: FriendMatchFailure) : RoomBoardIntent
}

fun reduceRoomBoard(state: RoomBoardUiState, intent: RoomBoardIntent): RoomBoardUiState = when (intent) {
    RoomBoardIntent.Load -> state.copy(isLoading = true, nextCursor = null, inlineFailure = null)
    RoomBoardIntent.Refresh -> state.copy(
        isRefreshing = true,
        nextCursor = null,
        inlineFailure = null,
        staleNotice = false,
    )
    RoomBoardIntent.LoadMore -> if (state.nextCursor == null || state.isLoading) state else state.copy(isLoading = true)
    is RoomBoardIntent.SetFormat -> state.copy(
        filters = state.filters.copy(seriesFormat = intent.format),
        rooms = emptyList(),
        nextCursor = null,
        isLoading = true,
        inlineFailure = null,
    )
    is RoomBoardIntent.SetTeamType -> state.copy(
        filters = state.filters.copy(teamType = intent.teamType),
        rooms = emptyList(),
        nextCursor = null,
        isLoading = true,
        inlineFailure = null,
    )
    is RoomBoardIntent.SetRegion -> state.copy(
        filters = state.filters.copy(region = intent.region?.takeIf { it.isNotBlank() }),
        rooms = emptyList(),
        nextCursor = null,
        isLoading = true,
    )
    is RoomBoardIntent.SetLanguage -> state.copy(
        filters = state.filters.copy(language = intent.language?.takeIf { it.isNotBlank() }),
        rooms = emptyList(),
        nextCursor = null,
        isLoading = true,
    )
    is RoomBoardIntent.SetFilters -> state.copy(
        filters = intent.filters,
        rooms = emptyList(),
        nextCursor = null,
        isLoading = true,
        inlineFailure = null,
    )
    RoomBoardIntent.ClearFilters -> state.copy(
        filters = FriendMatchFilters(),
        rooms = emptyList(),
        nextCursor = null,
        isLoading = true,
        inlineFailure = null,
    )
    is RoomBoardIntent.RealtimeRooms -> state.copy(
        rooms = intent.rooms,
        staleNotice = intent.stale,
        isRefreshing = false,
        announcement = "Room board updated",
    )
    is RoomBoardIntent.Join -> if (state.joiningListingId != null) state else state.copy(
        joiningListingId = intent.listingId,
        joinIdempotencyKey = intent.idempotencyKey,
        inlineFailure = null,
    )
    RoomBoardIntent.JoinFinished -> state.copy(joiningListingId = null, joinIdempotencyKey = null)
    is RoomBoardIntent.JoinFailed -> state.copy(
        joiningListingId = null,
        joinIdempotencyKey = null,
        inlineFailure = intent.failure,
        announcement = "Could not join room",
        // ROOM_FULL / ROOM_EXPIRED / PLATFORM_MISMATCH / REQUEST_TAKEN / RATE_LIMITED
        // guidance requires refreshing from the server, never a client-side mutation.
        staleNotice = true,
    )
    is RoomBoardIntent.RoomsLoaded -> state.copy(
        rooms = if (intent.append) state.rooms + intent.page.items else intent.page.items,
        nextCursor = intent.page.nextCursor,
        isLoading = false,
        isRefreshing = false,
        staleNotice = false,
        inlineFailure = null,
    )
    is RoomBoardIntent.LoadFailed -> state.copy(
        isLoading = false,
        isRefreshing = false,
        inlineFailure = intent.failure,
    )
}
