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
import androidx.compose.ui.test.performClick
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction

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
    fun `full and expired join errors remove the attempted stale card and announce exact copy`() {
        val loaded = reduceRoomBoard(
            RoomBoardUiState(),
            RoomBoardIntent.RoomsLoaded(PageUi(listOf(room("a"), room("b"))), append = false),
        )
        val joining = reduceRoomBoard(loaded, RoomBoardIntent.Join("a", "key-1"))
        val full = reduceRoomBoard(
            joining,
            RoomBoardIntent.JoinFailed(
                FriendMatchFailure.Rpc(
                    FriendMatchRpcError(FriendMatchErrorCode.ROOM_FULL, "server detail", retryable = false),
                ),
            ),
        )
        assertEquals(listOf("b"), full.rooms.map { it.listingId })
        assertEquals("Someone just took the last slot. Check other open rooms.", full.announcement)
        assertTrue(full.staleNotice)

        val expiredJoining = reduceRoomBoard(loaded, RoomBoardIntent.Join("a", "key-2"))
        val expired = reduceRoomBoard(
            expiredJoining,
            RoomBoardIntent.JoinFailed(
                FriendMatchFailure.Rpc(
                    FriendMatchRpcError(FriendMatchErrorCode.ROOM_EXPIRED, "server detail", retryable = false),
                ),
            ),
        )
        assertEquals(listOf("b"), expired.rooms.map { it.listingId })
        assertEquals("This room closed. The host may have started or left.", expired.announcement)
    }

    @Test
    fun `successful join exposes a one shot session id for lobby navigation`() {
        val starting = reduceRoomBoard(
            RoomBoardUiState(rooms = listOf(room("a"))),
            RoomBoardIntent.Join("a", "join-key"),
        )
        val joined = reduceRoomBoard(starting, RoomBoardIntent.JoinSucceeded("session-1"))
        assertEquals("session-1", joined.joinedSessionId)
        assertEquals(null, joined.joiningListingId)
        assertEquals(null, joined.joinIdempotencyKey)
        assertFalse(joined.isLoading)
        assertFalse(joined.isRefreshing)
        assertEquals(emptyList<RoomListingCardUi>(), joined.rooms)
        assertEquals(null, reduceRoomBoard(joined, RoomBoardIntent.ConsumeJoinSuccess).joinedSessionId)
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
        compose.onNodeWithText("BO5").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil { intents.any { it is RoomBoardIntent.SetFormat && it.format == SeriesFormatUi.BO5 } }
        compose.onNodeWithText("KatsinaHost").assertExists()
        compose.onNodeWithText("EFOOTBALL_ANDROID · BO3 · DREAM_TEAM").assertExists()
        compose.onNodeWithText("Time left (estimate): 13:30").assertExists()
        compose.onNodeWithContentDescription("Join KatsinaHost's room").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil { joined == listOf("listing-1") }
        // Room board DTO has no room_code/room_password fields at all.
        compose.onNodeWithText("room_code").assertDoesNotExist()
        compose.onNodeWithText("room_password").assertDoesNotExist()
    }

    @Test
    fun `already in session presents Go to lobby and Stay actions`() {
        var openedLobby = false
        compose.setContent {
            ArcTheme {
                RoomBoardContent(
                    state = RoomBoardUiState(
                        inlineFailure = FriendMatchFailure.Rpc(
                            FriendMatchRpcError(
                                FriendMatchErrorCode.ALREADY_IN_SESSION,
                                "server detail",
                                retryable = false,
                            ),
                        ),
                    ),
                    seriesEnabled = true,
                    onIntent = {},
                    onJoin = {},
                    onBack = {},
                    onCreateRoom = {},
                    onOpenLobby = { openedLobby = true },
                )
            }
        }

        compose.onNodeWithText("You're already in a lobby. Leave it to join another.").assertExists()
        compose.onNodeWithText("Stay").assertExists()
        compose.onNodeWithText("Go to lobby").performClick()
        assertTrue(openedLobby)
    }

    @Test
    fun `blocked join shows only the generic unavailable copy`() {
        val intents = mutableListOf<RoomBoardIntent>()
        compose.setContent {
            ArcTheme {
                RoomBoardContent(
                    state = RoomBoardUiState(
                        inlineFailure = FriendMatchFailure.Rpc(
                            FriendMatchRpcError(FriendMatchErrorCode.BLOCKED, "server detail", retryable = false),
                        ),
                    ),
                    seriesEnabled = true,
                    onIntent = { intents += it },
                    onJoin = {},
                    onBack = {},
                    onCreateRoom = {},
                )
            }
        }

        compose.onNodeWithText("This room isn't available.").assertExists()
        compose.onNodeWithText("OK").performClick()
        assertTrue(intents.contains(RoomBoardIntent.ClearJoinFailure))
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
        compose.onNodeWithText("Create room").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(true, created)
    }
}
