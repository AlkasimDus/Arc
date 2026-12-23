package com.arc.app.feature.friendmatch.ui.friends

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.arc.app.core.designsystem.ArcTheme
import com.arc.app.feature.friendmatch.ui.common.FriendCardUi
import com.arc.app.feature.friendmatch.ui.common.FriendRequestCardUi
import com.arc.app.feature.friendmatch.ui.common.FriendRequestStatusUi
import com.arc.app.feature.friendmatch.ui.common.PageUi
import com.arc.app.feature.friendmatch.ui.common.PublicPlayerUi
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** ARC-30 — friend lifecycle and caller-scoped request visibility. */
class FriendsReducerTest {

    @Test
    fun `requests are separated by recipient and sender for current user`() {
        val incoming = FriendRequestCardUi(
            requestId = "r1",
            sender = PublicPlayerUi(userId = "other-1", displayName = "Ali"),
            recipient = PublicPlayerUi(userId = "me", displayName = "Me"),
            status = FriendRequestStatusUi.PENDING,
        )
        val outgoing = FriendRequestCardUi(
            requestId = "r2",
            sender = PublicPlayerUi(userId = "me", displayName = "Me"),
            recipient = PublicPlayerUi(userId = "other-2", displayName = "Bala"),
            status = FriendRequestStatusUi.PENDING,
        )
        val state = reduceFriends(
            FriendsUiState(currentUserId = "me"),
            FriendsIntent.Loaded(
                PageUi(listOf(FriendCardUi(user = PublicPlayerUi(userId = "friend-1", displayName = "Musa")))),
                PageUi(listOf(incoming, outgoing)),
                append = false,
            ),
        )
        assertEquals(listOf("r1"), state.incoming.map { it.requestId })
        assertEquals(listOf("r2"), state.outgoing.map { it.requestId })
        assertEquals(listOf("friend-1"), state.friends.map { it.user.userId })
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FriendsContentTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `friend row exposes lobby invite and safety actions`() {
        val invited = mutableListOf<Pair<String, String>>()
        compose.setContent {
            ArcTheme {
                FriendsContent(
                    state = FriendsUiState(
                        friends = listOf(
                            FriendCardUi(user = PublicPlayerUi(userId = "friend-1", displayName = "Musa")),
                        ),
                    ),
                    onIntent = {},
                    onSendRequest = {},
                    onRespondRequest = { _, _ -> },
                    onCancelRequest = {},
                    onRemoveFriend = {},
                    onInviteToLobby = { id, name -> invited += id to name },
                    onOpenSafety = { _, _ -> },
                    onBack = {},
                )
            }
        }
        compose.onNodeWithText("Musa").assertExists()
        compose.onNodeWithText("Invite to lobby").performClick()
        assertEquals(listOf("friend-1" to "Musa"), invited)
        compose.onNodeWithText("Report / Block").assertExists()
    }

    @Test
    fun `send friend request emits trimmed recipient id`() {
        val sent = mutableListOf<String>()
        compose.setContent {
            ArcTheme {
                FriendsContent(
                    state = FriendsUiState(),
                    onIntent = {},
                    onSendRequest = { sent += it },
                    onRespondRequest = { _, _ -> },
                    onCancelRequest = {},
                    onRemoveFriend = {},
                    onInviteToLobby = { _, _ -> },
                    onOpenSafety = { _, _ -> },
                    onBack = {},
                )
            }
        }
        compose.onNodeWithContentDescription("Player ID to add").performTextInput("  user-1  ")
        compose.onNodeWithText("Send friend request").performClick()
        assertEquals(listOf("user-1"), sent)
    }
}
