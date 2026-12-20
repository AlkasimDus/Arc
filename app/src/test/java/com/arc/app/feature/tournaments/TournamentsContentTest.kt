package com.arc.app.feature.tournaments

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.arc.app.core.designsystem.ArcTheme
import com.arc.app.core.domain.AppError
import com.arc.app.feature.tournaments.domain.TournamentCard
import com.arc.app.feature.tournaments.domain.TournamentFilter
import com.arc.app.feature.tournaments.domain.TournamentStatus
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * SCR-08/09 UI states (docs/04 §C): tabs + featured Champion League banner
 * (SCR-09 superseded the Create FAB — creation is admin-only), card content,
 * per-tab distinct empties with CTA, skeleton loading, retryable error —
 * on the JVM, no device.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TournamentsContentTest {

    @get:Rule
    val compose = createComposeRule()

    private val captured = mutableListOf<TournamentListIntent>()

    private fun state(
        filter: TournamentFilter = TournamentFilter.OPEN,
        isLoading: Boolean = false,
        tournaments: List<TournamentCard> = emptyList(),
        error: AppError? = null,
    ) = TournamentListUiState(
        isLoading = isLoading,
        tournaments = tournaments,
        activeFilter = filter,
        error = error,
    )

    private fun startedCard() = TournamentCard(
        id = "t1",
        name = "Kano Cup",
        format = "single_elimination",
        participantCount = 12,
        maxParticipants = 16,
        startsAtMillis = 1_767_000_000_000L,
        status = TournamentStatus.STARTED,
    )

    private fun setContent(s: TournamentListUiState) {
        compose.setContent {
            ArcTheme {
                TournamentsContent(state = s, onIntent = { captured += it })
            }
        }
    }

    @Test
    fun rendersTabsTitleAndChampionLeagueBanner() {
        setContent(state())
        compose.onNodeWithText("Tournaments").assertExists()
        compose.onNodeWithText("Open").assertExists()
        compose.onNodeWithText("Mine").assertExists()
        // SCR-09: featured entry replaces the Create FAB entirely.
        compose.onNodeWithText("Champion League").assertExists()
        compose.onNodeWithText("Create").assertDoesNotExist()
    }

    @Test
    fun cardShowsNameCountsFormatAndStatusChip() {
        setContent(state(tournaments = listOf(startedCard())))
        compose.onNodeWithText("Kano Cup").assertExists()
        compose.onNodeWithText("12/16").assertExists()
        compose.onNodeWithText("Single elimination").assertExists()
        compose.onNodeWithText("Started").assertExists() // status chip (unique text)
    }

    @Test
    fun openEmptyStateHasDistinctCopyAndCta() {
        setContent(state(filter = TournamentFilter.OPEN))
        compose.onNodeWithText("No open tournaments").assertExists()
        compose.onNodeWithText("Join the Champion League").assertExists()
        compose.onNodeWithText("Nothing here yet").assertDoesNotExist()
    }

    @Test
    fun mineEmptyStateDiffersFromOpen() {
        setContent(state(filter = TournamentFilter.MINE))
        compose.onNodeWithText("Nothing here yet").assertExists()
        compose.onNodeWithText("No open tournaments").assertDoesNotExist()
    }

    @Test
    fun loadingShowsSkeletonsInsteadOfEmptyState() {
        setContent(state(isLoading = true))
        assertTrue(
            "empty state must not show while loading",
            compose.onAllNodesWithText("No open tournaments").fetchSemanticsNodes().isEmpty(),
        )
        compose.onNodeWithText("Champion League").assertExists() // entry stays available
    }

    @Test
    fun errorStateShowsMessageAndRetry() {
        setContent(state(error = AppError.Network))
        compose.onNodeWithText("Couldn't reach Arc. Check your connection.").assertExists()
        compose.onNodeWithText("Retry").performClick()
        assertTrue(captured.contains(TournamentListIntent.Retry))
    }

    @Test
    fun bannerEmitsOpenChampionLeagueIntent() {
        setContent(state())
        compose.onNodeWithText("Champion League").performClick()
        assertTrue(captured.contains(TournamentListIntent.OpenChampionLeague))
    }

    @Test
    fun emptyCtaOpensChampionLeague() {
        setContent(state(filter = TournamentFilter.OPEN))
        compose.onNodeWithText("Join the Champion League").performClick()
        assertTrue(captured.contains(TournamentListIntent.OpenChampionLeague))
    }

    @Test
    fun switchingTabEmitsSwitchIntent() {
        setContent(state(filter = TournamentFilter.OPEN))
        compose.onNodeWithText("Mine").performClick()
        assertTrue(captured.contains(TournamentListIntent.SwitchTab(TournamentFilter.MINE)))
    }
}
