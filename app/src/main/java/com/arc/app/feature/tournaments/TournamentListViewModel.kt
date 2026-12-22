package com.arc.app.feature.tournaments

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arc.app.core.domain.AppError
import com.arc.app.core.domain.AppResult
import com.arc.app.core.domain.ScreenEvent
import com.arc.app.feature.tournaments.data.TournamentRepository
import com.arc.app.feature.tournaments.domain.TournamentCard
import com.arc.app.feature.tournaments.domain.TournamentFilter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * SCR-08 list state — exactly the docs/06-architecture.md §4 shape:
 * loading/empty/error baked into UiState, one onIntent entry point,
 * one-off effects via events.
 */
data class TournamentListUiState(
    val isLoading: Boolean = true,
    val tournaments: List<TournamentCard> = emptyList(),
    val activeFilter: TournamentFilter = TournamentFilter.OPEN,
    val error: AppError? = null,
)

sealed interface TournamentListIntent {
    data class SwitchTab(val filter: TournamentFilter) : TournamentListIntent
    data object Retry : TournamentListIntent
    data object Refresh : TournamentListIntent
    data object OpenChampionLeague : TournamentListIntent
    data class OpenTournament(val id: String) : TournamentListIntent
}

@HiltViewModel
class TournamentListViewModel @Inject constructor(
    private val repository: TournamentRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(TournamentListUiState())
    val uiState: StateFlow<TournamentListUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<ScreenEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<ScreenEvent> = _events.asSharedFlow()

    private var loadJob: Job? = null

    fun onIntent(intent: TournamentListIntent) {
        when (intent) {
            is TournamentListIntent.SwitchTab -> {
                if (intent.filter == _uiState.value.activeFilter) return
                _uiState.update { it.copy(activeFilter = intent.filter) }
                load()
            }
            TournamentListIntent.Retry,
            TournamentListIntent.Refresh -> load()
            TournamentListIntent.OpenChampionLeague ->
                _events.tryEmit(ScreenEvent.Navigate(TournamentRoutes.CHAMPION_LEAGUE))
            is TournamentListIntent.OpenTournament ->
                _events.tryEmit(ScreenEvent.Navigate(TournamentRoutes.detail(intent.id)))
        }
    }

    /** Cancels any in-flight fetch (stale-tab protection), then loads [filter]. */
    private fun load() {
        loadJob?.cancel()
        val filter = _uiState.value.activeFilter
        _uiState.update { it.copy(isLoading = true, error = null) }
        loadJob = viewModelScope.launch {
            when (val result = repository.getTournaments(filter)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(isLoading = false, tournaments = result.data, error = null)
                }
                is AppResult.Failure -> _uiState.update {
                    it.copy(isLoading = false, error = result.error)
                }
            }
        }
    }
}
