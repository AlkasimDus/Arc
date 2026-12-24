package com.arc.app.feature.friendmatch.ui.common

import com.arc.app.feature.friendmatch.ui.createroom.CreateRoomIntent
import com.arc.app.feature.friendmatch.ui.history.HistoryIntent
import com.arc.app.feature.friendmatch.ui.history.HistoryUiState
import com.arc.app.feature.friendmatch.ui.lobby.LobbyIntent
import com.arc.app.feature.friendmatch.ui.requests.RequestsIntent
import com.arc.app.feature.friendmatch.ui.requests.RequestsUiState
import com.arc.app.feature.friendmatch.ui.roomboard.RoomBoardIntent
import com.arc.app.feature.friendmatch.ui.roomboard.RoomBoardUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** ARC-25/27/29 — controller generates idempotency keys and maps server envelopes. */
class FriendMatchUiControllerTest {

    private class RecordingGateway(
        private val response: (FriendMatchRequest<*>) -> FriendMatchGatewayResult<*>,
    ) : FriendMatchUiGateway {
        val calls = mutableListOf<FriendMatchRequest<*>>()
        override suspend fun <T> call(request: FriendMatchRequest<T>): FriendMatchGatewayResult<T> {
            calls += request
            @Suppress("UNCHECKED_CAST")
            return response(request) as FriendMatchGatewayResult<T>
        }
    }

    @Test
    fun `join and create call frozen RPCs with caller idempotency keys`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val gateway = RecordingGateway { request ->
            when (request) {
                is FriendMatchRequest.JoinListing -> FriendMatchGatewayResult.Success(
                    MatchSessionUi(sessionId = "s1", host = PublicPlayerUi(userId = "me", displayName = "Me")),
                )
                is FriendMatchRequest.CreateListing -> FriendMatchGatewayResult.Success(RoomListingCardUi(listingId = "l1"))
                else -> FriendMatchGatewayResult.Failure(
                    FriendMatchFailure.Rpc(FriendMatchRpcError(FriendMatchErrorCode.ROOM_FULL, "full", false)),
                )
            }
        }
        val controller = DefaultFriendMatchUiController(gateway, scope)
        controller.onIntent(FriendMatchIntent.SetAuth("me", true))
        controller.onIntent(FriendMatchIntent.Rooms(RoomBoardIntent.Join("l1", "join-key-1")))
        val join = gateway.calls.filterIsInstance<FriendMatchRequest.JoinListing>().single()
        assertEquals("l1", join.listingId)
        assertEquals("join-key-1", join.idempotencyKey)
        assertEquals("s1", controller.uiState.value.activeSession?.sessionId)
        assertEquals("s1", controller.uiState.value.rooms.joinedSessionId)
        controller.onIntent(FriendMatchIntent.CreateRoom(CreateRoomIntent.SetPlatformConfirmed(true)))
        controller.onIntent(FriendMatchIntent.CreateRoom(CreateRoomIntent.Submit("create-key-1")))
        val create = gateway.calls.filterIsInstance<FriendMatchRequest.CreateListing>().single()
        assertEquals("create-key-1", create.input.idempotencyKey)
        scope.cancel()
    }

    @Test
    fun `application error codes are surfaced without remapping transport failures`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val gateway = RecordingGateway {
            FriendMatchGatewayResult.Failure(
                FriendMatchFailure.Rpc(FriendMatchRpcError(FriendMatchErrorCode.ROOM_EXPIRED, "expired", false)),
            )
        }
        val controller = DefaultFriendMatchUiController(gateway, scope)
        controller.onIntent(FriendMatchIntent.Rooms(RoomBoardIntent.Join("l1", "join-key")))
        val failure = controller.uiState.value.rooms.inlineFailure
        assertTrue(failure is FriendMatchFailure.Rpc)
        assertEquals(FriendMatchErrorCode.ROOM_EXPIRED, (failure as FriendMatchFailure.Rpc).error.code)
        assertTrue(controller.uiState.value.rooms.staleNotice)
        scope.cancel()
    }

    @Test
    fun `room request and match history refreshes restart their RPC pages`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val failure = FriendMatchGatewayResult.Failure(
            FriendMatchFailure.Transport(FriendMatchTransportError.Offline),
        )
        val gateway = RecordingGateway { failure }
        val controller = DefaultFriendMatchUiController(
            gateway = gateway,
            scope = scope,
            initialState = FriendMatchUiState(
                rooms = RoomBoardUiState(nextCursor = "rooms-next"),
                requests = RequestsUiState(nextCursor = "requests-next"),
                history = HistoryUiState(nextCursor = "history-next"),
            ),
        )

        controller.onIntent(FriendMatchIntent.Rooms(RoomBoardIntent.Refresh))
        controller.onIntent(FriendMatchIntent.Requests(RequestsIntent.Refresh))
        controller.onIntent(FriendMatchIntent.History(HistoryIntent.Refresh))

        assertNull(gateway.calls.filterIsInstance<FriendMatchRequest.ListRooms>().single().cursor)
        assertNull(gateway.calls.filterIsInstance<FriendMatchRequest.ListRequests>().single().cursor)
        assertNull(gateway.calls.filterIsInstance<FriendMatchRequest.GetMyHistory>().single().cursor)
        scope.cancel()
    }

    @Test
    fun `default gateway fails closed with transport offline`() = runBlocking {
        val result = UnavailableFriendMatchGateway.call(FriendMatchRequest.GetMyStats)
        assertTrue(result is FriendMatchGatewayResult.Failure)
        val failure = (result as FriendMatchGatewayResult.Failure).failure
        assertTrue(failure is FriendMatchFailure.Transport)
        assertEquals(FriendMatchTransportError.Offline, (failure as FriendMatchFailure.Transport).error)
    }

    @Test
    fun `code reveal writes memory only and background clears it`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val privateCode = PrivateGameCodeUi(sessionId = "s1", gameNo = 1, code = "01234567")
        val gateway = RecordingGateway { FriendMatchGatewayResult.Success(privateCode) }
        val controller = DefaultFriendMatchUiController(gateway, scope)
        controller.onIntent(
            FriendMatchIntent.Lobby(
                LobbyIntent.Snapshot(
                    MatchSessionUi(sessionId = "s1", status = SessionStatusUi.CODE_EXCHANGE),
                    null,
                ),
            ),
        )
        controller.onIntent(FriendMatchIntent.Lobby(LobbyIntent.RevealCode("reveal-1")))
        val reveal = gateway.calls.filterIsInstance<FriendMatchRequest.GetGameCode>().single()
        assertEquals("reveal-1", reveal.revealAttemptId)
        assertEquals("01234567", controller.uiState.value.overlaySecrets.code?.code)
        controller.onIntent(FriendMatchIntent.Lobby(LobbyIntent.Backgrounded))
        assertEquals(null, controller.uiState.value.overlaySecrets.code)
        assertTrue(controller.uiState.value.lobby.isBackgrounded)
        scope.cancel()
    }
}
