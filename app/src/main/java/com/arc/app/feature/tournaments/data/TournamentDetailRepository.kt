package com.arc.app.feature.tournaments.data

import com.arc.app.core.domain.AppResult
import com.arc.app.feature.tournaments.domain.TournamentDetail

/**
 * SCR-10 detail data access (docs/06 §5): read + participant/organizer
 * mutations for one tournament. Same AppResult boundary as the list —
 * no raw exceptions cross it (docs/06 §7).
 *
 * Product decision2026-12-17 (SCR-09/10): backed by the seeded mock until
 * the admin phase wires Supabase; RLS writes land with it.
 */
interface TournamentDetailRepository {
    suspend fun getTournament(id: String): AppResult<TournamentDetail>
    suspend fun joinTournament(id: String): AppResult<TournamentDetail>
    suspend fun leaveTournament(id: String): AppResult<TournamentDetail>
    suspend fun startTournament(id: String): AppResult<TournamentDetail>
    suspend fun cancelTournament(id: String): AppResult<TournamentDetail>
}
