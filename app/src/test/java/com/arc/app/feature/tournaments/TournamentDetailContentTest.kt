package com.arc.app.feature.tournaments

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.arc.app.core.designsystem.ArcTheme
import com.arc.app.core.domain.AppError
import com.arc.app.feature.tournaments.domain.TournamentDetail
import com.arc.app.feature.tournaments.domain.TournamentParticipant
import com.arc.app.feature.tournaments.domain.TournamentStatus
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * SCR-10 UI states (docs/04 §C row SCR-10): header + countdown + meta +
 * participants grid, per-phase action bars (Open/Started/Finished/Cancelled),
 * cancel-confirm dialog, loading skeleton, retryable error — on the JVM.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TournamentDetailContentTest {

    @get:Rule
    val compose = createComposeRule()

    private val captured = mutableListOf<TournamentDetailIntent>()

    private fun detail(
        status: TournamentStatus = TournamentStatus.OPEN,
        youJoined: Boolean = false,
        isCreator: Boolean = false,
        youPaired: Boolean = false,
        maxParticipants: Int =16,
        count: Int =12,
        name: String = "Kano Weekend Cup",
    ): TournamentDetail {
        val participants = buildList {
            repeat(count) { i ->
                add(TournamentParticipant("u$i", "Player $i",1_700_000_000_000L + i))
            }
            if (youJoined) {
                add(TournamentParticipant("you-user", "You",1_700_000_999_000L, isYou = true))
            }
        }
        return TournamentDetail(
            id = "t1",
            name = name,
            description = "Weekly community cup.",
            rulesText = "Single elimination. Walkover after10 minutes.",
            format = "single_elimination",
            startsAtMillis = System.currentTimeMillis() +3 *86_400_000L,
            status = status,
            maxParticipants = maxParticipants,
            participants = participants,
            isCreator = isCreator,
            youPaired = youPaired,
        )
    }

    private fun state(
        isLoading: Boolean = false,
        error: AppError? = null,
        detail: TournamentDetail? = null,
        confirmCancel: Boolean = false,
    ) = TournamentDetailUiState(
        isLoading = isLoading,
        error = error,
        detail = detail,
        confirmCancel = confirmCancel,
        tournamentId = "t1",
    )

    private fun setContent(s: TournamentDetailUiState) {
        compose.setContent {
            ArcTheme {
                TournamentDetailContent(
                    state = s,
                    onIntent = { captured += it },
                    onBack = { },
                )
            }
        }
    }

    @Test
    fun openStateShowsHeaderCountdownMetaParticipantsAndJoin() {
        setContent(state(detail = detail()))
        compose.onNodeWithText("Kano Weekend Cup").assertExists()
        compose.onNodeWithText("Open").assertExists() // status chip
        compose.onNodeWithText("Starts in", substring = true).assertExists() // countdown
        compose.onNodeWithText("Single elimination").assertExists()
        compose.onNodeWithText("Rules").assertExists()
        compose.onNodeWithText("Participants (12/16)").assertExists()
        compose.onNodeWithText("Player 0").assertExists()
        // Body button sits below the fold on the default Robolectric screen.
        compose.onNodeWithText("View bracket").performScrollTo().performClick()
        assertTrue(captured.contains(TournamentDetailIntent.ViewBracket))
        compose.onNodeWithText("Join").performClick()
        assertTrue(captured.contains(TournamentDetailIntent.Join))
    }

    @Test
    fun fullTournamentDisablesJoinAndExplainsWhy() {
        setContent(state(detail = detail(maxParticipants =12, count =12)))
        compose.onNodeWithText("Tournament full").assertExists()
        compose.onNodeWithText("Join").assertIsNotEnabled()
    }

    @Test
    fun joinedStateShowsLeaveInsteadOfJoin() {
        setContent(state(detail = detail(youJoined = true)))
        compose.onNodeWithText("Leave").performClick()
        assertTrue(captured.contains(TournamentDetailIntent.Leave))
        compose.onNodeWithText("Join").assertDoesNotExist()
    }

    @Test
    fun organizerStateShowsStartAndCancelActions() {
        setContent(state(detail = detail(isCreator = true)))
        compose.onNodeWithText("Start").performClick()
        assertTrue(captured.contains(TournamentDetailIntent.Start))
        compose.onNodeWithText("Cancel").performClick()
        assertTrue(captured.contains(TournamentDetailIntent.RequestCancel))
        compose.onNodeWithText("Join").assertDoesNotExist()
    }

    @Test
    fun cancelConfirmDialogEmitsConfirmAndDismiss() {
        setContent(state(detail = detail(isCreator = true), confirmCancel = true))
        compose.onNodeWithText("Cancel tournament?").assertExists()
        compose.onNodeWithText("Keep it").performClick()
        assertTrue(captured.contains(TournamentDetailIntent.DismissCancel))
        compose.onNodeWithText("Cancel tournament").performClick()
        assertTrue(captured.contains(TournamentDetailIntent.ConfirmCancel))
    }

    @Test
    fun startedPairedStateOffersReportResult() {
        setContent(state(detail = detail(status = TournamentStatus.STARTED, youJoined = true, youPaired = true)))
        compose.onNodeWithText("Under way").assertExists()
        compose.onNodeWithText("Report result").performClick()
        assertTrue(captured.contains(TournamentDetailIntent.ReportResult))
        compose.onNodeWithText("Join").assertDoesNotExist()
        compose.onNodeWithText("View bracket").assertExists()
    }

    @Test
    fun finishedStateShowsHistoryWithoutActions() {
        setContent(state(detail = detail(status = TournamentStatus.FINISHED, youJoined = true)))
        compose.onNodeWithText("Finished").assertExists()
        compose.onNodeWithText("View bracket").assertExists()
        compose.onNodeWithText("Join").assertDoesNotExist()
        compose.onNodeWithText("Leave").assertDoesNotExist()
        compose.onNodeWithText("Report result").assertDoesNotExist()
        compose.onNodeWithText("Start").assertDoesNotExist()
    }

    @Test
    fun cancelledStateShowsDistinctPhaseWithoutActions() {
        setContent(state(detail = detail(status = TournamentStatus.CANCELLED, youJoined = true)))
        compose.onNodeWithText("Cancelled").assertExists()
        compose.onNodeWithText("Join").assertDoesNotExist()
        compose.onNodeWithText("Report result").assertDoesNotExist()
        // Cancelled rows hide the countdown line entirely.
        compose.onNodeWithText("Starts in", substring = true).assertDoesNotExist()
    }

    @Test
    fun loadingShowsSkeletonInsteadOfContent() {
        setContent(state(isLoading = true))
        compose.onNodeWithText("Kano Weekend Cup").assertDoesNotExist()
        compose.onNodeWithText("Join").assertDoesNotExist()
    }

    @Test
    fun errorStateShowsMessageAndRetry() {
        setContent(state(error = AppError.Network))
        compose.onNodeWithText("Couldn't reach Arc. Check your connection.").assertExists()
        compose.onNodeWithText("Retry").performClick()
        assertTrue(captured.contains(TournamentDetailIntent.Retry))
    }
}
