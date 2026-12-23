package com.arc.app.feature.friendmatch.ui.roomboard

import com.arc.app.core.designsystem.ArcTheme
import com.arc.app.feature.friendmatch.ui.common.FriendMatchErrorCode
import com.arc.app.feature.friendmatch.ui.common.FriendMatchFailure
import com.arc.app.feature.friendmatch.ui.common.FriendMatchRpcError
import com.arc.app.feature.friendmatch.ui.common.MatchRulesUi
import com.arc.app.feature.friendmatch.ui.common.PageUi
import com.arc.app.feature.friendmatch.ui.common.PublicPlayerUi
import com.arc.app.feature.friendmatch.ui.common.RoomListingCardUi
import com.arc.app.feature.friendmatch.ui.common.SeriesFormatUi
import com.arc.app.feature.friendmatch.ui.common.TeamTypeUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.fetchSemanticsNode
import androidx.compose.ui.test.performClick

/** ARC-25 — Single/Bo3/Bo5 filters, TTL, join states, secret-free cards. */
class RoomBoardReducerTest {

    private fun room(id: String, format: SeriesFormatUi = SeriesFormatUi.BO3) = RoomListingCardUi(
        listingId = id,
        host = PublicPlayerUi(userId = "host-$id", displayName = "KatsinaHost"),
        seriesFormat = format,
        teamType = TeamTypeUi.DREAM_TEAM,
        rules = MatchRulesUi(10, false, false, 5),
        region = "africa-west",
        language = "en",
        expiresAt = "2026-12-19T12:15:00Z",
        ttlSeconds = 900,
    )

    @Test
    fun `filters reset pagination and request fresh server page`() {
        val loaded = reduceRoomBoard(
            RoomBoardUiState(nextCursor = "cursor-2"),
            RoomBoardIntent.RoomsLoaded(PageUi(listOf(room("a")), "cursor-2"), append = false),
        )
        val filtered = reduceRoomBoard(loaded, RoomBoardIntent.SetFormat(SeriesFormatUi.BO5))
        assertEquals(SeriesFormatUi.BO5, filtered.filters.seriesFormat)
        assertTrue(filtered.isLoading)
        assertEquals(null, filtered.nextCursor)
        assertTrue(filtered.rooms.isEmpty())
    }

    @Test
    fun `join is idempotent keyed and server failures refresh from board`() {
        val starting = reduceRoomBoard(
            RoomBoardUiState(),
            RoomBoardIntent.RoomsLoaded(PageUi(listOf(room("a"))), append = false),
        )
        val joining = reduceRoomBoard(starting, RoomBoardIntent.Join("a", "key-1"))
        assertEquals("a", joining.joiningListingId)
        assertEquals("key-1", joining.joinIdempotencyKey)
        assertEquals(joining, reduceRoomBoard(joining, RoomBoardIntent.Join("a", "key-2")))
        val failed = reduceRoomBoard(
            joining,
            RoomBoardIntent.JoinFailed(
                FriendMatchFailure.Rpc(FriendMatchRpcError(FriendMatchErrorCode.ROOM_FULL, "full", false)),
            ),
        )
        assertEquals(null, failed.joiningListingId)
        assertTrue(failed.staleNotice)
    }

    @Test
    fun `realtime snapshot replaces cards without client-side expiry authority`() {
        val state = reduceRoomBoard(RoomBoardUiState(), RoomBoardIntent.RealtimeRooms(listOf(room("b")), stale = false))
        assertEquals(listOf("b"), state.rooms.map { it.listingId })
        assertEquals("Room board updated", state.announcement)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RoomBoardContentTest {

    @get:Rule
    val compose = createComposeRule()

    private val room = RoomListingCardUi(
        listingId = "listing-1",
        host = PublicPlayerUi(userId = "host-1", displayName = "KatsinaHost"),
        seriesFormat = SeriesFormatUi.BO3,
        teamType = TeamTypeUi.DREAM_TEAM,
        rules = MatchRulesUi(),
        region = "africa-west",
        language = "en",
        expiresAt = "2026-12-19T12:15:00Z",
        ttlSeconds = 900,
    )

    @Test
    fun `shows format filters rules TTL and join CTA`() {
        val intents = mutableListOf<RoomBoardIntent>()
        val joined = mutableListOf<String>()
        compose.setContent {
            ArcTheme {
                RoomBoardContent(
                    state = RoomBoardUiState(rooms = listOf(room)),
                    seriesEnabled = true,
                    nowMillis = 1_797_681_690_000L,
                    onIntent = { intents += it },
                    onJoin = { joined += it },
                    onBack = {},
                    onCreateRoom = {},
                )
            }
        }
        compose.onNodeWithText("BO3").assertExists()
        compose.onNodeWithText("BO5").performClick()
        compose.waitUntil { intents.any { it is RoomBoardIntent.SetFormat && it.format == SeriesFormatUi.BO5 } }
        compose.onNodeWithText("KatsinaHost").assertExists()
        compose.onNodeWithText("EFOOTBALL_ANDROID · BO3 · DREAM_TEAM").assertExists()
        compose.onNodeWithText("Time left (estimate): 13:30").assertExists()
        compose.onNodeWithContentDescription("Join KatsinaHost's room").performClick()
        compose.waitUntil { joined == listOf("listing-1") }
        // Room board DTO has no room_code/room_password fields at all.
        compose.onNodeWithText("room_code").assertDoesNotExist()
        compose.onNodeWithText("room_password").assertDoesNotExist()
    }

    @Test
    fun `empty state offers Create room CTA`() {
        var created = false
        compose.setContent {
            ArcTheme {
                RoomBoardContent(
                    state = RoomBoardUiState(),
                    seriesEnabled = false,
                    onIntent = {},
                    onJoin = {},
                    onBack = {},
                    onCreateRoom = { created = true },
                )
            }
        }
        compose.onNodeWithText("No open rooms").assertExists()
        val info = compose.onNodeWithText("Create room").fetchSemanticsNode().config
        println("FM_DEBUG created_before=$created node=$info")
        compose.onNodeWithText("Create room").performClick()
        println("FM_DEBUG created=$created")
        compose.waitUntil { created }
    }
}
