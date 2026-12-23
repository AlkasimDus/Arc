package com.arc.app.feature.friendmatch.ui.common

/**
 * Safe, user-displayable copy for the frozen error surface (§1, §5, §7, §10).
 *
 * Never includes SQL, secret values, block side, internal identifiers, or
 * per-client invented codes. Nonparticipants, blocked users, expired links,
 * and closed sessions all share the same generic unavailable copy (§7).
 */
data class ErrorCopy(
    val title: String,
    val body: String,
    val retryLabel: String? = null,
    val refreshBoard: Boolean = false,
)

fun FriendMatchRpcError.toErrorCopy(): ErrorCopy = when (code) {
    FriendMatchErrorCode.ROOM_FULL -> ErrorCopy(
        title = "Room already taken",
        body = "Someone claimed this room first. Refresh the board to see open rooms.",
        retryLabel = "Refresh rooms",
        refreshBoard = true,
    )
    FriendMatchErrorCode.ROOM_EXPIRED -> ErrorCopy(
        title = "This listing is no longer available",
        body = "It closed or timed out. Head back to the board for current rooms.",
        retryLabel = "Back to rooms",
        refreshBoard = true,
    )
    FriendMatchErrorCode.PLATFORM_MISMATCH -> ErrorCopy(
        title = "Platform mismatch",
        body = "Friend Match in this version is for eFootball Android only. Show compatible rooms.",
        retryLabel = "Show compatible rooms",
        refreshBoard = true,
    )
    FriendMatchErrorCode.BLOCKED -> ErrorCopy(
        title = "This match isn't available",
        body = "This room or player can't be viewed right now.",
    )
    FriendMatchErrorCode.ALREADY_IN_SESSION -> ErrorCopy(
        title = "You already have a match in progress",
        body = "Finish or leave your current match before joining another.",
        retryLabel = "Open current match",
    )
    FriendMatchErrorCode.REQUEST_TAKEN -> ErrorCopy(
        title = "Another player got there first",
        body = "Only one player can accept a request. Refresh to see open requests.",
        retryLabel = "Refresh requests",
        refreshBoard = true,
    )
    FriendMatchErrorCode.INVALID_CODE -> ErrorCopy(
        title = "Check the room code",
        body = "Enter exactly 8 digits, keeping any leading zeroes, and a valid optional password.",
    )
    FriendMatchErrorCode.NOT_PARTICIPANT -> ErrorCopy(
        title = "Match unavailable",
        body = "This match isn't available to your account.",
    )
    FriendMatchErrorCode.CODE_NOT_SHARED -> ErrorCopy(
        title = "Waiting for the host's code",
        body = "The host hasn't shared a code for this game yet. Wait for the update.",
        retryLabel = "Check again",
    )
    FriendMatchErrorCode.INVALID_STATE -> ErrorCopy(
        title = "That action isn't available now",
        body = "The match state changed. Refresh it before trying again.",
        retryLabel = "Refresh match",
    )
    FriendMatchErrorCode.INVALID_GAME -> ErrorCopy(
        title = "Wrong game number",
        body = "Load the current game in the series and try again.",
        retryLabel = "Refresh match",
    )
    FriendMatchErrorCode.RATE_LIMITED -> ErrorCopy(
        title = "Slow down a moment",
        body = if (retryAfterSeconds != null && retryAfterSeconds > 0) {
            "Try again in $retryAfterSeconds seconds."
        } else {
            "You've done that too quickly. Wait a moment and try again."
        },
        retryLabel = "Retry",
    )
}

fun FriendMatchTransportError.toErrorCopy(): ErrorCopy = when (this) {
    FriendMatchTransportError.Offline -> ErrorCopy(
        title = "Couldn't reach Arc",
        body = "Check your connection and try again.",
        retryLabel = "Retry",
    )
    is FriendMatchTransportError.Auth -> ErrorCopy(
        title = "Sign in to continue",
        body = "Your session expired. Log in to return to this match.",
        retryLabel = "Log in",
    )
    is FriendMatchTransportError.Http -> ErrorCopy(
        title = "Something went wrong",
        body = "We couldn't complete that right now. Try again.",
        retryLabel = "Retry",
    )
    FriendMatchTransportError.Serialization -> ErrorCopy(
        title = "Couldn't read the server response",
        body = "Try refreshing. If this keeps happening, check your connection.",
        retryLabel = "Retry",
    )
}

fun FriendMatchFailure.toErrorCopy(): ErrorCopy = when (this) {
    is FriendMatchFailure.Rpc -> error.toErrorCopy()
    is FriendMatchFailure.Transport -> error.toErrorCopy()
}

/** Single generic screen for logged-out-return, nonparticipant, blocked, expired, closed (§7). */
val GenericUnavailableCopy = ErrorCopy(
    title = "Match unavailable",
    body = "This link may have expired or is no longer available.",
)

/** Void, disputed, and unconfirmed results are always visibly "Not counted" (§10). */
const val NotCountedLabel = "Not counted"
