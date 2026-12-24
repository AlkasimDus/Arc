package com.arc.app.feature.friendmatch.ui.friends

import com.arc.app.feature.friendmatch.ui.common.FriendCardUi
import com.arc.app.feature.friendmatch.ui.common.FriendMatchFailure
import com.arc.app.feature.friendmatch.ui.common.FriendRequestCardUi
import com.arc.app.feature.friendmatch.ui.common.PageUi

/** ARC-30 — friend lifecycle state; cards never expose block/report records. */
data class FriendsUiState(
    val currentUserId: String? = null,
    val friends: List<FriendCardUi> = emptyList(),
    val incoming: List<FriendRequestCardUi> = emptyList(),
    val outgoing: List<FriendRequestCardUi> = emptyList(),
    val friendsCursor: String? = null,
    val requestsCursor: String? = null,
    val isLoading: Boolean = false,
    val pendingUserId: String? = null,
    val failure: FriendMatchFailure? = null,
    val announcement: String? = null,
)

sealed interface FriendsIntent {
    data object Load : FriendsIntent
    data object Refresh : FriendsIntent
    data object LoadMoreFriends : FriendsIntent
    data class Loaded(val friends: PageUi<FriendCardUi>, val requests: PageUi<FriendRequestCardUi>, val append: Boolean) : FriendsIntent
    data object InviteFriendRequested : FriendsIntent
    data class SendRequest(val recipientId: String, val idempotencyKey: String) : FriendsIntent
    data class CancelRequest(val requestId: String, val idempotencyKey: String) : FriendsIntent
    data class RespondRequest(val requestId: String, val accept: Boolean, val idempotencyKey: String) : FriendsIntent
    data class RemoveFriend(val userId: String, val idempotencyKey: String) : FriendsIntent
    data object ActionFinished : FriendsIntent
    data class Failed(val failure: FriendMatchFailure) : FriendsIntent
}

fun reduceFriends(state: FriendsUiState, intent: FriendsIntent): FriendsUiState = when (intent) {
    FriendsIntent.Load, FriendsIntent.Refresh -> state.copy(isLoading = true, failure = null)
    is FriendsIntent.LoadMoreFriends -> if (state.friendsCursor == null) state else state.copy(isLoading = true)
    is FriendsIntent.Loaded -> state.copy(
        friends = if (intent.append) state.friends + intent.friends.items else intent.friends.items,
        incoming = intent.requests.items.filter {
            it.status == com.arc.app.feature.friendmatch.ui.common.FriendRequestStatusUi.PENDING &&
                it.recipient.userId == state.currentUserId
        },
        outgoing = intent.requests.items.filter { it.sender.userId == state.currentUserId },
        friendsCursor = intent.friends.nextCursor,
        requestsCursor = intent.requests.nextCursor,
        isLoading = false,
        failure = null,
    )
    FriendsIntent.InviteFriendRequested -> state.copy(announcement = "Choose a friend to invite to your lobby")
    is FriendsIntent.SendRequest,
    is FriendsIntent.CancelRequest,
    is FriendsIntent.RespondRequest,
    is FriendsIntent.RemoveFriend -> state.copy(pendingUserId = null, failure = null, announcement = "Updating friends")
    FriendsIntent.ActionFinished -> state.copy(pendingUserId = null, failure = null)
    is FriendsIntent.Failed -> state.copy(pendingUserId = null, failure = intent.failure, announcement = "Friend action failed")
}
