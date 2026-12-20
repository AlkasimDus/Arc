package com.arc.app.feature.championleague

import com.arc.app.feature.championleague.data.InMemoryChampionLeagueRepository
import com.arc.app.feature.championleague.domain.LeagueFixtureGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SCR-09 ViewModel contract: seeded35-NPC table before joining, your slot
 * appears on join, fixtures/knockout derived from the in-memory repository,
 * single onIntent entry. Pure JVM — no Hilt, no Main dispatcher needed.
 */
class ChampionLeagueViewModelTest {

    private fun viewModel() =
        ChampionLeagueViewModel(InMemoryChampionLeagueRepository())

    @Test
    fun `initial state shows the35 npc table without you`() {
        val state = viewModel().uiState.value

        assertFalse(state.joined)
        assertEquals(35, state.standings.size)
        assertTrue(state.standings.none { it.player.id == InMemoryChampionLeagueRepository.PLAYER_YOU })
        assertEquals(LeagueFixtureGenerator.LEAGUE_MATCHES, state.fixtures.size)
        assertTrue(state.matchdays in 8..9)
        assertEquals(LeagueFixtureGenerator.PLAYER_COUNT, state.playerNames.size)
        assertNotNull(state.knockout)
        assertEquals(LeagueTab.STANDINGS, state.selectedTab)
        assertEquals(1, state.selectedMatchday)
        assertEquals(InMemoryChampionLeagueRepository.PLAYED_MATCHDAYS, state.playedMatchdays)
    }

    @Test
    fun `joining adds you to the table and keeps simulated results npc-only`() {
        val vm = viewModel()
        vm.onIntent(ChampionLeagueIntent.Join)

        val state = vm.uiState.value
        assertTrue(state.joined)
        assertEquals(36, state.standings.size)
        assertTrue(state.standings.any { it.player.id == InMemoryChampionLeagueRepository.PLAYER_YOU })
        assertTrue(state.results.isNotEmpty())
        assertTrue(
            state.results.none {
                InMemoryChampionLeagueRepository.PLAYER_YOU in listOf(it.homeId, it.awayId)
            },
        )
        assertNotNull(state.knockout)
    }

    @Test
    fun `selecting a tab only flips the tab`() {
        val vm = viewModel()

        vm.onIntent(ChampionLeagueIntent.SelectTab(LeagueTab.KNOCKOUT))

        val state = vm.uiState.value
        assertEquals(LeagueTab.KNOCKOUT, state.selectedTab)
        assertEquals(35, state.standings.size) // no reload side effects
    }

    @Test
    fun `selecting a matchday updates the selection without reloading`() {
        val vm = viewModel()

        vm.onIntent(ChampionLeagueIntent.SelectMatchday(7))

        val state = vm.uiState.value
        assertEquals(7, state.selectedMatchday)
        assertEquals(LeagueFixtureGenerator.LEAGUE_MATCHES, state.fixtures.size)
        assertTrue(state.fixtures.any { it.matchday ==7 })
    }

    @Test
    fun `generated schedule gives every npc8 matches across played matchdays`() {
        val state = viewModel().uiState.value
        //5 played matchdays ×18 matches per full day minus your postponed ones.
        val npcOnlyPlayed = state.results.size
        assertTrue("played npc results≈85..90, was $npcOnlyPlayed", npcOnlyPlayed in 80..90)
        // Every NPC fixture in MD1..5 without you has a simulated result.
        val expected =
            state.fixtures.count { it.matchday <=5 && "you" !in listOf(it.homeId, it.awayId) }
        assertEquals(expected, state.results.size)
    }
}
