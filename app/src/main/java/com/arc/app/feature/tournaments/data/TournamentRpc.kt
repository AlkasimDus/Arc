package com.arc.app.feature.tournaments.data

import com.arc.app.feature.tournaments.domain.BracketRound
import com.arc.app.feature.tournaments.domain.LeagueSeason
import com.arc.app.feature.tournaments.domain.MatchDetail
import com.arc.app.feature.tournaments.domain.Tournament
import com.arc.app.feature.tournaments.domain.TournamentResult
import com.arc.app.feature.tournaments.domain.TournamentTab
import kotlinx.coroutines.flow.Flow

/** Name for callers adopting the P1 contract alongside the existing legacy list repository. */
typealias TournamentRepositoryContract = TournamentRpc

/**
 * P1 interface seam for S1–S4 and SheetA. Reads are observable; commands return a typed result.
 * The legacy list/detail/bracket repositories remain untouched while P2/P3 adopt this contract.
 */
interface TournamentRpc {
    /** S1 — Open (joinable) / Mine (created and joined). */
    fun observeTournaments(tab: TournamentTab): Flow<TournamentResult<List<Tournament>>>

    /** S2 — tournament detail and phase/identity flags. */
    fun observeTournament(id: String): Flow<TournamentResult<Tournament>>

    /** S3 — bracket columns for the tournament. */
    fun observeBracket(id: String): Flow<TournamentResult<List<BracketRound>>>

    /** SheetA — winner-only organizer report. */
    suspend fun reportBracketWinner(
        tournamentId: String,
        matchId: String,
        winnerId: String,
    ): TournamentResult<Unit>

    /** S2 — participant and organizer actions. */
    suspend fun joinTournament(id: String): TournamentResult<Unit>
    /** Registration is the optimistic join action; kept as an alias for P2 callers. */
    suspend fun register(id: String): TournamentResult<Unit> = joinTournament(id)
    suspend fun leaveTournament(id: String): TournamentResult<Unit>
    suspend fun startTournament(id: String): TournamentResult<Unit>
    suspend fun cancelTournament(id: String): TournamentResult<Unit>

    /** S4 — Arc Champion League standings, fixtures and knockout snapshot. */
    fun observeLeagueSeason(seasonId: String): Flow<TournamentResult<LeagueSeason>>

    /** SheetA — match detail for a fixture or bracket match. */
    fun observeMatchDetail(matchId: String): Flow<TournamentResult<MatchDetail>>
}
