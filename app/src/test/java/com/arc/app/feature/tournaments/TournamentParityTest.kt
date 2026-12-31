package com.arc.app.feature.tournaments

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.arc.app.feature.tournaments.ui.UC
import com.arc.app.feature.tournaments.ui.UT
import com.arc.app.feature.tournaments.ui.uZoneColor
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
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
import com.arc.app.feature.tournaments.ui.UDetailScreen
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

    private fun renderList(state: S1State = S1State(), onOpen: () -> Unit = {}) {
        compose.setContent { S1Screen(state, {}, {}, onOpen) }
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
        // ARC-80: the orange Register button is gone from the card entirely.
        compose.onNodeWithContentDescription("Register").assertDoesNotExist()
        compose.onNodeWithContentDescription("Registered").assertDoesNotExist()
        assertEquals(1, compose.onAllNodesWithText("Arc Champions Cup").fetchSemanticsNodes().size)
    }

    @Test
    fun wholeCardIsTappableAndOpensDetail() {
        var opened = false
        renderList(onOpen = { opened = true })
        compose.onNodeWithContentDescription("Open Arc Champions Cup details").performClick()
        assertTrue("tapping the card must open the Detail screen", opened)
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
        listOf("#", "PLAYER", "P", "W", "D", "L", "GD", "PTS").forEach { compose.onNodeWithText(it).assertExists() }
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
        assertEquals(listOf("R16", "QF", "SF", "FINAL").size, rounds.size)
        assertTrue(rounds.flatMap { it.matches }.all { it.playerA != null && it.playerB != null })
        compose.setContent { UBracketView(rounds, ArcChampionsCupSeed.bracketScores(), setOf("r16-4")) {} }
        compose.onNodeWithTag("bracket_connectors").assertExists()
        assertTrue(compose.onAllNodesWithText("Winner: 9v24").fetchSemanticsNodes().isEmpty())
        listOf("R16", "QF", "SF", "FINAL").forEach { compose.onNodeWithText(it).assertExists() }
        assertTrue(compose.onAllNodesWithText("KaiserFC").fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodesWithText("NeoKeeper").fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun detailHubRendersAllTabs() {
        compose.setContent { UDetailHub(0, {}) }
        listOf("Table", "Fixtures", "Bracket", "Arc Champions Cup").forEach { compose.onNodeWithText(it).assertExists() }
    }

    @Test
    fun detailOverviewMatchesOwnerReference() {
        compose.setContent { UDetailScreen({}, {}) }
        // Hero summary — badge pill, title, tagline, and the three meta values.
        compose.onNodeWithContentDescription("Upcoming tournament").assertExists()
        compose.onNodeWithText("Arc Champions Cup").assertExists()
        compose.onNodeWithText("Battle for Glory • Play. Compete. Win.").assertExists()
        compose.onNodeWithText("\$500 Prize").assertExists()
        compose.onNodeWithText("64 Players").assertExists()
        // The start date shows in the hero meta and again in both kickoff blocks,
        // so this is a presence check rather than a single-node match.
        assertTrue(
            "missing hero start date",
            compose.onAllNodesWithText("Sat, 26 Dec").fetchSemanticsNodes().isNotEmpty(),
        )
        // Icon tab bar — Overview is the default tab.
        listOf("Overview", "Table", "Fixtures", "Bracket", "Teams").forEach {
            compose.onNodeWithText(it).assertExists()
        }
        // Standing card: title, group link, header row and the four group rows.
        compose.onNodeWithText("Standing").assertExists()
        compose.onNodeWithText("View All Groups").assertExists()
        listOf("#", "Players", "P", "W", "D", "L", "GD", "Pts").forEach { header ->
            assertTrue(
                "missing standings header $header",
                compose.onAllNodesWithText(header).fetchSemanticsNodes().isNotEmpty(),
            )
        }
        listOf("Alpha FC", "Beta United", "City Stars", "Dream FC").forEach { team ->
            assertTrue(
                "missing standings team $team",
                compose.onAllNodesWithText(team).fetchSemanticsNodes().isNotEmpty(),
            )
        }
        // Crest letters A–D are the group discs of the frame.
        listOf("A", "B", "C", "D").forEach { crest ->
            assertTrue(
                "missing crest $crest",
                compose.onAllNodesWithText(crest).fetchSemanticsNodes().isNotEmpty(),
            )
        }
        // Upcoming Fixtures card: both group kick-offs in the orange blocks.
        compose.onNodeWithText("Upcoming Fixtures").assertExists()
        compose.onNodeWithText("View All").assertExists()
        listOf("4:00 PM", "6:00 PM").forEach { kickoff ->
            assertTrue(
                "missing kickoff $kickoff",
                compose.onAllNodesWithText(kickoff).fetchSemanticsNodes().isNotEmpty(),
            )
        }
        // The ARC-80 overview blocks are gone with the rebuild.
        compose.onNodeWithText("About This Tournament").assertDoesNotExist()
        compose.onNodeWithText("Tournament Overview").assertDoesNotExist()
        compose.onNodeWithText("View Bracket").assertDoesNotExist()
        compose.onNodeWithContentDescription("Register").assertDoesNotExist()
    }

    @Test
    fun detailIconTabsSwitchToReusedScreens() {
        compose.setContent { UDetailScreen({}, {}) }
        compose.onNodeWithText("Table").performClick()
        compose.onNodeWithText("YOUR NEXT MATCH").assertExists()
        compose.onNodeWithText("PLAYER").assertExists()
        compose.onNodeWithText("Standing").assertDoesNotExist()
    }

    @Test
    fun minimalistTokensAreLocked() {
        assertEquals(Color(0xFFF3F5F9), UC.Canvas)
        assertEquals(Color.White, UC.Card)
        assertEquals(Color(0xFFE9EDF5), UC.Hairline)
        assertEquals(Color(0xFF7A8BA8), UT.Overline.color)
        assertEquals(11.sp, UT.Overline.fontSize)
        assertEquals(0.08.em, UT.Overline.letterSpacing)
        assertEquals(14.sp, UT.Num.fontSize)
        assertEquals(Color(0xFF475569), UT.Num.color)
        assertEquals(15.sp, UT.NumBold.fontSize)
        assertEquals(Color(0xFF091326), UT.NumBold.color)
        assertEquals(FontWeight.Bold, UT.NumBold.fontWeight)
        assertEquals(32.sp, UT.HeroScore.fontSize)
        assertEquals(FontWeight.Bold, UT.HeroScore.fontWeight)
        assertEquals(UC.Orange, uZoneColor(1))
        assertEquals(UC.Navy, uZoneColor(9))
        assertEquals(null, uZoneColor(25))
    }

    @Test
    fun matchDetailRendersEventsAndStats() {
        val detail = ArcChampionsCupSeed.matchDetail(ArcChampionsCupSeed.fixtures().first().id)!!
        compose.setContent { UMatchDetailView(detail, {}) }
        compose.onNodeWithText("EVENTS").assertExists()
        compose.onNodeWithText("MATCH STATS").assertExists()
        assertTrue(ArcChampionsCupSeed.stats(detail.id).size >= 4)
        assertTrue(ArcChampionsCupSeed.events(detail.id).isNotEmpty())
    }
}
