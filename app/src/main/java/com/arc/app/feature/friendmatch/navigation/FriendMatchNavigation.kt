package com.arc.app.feature.friendmatch.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arc.app.feature.friendmatch.overlay.onboarding.OverlayOnboardingIntent
import com.arc.app.feature.friendmatch.overlay.onboarding.OverlayPermissionStatus
import com.arc.app.feature.friendmatch.ui.common.FriendMatchIntent
import com.arc.app.feature.friendmatch.ui.common.ProvideFriendMatchAccessibility
import com.arc.app.feature.friendmatch.ui.common.FriendMatchUiController
import com.arc.app.feature.friendmatch.ui.common.newIdempotencyKey
import com.arc.app.feature.friendmatch.ui.createroom.CreateRoomContent
import com.arc.app.feature.friendmatch.ui.createroom.CreateRoomIntent
import com.arc.app.feature.friendmatch.ui.friends.FriendsContent
import com.arc.app.feature.friendmatch.ui.friends.FriendsIntent
import com.arc.app.feature.friendmatch.ui.history.HistoryContent
import com.arc.app.feature.friendmatch.ui.history.HistoryIntent
import com.arc.app.feature.friendmatch.ui.lobby.LobbyIntent
import com.arc.app.feature.friendmatch.ui.lobby.FriendMatchLobbyEmptyContent
import com.arc.app.feature.friendmatch.ui.lobby.MatchLobbyContent
import com.arc.app.feature.friendmatch.ui.matchhub.FriendMatchSettingsContent
import com.arc.app.feature.friendmatch.ui.matchhub.MatchHubContent
import com.arc.app.feature.friendmatch.ui.requests.RequestsContent
import com.arc.app.feature.friendmatch.ui.requests.RequestsIntent
import com.arc.app.feature.friendmatch.ui.roomboard.RoomBoardContent
import com.arc.app.feature.friendmatch.ui.roomboard.RoomBoardIntent
import com.arc.app.feature.friendmatch.ui.safety.FmSafetyDialogs
import com.arc.app.feature.friendmatch.ui.safety.SafetyIntent
import com.arc.app.feature.friendmatch.ui.stats.HeadToHeadContent
import com.arc.app.feature.friendmatch.ui.stats.StatsContent
import com.arc.app.feature.friendmatch.ui.stats.StatsIntent
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map

/**
 * Route-level composition for all Friend Match routes (contract §7).
 *
 * Every guarded route checks authentication and current server-backed
 * membership before rendering; failures resolve to the SAME generic
 * unavailable screen so block side and session existence never leak.
 */
@Composable
fun FriendMatchRouteScreen(
    route: String,
    controller: FriendMatchUiController,
    onNavigate: (String) -> Unit,
    onBack: () -> Unit,
    isAuthenticated: Boolean = true,
    onLogin: () -> Unit = {},
    overlaySettingsLauncher: () -> Unit = {},
    overlayStoreLauncher: () -> Unit = {},
    overlayPermissionProvider: () -> Boolean = { false },
) {
    val ui by controller.uiState.collectAsStateWithLifecycle()

    val currentOnNavigate by rememberUpdatedState(onNavigate)
    LaunchedEffect(controller) {
        controller.uiState
            .map { it.rooms.joinedSessionId }
            .distinctUntilChanged()
            .filterNotNull()
            .collect { sessionId ->
                currentOnNavigate(FriendMatchRoutes.lobby(sessionId))
                controller.onIntent(FriendMatchIntent.Rooms(RoomBoardIntent.ConsumeJoinSuccess))
            }
    }

    ProvideFriendMatchAccessibility {
    val loggedOut = guardAuth(isAuthenticated, route) is RouteAccess.LoggedOut
    if (loggedOut) {
        FriendMatchUnavailableScreen(onLogin = onLogin)
    } else {
    when (FriendMatchRoutes.baseRoute(route)) {
        FriendMatchRoutes.HOME -> {
            LaunchedEffect(ui.rooms.filters) {
                controller.onIntent(FriendMatchIntent.Rooms(RoomBoardIntent.Load))
            }
            MatchHubContent(
                activeSession = ui.activeSession,
                roomsState = ui.rooms,
                seriesEnabled = ui.overlayOnboarding.config.seriesEnabled,
                overlayPermissionGranted = ui.overlayPermissionGranted,
                overlayEnabled = ui.overlayOnboarding.config.overlayEnabled && !ui.overlayOnboarding.config.killSwitch,
                onRoomsIntent = { controller.onIntent(FriendMatchIntent.Rooms(it)) },
                onJoin = { listingId ->
                    controller.onIntent(
                        FriendMatchIntent.Rooms(RoomBoardIntent.Join(listingId, newIdempotencyKey())),
                    )
                },
                onOpenRooms = {},
                onOpenRequests = { onNavigate(FriendMatchRoutes.REQUESTS) },
                onOpenCreateRoom = { onNavigate(FriendMatchRoutes.CREATE_ROOM) },
                onOpenFriends = { onNavigate(FriendMatchRoutes.FRIENDS) },
                onOpenNotifications = { onNavigate(FriendMatchRoutes.SETTINGS) },
                onOpenHistory = { onNavigate(FriendMatchRoutes.HISTORY) },
                onOpenStats = { onNavigate(FriendMatchRoutes.STATS) },
                onOpenSettings = { onNavigate(FriendMatchRoutes.SETTINGS) },
                onOpenLobby = { sessionId ->
                    onNavigate(sessionId?.let { FriendMatchRoutes.lobby(it) } ?: FriendMatchRoutes.LOBBY_HOME)
                },
            )
        }
        FriendMatchRoutes.ROOMS, FriendMatchRoutes.ROOM_DETAIL -> {
            LaunchedEffect(ui.rooms.filters) {
                controller.onIntent(FriendMatchIntent.Rooms(RoomBoardIntent.Load))
            }
            RoomBoardContent(
                state = ui.rooms,
                seriesEnabled = ui.overlayOnboarding.config.seriesEnabled,
                onIntent = { controller.onIntent(FriendMatchIntent.Rooms(it)) },
                onJoin = { listingId ->
                    controller.onIntent(
                        FriendMatchIntent.Rooms(RoomBoardIntent.Join(listingId, newIdempotencyKey())),
                    )
                },
                onBack = onBack,
                onCreateRoom = { onNavigate(FriendMatchRoutes.CREATE_ROOM) },
                onOpenLobby = {
                    val sessionId = ui.activeSession?.sessionId
                    onNavigate(sessionId?.let { FriendMatchRoutes.lobby(it) } ?: FriendMatchRoutes.LOBBY_HOME)
                },
            )
        }
        FriendMatchRoutes.CREATE_ROOM -> {
            CreateRoomContent(
                state = ui.createRoom,
                seriesEnabled = ui.overlayOnboarding.config.seriesEnabled,
                onIntent = { controller.onIntent(FriendMatchIntent.CreateRoom(it)) },
                onSubmit = {
                    controller.onIntent(
                        FriendMatchIntent.CreateRoom(CreateRoomIntent.Submit(newIdempotencyKey())),
                    )
                },
                onCreated = { onNavigate(FriendMatchRoutes.ROOMS) },
                onBack = onBack,
            )
        }
        FriendMatchRoutes.REQUESTS, FriendMatchRoutes.REQUEST_DETAIL -> {
            LaunchedEffect(ui.requests.filters) {
                controller.onIntent(FriendMatchIntent.Requests(RequestsIntent.Load))
            }
            RequestsContent(
                state = ui.requests,
                currentUserId = ui.currentUserId,
                seriesEnabled = ui.overlayOnboarding.config.seriesEnabled,
                onIntent = { controller.onIntent(FriendMatchIntent.Requests(it)) },
                onCreate = { draft ->
                    controller.onIntent(
                        FriendMatchIntent.Requests(RequestsIntent.Create(newIdempotencyKey(), draft)),
                    )
                },
                onAccept = { requestId ->
                    controller.onIntent(
                        FriendMatchIntent.Requests(RequestsIntent.Accept(requestId, newIdempotencyKey())),
                    )
                },
                onCancel = { requestId ->
                    controller.onIntent(
                        FriendMatchIntent.Requests(RequestsIntent.Cancel(requestId, newIdempotencyKey())),
                    )
                },
                onBack = onBack,
            )
        }
        FriendMatchRoutes.LOBBY_HOME -> {
            val activeSession = ui.activeSession?.takeIf {
                it.status !in setOf(
                    com.arc.app.feature.friendmatch.ui.common.SessionStatusUi.COMPLETED,
                    com.arc.app.feature.friendmatch.ui.common.SessionStatusUi.CANCELED,
                    com.arc.app.feature.friendmatch.ui.common.SessionStatusUi.EXPIRED,
                )
            }
            if (activeSession != null) {
                LaunchedEffect(activeSession.sessionId) {
                    onNavigate(FriendMatchRoutes.lobby(activeSession.sessionId))
                }
            } else {
                FriendMatchLobbyEmptyContent(
                    onBack = onBack,
                    onOpenPlay = { onNavigate(FriendMatchRoutes.HOME) },
                )
            }
        }
        FriendMatchRoutes.LOBBY -> {
            val sessionId = FriendMatchRoutes.sessionIdFrom(route)
            LaunchedEffect(sessionId) {
                controller.onIntent(FriendMatchIntent.Lobby(LobbyIntent.OpenSession(sessionId)))
            }
            val membership = guardSessionMembership(ui.activeSession, ui.currentUserId, route)
            when (membership) {
                is RouteAccess.Allowed -> MatchLobbyContent(
                    state = ui.lobby,
                    overlayPermissionGranted = ui.overlayPermissionGranted,
                    efootballConfigured = ui.overlayOnboarding.config.efootballPackageId.isNotBlank(),
                    onIntent = { controller.onIntent(FriendMatchIntent.Lobby(it)) },
                    onServerIntent = { controller.onIntent(FriendMatchIntent.Lobby(it)) },
                    onOpenOverlayOnboarding = { onNavigate(FriendMatchRoutes.SETTINGS) },
                    onOpenSafety = { target, source ->
                        controller.onIntent(
                            FriendMatchIntent.Safety(
                                SafetyIntent.Open(target, source, ui.lobby.session?.sessionId),
                            ),
                        )
                    },
                    onBack = onBack,
                )
                else -> FriendMatchUnavailableScreen(onBack = onBack)
            }
        }
        FriendMatchRoutes.HISTORY -> {
            LaunchedEffect(Unit) { controller.onIntent(FriendMatchIntent.History(HistoryIntent.Load)) }
            HistoryContent(
                state = ui.history,
                onIntent = { controller.onIntent(FriendMatchIntent.History(it)) },
                onOpenHeadToHead = { opponentId ->
                    onNavigate(FriendMatchRoutes.friendProfile(opponentId))
                },
                onOpenSafety = { target, source ->
                    controller.onIntent(FriendMatchIntent.Safety(SafetyIntent.Open(target, source)))
                },
                onBack = onBack,
                activeSession = ui.activeSession,
                onOpenLobby = { onNavigate(FriendMatchRoutes.lobby(it)) },
                onOpenPlay = { onNavigate(FriendMatchRoutes.HOME) },
            )
        }
        FriendMatchRoutes.STATS -> {
            LaunchedEffect(Unit) { controller.onIntent(FriendMatchIntent.Stats(StatsIntent.Load)) }
            StatsContent(
                state = ui.stats,
                onIntent = { controller.onIntent(FriendMatchIntent.Stats(it)) },
                onBack = onBack,
                onOpenPlay = { onNavigate(FriendMatchRoutes.HOME) },
            )
        }
        FriendMatchRoutes.FRIENDS -> {
            LaunchedEffect(Unit) { controller.onIntent(FriendMatchIntent.Friends(FriendsIntent.Load)) }
            FriendsContent(
                state = ui.friends,
                onIntent = { controller.onIntent(FriendMatchIntent.Friends(it)) },
                onSendRequest = { recipientId ->
                    controller.onIntent(
                        FriendMatchIntent.Friends(FriendsIntent.SendRequest(recipientId, newIdempotencyKey())),
                    )
                },
                onRespondRequest = { requestId, accept ->
                    controller.onIntent(
                        FriendMatchIntent.Friends(FriendsIntent.RespondRequest(requestId, accept, newIdempotencyKey())),
                    )
                },
                onCancelRequest = { requestId ->
                    controller.onIntent(
                        FriendMatchIntent.Friends(FriendsIntent.CancelRequest(requestId, newIdempotencyKey())),
                    )
                },
                onRemoveFriend = { userId ->
                    controller.onIntent(
                        FriendMatchIntent.Friends(FriendsIntent.RemoveFriend(userId, newIdempotencyKey())),
                    )
                },
                onInviteToLobby = { _, _ ->
                    controller.onIntent(FriendMatchIntent.Friends(FriendsIntent.InviteFriendRequested))
                },
                onOpenSafety = { target, source ->
                    controller.onIntent(FriendMatchIntent.Safety(SafetyIntent.Open(target, source)))
                },
                onBack = onBack,
            )
        }
        FriendMatchRoutes.FRIEND_PROFILE -> {
            val opponentId = route.substringAfterLast('/')
            LaunchedEffect(opponentId) {
                controller.onIntent(FriendMatchIntent.OpenHeadToHead(opponentId))
            }
            HeadToHeadContent(state = ui.headToHead, onBack = onBack)
        }
        FriendMatchRoutes.SETTINGS -> {
            LaunchedEffect(Unit) {
                controller.onIntent(
                    FriendMatchIntent.SetPermissions(
                        overlayPermissionProvider(),
                        ui.notificationPermissionGranted,
                    ),
                )
            }
            FriendMatchSettingsContent(
                onboardingState = ui.overlayOnboarding.copy(
                    permissionStatus = if (ui.overlayPermissionGranted) {
                        OverlayPermissionStatus.GRANTED
                    } else {
                        OverlayPermissionStatus.DENIED
                    },
                    activeSession = ui.activeSession != null,
                ),
                onIntent = { intent ->
                    controller.onIntent(
                        FriendMatchIntent.SetPermissions(
                            overlayPermissionProvider(),
                            ui.notificationPermissionGranted,
                        ),
                    )
                    controller.onIntent(FriendMatchIntent.OverlayOnboarding(intent))
                },
                onOpenSettings = overlaySettingsLauncher,
                onOpenStore = overlayStoreLauncher,
                onFallbackContinue = onBack,
                onBack = onBack,
            )
        }
        else -> FriendMatchUnavailableScreen(onBack = onBack)
    }

    // Block/report dialogs are reachable from board, lobby, overlay, and history.
    FmSafetyDialogs(
        state = ui.safety,
        onIntent = { controller.onIntent(FriendMatchIntent.Safety(it)) },
        onSubmitBlock = {
            controller.onIntent(FriendMatchIntent.Safety(SafetyIntent.SubmitBlock(newIdempotencyKey())))
        },
        onSubmitReport = {
            controller.onIntent(FriendMatchIntent.Safety(SafetyIntent.SubmitReport(newIdempotencyKey())))
        },
    )
    }
    }
}
