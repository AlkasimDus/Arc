package com.arc.app.feature.tournaments

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.arc.app.core.designsystem.ArcTheme
import com.arc.app.feature.tournaments.domain.TournamentStatus
import com.arc.app.feature.tournaments.domain.bracket.BracketMatchView
import com.arc.app.feature.tournaments.domain.bracket.BracketPlayer
import com.arc.app.feature.tournaments.domain.bracket.BracketRoundView
import com.arc.app.feature.tournaments.domain.bracket.BracketSlotView
import com.arc.app.feature.tournaments.domain.bracket.BracketStatus
import com.arc.app.feature.tournaments.domain.bracket.TournamentBracketView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * SCR-11 UI states (docs/04 row SCR-11): UEFA-style ladder — round columns
 * with headers, seed + crest rows, bye "Advance", pending "TBD",
 * "YOUR NEXT MATCH" highlight, organizer "Report result" dialog flow,
 * champion banner, empty/loading/error states — on the JVM.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TournamentBracketContentTest {

    @get:Rule
    val compose = createComposeRule()

    private val actions = mutableListOf<TournamentBracketAction>()
    private val reported = mutableListOf<String>()
    private val picked = mutableListOf<Pair<String, String>>()

    private fun seated(id: String, name: String, seed: Int, isYou: Boolean = false) =
        BracketSlotView.Seated(BracketPlayer(id, name, seed, isYou))

    /** Round0 (4 matches incl. one bye) → quarter-finals, then a pending final. */
    private fun ladderView(
        tournamentStatus: TournamentStatus = TournamentStatus.STARTED,
        bracketStatus: BracketStatus? = BracketStatus.IN_PROGRESS,
        canReport: Boolean = false,
        yourNextId: String? = null,
        finalWinnerId: String? = null,
        empty: Boolean = false,
    ): TournamentBracketView {
        val round0 = BracketRoundView(
            index =0,
            matches = listOf(
                BracketMatchView(
                    id = "r0m0",
                    roundIndex =0,
                    slotA = seated("u-1", "Alpha",1),
                    slotB = seated("u-2", "Beta",2),
                    winnerId = null,
                ),
                BracketMatchView(
                    id = "r0m1",
                    roundIndex =0,
                    slotA = seated("you-user", "You",3, isYou = true),
                    slotB = seated("u-4", "Delta",4),
                    winnerId = null,
                ),
                BracketMatchView(
                    id = "r0m2",
                    roundIndex =0,
                    slotA = seated("u-5", "Echo",5),
                    slotB = BracketSlotView.Advance,
                    winnerId = null,
                ),
                BracketMatchView(
                    id = "r0m3",
                    roundIndex =0,
                    slotA = seated("u-7", "Foxtrot",6),
                    slotB = seated("u-8", "Golf",7),
                    winnerId = null,
                ),
            ),
        )
        // Pending until played; a finished bracket seats the finalists.
        val finalSlots = if (finalWinnerId != null) {
            seated("u-1", "Alpha",1) to seated("u-2", "Beta",2)
        } else {
            BracketSlotView.Pending to BracketSlotView.Pending
        }
        val final = BracketRoundView(
            index =1,
            matches = listOf(
                BracketMatchView(
                    id = "r1m0",
                    roundIndex =1,
                    slotA = finalSlots.first,
                    slotB = finalSlots.second,
                    winnerId = finalWinnerId,
                ),
            ),
        )
        return TournamentBracketView(
            tournamentId = "t1",
            tournamentName = "Friday Knockout",
            tournamentStatus = tournamentStatus,
            bracketStatus = bracketStatus,
            rounds = if (empty) emptyList() else listOf(round0, final),
            canReport = canReport,
            yourNextMatchId = yourNextId,
        )
    }

    private fun setContent(
        state: TournamentBracketState,
    ) {
        compose.setContent {
            ArcTheme {
                TournamentBracketContent(
                    state = state,
                    onAction = { actions += it },
                    onReport = { reported += it },
                    onPick = { matchId, winnerId -> picked += matchId to winnerId },
                    onBack = { },
                )
            }
        }
    }

    private fun state(
        isLoading: Boolean = false,
        error: Boolean = false,
        view: TournamentBracketView? = null,
        dialogMatchId: String? = null,
    ) = TournamentBracketState(
        isLoading = isLoading,
        error = error,
        view = view,
        dialogMatchId = dialogMatchId,
    )

    @Test
    fun emptyStateSaysWhenTheBracketGenerates() {
        setContent(
            state(
                view = ladderView(
                    tournamentStatus = TournamentStatus.OPEN,
                    bracketStatus = null,
                    empty = true,
                ),
            ),
        )
        compose.onNodeWithText("Bracket not drawn yet").assertExists()
        compose.onNodeWithText(
            "The bracket generates when the organizer starts the tournament.",
        ).assertExists()
        compose.onNodeWithText("Open").assertExists() // status chip
        compose.onNodeWithText("Quarter-finals").assertDoesNotExist()
    }

    @Test
    fun cancelledStateSaysTheBracketNeverRan() {
        setContent(
            state(
                view = ladderView(
                    tournamentStatus = TournamentStatus.CANCELLED,
                    bracketStatus = null,
                    empty = true,
                ),
            ),
        )
        compose.onNodeWithText("Tournament cancelled").assertExists()
        compose.onNodeWithText(
            "This tournament was cancelled, so the bracket never ran.",
        ).assertExists()
    }

    @Test
    fun loadingStateShowsTheDrawingMessage() {
        setContent(state(isLoading = true))
        compose.onNodeWithText("Drawing the bracket…").assertExists()
    }

    @Test
    fun errorStateOffersRetry() {
        setContent(state(error = true))
        compose.onNodeWithText("Couldn’t load the bracket.").assertExists()
        compose.onNodeWithText("Try again").performClick()
        assertTrue(actions.contains(TournamentBracketAction.Retry))
    }

    @Test
    fun ladderRendersRoundHeadersSeedsByesAndPendingSlots() {
        setContent(state(view = ladderView(yourNextId = "r0m1")))
        // Round headers from match counts:4 → Quarter-finals,1 → Final.
        compose.onNodeWithText("Quarter-finals").assertExists()
        compose.onNodeWithText("Final").assertExists()
        // Players + crest codes (first three letters, uppercased).
        compose.onNodeWithText("Alpha").assertExists()
        compose.onNodeWithText("ALP").assertExists()
        // Bye renders as "Advance"; unpaired final slots as "TBD" (both sides).
        compose.onNodeWithText("Advance").assertExists()
        assertEquals(2, compose.onAllNodesWithText("TBD").fetchSemanticsNodes().size)
        // Your next match is auto-highlighted.
        compose.onNodeWithText("YOUR NEXT MATCH").assertExists()
        // Non-organizer sees no report affordance.
        compose.onNodeWithText("Report result").assertDoesNotExist()
    }

    @Test
    fun organizerReportFlowOpensDialogAndPicksWinner() {
        setContent(state(view = ladderView(canReport = true), dialogMatchId = "r0m0"))

        // Dialog is open with the two seated players.
        compose.onNodeWithText("Pick the winner of this match").assertExists()
        compose.onNode(
            hasText("Alpha") and hasAnyAncestor(hasTestTag("report_dialog")),
        ).performClick()

        assertEquals(listOf("r0m0" to "u-1"), picked)
    }

    @Test
    fun reportStripOpensTheDialogThroughTheViewModelCallback() {
        setContent(state(view = ladderView(canReport = true)))
        // Four reportable cards — the first strip is the round0 opener.
        compose.onAllNodesWithText("Report result")[0].performScrollTo().performClick()
        assertEquals(listOf("r0m0"), reported)
    }

    @Test
    fun finishedLadderShowsChampionAndNoReportActions() {
        setContent(
            state(
                view = ladderView(
                    tournamentStatus = TournamentStatus.FINISHED,
                    bracketStatus = BracketStatus.FINISHED,
                    finalWinnerId = "u-1",
                ),
            ),
        )
        compose.onNodeWithText("CHAMPION").assertExists()
        compose.onNodeWithText("Report result").assertDoesNotExist()
        compose.onNodeWithText("YOUR NEXT MATCH").assertDoesNotExist()
    }
}
