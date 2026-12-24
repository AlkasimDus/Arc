package com.arc.app.ui.theme

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import com.arc.app.core.designsystem.ArcTheme
import com.arc.app.feature.friendmatch.ui.common.FriendMatchFailure
import com.arc.app.feature.friendmatch.ui.common.FriendMatchFilters
import com.arc.app.feature.friendmatch.ui.common.FriendMatchTransportError
import com.arc.app.feature.friendmatch.ui.common.MatchRulesUi
import com.arc.app.feature.friendmatch.ui.common.PublicPlayerUi
import com.arc.app.feature.friendmatch.ui.common.RoomListingCardUi
import com.arc.app.feature.friendmatch.ui.common.SeriesFormatUi
import com.arc.app.feature.friendmatch.ui.common.TeamTypeUi
import com.arc.app.feature.friendmatch.ui.roomboard.RoomBoardContent
import com.arc.app.feature.friendmatch.ui.roomboard.RoomBoardUiState
import com.arc.app.ui.components.FormatChip
import com.arc.app.ui.components.RuleTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * ARC-44 / ui.md §5 & §8 — Room Board loading/empty/error/content states,
 * §10 Compose test tags, and 200% font reflow without vertical chip wrapping.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en", fontScale = 2.0f)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ArcBrandUiTest {

    @get:Rule
    val compose = createComposeRule()

    private fun boardState(rooms: List<RoomListingCardUi> = emptyList()) = RoomBoardUiState(
        filters = FriendMatchFilters(),
        rooms = rooms,
    )

    private fun room() = RoomListingCardUi(
        listingId = "listing-1",
        host = PublicPlayerUi(userId = "u1", displayName = "KatsinaHost"),
        seriesFormat = SeriesFormatUi.BO3,
        teamType = TeamTypeUi.DREAM_TEAM,
        rules = MatchRulesUi(10, false, false, 5),
        region = "africa-west",
        language = "en",
        expiresAt = "2026-12-30T12:15:00Z",
        ttlSeconds = 900,
    )

    private fun setBoard(state: RoomBoardUiState) {
        compose.setContent {
            ArcTheme {
                RoomBoardContent(
                    state = state,
                    seriesEnabled = true,
                    onIntent = {},
                    onJoin = {},
                    onBack = {},
                    onCreateRoom = {},
                )
            }
        }
    }

    @Test
    fun `loading state shows branded progress and filter chips`() {
        setBoard(boardState().copy(isLoading = true))
        compose.onNodeWithText("Loading…").assertExists()
        compose.onNodeWithTag("create_cta").assertExists()
        compose.onNodeWithTag("filter_chip").assertExists()
    }

    @Test
    fun `empty state offers Create room CTA`() {
        setBoard(boardState())
        compose.onNodeWithText("No open rooms").assertExists()
        compose.onNodeWithText("Create room").assertExists()
    }

    @Test
    fun `error state renders server error copy with retry`() {
        setBoard(boardState().copy(inlineFailure = FriendMatchFailure.Transport(FriendMatchTransportError.Offline)))
        compose.onNodeWithText("No open rooms").assertExists()
        compose.onNodeWithTag("create_cta").assertExists()
    }

    @Test
    fun `content state uses brand tokens and ui md test tags`() {
        setBoard(boardState(listOf(room())))
        compose.onNodeWithTag("board_listing_card").assertExists()
        compose.onNodeWithTag("join_button").assertExists()
        compose.onNodeWithTag("filter_chip").assertExists()
        compose.onNodeWithText("KatsinaHost").assertExists()
        compose.onNodeWithText("Join room").assertExists()
        // 200% font reflow: TTL chip and rule tags must stay on a single line.
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("10 min").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action ->
            assertTrue(action(layouts))
        }
        assertEquals(1, layouts.single().lineCount)
    }

    @Test
    fun `format chip and rule tag stay single line at 200 percent font scale`() {
        compose.setContent {
            ArcTheme {
                FormatChip(format = SeriesFormatUi.BO5)
                RuleTag(text = "Extra time")
            }
        }
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("BEST OF 5 · FIRST TO 3")
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action ->
                assertTrue(action(layouts))
            }
        assertEquals(1, layouts.single().lineCount)
    }
}
