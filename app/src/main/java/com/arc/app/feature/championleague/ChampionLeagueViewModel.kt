package com.arc.app.feature.championleague

import androidx.lifecycle.ViewModel
import com.arc.app.feature.championleague.data.ChampionLeagueRepository
import com.arc.app.feature.championleague.data.InMemoryChampionLeagueRepository
import com.arc.app.feature.championleague.domain.KnockoutGenerator
import com.arc.app.feature.championleague.domain.KnockoutTree
import com.arc.app.feature.championleague.domain.LeagueFixture
import com.arc.app.feature.championleague.domain.LeagueStanding
import com.arc.app.feature.championleague.domain.LeagueStandings
import com.arc.app.feature.championleague.domain.MatchResult
import javax.inject.Inject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class LeagueTab { STANDINGS, FIXTURES, KNOCKOUT }

data class ChampionLeagueUiState(
    val joined: Boolean = false,
    val standings: List<LeagueStanding> = emptyList(),
    val fixtures: List<LeagueFixture> = emptyList(),
    val results: List<MatchResult> = emptyList(),
    val playerNames: Map<String, String> = emptyMap(),
    val matchdays: Int =0,
    val playedMatchdays: Int = InMemoryChampionLeagueRepository.PLAYED_MATCHDAYS,
    val selectedMatchday: Int =1,
    val selectedTab: LeagueTab = LeagueTab.STANDINGS,
    val knockout: KnockoutTree? = null,
)

sealed interface ChampionLeagueIntent {
    data object Join : ChampionLeagueIntent
    data class SelectTab(val tab: LeagueTab) : ChampionLeagueIntent
    data class SelectMatchday(val matchday: Int) : ChampionLeagueIntent
}

/**
 * SCR-09 — Arc Champion League state holder. Single onIntent entry, pure
 * in-memory derivation (no loading/network): standings, fixtures by matchday
 * and the projected knockout ladder are recomputed from the repository.
 */
@HiltViewModel
class ChampionLeagueViewModel @Inject constructor(
    private val repository: ChampionLeagueRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ChampionLeagueUiState())
    val uiState: StateFlow<ChampionLeagueUiState> = _uiState.asStateFlow()

    init {
        reload()
    }

    fun onIntent(intent: ChampionLeagueIntent) {
        when (intent) {
            ChampionLeagueIntent.Join -> {
                repository.join()
                reload()
            }
            is ChampionLeagueIntent.SelectTab -> {
                _uiState.value = _uiState.value.copy(selectedTab = intent.tab)
            }
            is ChampionLeagueIntent.SelectMatchday -> {
                _uiState.value = _uiState.value.copy(selectedMatchday = intent.matchday)
            }
        }
    }

    private fun reload() {
        val joined = repository.joined
        // Your slot only counts once you are in — pre-join the table is the35 NPCs.
        val entrants = repository.players.filter {
            joined || it.id != InMemoryChampionLeagueRepository.PLAYER_YOU
        }
        val standings = LeagueStandings.compute(entrants, repository.fixtures, repository.results)
        _uiState.value = ChampionLeagueUiState(
            joined = joined,
            standings = standings,
            fixtures = repository.fixtures,
            results = repository.results,
            playerNames = repository.players.associate { it.id to it.name },
            matchdays = repository.fixtures.maxOf { it.matchday },
            playedMatchdays = InMemoryChampionLeagueRepository.PLAYED_MATCHDAYS,
            selectedMatchday = _uiState.value.selectedMatchday,
            selectedTab = _uiState.value.selectedTab,
            knockout = KnockoutGenerator.generate(standings),
        )
    }
}
