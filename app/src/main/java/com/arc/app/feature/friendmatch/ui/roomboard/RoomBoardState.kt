package com.arc.app.feature.friendmatch.ui.roomboard

import com.arc.app.feature.friendmatch.ui.common.FriendMatchErrorCode
import com.arc.app.feature.friendmatch.ui.common.FriendMatchFailure
import com.arc.app.feature.friendmatch.ui.common.FriendMatchFilters
import com.arc.app.feature.friendmatch.ui.common.toErrorCopy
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
    val joinedSessionId: String? = null,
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
    data class JoinSucceeded(val sessionId: String) : RoomBoardIntent
    data object ConsumeJoinSuccess : RoomBoardIntent
    data object ClearJoinFailure : RoomBoardIntent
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
        joinedSessionId = null,
        inlineFailure = null,
        announcement = null,
        staleNotice = false,
    )
    RoomBoardIntent.JoinFinished -> state.copy(joiningListingId = null, joinIdempotencyKey = null)
    is RoomBoardIntent.JoinSucceeded -> state.copy(
        rooms = state.rooms.filterNot { it.listingId == state.joiningListingId },
        isLoading = false,
        isRefreshing = false,
        joiningListingId = null,
        joinIdempotencyKey = null,
        joinedSessionId = intent.sessionId,
        inlineFailure = null,
        staleNotice = false,
        announcement = "Match ready",
    )
    RoomBoardIntent.ConsumeJoinSuccess -> state.copy(joinedSessionId = null)
    RoomBoardIntent.ClearJoinFailure -> state.copy(inlineFailure = null, announcement = null)
    is RoomBoardIntent.JoinFailed -> {
        val code = (intent.failure as? FriendMatchFailure.Rpc)?.error?.code
        val removeStaleCard = code == FriendMatchErrorCode.ROOM_FULL || code == FriendMatchErrorCode.ROOM_EXPIRED
        val copy = intent.failure.toErrorCopy()
        state.copy(
            rooms = if (removeStaleCard) {
                state.rooms.filterNot { it.listingId == state.joiningListingId }
            } else {
                state.rooms
            },
            joiningListingId = null,
            joinIdempotencyKey = null,
            joinedSessionId = null,
            inlineFailure = intent.failure,
            announcement = copy.body,
            staleNotice = copy.refreshBoard,
        )
    }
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
