package com.arc.app.feature.friendmatch.navigation

import com.arc.app.feature.friendmatch.ui.common.FriendMatchErrorCode
import com.arc.app.feature.friendmatch.ui.common.FriendMatchFailure
import com.arc.app.feature.friendmatch.ui.common.FriendMatchRpcError
import com.arc.app.feature.friendmatch.ui.common.ListingStatusUi
import com.arc.app.feature.friendmatch.ui.common.MatchSessionUi
import com.arc.app.feature.friendmatch.ui.common.PublicPlayerUi
import com.arc.app.feature.friendmatch.ui.common.RequestStatusUi
import com.arc.app.feature.friendmatch.ui.common.RoomListingCardUi
import com.arc.app.feature.friendmatch.ui.common.SessionStatusUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** ARC-30 — deep links, auth, membership guards, and generic unavailable parity. */
class FriendMatchGuardsTest {

    private val uuid = "550e8400-e29b-41d4-a716-446655440000"
    private val session = MatchSessionUi(
        sessionId = uuid,
        host = PublicPlayerUi(userId = "host-1", displayName = "Host"),
        joiner = PublicPlayerUi(userId = "joiner-1", displayName = "Joiner"),
        status = SessionStatusUi.CODE_EXCHANGE,
    )

    @Test
    fun `all contracted internal and external routes exist`() {
        assertEquals(11, FriendMatchRoutes.allInternalRoutes.size)
        assertEquals(7, FriendMatchDeepLinks.allTemplates.size)
        assertTrue(FriendMatchRoutes.allInternalRoutes.all { it.startsWith("friend-match/") })
        assertTrue(FriendMatchDeepLinks.allTemplates.all { it.startsWith("arc://friend-match/") })
        assertTrue(FriendMatchRoutes.allInternalRoutes.none { it.contains("code") || it.contains("token") })
    }

    @Test
    fun `deep links map to guarded internal routes and strip private query data`() {
        assertEquals(FriendMatchRoutes.ROOMS, FriendMatchDeepLinks.toInternalRoute("arc://friend-match/rooms"))
        assertEquals(
            FriendMatchRoutes.lobby(uuid),
            FriendMatchDeepLinks.toInternalRoute("arc://friend-match/sessions/$uuid?utm=push"),
        )
        assertEquals(
            FriendMatchRoutes.roomDetail(uuid),
            FriendMatchDeepLinks.toInternalRoute("arc://friend-match/listings/$uuid"),
        )
        assertEquals(
            FriendMatchRoutes.requestDetail(uuid),
            FriendMatchDeepLinks.toInternalRoute("arc://friend-match/requests/$uuid"),
        )
        assertEquals(FriendMatchRoutes.HISTORY, FriendMatchDeepLinks.toInternalRoute("arc://friend-match/history"))
        assertEquals(FriendMatchRoutes.STATS, FriendMatchDeepLinks.toInternalRoute("arc://friend-match/stats"))
        assertEquals(
            FriendMatchRoutes.friendProfile(uuid),
            FriendMatchDeepLinks.toInternalRoute("arc://friend-match/friends/$uuid"),
        )
    }

    @Test
    fun `secret bearing or malformed links are rejected`() {
        assertNull(FriendMatchDeepLinks.toInternalRoute("arc://friend-match/sessions/$uuid?code=01234567"))
        assertNull(FriendMatchDeepLinks.toInternalRoute("arc://friend-match/sessions/$uuid?room_password=abc"))
        assertNull(FriendMatchDeepLinks.toInternalRoute("arc://friend-match/sessions/$uuid#token=xyz"))
        assertNull(FriendMatchDeepLinks.toInternalRoute("arc://friend-match/sessions/not-a-uuid"))
        assertNull(FriendMatchDeepLinks.toInternalRoute("https://example.com/friend-match/rooms"))
        assertFalse(isUuid("123"))
    }

    @Test
    fun `parameterized routes resolve to their base route constants`() {
        assertEquals(FriendMatchRoutes.LOBBY, FriendMatchRoutes.baseRoute(FriendMatchRoutes.lobby(uuid)))
        assertEquals(FriendMatchRoutes.ROOM_DETAIL, FriendMatchRoutes.baseRoute(FriendMatchRoutes.roomDetail(uuid)))
        assertEquals(FriendMatchRoutes.REQUEST_DETAIL, FriendMatchRoutes.baseRoute(FriendMatchRoutes.requestDetail(uuid)))
        assertEquals(FriendMatchRoutes.FRIEND_PROFILE, FriendMatchRoutes.baseRoute(FriendMatchRoutes.friendProfile(uuid)))
        assertEquals(FriendMatchRoutes.HOME, FriendMatchRoutes.baseRoute(FriendMatchRoutes.HOME))
    }

    @Test
    fun `logged out users keep their return route`() {
        val target = FriendMatchRoutes.lobby(uuid)
        assertEquals(RouteAccess.LoggedOut(target), guardAuth(false, target))
        assertTrue(guardAuth(true, target) is RouteAccess.Allowed)
        assertEquals(RouteAccess.LoggedOut(target), guardDeepLink("arc://friend-match/sessions/$uuid", false))
    }

    @Test
    fun `session membership guard rejects nonparticipants and terminal sessions identically`() {
        assertTrue(guardSessionMembership(session, "host-1") is RouteAccess.Allowed)
        assertTrue(guardSessionMembership(session, "joiner-1") is RouteAccess.Allowed)
        assertEquals(RouteAccess.GenericUnavailable, guardSessionMembership(session, "stranger"))
        assertEquals(RouteAccess.GenericUnavailable, guardSessionMembership(session, null))
        assertEquals(RouteAccess.GenericUnavailable, guardSessionMembership(null, "host-1"))
        assertEquals(
            RouteAccess.GenericUnavailable,
            guardSessionMembership(session.copy(status = SessionStatusUi.EXPIRED), "host-1"),
        )
        assertEquals(
            RouteAccess.GenericUnavailable,
            guardSessionMembership(session.copy(status = SessionStatusUi.CANCELED), "joiner-1"),
        )
    }

    @Test
    fun `listing and request guards reject closed and expired states`() {
        val open = RoomListingCardUi(listingId = uuid, status = ListingStatusUi.OPEN)
        assertTrue(guardListingAvailability(open, "user-1") is RouteAccess.Allowed)
        assertEquals(RouteAccess.GenericUnavailable, guardListingAvailability(open.copy(status = ListingStatusUi.CLAIMED), "user-1"))
        // Open listings are joinable by any authenticated player; membership is checked on the session.
        assertTrue(guardListingAvailability(open, "stranger") is RouteAccess.Allowed)
        assertEquals(RouteAccess.GenericUnavailable, guardListingAvailability(open, ""))
    }

    @Test
    fun `server block not participant and expiry failures map to generic unavailable`() {
        listOf(
            FriendMatchErrorCode.BLOCKED,
            FriendMatchErrorCode.NOT_PARTICIPANT,
            FriendMatchErrorCode.ROOM_EXPIRED,
        ).forEach { code ->
            assertEquals(
                RouteAccess.GenericUnavailable,
                guardFailure(FriendMatchFailure.Rpc(FriendMatchRpcError(code, "internal", false))),
            )
        }
        assertTrue(
            guardFailure(
                FriendMatchFailure.Transport(
                    com.arc.app.feature.friendmatch.ui.common.FriendMatchTransportError.Auth(401),
                ),
            ) is RouteAccess.LoggedOut,
        )
    }

    @Test
    fun `request guard rejects terminal statuses`() {
        val open = com.arc.app.feature.friendmatch.ui.common.MatchRequestCardUi(
            requestId = uuid,
            status = RequestStatusUi.OPEN,
        )
        assertTrue(guardRequestAvailability(open, "user-1") is RouteAccess.Allowed)
        assertEquals(
            RouteAccess.GenericUnavailable,
            guardRequestAvailability(open.copy(status = RequestStatusUi.ACCEPTED), "user-1"),
        )
    }
}
