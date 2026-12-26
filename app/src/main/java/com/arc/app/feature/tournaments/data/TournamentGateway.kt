package com.arc.app.feature.tournaments.data

import com.arc.app.feature.tournaments.domain.BracketRound
import com.arc.app.feature.tournaments.domain.LeagueSeason
import com.arc.app.feature.tournaments.domain.MatchDetail
import com.arc.app.feature.tournaments.domain.Tournament
import com.arc.app.feature.tournaments.domain.TournamentErrorCode
import com.arc.app.feature.tournaments.domain.TournamentTab
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** Transport seam; the repository owns cache, polling and optimistic reconciliation. */
interface TournamentGateway {
    suspend fun userId(): String?
    val changes: Flow<Unit> get() = emptyFlow()
    suspend fun tournaments(tab: TournamentTab): TournamentReply<List<Tournament>>
    suspend fun tournament(id: String): TournamentReply<Tournament>
    suspend fun bracket(id: String): TournamentReply<List<BracketRound>>
    suspend fun season(id: String): TournamentReply<LeagueSeason>
    suspend fun match(id: String): TournamentReply<MatchDetail>
    suspend fun join(id: String): TournamentReply<Unit>
    suspend fun leave(id: String): TournamentReply<Unit>
    suspend fun start(id: String): TournamentReply<Unit>
    suspend fun cancel(id: String): TournamentReply<Unit>
    suspend fun report(tournamentId: String, matchId: String, winnerId: String): TournamentReply<Unit>
}

data class TournamentReply<T>(val data: T, val serverTime: Long? = null, val serverTimePrecisionMillis: Long = 0)

class TournamentFailure(val code: TournamentErrorCode, message: String) : Exception(message)

internal fun failure(code: TournamentErrorCode, message: String): Nothing = throw TournamentFailure(code, message)

internal fun tournamentError(code: String?, message: String?, status: Int = 0): TournamentFailure {
    val text = (message ?: code ?: "Tournament request failed").lowercase()
    val mapped = when {
        status == 401 || text.contains("not_authenticated") || text.contains("auth_required") -> TournamentErrorCode.AUTH_REQUIRED
        status == 403 || text.contains("not_tournament_creator") || text.contains("not_allowed") || text.contains("forbidden") -> TournamentErrorCode.FORBIDDEN
        status == 404 || text.contains("not_found") -> TournamentErrorCode.NOT_FOUND
        status == 429 || text.contains("rate_limit") -> TournamentErrorCode.RATE_LIMITED
        text.contains("full") || text.contains("participant_limit") -> TournamentErrorCode.TOURNAMENT_FULL
        text.contains("winner") || text.contains("invalid_bracket") || text.contains("already_reported") || text.contains("invalid_scores") -> TournamentErrorCode.INVALID_WINNER
        text.contains("not_open") || text.contains("not_ready") || text.contains("need_at_least") || text.contains("finished") -> TournamentErrorCode.INVALID_PHASE
        status == 409 -> TournamentErrorCode.INVALID_PHASE
        else -> TournamentErrorCode.NETWORK
    }
    return TournamentFailure(mapped, message ?: code ?: "Tournament request failed")
}
