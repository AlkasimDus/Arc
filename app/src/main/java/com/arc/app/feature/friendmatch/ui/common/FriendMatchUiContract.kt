package com.arc.app.feature.friendmatch.ui.common

import com.arc.app.feature.friendmatch.overlay.onboarding.OverlayOnboardingIntent
import com.arc.app.feature.friendmatch.overlay.onboarding.OverlayOnboardingUiState
import com.arc.app.feature.friendmatch.overlay.ui.OverlaySecretMemory
import com.arc.app.feature.friendmatch.overlay.ui.OverlayUiState
import com.arc.app.feature.friendmatch.ui.createroom.CreateListingInput
import com.arc.app.feature.friendmatch.ui.createroom.CreateRoomIntent
import com.arc.app.feature.friendmatch.ui.createroom.CreateRoomWizardState
import com.arc.app.feature.friendmatch.ui.friends.FriendsIntent
import com.arc.app.feature.friendmatch.ui.friends.FriendsUiState
import com.arc.app.feature.friendmatch.ui.history.HistoryIntent
import com.arc.app.feature.friendmatch.ui.history.HistoryUiState
import com.arc.app.feature.friendmatch.ui.lobby.LobbyIntent
import com.arc.app.feature.friendmatch.ui.lobby.LobbyUiState
import com.arc.app.feature.friendmatch.ui.requests.MatchRequestDraft
import com.arc.app.feature.friendmatch.ui.requests.RequestsIntent
import com.arc.app.feature.friendmatch.ui.requests.RequestsUiState
import com.arc.app.feature.friendmatch.ui.roomboard.RoomBoardIntent
import com.arc.app.feature.friendmatch.ui.roomboard.RoomBoardUiState
import com.arc.app.feature.friendmatch.ui.safety.SafetyIntent
import com.arc.app.feature.friendmatch.ui.safety.SafetyPromptUiState
import com.arc.app.feature.friendmatch.ui.stats.HeadToHeadUiState
import com.arc.app.feature.friendmatch.ui.stats.StatsIntent
import com.arc.app.feature.friendmatch.ui.stats.StatsUiState

/**
 * Aggregated UI state and intent boundary for Friend Match screens.
 *
 * Server data is authoritative: the UI gateway only forwards calls to the
 * frozen RPC set (§4) and maps the `{"ok":...}` envelope (§1). No screen
 * computes stats, outcomes, expiry, or idempotency replay locally.
 */
data class FriendMatchUiState(
    val currentUserId: String? = null,
    val isAuthenticated: Boolean = true,
    val pendingReturnRoute: String? = null,
    val activeSession: MatchSessionUi? = null,
    val overlayPermissionGranted: Boolean = false,
    val notificationPermissionGranted: Boolean = false,
    val efootballConfigured: Boolean = false,
    val rooms: RoomBoardUiState = RoomBoardUiState(),
    val createRoom: CreateRoomWizardState = CreateRoomWizardState(),
    val requests: RequestsUiState = RequestsUiState(),
    val lobby: LobbyUiState = LobbyUiState(),
    val history: HistoryUiState = HistoryUiState(),
    val stats: StatsUiState = StatsUiState(),
    val headToHead: HeadToHeadUiState = HeadToHeadUiState(),
    val friends: FriendsUiState = FriendsUiState(),
    val safety: SafetyPromptUiState = SafetyPromptUiState(),
    val overlayOnboarding: OverlayOnboardingUiState = OverlayOnboardingUiState(),
    val overlay: OverlayUiState = OverlayUiState(),
    val overlaySecrets: OverlaySecretMemory = OverlaySecretMemory(),
    val announcement: String? = null,
    val failure: FriendMatchFailure? = null,
)

sealed interface FriendMatchIntent {
    data class SetAuth(val userId: String?, val isAuthenticated: Boolean, val returnRoute: String? = null) : FriendMatchIntent
    data class SetActiveSession(val session: MatchSessionUi?) : FriendMatchIntent
    data class SetPermissions(val overlayGranted: Boolean, val notificationsGranted: Boolean) : FriendMatchIntent
    data class Rooms(val intent: RoomBoardIntent) : FriendMatchIntent
    data class CreateRoom(val intent: CreateRoomIntent) : FriendMatchIntent
    data class Requests(val intent: RequestsIntent) : FriendMatchIntent
    data class Lobby(val intent: LobbyIntent) : FriendMatchIntent
    data class History(val intent: HistoryIntent) : FriendMatchIntent
    data class Stats(val intent: StatsIntent) : FriendMatchIntent
    data class Friends(val intent: FriendsIntent) : FriendMatchIntent
    data class Safety(val intent: SafetyIntent) : FriendMatchIntent
    data class OverlayOnboarding(val intent: OverlayOnboardingIntent) : FriendMatchIntent
    data class OpenHeadToHead(val opponentId: String) : FriendMatchIntent
    data class ServerOk(val operation: ServerOperation, val payload: ServerPayload) : FriendMatchIntent
    data class ServerError(val operation: ServerOperation, val failure: FriendMatchFailure) : FriendMatchIntent
    data object ClearFailure : FriendMatchIntent
    data object ClearAnnouncement : FriendMatchIntent
}

/** Frozen RPC operations consumed by this UI layer (§4). */
enum class ServerOperation {
    LIST_ROOMS, CREATE_LISTING, JOIN_LISTING,
    LIST_REQUESTS, CREATE_REQUEST, ACCEPT_REQUEST, CANCEL_REQUEST,
    GET_SESSION, SET_READY, SET_JOIN_METHOD, SET_GAME_CODE, GET_GAME_CODE,
    MARK_IN_ROOM, START_GAME, SEND_IN_GAME_REMINDER, REMOVE_PARTICIPANT,
    LEAVE_SESSION, CLOSE_SESSION,
    SUBMIT_RESULT, CONFIRM_RESULT, DISPUTE_RESULT, START_NEXT_GAME,
    GET_MY_HISTORY, GET_MY_STATS, GET_HEAD_TO_HEAD,
    LIST_FRIENDS_AND_REQUESTS, SEND_FRIEND_REQUEST, CANCEL_FRIEND_REQUEST,
    RESPOND_FRIEND_REQUEST, REMOVE_FRIEND, BLOCK_USER, UNBLOCK_USER, REPORT_USER,
}

/** Typed server responses; secret payload exists only for GET_GAME_CODE. */
sealed interface ServerPayload {
    data class RoomsPage(val page: PageUi<RoomListingCardUi>) : ServerPayload
    data class RoomListing(val listing: RoomListingCardUi) : ServerPayload
    data class RequestsPage(val page: PageUi<MatchRequestCardUi>) : ServerPayload
    data class MatchRequest(val request: MatchRequestCardUi) : ServerPayload
    data class SessionSnapshot(val session: MatchSessionUi, val attempt: GameAttemptUi?) : ServerPayload
    data class GameCode(val code: PrivateGameCodeUi) : ServerPayload
    data class HistoryPage(val page: PageUi<MatchHistoryItemUi>) : ServerPayload
    data class Stats(val stats: PlayerStatsUi) : ServerPayload
    data class HeadToHead(val headToHead: HeadToHeadUi) : ServerPayload
    data class FriendsAndRequests(
        val friends: PageUi<FriendCardUi>,
        val requests: PageUi<FriendRequestCardUi>,
    ) : ServerPayload
    data class FriendRequestCardPayload(val request: FriendRequestCardUi) : ServerPayload
    data class Changed(val changed: Boolean = true) : ServerPayload
}

/** Typed gateway request; `data/` layer maps each to a frozen RPC name. */
sealed class FriendMatchRequest<T>(val operation: ServerOperation) {
    data class ListRooms(val filters: FriendMatchFilters, val cursor: String?, val limit: Short = 20) :
        FriendMatchRequest<PageUi<RoomListingCardUi>>(ServerOperation.LIST_ROOMS)
    data class CreateListing(val input: CreateListingInput) :
        FriendMatchRequest<RoomListingCardUi>(ServerOperation.CREATE_LISTING)
    data class JoinListing(val listingId: String, val platform: PlatformUi, val idempotencyKey: String) :
        FriendMatchRequest<MatchSessionUi>(ServerOperation.JOIN_LISTING)
    data class ListRequests(val filters: FriendMatchFilters, val cursor: String?, val limit: Short = 20) :
        FriendMatchRequest<PageUi<MatchRequestCardUi>>(ServerOperation.LIST_REQUESTS)
    data class CreateRequest(val draft: MatchRequestDraft, val idempotencyKey: String) :
        FriendMatchRequest<MatchRequestCardUi>(ServerOperation.CREATE_REQUEST)
    data class AcceptRequest(val requestId: String, val platform: PlatformUi, val idempotencyKey: String) :
        FriendMatchRequest<MatchSessionUi>(ServerOperation.ACCEPT_REQUEST)
    data class CancelRequest(val requestId: String, val idempotencyKey: String) :
        FriendMatchRequest<MatchRequestCardUi>(ServerOperation.CANCEL_REQUEST)
    data class GetSession(val sessionId: String) :
        FriendMatchRequest<Pair<MatchSessionUi, GameAttemptUi?>>(ServerOperation.GET_SESSION)
    data class SetReady(val sessionId: String, val ready: Boolean, val idempotencyKey: String) :
        FriendMatchRequest<Pair<MatchSessionUi, GameAttemptUi?>>(ServerOperation.SET_READY)
    data class SetJoinMethod(val sessionId: String, val method: JoinMethodUi, val idempotencyKey: String) :
        FriendMatchRequest<Pair<MatchSessionUi, GameAttemptUi?>>(ServerOperation.SET_JOIN_METHOD)
    data class SetGameCode(
        val sessionId: String, val gameNo: Short, val code: String, val password: String?, val idempotencyKey: String,
    ) : FriendMatchRequest<MatchSessionUi>(ServerOperation.SET_GAME_CODE)
    data class GetGameCode(val sessionId: String, val gameNo: Short, val revealAttemptId: String) :
        FriendMatchRequest<PrivateGameCodeUi>(ServerOperation.GET_GAME_CODE)
    data class MarkInRoom(val sessionId: String, val idempotencyKey: String) :
        FriendMatchRequest<Pair<MatchSessionUi, GameAttemptUi?>>(ServerOperation.MARK_IN_ROOM)
    data class StartGame(val sessionId: String, val gameNo: Short, val idempotencyKey: String) :
        FriendMatchRequest<Pair<MatchSessionUi, GameAttemptUi?>>(ServerOperation.START_GAME)
    data class SendInGameReminder(val sessionId: String, val idempotencyKey: String) :
        FriendMatchRequest<Boolean>(ServerOperation.SEND_IN_GAME_REMINDER)
    data class RemoveParticipant(val sessionId: String, val userId: String, val idempotencyKey: String) :
        FriendMatchRequest<Boolean>(ServerOperation.REMOVE_PARTICIPANT)
    data class LeaveSession(val sessionId: String, val idempotencyKey: String) :
        FriendMatchRequest<Boolean>(ServerOperation.LEAVE_SESSION)
    data class CloseSession(val sessionId: String, val idempotencyKey: String) :
        FriendMatchRequest<Boolean>(ServerOperation.CLOSE_SESSION)
    data class SubmitResult(
        val sessionId: String, val gameNo: Short, val hostScore: Short, val joinerScore: Short, val idempotencyKey: String,
    ) : FriendMatchRequest<Pair<MatchSessionUi, GameAttemptUi?>>(ServerOperation.SUBMIT_RESULT)
    data class ConfirmResult(val sessionId: String, val gameNo: Short, val idempotencyKey: String) :
        FriendMatchRequest<Pair<MatchSessionUi, GameAttemptUi?>>(ServerOperation.CONFIRM_RESULT)
    data class DisputeResult(
        val sessionId: String, val gameNo: Short, val reason: String, val idempotencyKey: String,
    ) : FriendMatchRequest<Pair<MatchSessionUi, GameAttemptUi?>>(ServerOperation.DISPUTE_RESULT)
    data class StartNextGame(val sessionId: String, val idempotencyKey: String) :
        FriendMatchRequest<Pair<MatchSessionUi, GameAttemptUi?>>(ServerOperation.START_NEXT_GAME)
    data class GetMyHistory(val cursor: String?, val limit: Short = 20) :
        FriendMatchRequest<PageUi<MatchHistoryItemUi>>(ServerOperation.GET_MY_HISTORY)
    data object GetMyStats : FriendMatchRequest<PlayerStatsUi>(ServerOperation.GET_MY_STATS)
    data class GetHeadToHead(val opponentId: String, val cursor: String?, val limit: Short = 20) :
        FriendMatchRequest<HeadToHeadUi>(ServerOperation.GET_HEAD_TO_HEAD)
    data class ListFriendsAndRequests(val cursor: String?, val limit: Short = 20) :
        FriendMatchRequest<Pair<PageUi<FriendCardUi>, PageUi<FriendRequestCardUi>>>(ServerOperation.LIST_FRIENDS_AND_REQUESTS)
    data class SendFriendRequest(val recipientId: String, val idempotencyKey: String) :
        FriendMatchRequest<FriendRequestCardUi>(ServerOperation.SEND_FRIEND_REQUEST)
    data class CancelFriendRequest(val requestId: String, val idempotencyKey: String) :
        FriendMatchRequest<FriendRequestCardUi>(ServerOperation.CANCEL_FRIEND_REQUEST)
    data class RespondFriendRequest(val requestId: String, val accept: Boolean, val idempotencyKey: String) :
        FriendMatchRequest<FriendRequestCardUi>(ServerOperation.RESPOND_FRIEND_REQUEST)
    data class RemoveFriend(val userId: String, val idempotencyKey: String) :
        FriendMatchRequest<Boolean>(ServerOperation.REMOVE_FRIEND)
    data class BlockUser(val userId: String, val idempotencyKey: String) :
        FriendMatchRequest<Boolean>(ServerOperation.BLOCK_USER)
    data class UnblockUser(val userId: String, val idempotencyKey: String) :
        FriendMatchRequest<Boolean>(ServerOperation.UNBLOCK_USER)
    data class ReportUser(
        val userId: String, val category: ReportCategoryUi, val sessionId: String?,
        val detail: String?, val idempotencyKey: String,
    ) : FriendMatchRequest<Boolean>(ServerOperation.REPORT_USER)
}

sealed interface FriendMatchGatewayResult<out T> {
    data class Success<T>(val value: T) : FriendMatchGatewayResult<T>
    data class Failure(val failure: FriendMatchFailure) : FriendMatchGatewayResult<Nothing>
}

/** Boundary to be implemented by the `data/` layer's RPC client. */
interface FriendMatchUiGateway {
    suspend fun <T> call(request: FriendMatchRequest<T>): FriendMatchGatewayResult<T>
}

/**
 * Fail-closed default until the RPC layer is wired: transport/offline copy,
 * never a fabricated Friend Match application error code (contract §1).
 */
object UnavailableFriendMatchGateway : FriendMatchUiGateway {
    override suspend fun <T> call(request: FriendMatchRequest<T>): FriendMatchGatewayResult<T> =
        FriendMatchGatewayResult.Failure(
            FriendMatchFailure.Transport(FriendMatchTransportError.Offline),
        )
}
