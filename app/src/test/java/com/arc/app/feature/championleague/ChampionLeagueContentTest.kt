package com.arc.app.feature.championleague

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasText
import com.arc.app.core.designsystem.ArcTheme
import com.arc.app.feature.championleague.domain.KnockoutGenerator
import com.arc.app.feature.championleague.domain.KnockoutTree
import com.arc.app.feature.championleague.domain.LeagueFixture
import com.arc.app.feature.championleague.domain.LeaguePlayer
import com.arc.app.feature.championleague.domain.LeagueStanding
import com.arc.app.feature.championleague.domain.LeagueZone
import com.arc.app.feature.championleague.domain.MatchResult
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * SCR-09 UI states: title + tabs + zone legend + join flow, fixtures by
 * matchday (scores / postponed / upcoming), full knockout ladder — on the JVM.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChampionLeagueContentTest {

    @get:Rule
    val compose = createComposeRule()

    private val captured = mutableListOf<ChampionLeagueIntent>()

    private fun standing(id: String, name: String, seed: Int, zone: LeagueZone) = LeagueStanding(
        player = LeaguePlayer(id = id, name = name, seedOrder = seed),
        played =5, won =2, drawn =1, lost =2, gf =7, ga =8, points =7, zone = zone,
    )

    private fun defaultFixtures() = listOf(
        LeagueFixture(matchday =1, homeId = "npc1", awayId = "npc2"),
        LeagueFixture(matchday =1, homeId = "npc5", awayId = "npc6"),
        LeagueFixture(matchday =7, homeId = "npc3", awayId = "npc4"),
    )

    private fun knockout(): KnockoutTree {
        val projected = (1..36).map {
            standing("s$it", "Seed $it", it, when (it) {
                in 1..8 -> LeagueZone.DIRECT_R16
                in 9..24 -> LeagueZone.PLAYOFF
                else -> LeagueZone.ELIMINATED
            })
        }
        return KnockoutGenerator.generate(projected)
    }

    private fun state(
        joined: Boolean = false,
        tab: LeagueTab = LeagueTab.STANDINGS,
        selectedMatchday: Int =1,
    ) = ChampionLeagueUiState(
        joined = joined,
        standings = listOf(
            standing("npc1", "ElRabona",1, LeagueZone.DIRECT_R16),
            standing("npc24", "LowBlock",24, LeagueZone.ELIMINATED),
        ) + if (joined) listOf(standing("you", "You",36, LeagueZone.ELIMINATED)) else emptyList(),
        fixtures = defaultFixtures(),
        playerNames = mapOf(
            "npc1" to "ElRabona",
            "npc2" to "TikiMaster",
            "npc3" to "CalcioLoco",
            "npc4" to "False9",
            "npc5" to "Maestro10",
            "npc6" to "TopBins",
            "you" to "You",
        ),
        matchdays =8,
        playedMatchdays =5,
        selectedMatchday = selectedMatchday,
        selectedTab = tab,
        knockout = knockout(),
        results = listOf(
            MatchResult(homeId = "npc5", awayId = "npc6", homeGoals =2, awayGoals =1),
        ),
    )

    private fun setContent(s: ChampionLeagueUiState) {
        compose.setContent {
            ArcTheme {
                ChampionLeagueContent(
                    state = s,
                    onIntent = { captured += it },
                    onBack = { },
                )
            }
        }
    }

    @Test
    fun rendersTitleTabsLegendAndJoinFlow() {
        setContent(state())
        compose.onNodeWithText("Arc Champion League").assertExists()
        compose.onNodeWithText("Table").assertExists()
        compose.onNodeWithText("Fixtures").assertExists()
        compose.onNodeWithText("Bracket").assertExists()
        // Zone legend + column headers.
        compose.onNodeWithText("R16").assertExists()
        compose.onNodeWithText("Playoff").assertExists()
        compose.onNodeWithText("Out").assertExists()
        compose.onNodeWithText("Pts").assertExists()
        // Join CTA → intent.
        compose.onNodeWithText("Join the competition").performClick()
        assertTrue(captured.contains(ChampionLeagueIntent.Join))
    }

    @Test
    fun joinedStateHidesBannerAndShowsYourRow() {
        setContent(state(joined = true))
        compose.onNodeWithText("Join the competition").assertDoesNotExist()
        compose.onNodeWithText("Champion League").assertDoesNotExist()
        compose.onNodeWithText("You").assertExists()
    }

    @Test
    fun tabClickEmitsSelectionIntent() {
        setContent(state())
        compose.onNodeWithText("Fixtures").performClick()
        assertTrue(captured.contains(ChampionLeagueIntent.SelectTab(LeagueTab.FIXTURES)))
    }

    @Test
    fun fixturesTabShowsScoresAndPostponedMatches() {
        setContent(state(tab = LeagueTab.FIXTURES))
        compose.onNodeWithText("MD1").assertExists()
        // The chips row windows — scroll the far end into view before asserting.
        compose.onNodeWithTag("matchday_chips").performScrollToNode(hasText("MD8"))
        compose.onNodeWithText("MD8").assertExists()
        compose.onNodeWithText("2 – 1").assertExists() // simulated score
        compose.onNodeWithText("Postponed").assertExists() // your unplayed slot
        compose.onNodeWithText("ElRabona").assertExists()
    }

    @Test
    fun matchdayChipClickEmitsSelectionIntent() {
        setContent(state(tab = LeagueTab.FIXTURES))
        compose.onNodeWithTag("matchday_chips").performScrollToNode(hasText("MD7"))
        compose.onNodeWithText("MD7").performClick()
        assertTrue(captured.contains(ChampionLeagueIntent.SelectMatchday(7)))
    }

    @Test
    fun futureMatchdayShowsUpcoming() {
        setContent(state(tab = LeagueTab.FIXTURES, selectedMatchday =7))
        compose.onNodeWithText("Upcoming").assertExists()
    }

    @Test
    fun bracketTabShowsTheFullLadder() {
        setContent(state(tab = LeagueTab.KNOCKOUT))
        compose.onNodeWithText("Playoff").assertExists()
        // Row indices are fixed by construction:
        // 0 playoff header,1-8 playoff ties,9 r16 header,10-17 r16 ties,
        //18 qf header,23 sf header,26 final header,27 final tie.
        compose.onNodeWithTag("bracket_list").performScrollToIndex(10)
        compose.onNodeWithText("Round of 16").assertExists()
        // Substring match: the row may merge its seed badge with the team name.
        compose.onNode(hasText("Winner: 9v24", substring = true)).assertExists()
        compose.onNodeWithTag("bracket_list").performScrollToIndex(18)
        compose.onNodeWithText("Quarter-finals").assertExists()
        compose.onNodeWithTag("bracket_list").performScrollToIndex(23)
        compose.onNodeWithText("Semi-finals").assertExists()
        compose.onNodeWithTag("bracket_list").performScrollToIndex(26)
        compose.onNodeWithText("Final").assertExists()
    }
}
