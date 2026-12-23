package com.arc.app.feature.friendmatch.navigation

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.arc.app.core.designsystem.ArcEmptyState
import com.arc.app.feature.friendmatch.ui.common.FriendMatchErrorCode
import com.arc.app.feature.friendmatch.ui.common.FriendMatchFailure
import com.arc.app.feature.friendmatch.ui.common.GenericUnavailableCopy
import com.arc.app.feature.friendmatch.ui.common.ListingStatusUi
import com.arc.app.feature.friendmatch.ui.common.MatchRequestCardUi
import com.arc.app.feature.friendmatch.ui.common.MatchSessionUi
import com.arc.app.feature.friendmatch.ui.common.ParticipantRoleUi
import com.arc.app.feature.friendmatch.ui.common.RequestStatusUi
import com.arc.app.feature.friendmatch.ui.common.RoomListingCardUi
import com.arc.app.feature.friendmatch.ui.common.SessionStatusUi

/**
 * ARC-30 — route/membership guards (contract §7).
 *
 * Logged-out users return to the requested route after login. Nonparticipants,
 * blocked users, expired links, and closed sessions all resolve to the SAME
 * generic unavailable screen — no block side, session existence, or internal
 * detail is ever leaked.
 */
sealed interface RouteAccess {
    data class Allowed(val route: String) : RouteAccess
    data class LoggedOut(val returnRoute: String) : RouteAccess
    data object GenericUnavailable : RouteAccess
}

fun guardAuth(isAuthenticated: Boolean, targetRoute: String): RouteAccess =
    if (isAuthenticated) RouteAccess.Allowed(targetRoute) else RouteAccess.LoggedOut(targetRoute)

fun guardSessionMembership(
    session: MatchSessionUi?,
    currentUserId: String?,
    route: String = FriendMatchRoutes.LOBBY,
): RouteAccess {
    val active = session ?: return RouteAccess.GenericUnavailable
    val userId = currentUserId ?: return RouteAccess.GenericUnavailable
    val role = active.roleFor(userId) ?: return RouteAccess.GenericUnavailable
    if (role != ParticipantRoleUi.HOST && role != ParticipantRoleUi.JOINER) return RouteAccess.GenericUnavailable
    if (active.status == SessionStatusUi.CANCELED || active.status == SessionStatusUi.EXPIRED) {
        return RouteAccess.GenericUnavailable
    }
    return RouteAccess.Allowed(route)
}

fun guardListingAvailability(
    listing: RoomListingCardUi?,
    currentUserId: String?,
    route: String = FriendMatchRoutes.ROOM_DETAIL,
): RouteAccess {
    val open = listing ?: return RouteAccess.GenericUnavailable
    if (currentUserId.isNullOrBlank()) return RouteAccess.GenericUnavailable
    if (open.status != ListingStatusUi.OPEN) return RouteAccess.GenericUnavailable
    return RouteAccess.Allowed(route)
}

fun guardRequestAvailability(
    request: MatchRequestCardUi?,
    currentUserId: String?,
    route: String = FriendMatchRoutes.REQUEST_DETAIL,
): RouteAccess {
    val open = request ?: return RouteAccess.GenericUnavailable
    if (currentUserId.isNullOrBlank()) return RouteAccess.GenericUnavailable
    if (open.status != RequestStatusUi.OPEN) return RouteAccess.GenericUnavailable
    return RouteAccess.Allowed(route)
}

/** Maps server failures to guards without exposing block state or membership. */
fun guardFailure(failure: FriendMatchFailure): RouteAccess = when (failure) {
    is FriendMatchFailure.Rpc -> when (failure.error.code) {
        FriendMatchErrorCode.NOT_PARTICIPANT,
        FriendMatchErrorCode.BLOCKED,
        FriendMatchErrorCode.ROOM_EXPIRED,
        FriendMatchErrorCode.INVALID_STATE -> RouteAccess.GenericUnavailable
        else -> RouteAccess.Allowed("")
    }
    is FriendMatchFailure.Transport -> when (failure.error) {
        is com.arc.app.feature.friendmatch.ui.common.FriendMatchTransportError.Auth -> RouteAccess.LoggedOut("")
        else -> RouteAccess.Allowed("")
    }
}

fun guardDeepLink(rawLink: String?, isAuthenticated: Boolean): RouteAccess {
    val target = FriendMatchDeepLinks.toInternalRoute(rawLink) ?: return RouteAccess.GenericUnavailable
    return guardAuth(isAuthenticated, target)
}

/** Single generic unavailable screen shared by blocked/nonparticipant/expired/closed. */
@Composable
fun FriendMatchUnavailableScreen(
    onLogin: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
) {
    ArcEmptyState(
        icon = Icons.Filled.Lock,
        title = GenericUnavailableCopy.title,
        body = GenericUnavailableCopy.body,
        actionLabel = if (onLogin != null) "Log in" else if (onBack != null) "Back" else null,
        onAction = onLogin ?: onBack,
        modifier = Modifier.fillMaxSize(),
    )
}

