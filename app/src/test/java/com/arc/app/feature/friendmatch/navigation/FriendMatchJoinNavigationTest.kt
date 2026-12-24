package com.arc.app.feature.friendmatch.navigation

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.arc.app.core.designsystem.ArcTheme
import com.arc.app.feature.friendmatch.ui.common.FriendMatchIntent
import com.arc.app.feature.friendmatch.ui.common.FriendMatchUiController
import com.arc.app.feature.friendmatch.ui.common.FriendMatchUiState
import com.arc.app.feature.friendmatch.ui.common.MatchSessionUi
import com.arc.app.feature.friendmatch.ui.common.PublicPlayerUi
import com.arc.app.feature.friendmatch.ui.common.RoomListingCardUi
import com.arc.app.feature.friendmatch.ui.common.ServerOperation
import com.arc.app.feature.friendmatch.ui.common.ServerPayload
import com.arc.app.feature.friendmatch.ui.common.reduceFriendMatchUi
import com.arc.app.feature.friendmatch.ui.roomboard.RoomBoardIntent
import com.arc.app.feature.friendmatch.ui.roomboard.RoomBoardUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.CopyOnWriteArrayList

/** ARC-47 / ARC-48 — a successful Room Board join enters the created Match Lobby. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FriendMatchJoinNavigationTest {
    @get:Rule
    val compose = createComposeRule()

    private class JoinedRoomController : FriendMatchUiController {
        private val state = MutableStateFlow(
            FriendMatchUiState(
                rooms = RoomBoardUiState(
                    rooms = listOf(
                        RoomListingCardUi(
                            listingId = "listing-1",
                            host = PublicPlayerUi(userId = "host-1", displayName = "KatsinaHost"),
                        ),
                    ),
                ),
            ),
        )
        override val uiState = state.asStateFlow()

        override fun onIntent(intent: FriendMatchIntent) {
            state.value = reduceFriendMatchUi(state.value, intent)
            if (intent is FriendMatchIntent.Rooms && intent.intent is RoomBoardIntent.Join) {
                val session = MatchSessionUi(
                    sessionId = "session-joined",
                    host = PublicPlayerUi(userId = "host-1", displayName = "KatsinaHost"),
                    joiner = PublicPlayerUi(userId = "joiner-1", displayName = "Player"),
                )
                state.value = reduceFriendMatchUi(
                    state.value,
                    FriendMatchIntent.ServerOk(
                        ServerOperation.JOIN_LISTING,
                        ServerPayload.SessionSnapshot(session, attempt = null),
                    ),
                )
            }
        }
    }

    @Test
    fun `successful join routes from Room Board to the created Match Lobby`() {
        val controller = JoinedRoomController()
        // LaunchedEffect invokes navigation on the UI dispatcher while the test polls.
        val routes = CopyOnWriteArrayList<String>()

        compose.setContent {
            ArcTheme {
                FriendMatchRouteScreen(
                    route = FriendMatchRoutes.ROOMS,
                    controller = controller,
                    onNavigate = { routes += it },
                    onBack = {},
                )
            }
        }

        compose.onNodeWithContentDescription("Join KatsinaHost's room").performClick()
        compose.waitUntil(timeoutMillis = 10_000) {
            FriendMatchRoutes.lobby("session-joined") in routes
        }
        assertTrue(routes.contains(FriendMatchRoutes.lobby("session-joined")))
    }
}
