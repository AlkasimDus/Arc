package com.arc.app.feature.friendmatch.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.arc.app.feature.friendmatch.overlay.onboarding.reduceOverlayOnboarding
import com.arc.app.feature.friendmatch.overlay.ui.OverlaySecretMemory
import com.arc.app.feature.friendmatch.ui.createroom.buildCreateListingInput
import com.arc.app.feature.friendmatch.ui.createroom.reduceCreateRoom
import com.arc.app.feature.friendmatch.ui.friends.FriendsIntent
import com.arc.app.feature.friendmatch.ui.friends.reduceFriends
import com.arc.app.feature.friendmatch.ui.history.HistoryIntent
import com.arc.app.feature.friendmatch.ui.history.reduceHistory
import com.arc.app.feature.friendmatch.ui.lobby.LobbyIntent
import com.arc.app.feature.friendmatch.ui.lobby.reduceLobby
import com.arc.app.feature.friendmatch.ui.requests.RequestsIntent
import com.arc.app.feature.friendmatch.ui.requests.reduceRequests
import com.arc.app.feature.friendmatch.ui.roomboard.RoomBoardIntent
import com.arc.app.feature.friendmatch.ui.roomboard.reduceRoomBoard
import com.arc.app.feature.friendmatch.ui.safety.SafetyIntent
import com.arc.app.feature.friendmatch.ui.safety.reduceSafety
import com.arc.app.feature.friendmatch.ui.stats.HeadToHeadIntent
import com.arc.app.feature.friendmatch.ui.stats.StatsIntent
import com.arc.app.feature.friendmatch.ui.stats.reduceHeadToHead
import com.arc.app.feature.friendmatch.ui.stats.reduceStats
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

/** Route-level state holder contract; one [onIntent] entry point per screen. */
interface FriendMatchUiController {
    val uiState: StateFlow<FriendMatchUiState>
    fun onIntent(intent: FriendMatchIntent)
}

/** Pure reducer — deterministic and testable without Android or coroutines. */
fun reduceFriendMatchUi(state: FriendMatchUiState, intent: FriendMatchIntent): FriendMatchUiState = when (intent) {
    is FriendMatchIntent.SetAuth -> state.copy(
        currentUserId = intent.userId,
        isAuthenticated = intent.isAuthenticated,
        pendingReturnRoute = intent.returnRoute,
    )
    is FriendMatchIntent.SetActiveSession -> state.copy(
        activeSession = intent.session,
        friends = state.friends.copy(currentUserId = state.currentUserId),
    )
    is FriendMatchIntent.SetPermissions -> state.copy(
        overlayPermissionGranted = intent.overlayGranted,
        notificationPermissionGranted = intent.notificationsGranted,
    )
    is FriendMatchIntent.Rooms -> state.copy(rooms = reduceRoomBoard(state.rooms, intent.intent))
    is FriendMatchIntent.CreateRoom -> state.copy(createRoom = reduceCreateRoom(state.createRoom, intent.intent))
    is FriendMatchIntent.Requests -> state.copy(requests = reduceRequests(state.requests, intent.intent))
    is FriendMatchIntent.Lobby -> {
        val clearSecrets = when (intent.intent) {
            LobbyIntent.Backgrounded, LobbyIntent.AutoHideCode,
            is LobbyIntent.OpenSession, is LobbyIntent.Leave, is LobbyIntent.Close -> true
            else -> false
        }
        state.copy(
            lobby = reduceLobby(state.lobby, intent.intent),
            // Secrets are memory only: clear on background, auto-hide, or session end.
            overlaySecrets = if (clearSecrets) OverlaySecretMemory() else state.overlaySecrets,
        )
    }
    is FriendMatchIntent.History -> state.copy(history = reduceHistory(state.history, intent.intent))
    is FriendMatchIntent.Stats -> state.copy(stats = reduceStats(state.stats, intent.intent))
    is FriendMatchIntent.OpenHeadToHead -> state.copy(
        headToHead = reduceHeadToHead(state.headToHead, HeadToHeadIntent.Load(intent.opponentId)),
    )
    is FriendMatchIntent.Friends -> state.copy(friends = reduceFriends(state.friends, intent.intent))
    is FriendMatchIntent.Safety -> state.copy(safety = reduceSafety(state.safety, intent.intent))
    is FriendMatchIntent.OverlayOnboarding -> state.copy(
        overlayOnboarding = reduceOverlayOnboarding(
            state.overlayOnboarding,
            intent.intent,
            permissionGranted = state.overlayPermissionGranted,
        ),
    )
    is FriendMatchIntent.ServerOk -> applyServerOk(state, intent.operation, intent.payload)
    is FriendMatchIntent.ServerError -> applyServerError(state, intent.operation, intent.failure)
    FriendMatchIntent.ClearFailure -> state.copy(failure = null)
    FriendMatchIntent.ClearAnnouncement -> state.copy(
        announcement = null,
        rooms = state.rooms.copy(announcement = null),
        requests = state.requests.copy(announcement = null),
        lobby = state.lobby.copy(announcement = null),
        history = state.history.copy(announcement = null),
        friends = state.friends.copy(announcement = null),
    )
}

private fun applyServerOk(
    state: FriendMatchUiState,
    operation: ServerOperation,
    payload: ServerPayload,
): FriendMatchUiState = when (operation) {
    ServerOperation.LIST_ROOMS -> when (payload) {
        is ServerPayload.RoomsPage -> state.copy(
            rooms = reduceRoomBoard(state.rooms, RoomBoardIntent.RoomsLoaded(payload.page, append = state.rooms.nextCursor != null)),
        )
        else -> state
    }
    ServerOperation.CREATE_LISTING -> when (payload) {
        is ServerPayload.RoomListing -> state.copy(
            createRoom = reduceCreateRoom(state.createRoom, com.arc.app.feature.friendmatch.ui.createroom.CreateRoomIntent.Submitted(payload.listing)),
        )
        else -> state
    }
    ServerOperation.JOIN_LISTING -> when (payload) {
        is ServerPayload.SessionSnapshot -> state.copy(
            activeSession = payload.session,
            rooms = reduceRoomBoard(state.rooms, RoomBoardIntent.JoinSucceeded(payload.session.sessionId)),
            lobby = reduceLobby(state.lobby, LobbyIntent.Snapshot(payload.session, payload.attempt)),
            announcement = "Match ready",
        )
        else -> state
    }
    ServerOperation.ACCEPT_REQUEST -> when (payload) {
        is ServerPayload.SessionSnapshot -> state.copy(
            activeSession = payload.session,
            requests = reduceRequests(state.requests, RequestsIntent.ActionFinished),
            lobby = reduceLobby(state.lobby, LobbyIntent.Snapshot(payload.session, payload.attempt)),
            announcement = "Match ready",
        )
        else -> state
    }
    ServerOperation.LIST_REQUESTS -> when (payload) {
        is ServerPayload.RequestsPage -> state.copy(
            requests = reduceRequests(state.requests, RequestsIntent.RequestsLoaded(payload.page, append = state.requests.nextCursor != null)),
        )
        else -> state
    }
    ServerOperation.CREATE_REQUEST -> when (payload) {
        is ServerPayload.MatchRequest -> state.copy(
            requests = reduceRequests(state.requests, RequestsIntent.RequestCreated(payload.request)),
        )
        else -> state
    }
    ServerOperation.CANCEL_REQUEST -> when (payload) {
        is ServerPayload.MatchRequest -> state.copy(
            requests = reduceRequests(state.requests, RequestsIntent.RequestCanceled(payload.request)),
        )
        else -> state.copy(requests = reduceRequests(state.requests, RequestsIntent.ActionFinished))
    }
    ServerOperation.GET_SESSION,
    ServerOperation.SET_READY,
    ServerOperation.SET_JOIN_METHOD,
    ServerOperation.MARK_IN_ROOM,
    ServerOperation.START_GAME,
    ServerOperation.SUBMIT_RESULT,
    ServerOperation.CONFIRM_RESULT,
    ServerOperation.DISPUTE_RESULT,
    ServerOperation.START_NEXT_GAME -> when (payload) {
        is ServerPayload.SessionSnapshot -> state.copy(
            activeSession = payload.session,
            lobby = reduceLobby(state.lobby, LobbyIntent.Snapshot(payload.session, payload.attempt)),
        )
        else -> state
    }
    ServerOperation.SET_GAME_CODE -> when (payload) {
        is ServerPayload.SessionSnapshot -> state.copy(
            activeSession = payload.session,
            lobby = reduceLobby(state.lobby, LobbyIntent.Snapshot(payload.session, payload.attempt)),
        )
        is ServerPayload.RoomListing -> state
        else -> state
    }
    ServerOperation.GET_GAME_CODE -> if (payload is ServerPayload.GameCode) {
        val now = System.currentTimeMillis()
        state.copy(
            lobby = reduceLobby(state.lobby, LobbyIntent.CodeRevealed(payload.code, now)),
            // Memory-only secret; cleared on hide, background, end, and 30s timeout.
            overlaySecrets = OverlaySecretMemory(code = payload.code, revealed_at_millis = now),
        )
    } else state
    ServerOperation.SEND_IN_GAME_REMINDER,
    ServerOperation.REMOVE_PARTICIPANT,
    ServerOperation.LEAVE_SESSION,
    ServerOperation.CLOSE_SESSION,
    ServerOperation.REMOVE_FRIEND,
    ServerOperation.BLOCK_USER,
    ServerOperation.UNBLOCK_USER,
    ServerOperation.REPORT_USER -> state.copy(
        lobby = reduceLobby(state.lobby, LobbyIntent.ActionFinished),
        safety = reduceSafety(state.safety, SafetyIntent.Succeeded),
        friends = reduceFriends(state.friends, FriendsIntent.ActionFinished),
    )
    ServerOperation.GET_MY_HISTORY -> when (payload) {
        is ServerPayload.HistoryPage -> state.copy(
            history = reduceHistory(state.history, HistoryIntent.Loaded(payload.page, append = state.history.nextCursor != null)),
        )
        else -> state
    }
    ServerOperation.GET_MY_STATS -> when (payload) {
        is ServerPayload.Stats -> state.copy(stats = reduceStats(state.stats, StatsIntent.Loaded(payload.stats)))
        else -> state
    }
    ServerOperation.GET_HEAD_TO_HEAD -> when (payload) {
        is ServerPayload.HeadToHead -> state.copy(
            headToHead = state.headToHead.copy(data = payload.headToHead, isLoading = false, failure = null),
        )
        else -> state
    }
    ServerOperation.LIST_FRIENDS_AND_REQUESTS -> when (payload) {
        is ServerPayload.FriendsAndRequests -> state.copy(
            friends = reduceFriends(
                state.friends.copy(currentUserId = state.currentUserId),
                FriendsIntent.Loaded(payload.friends, payload.requests, append = state.friends.friendsCursor != null),
            ),
        )
        else -> state
    }
    ServerOperation.SEND_FRIEND_REQUEST,
    ServerOperation.CANCEL_FRIEND_REQUEST,
    ServerOperation.RESPOND_FRIEND_REQUEST -> state.copy(
        friends = reduceFriends(state.friends, FriendsIntent.ActionFinished),
    )
}

private fun applyServerError(
    state: FriendMatchUiState,
    operation: ServerOperation,
    failure: FriendMatchFailure,
): FriendMatchUiState = when (operation) {
    ServerOperation.LIST_ROOMS -> state.copy(rooms = reduceRoomBoard(state.rooms, RoomBoardIntent.LoadFailed(failure)))
    ServerOperation.CREATE_LISTING -> state.copy(
        createRoom = reduceCreateRoom(state.createRoom, com.arc.app.feature.friendmatch.ui.createroom.CreateRoomIntent.Failed(failure)),
    )
    ServerOperation.JOIN_LISTING -> state.copy(rooms = reduceRoomBoard(state.rooms, RoomBoardIntent.JoinFailed(failure)))
    ServerOperation.LIST_REQUESTS,
    ServerOperation.CREATE_REQUEST,
    ServerOperation.ACCEPT_REQUEST,
    ServerOperation.CANCEL_REQUEST,
    ServerOperation.RESPOND_FRIEND_REQUEST -> state.copy(requests = reduceRequests(state.requests, RequestsIntent.ActionFailed(failure)))
    else -> when (operation) {
        ServerOperation.GET_MY_HISTORY -> state.copy(history = reduceHistory(state.history, HistoryIntent.Failed(failure)))
        ServerOperation.GET_MY_STATS -> state.copy(stats = reduceStats(state.stats, StatsIntent.Failed(failure)))
        ServerOperation.GET_HEAD_TO_HEAD -> state.copy(headToHead = state.headToHead.copy(isLoading = false, failure = failure))
        ServerOperation.LIST_FRIENDS_AND_REQUESTS,
        ServerOperation.SEND_FRIEND_REQUEST,
        ServerOperation.CANCEL_FRIEND_REQUEST,
        ServerOperation.REMOVE_FRIEND -> state.copy(friends = reduceFriends(state.friends, FriendsIntent.Failed(failure)))
        ServerOperation.BLOCK_USER, ServerOperation.UNBLOCK_USER, ServerOperation.REPORT_USER ->
            state.copy(safety = reduceSafety(state.safety, SafetyIntent.Failed(failure)))
        ServerOperation.GET_GAME_CODE -> state.copy(
            lobby = reduceLobby(state.lobby, LobbyIntent.Failed(failure)),
            overlaySecrets = OverlaySecretMemory(),
        )
        else -> state.copy(
            lobby = reduceLobby(state.lobby, LobbyIntent.Failed(failure)),
            failure = failure,
        )
    }
}

/**
 * Coroutine-backed controller: translates UI intents into typed RPC requests
 * with caller-generated idempotency keys (or reveal attempt IDs) and feeds
 * responses back through the pure reducer.
 */
class DefaultFriendMatchUiController(
    private val gateway: FriendMatchUiGateway,
    private val scope: CoroutineScope,
    initialState: FriendMatchUiState = FriendMatchUiState(),
) : FriendMatchUiController {

    private val _uiState = MutableStateFlow(initialState)
    override val uiState: StateFlow<FriendMatchUiState> = _uiState.asStateFlow()

    override fun onIntent(intent: FriendMatchIntent) {
        _uiState.update { reduceFriendMatchUi(it, intent) }
        val request = requestFor(intent) ?: return
        scope.launch {
            when (val result = gateway.call(request)) {
                is FriendMatchGatewayResult.Success -> {
                    val payload = payloadFor(request.operation, result.value)
                    if (payload != null) {
                        _uiState.update { reduceFriendMatchUi(it, FriendMatchIntent.ServerOk(request.operation, payload)) }
                    }
                }
                is FriendMatchGatewayResult.Failure ->
                    _uiState.update { reduceFriendMatchUi(it, FriendMatchIntent.ServerError(request.operation, result.failure)) }
            }
        }
    }

    private fun requestFor(intent: FriendMatchIntent): FriendMatchRequest<*>? {
        val state = _uiState.value
        return when (intent) {
            is FriendMatchIntent.Rooms -> when (val inner = intent.intent) {
                RoomBoardIntent.Load, RoomBoardIntent.Refresh ->
                    FriendMatchRequest.ListRooms(state.rooms.filters, null)
                RoomBoardIntent.LoadMore -> state.rooms.nextCursor?.let {
                    FriendMatchRequest.ListRooms(state.rooms.filters, it)
                }
                is RoomBoardIntent.SetFormat,
                is RoomBoardIntent.SetTeamType,
                is RoomBoardIntent.SetRegion,
                is RoomBoardIntent.SetLanguage,
                is RoomBoardIntent.SetFilters,
                RoomBoardIntent.ClearFilters -> null // Filter changes are loaded by the route effect once.
                is RoomBoardIntent.Join -> FriendMatchRequest.JoinListing(
                    inner.listingId,
                    PlatformUi.EFOOTBALL_ANDROID,
                    inner.idempotencyKey,
                )
                else -> null
            }
            is FriendMatchIntent.CreateRoom -> when (val inner = intent.intent) {
                is com.arc.app.feature.friendmatch.ui.createroom.CreateRoomIntent.Submit -> {
                    val input = buildCreateListingInput(state.createRoom, inner.idempotencyKey)
                    input?.let { FriendMatchRequest.CreateListing(it) }
                }
                else -> null
            }
            is FriendMatchIntent.Requests -> when (val inner = intent.intent) {
                RequestsIntent.Load, RequestsIntent.Refresh ->
                    FriendMatchRequest.ListRequests(state.requests.filters, null)
                RequestsIntent.LoadMore -> state.requests.nextCursor?.let {
                    FriendMatchRequest.ListRequests(state.requests.filters, it)
                }
                is RequestsIntent.SetFormat, is RequestsIntent.SetTeamType -> null // Filter changes are loaded by the route effect once.
                is RequestsIntent.Create ->
                    (inner.draft ?: state.requests.createDraft)?.let {
                        FriendMatchRequest.CreateRequest(it, inner.idempotencyKey)
                    }
                is RequestsIntent.Accept -> FriendMatchRequest.AcceptRequest(
                    inner.requestId, PlatformUi.EFOOTBALL_ANDROID, inner.idempotencyKey,
                )
                is RequestsIntent.Cancel -> FriendMatchRequest.CancelRequest(inner.requestId, inner.idempotencyKey)
                else -> null
            }
            is FriendMatchIntent.Lobby -> lobbyRequest(state, intent.intent)
            is FriendMatchIntent.History -> when (intent.intent) {
                HistoryIntent.Load, HistoryIntent.Refresh -> FriendMatchRequest.GetMyHistory(cursor = null)
                HistoryIntent.LoadMore -> state.history.nextCursor?.let { FriendMatchRequest.GetMyHistory(it) }
                else -> null
            }
            is FriendMatchIntent.Stats -> when (intent.intent) {
                com.arc.app.feature.friendmatch.ui.stats.StatsIntent.Load,
                com.arc.app.feature.friendmatch.ui.stats.StatsIntent.Refresh -> FriendMatchRequest.GetMyStats
                else -> null
            }
            is FriendMatchIntent.Friends -> when (val inner = intent.intent) {
                com.arc.app.feature.friendmatch.ui.friends.FriendsIntent.Load,
                com.arc.app.feature.friendmatch.ui.friends.FriendsIntent.Refresh,
                com.arc.app.feature.friendmatch.ui.friends.FriendsIntent.LoadMoreFriends ->
                    FriendMatchRequest.ListFriendsAndRequests(state.friends.friendsCursor, 20)
                is com.arc.app.feature.friendmatch.ui.friends.FriendsIntent.SendRequest ->
                    FriendMatchRequest.SendFriendRequest(inner.recipientId, inner.idempotencyKey)
                is com.arc.app.feature.friendmatch.ui.friends.FriendsIntent.CancelRequest ->
                    FriendMatchRequest.CancelFriendRequest(inner.requestId, inner.idempotencyKey)
                is com.arc.app.feature.friendmatch.ui.friends.FriendsIntent.RespondRequest ->
                    FriendMatchRequest.RespondFriendRequest(inner.requestId, inner.accept, inner.idempotencyKey)
                is com.arc.app.feature.friendmatch.ui.friends.FriendsIntent.RemoveFriend ->
                    FriendMatchRequest.RemoveFriend(inner.userId, inner.idempotencyKey)
                else -> null
            }
            is FriendMatchIntent.OpenHeadToHead -> FriendMatchRequest.GetHeadToHead(intent.opponentId, null)
            is FriendMatchIntent.Safety -> when (val inner = intent.intent) {
                is com.arc.app.feature.friendmatch.ui.safety.SafetyIntent.SubmitBlock ->
                    state.safety.target?.let { FriendMatchRequest.BlockUser(it.userId, inner.idempotencyKey) }
                is com.arc.app.feature.friendmatch.ui.safety.SafetyIntent.SubmitReport ->
                    state.safety.target?.let { target ->
                        state.safety.category?.let { category ->
                            FriendMatchRequest.ReportUser(
                                target.userId,
                                category,
                                state.safety.sessionId,
                                state.safety.detail.takeIf { it.isNotBlank() },
                                inner.idempotencyKey,
                            )
                        }
                    }
                else -> null
            }
            else -> null
        }
    }

    private fun lobbyRequest(state: FriendMatchUiState, intent: LobbyIntent): FriendMatchRequest<*>? {
        val sessionId = state.lobby.session?.sessionId
        val gameNo = (state.lobby.session?.currentGameNo ?: 1).toShort()
        return when (intent) {
            is LobbyIntent.OpenSession -> FriendMatchRequest.GetSession(intent.sessionId)
            LobbyIntent.Load, LobbyIntent.Refresh, LobbyIntent.Reconnect ->
                state.activeSession?.sessionId?.let { FriendMatchRequest.GetSession(it) }
            is LobbyIntent.SetReady -> sessionId?.let { FriendMatchRequest.SetReady(it, intent.ready, intent.idempotencyKey) }
            is LobbyIntent.SetJoinMethod -> sessionId?.let { FriendMatchRequest.SetJoinMethod(it, intent.method, intent.idempotencyKey) }
            is LobbyIntent.SetHostCode -> sessionId?.let {
                FriendMatchRequest.SetGameCode(it, gameNo, intent.code, intent.password, intent.idempotencyKey)
            }
            is LobbyIntent.RevealCode -> sessionId?.let {
                FriendMatchRequest.GetGameCode(it, gameNo, intent.revealAttemptId)
            }
            is LobbyIntent.MarkInRoom -> sessionId?.let { FriendMatchRequest.MarkInRoom(it, intent.idempotencyKey) }
            is LobbyIntent.StartGame -> sessionId?.let { FriendMatchRequest.StartGame(it, gameNo, intent.idempotencyKey) }
            is LobbyIntent.SendReminder -> sessionId?.let { FriendMatchRequest.SendInGameReminder(it, intent.idempotencyKey) }
            is LobbyIntent.RemoveParticipant -> sessionId?.let {
                FriendMatchRequest.RemoveParticipant(it, intent.userId, intent.idempotencyKey)
            }
            is LobbyIntent.Leave -> sessionId?.let { FriendMatchRequest.LeaveSession(it, intent.idempotencyKey) }
            is LobbyIntent.Close -> sessionId?.let { FriendMatchRequest.CloseSession(it, intent.idempotencyKey) }
            is LobbyIntent.SubmitResult -> sessionId?.let {
                FriendMatchRequest.SubmitResult(it, gameNo, intent.hostScore.toShort(), intent.joinerScore.toShort(), intent.idempotencyKey)
            }
            is LobbyIntent.ConfirmResult -> sessionId?.let { FriendMatchRequest.ConfirmResult(it, gameNo, intent.idempotencyKey) }
            is LobbyIntent.DisputeResult -> sessionId?.let {
                FriendMatchRequest.DisputeResult(it, gameNo, intent.reason, intent.idempotencyKey)
            }
            is LobbyIntent.StartNextGame -> sessionId?.let { FriendMatchRequest.StartNextGame(it, intent.idempotencyKey) }
            else -> null
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun payloadFor(operation: ServerOperation, value: Any?): ServerPayload? = when (operation) {
        ServerOperation.LIST_ROOMS -> (value as? PageUi<*>)?.let { ServerPayload.RoomsPage(it as PageUi<RoomListingCardUi>) }
        ServerOperation.CREATE_LISTING -> (value as? RoomListingCardUi)?.let { ServerPayload.RoomListing(it) }
        ServerOperation.JOIN_LISTING, ServerOperation.ACCEPT_REQUEST -> (value as? MatchSessionUi)?.let {
            ServerPayload.SessionSnapshot(it, null)
        }
        ServerOperation.LIST_REQUESTS -> (value as? PageUi<*>)?.let { ServerPayload.RequestsPage(it as PageUi<MatchRequestCardUi>) }
        ServerOperation.CREATE_REQUEST, ServerOperation.CANCEL_REQUEST,
        ServerOperation.SEND_FRIEND_REQUEST, ServerOperation.CANCEL_FRIEND_REQUEST,
        ServerOperation.RESPOND_FRIEND_REQUEST ->
            (value as? FriendRequestCardUi)?.let { ServerPayload.FriendRequestCardPayload(it) }
                ?: (value as? MatchRequestCardUi)?.let { ServerPayload.MatchRequest(it) }
                // An accepted respond may return the resulting FriendCard.
                ?: (value as? FriendCardUi)?.let { ServerPayload.Changed(true) }
        ServerOperation.GET_SESSION, ServerOperation.SET_READY, ServerOperation.SET_JOIN_METHOD,
        ServerOperation.MARK_IN_ROOM, ServerOperation.START_GAME,
        ServerOperation.SUBMIT_RESULT, ServerOperation.CONFIRM_RESULT,
        ServerOperation.DISPUTE_RESULT, ServerOperation.START_NEXT_GAME,
        ServerOperation.SET_GAME_CODE -> {
            val pair = value as? Pair<*, *>
            val session = pair?.first as? MatchSessionUi ?: value as? MatchSessionUi
            session?.let { ServerPayload.SessionSnapshot(it, pair?.second as? GameAttemptUi) }
        }
        ServerOperation.GET_GAME_CODE -> (value as? PrivateGameCodeUi)?.let { ServerPayload.GameCode(it) }
        ServerOperation.GET_MY_HISTORY -> (value as? PageUi<*>)?.let { ServerPayload.HistoryPage(it as PageUi<MatchHistoryItemUi>) }
        ServerOperation.GET_MY_STATS -> (value as? PlayerStatsUi)?.let { ServerPayload.Stats(it) }
        ServerOperation.GET_HEAD_TO_HEAD -> (value as? HeadToHeadUi)?.let { ServerPayload.HeadToHead(it) }
        ServerOperation.LIST_FRIENDS_AND_REQUESTS -> {
            val pair = value as? Pair<*, *>
            val friends = pair?.first as? PageUi<*> ?: return null
            val requests = pair.second as? PageUi<*> ?: return null
            ServerPayload.FriendsAndRequests(
                friends as PageUi<FriendCardUi>,
                requests as PageUi<FriendRequestCardUi>,
            )
        }
        else -> ServerPayload.Changed(value as? Boolean ?: true)
    }
}

/** Composable factory; the caller can inject any [FriendMatchUiGateway]. */
@Composable
fun rememberFriendMatchUiController(
    gateway: FriendMatchUiGateway = UnavailableFriendMatchGateway,
    initialState: FriendMatchUiState = FriendMatchUiState(),
): FriendMatchUiController {
    val scope = rememberCoroutineScope()
    return remember(gateway, scope) {
        DefaultFriendMatchUiController(gateway, scope, initialState)
    }
}

/** Convenience factory for caller-generated RPC keys (§1). */
fun newIdempotencyKey(): String = UUID.randomUUID().toString()
