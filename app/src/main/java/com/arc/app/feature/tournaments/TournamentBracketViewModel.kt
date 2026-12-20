package com.arc.app.feature.tournaments

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arc.app.core.domain.AppResult
import com.arc.app.feature.tournaments.data.TournamentBracketRepository
import com.arc.app.feature.tournaments.domain.bracket.TournamentBracketView
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * SCR-11 bracket view model — loads the projected ladder and drives the
 * organizer's per-match result dialog (FR-TO-04).
 */
data class TournamentBracketState(
    val isLoading: Boolean = true,
    val error: Boolean = false,
    val view: TournamentBracketView? = null,
    /** Match id whose report dialog is open; null = closed. */
    val dialogMatchId: String? = null,
)

sealed interface TournamentBracketAction {
    data object Retry : TournamentBracketAction
    data object DialogDismiss : TournamentBracketAction
}

@HiltViewModel
class TournamentBracketViewModel @Inject constructor(
    private val repository: TournamentBracketRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(TournamentBracketState())
    val state: StateFlow<TournamentBracketState> = _state.asStateFlow()

    private var tournamentId: String? = null

    fun load(id: String) {
        if (tournamentId == id && _state.value.view != null) return
        tournamentId = id
        _state.update { it.copy(isLoading = true, error = false) }
        viewModelScope.launch {
            when (val result = repository.getBracket(id)) {
                is AppResult.Success -> _state.update {
                    TournamentBracketState(isLoading = false, view = result.data)
                }
                is AppResult.Failure -> _state.update {
                    it.copy(isLoading = false, error = true)
                }
            }
        }
    }

    fun onAction(action: TournamentBracketAction) {
        when (action) {
            TournamentBracketAction.Retry -> tournamentId?.let(::load)
            TournamentBracketAction.DialogDismiss -> _state.update { it.copy(dialogMatchId = null) }
        }
    }

    /** Opens the report dialog for one reportable match (organizer only). */
    fun openReport(matchId: String) {
        val view = _state.value.view ?: return
        if (view.canReport) {
            _state.update { it.copy(dialogMatchId = matchId) }
        }
    }

    /** Winner picked in the dialog — FR-TO-04 report, then refresh. */
    fun reportPick(matchId: String, winnerId: String) {
        val id = tournamentId ?: return
        viewModelScope.launch {
            when (val result = repository.reportResult(id, matchId, winnerId)) {
                is AppResult.Success -> _state.update {
                    TournamentBracketState(isLoading = false, view = result.data)
                }
                is AppResult.Failure -> _state.update { it.copy(dialogMatchId = null) }
            }
        }
    }
}
