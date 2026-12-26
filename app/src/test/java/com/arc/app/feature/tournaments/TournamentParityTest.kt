package com.arc.app.feature.tournaments

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import com.arc.app.core.domain.AppResult
import com.arc.app.feature.tournaments.data.MockTournamentRepository
import com.arc.app.feature.tournaments.data.TournamentSeeds
import com.arc.app.feature.tournaments.domain.CountdownFormat
import com.arc.app.feature.tournaments.domain.Participant
import com.arc.app.feature.tournaments.domain.Tab
import com.arc.app.feature.tournaments.domain.Tournament
import com.arc.app.feature.tournaments.domain.TournamentFormat
import com.arc.app.feature.tournaments.domain.TournamentResult
import com.arc.app.feature.tournaments.domain.TournamentStatus
import com.arc.app.feature.tournaments.domain.TournamentTab
import com.arc.app.feature.tournaments.domain.defaultTab
import com.arc.app.feature.tournaments.domain.tabsFor
import com.arc.app.feature.tournaments.ui.S1Screen
import com.arc.app.feature.tournaments.ui.S1State
import com.arc.app.feature.tournaments.ui.S2Screen
import com.arc.app.feature.tournaments.ui.S2State
import com.arc.app.feature.tournaments.ui.S4Screen
import com.arc.app.feature.tournaments.ui.S4State
import com.arc.app.feature.tournaments.ui.Samples
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * ARC-75 (T-QA) — UI/seed parity for the routed tournaments surfaces
 * (ArcAppShell -> S1Host/S2Host/S4Host). Expected values are read from the
 * ACTUAL seeded data (feature/tournaments/data: MockTournamentRepository as
 * projected by TournamentSeeds), never from Samples fallback data, so these
 * tests fail if the UI stops rendering the real seed faithfully.
 *
 * CRITICAL invariant: every seeded tournament is SINGLE_ELIM, whose tab set
 * is [BRACKET, FIXTURES]. A single-elimination detail screen must therefore
 * NEVER render a "Table" (or "Standings") tab. The league positive controls
 * (Samples t-league detail + the seeded Champion League season) prove the
 * assertions can detect a table/standings tab when one legitimately exists.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TournamentParityTest {

    @get:Rule
    val compose = createComposeRule()

    private val seeds = TournamentSeeds()
    private val mock = MockTournamentRepository()

    // Seed ids verbatim from MockTournamentRepository / TournamentSeeds.known.
    private val seededIds = listOf(
        "t-kano-weekend",
        "t-rookie-rumble",
        "t-kano-masters",
        "t-friday-knockout",
        "t-harmattan-league",
        "t-rainy-season",
    )

    private fun seededTournament(id: String): Tournament {
        val t = runBlocking { seeds.tournament(id) }
        assertNotNull("seed $id must project to a Tournament", t)
        return t!!
    }

    /** Participants exactly as the detail projection seeds them (join order = seed). */
    private fun seededParticipants(id: String): List<Participant> {
        val detail = (runBlocking { mock.getTournament(id) } as AppResult.Success).data
        return detail.participants.mapIndexed { index, p ->
            Participant(
                id = p.userId,
                username = p.displayName,
                initials = CountdownFormat.initialsOf(p.displayName),
                seed = index + 1,
                joinedAt = p.joinedAtMillis,
            )
        }
    }

    private fun statusLabel(status: TournamentStatus): String = when (status) {
        TournamentStatus.OPEN -> "Open"
        TournamentStatus.STARTED -> "Started"
        TournamentStatus.FINISHED -> "Finished"
        TournamentStatus.CANCELLED -> "Cancelled"
    }

    private fun renderS2(tournament: Tournament, participants: List<Participant>) {
        val now = System.currentTimeMillis()
        compose.setContent {
            S2Screen(
                s = S2State(
                    result = TournamentResult.Success(tournament),
                    participants = participants,
                    now = now,
                ),
                now = now,
                onBack = { },
                onRetry = { },
                onTab = { },
                onDialog = { },
                onConfirm = { },
                onBracket = { },
                onLeague = { },
            )
        }
    }

    /** Full seeded-detail parity + the critical no-Table-tab invariant. */
    private fun assertSeededDetailParity(id: String) {
        val t = seededTournament(id)
        renderS2(t, seededParticipants(id))
        // Actual seeded fields, rendered by the production S2 composable.
        compose.onNodeWithText(t.name).assertExists()
        compose.onNodeWithText("Participants (${t.participantCount}/${t.maxParticipants})").assertExists()
        assertTrue(compose.onAllNodesWithText("Single elimination").fetchSemanticsNodes().isNotEmpty())
        compose.onNodeWithText(statusLabel(t.status)).assertExists()
        // SINGLE_ELIM tabs: Bracket + Fixtures only.
        assertTrue(compose.onAllNodesWithText("Bracket").fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodesWithText("Fixtures").fetchSemanticsNodes().isNotEmpty())
        // CRITICAL: no league Table/Standings tab for single elimination.
        compose.onNodeWithText("Table").assertDoesNotExist()
        compose.onNodeWithText("Standings").assertDoesNotExist()
    }

    @Test
    fun allSeededTournamentsAreSingleEliminationWithoutTableTab() {
        for (id in seededIds) {
            val t = seededTournament(id)
            assertEquals("seed $id format", TournamentFormat.SINGLE_ELIM, t.format)
            assertFalse(
                "seed $id must never expose a Table tab",
                Tab.TABLE in tabsFor(t.format),
            )
            assertEquals("seed $id default tab", Tab.BRACKET, defaultTab(t.format))
        }
        // Literal anchors pinning the projection to the real seed contents.
        val kano = seededTournament("t-kano-weekend")
        assertEquals("Kano Weekend Cup", kano.name)
        assertEquals(12, kano.participantCount)
        assertEquals(16, kano.maxParticipants)
        val harmattan = seededTournament("t-harmattan-league")
        assertEquals("Harmattan League", harmattan.name)
        assertEquals(TournamentStatus.FINISHED, harmattan.status)
        assertEquals("u-1", harmattan.championId)
    }

    @Test
    fun openSeededDetailRendersActualSeedWithoutTableTab() {
        assertSeededDetailParity("t-kano-weekend")
        // First seeded participant (join order seed 1) is rendered verbatim.
        compose.onNodeWithText("1. ShadowKop").assertExists()
    }

    @Test
    fun startedSeededDetailRendersActualSeedWithoutTableTab() {
        assertSeededDetailParity("t-friday-knockout")
    }

    @Test
    fun finishedSeededDetailRendersActualSeedWithoutTableTab() {
        assertSeededDetailParity("t-harmattan-league")
    }

    @Test
    fun cancelledSeededDetailRendersActualSeedWithoutTableTab() {
        assertSeededDetailParity("t-rainy-season")
    }

    @Test
    fun leagueKnockoutDetailDoesRenderTableTabAsPositiveControl() {
        // The host's own league-format sample: proves the "down" assertions
        // above are meaningful — a Table tab IS detected when format allows.
        val league = Samples.tournaments().single { it.format == TournamentFormat.LEAGUE_KNOCKOUT && it.status == TournamentStatus.OPEN }
        renderS2(league, Samples.participants(league.participantCount))
        compose.onNodeWithText("Table").assertExists()
        compose.onNodeWithText("Seeded players").assertExists()
    }

    @Test
    fun seededChampionLeagueSeasonRendersTableTab() {
        val season = seeds.season(TournamentSeeds.SEASON_ID)!!
        compose.setContent {
            S4Screen(
                s = S4State(
                    result = TournamentResult.Success(season),
                    now = System.currentTimeMillis(),
                ),
                onBack = { },
                onRetry = { },
                onTab = { },
                onFixture = { },
            )
        }
        compose.onNodeWithText("Arc Champion League").assertExists()
        assertTrue(compose.onAllNodesWithText("Table").fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodesWithText("Bracket").fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun seededOpenListRendersActualCards() {
        val open = runBlocking { seeds.tournaments(TournamentTab.OPEN) }
        // S1 sorts by start time; derive the expected first card from the seed.
        val first = open.minByOrNull { it.startsAt ?: Long.MAX_VALUE }!!
        assertEquals(TournamentStatus.OPEN, first.status)
        compose.setContent {
            S1Screen(
                s = S1State(result = TournamentResult.Success(open)),
                onTab = { },
                onOpen = { },
                onLeague = { },
                onRetry = { },
                onSheet = { },
                onSort = { },
                onStatus = { },
            )
        }
        compose.onNodeWithText("Arc Champion League").assertExists()
        compose.onNodeWithText(first.name).assertExists()
        compose.onNodeWithText("${first.participantCount}/${first.maxParticipants}").assertExists()
        assertTrue(compose.onAllNodesWithText("Single elimination").fetchSemanticsNodes().isNotEmpty())
    }
}
