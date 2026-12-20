package com.arc.app.feature.tournaments

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arc.app.R
import com.arc.app.core.domain.AppError
import com.arc.app.core.domain.AppResult
import com.arc.app.core.domain.ScreenEvent
import com.arc.app.feature.tournaments.data.TournamentDetailRepository
import com.arc.app.feature.tournaments.domain.TournamentDetail
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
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
 * SCR-10 detail state (docs/06 §4): loading/error baked into UiState, one
 * onIntent entry, one-off effects via events. Mutations (join/leave/start/
 * cancel) keep the screen alive on failure — only load failures become the
 * error state; blocked actions surface as snackbar messages.
 */
data class TournamentDetailUiState(
    val isLoading: Boolean = true,
    val error: AppError? = null,
    val detail: TournamentDetail? = null,
    /** Cancel confirmation dialog visible (FR-TO-06 confirm step). */
    val confirmCancel: Boolean = false,
    val tournamentId: String = "",
)

sealed interface TournamentDetailIntent {
    data object Retry : TournamentDetailIntent
    data object Join : TournamentDetailIntent
    data object Leave : TournamentDetailIntent
    data object Start : TournamentDetailIntent
    data object RequestCancel : TournamentDetailIntent
    data object DismissCancel : TournamentDetailIntent
    data object ConfirmCancel : TournamentDetailIntent
    /** Opens the bracket ladder — reporting happens per match there (SCR-11). */
    data object ReportResult : TournamentDetailIntent
    data object ViewBracket : TournamentDetailIntent
}

@HiltViewModel
class TournamentDetailViewModel @Inject constructor(
    private val repository: TournamentDetailRepository,
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val tournamentId: String =
        savedStateHandle.get<String>(ARG_ID).orEmpty()

    private val _uiState = MutableStateFlow(TournamentDetailUiState(tournamentId = tournamentId))
    val uiState: StateFlow<TournamentDetailUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<ScreenEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<ScreenEvent> = _events.asSharedFlow()

    init {
        load()
    }

    fun onIntent(intent: TournamentDetailIntent) {
        when (intent) {
            TournamentDetailIntent.Retry -> load()
            TournamentDetailIntent.Join -> mutate { repository.joinTournament(tournamentId) }
            TournamentDetailIntent.Leave -> mutate { repository.leaveTournament(tournamentId) }
            TournamentDetailIntent.Start -> mutate { repository.startTournament(tournamentId) }
            TournamentDetailIntent.RequestCancel ->
                _uiState.update { it.copy(confirmCancel = true) }
            TournamentDetailIntent.DismissCancel ->
                _uiState.update { it.copy(confirmCancel = false) }
            TournamentDetailIntent.ConfirmCancel -> {
                _uiState.update { it.copy(confirmCancel = false) }
                mutate { repository.cancelTournament(tournamentId) }
            }
            TournamentDetailIntent.ReportResult ->
                _events.tryEmit(ScreenEvent.Navigate(TournamentRoutes.bracket(tournamentId)))
            TournamentDetailIntent.ViewBracket ->
                _events.tryEmit(ScreenEvent.Navigate(TournamentRoutes.bracket(tournamentId)))
        }
    }

    private fun load() {
        _uiState.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            when (val result = repository.getTournament(tournamentId)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(isLoading = false, error = null, detail = result.data)
                }
                is AppResult.Failure -> _uiState.update {
                    it.copy(isLoading = false, error = result.error, detail = null)
                }
            }
        }
    }

    /** Applies a mutation; failures keep the current screen + snackbar. */
    private fun mutate(call: suspend () -> AppResult<TournamentDetail>) {
        viewModelScope.launch {
            when (val result = call()) {
                is AppResult.Success -> _uiState.update {
                    it.copy(isLoading = false, error = null, detail = result.data)
                }
                is AppResult.Failure ->
                    _events.tryEmit(ScreenEvent.ShowMessage(context.getString(R.string.detail_action_failed)))
            }
        }
    }

    companion object {
        const val ARG_ID = "id"
    }
}
