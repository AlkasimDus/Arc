package com.arc.app.feature.tournaments

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.arc.app.feature.tournaments.data.ArcChampionsCupSeed
import com.arc.app.feature.tournaments.ui.ListTab
import com.arc.app.feature.tournaments.ui.S1Screen
import com.arc.app.feature.tournaments.ui.S1State
import com.arc.app.feature.tournaments.ui.UBracketView
import com.arc.app.feature.tournaments.ui.UDetailHub
import com.arc.app.feature.tournaments.ui.UFixturesView
import com.arc.app.feature.tournaments.ui.UMatchDetailView
import com.arc.app.feature.tournaments.ui.UTableView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * ARC-75 (T-QA) — parity for the rebuilt international-standard Tournaments UI:
 * single horizontal Arc Champions Cup card, 4 underline tabs, search bar,
 * no filter chips, UEFA-style Table / Fixtures / Bracket / Match detail.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TournamentParityTest {
    @get:Rule val compose = createComposeRule()

    private fun renderList(state: S1State = S1State()) {
        compose.setContent { S1Screen(state, {}, {}, {}) }
    }

    @Test
    fun listHasSingleHorizontalCardAndNoFilterChips() {
        renderList()
        compose.onNodeWithText("Tournaments").assertExists()
        compose.onNodeWithText("Search tournaments").assertExists()
        listOf("Featured", "Upcoming", "Ongoing", "Completed").forEach { compose.onNodeWithText(it).assertExists() }
        listOf("All formats", "Entry fee", "Region", "Open", "Mine").forEach { compose.onNodeWithText(it).assertDoesNotExist() }
        compose.onNodeWithText("Arc Champions Cup").assertExists()
        compose.onNodeWithText("\$500 prize · 64 players · Sat 26 Dec").assertExists()
        compose.onNodeWithText("48/64 registered").assertExists()
        compose.onNodeWithContentDescription("Upcoming tournament").assertExists()
        compose.onNodeWithContentDescription("Register").assertExists()
        assertEquals(1, compose.onAllNodesWithText("Arc Champions Cup").fetchSemanticsNodes().size)
    }

    @Test
    fun searchFiltersList() {
        renderList(S1State(query = "champions", tab = ListTab.UPCOMING))
        compose.onNodeWithText("Arc Champions Cup").assertExists()
    }

    @Test
    fun nonMatchingSearchHidesList() {
        renderList(S1State(query = "nomatch", tab = ListTab.UPCOMING))
        compose.onNodeWithText("Arc Champions Cup").assertDoesNotExist()
    }

    @Test
    fun tableHasVariedStandingsAndUefaColumns() {
        val rows = ArcChampionsCupSeed.standings()
        assertEquals(36, rows.size)
        assertEquals("data rows must be distinct", 36, rows.map { listOf(it.won, it.drawn, it.lost, it.gf, it.ga, it.points) }.toSet().size)
        val byRank = rows.associateBy { it.seed }
        assertEquals(15, byRank[1]!!.points)
        assertEquals("KaiserFC", byRank[1]!!.club.name)
        assertEquals(13, byRank[2]!!.points)
        assertEquals("NeoKeeper", byRank[2]!!.club.name)
        assertEquals(12, byRank[3]!!.points)
        assertEquals("RiftRovers", byRank[3]!!.club.name)
        compose.setContent { UTableView(rows) }
        compose.onNodeWithText("YOUR NEXT MATCH").assertExists()
        listOf("#", "Player", "P", "W", "D", "L", "GD", "Pts").forEach { compose.onNodeWithText(it).assertExists() }
        listOf("KaiserFC", "NeoKeeper", "RiftRovers").forEach { compose.onNodeWithText(it).assertExists() }
    }

    @Test
    fun fixturesHaveScoresAndNoPlaceholderVenue() {
        val fixtures = ArcChampionsCupSeed.fixtures()
        assertEquals(18, fixtures.size)
        assertEquals((1..9).toList(), fixtures.map { it.matchday }.distinct().sorted())
        assertTrue(fixtures.all { it.score != null && it.homeTeam != null && it.awayTeam != null })
        compose.setContent { UFixturesView(fixtures, 8, {}) {} }
        compose.onNodeWithText("MD8").assertExists()
        assertTrue(compose.onAllNodesWithText("LIVE").fetchSemanticsNodes().isNotEmpty())
        compose.onNodeWithText("Away Ground").assertDoesNotExist()
    }

    @Test
    fun bracketHasConnectorLinesAndNamedTeams() {
        val rounds = ArcChampionsCupSeed.bracket()
        assertEquals(listOf("R16", "QF", "SF", "Final").size, rounds.size)
        assertTrue(rounds.flatMap { it.matches }.all { it.playerA != null && it.playerB != null })
        compose.setContent { UBracketView(rounds, ArcChampionsCupSeed.bracketScores(), setOf("r16-4")) {} }
        compose.onNodeWithTag("bracket_connectors").assertExists()
        assertTrue(compose.onAllNodesWithText("Winner: 9v24").fetchSemanticsNodes().isEmpty())
        listOf("R16", "QF", "SF", "Final").forEach { compose.onNodeWithText(it).assertExists() }
        assertTrue(compose.onAllNodesWithText("KaiserFC").fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodesWithText("NeoKeeper").fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun detailHubRendersAllTabs() {
        compose.setContent { UDetailHub(0, {}) }
        listOf("Table", "Fixtures", "Bracket", "Arc Champions Cup").forEach { compose.onNodeWithText(it).assertExists() }
    }

    @Test
    fun matchDetailRendersEventsAndStats() {
        val detail = ArcChampionsCupSeed.matchDetail(ArcChampionsCupSeed.fixtures().first().id)!!
        compose.setContent { UMatchDetailView(detail, {}) }
        compose.onNodeWithText("Events").assertExists()
        assertTrue(ArcChampionsCupSeed.stats(detail.id).size >= 4)
        assertTrue(ArcChampionsCupSeed.events(detail.id).isNotEmpty())
    }
}
