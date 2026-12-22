package com.arc.app.feature.tournaments.data

import com.arc.app.core.domain.AppResult
import com.arc.app.feature.tournaments.domain.bracket.TournamentBracketView

/**
 * SCR-11 bracket data access (docs/06 §5): read the projected ladder for a
 * tournament and report per-match results (FR-TO-04). Reporting is
 * organizer-only and validated by [com.arc.app.feature.tournaments.domain.bracket.BracketReducer]
 * — the same rules the SQL RPC enforces (defense in depth).
 *
 * Mock-backed until the admin phase (Supabase realtime lands with it).
 */
interface TournamentBracketRepository {
    suspend fun getBracket(tournamentId: String): AppResult<TournamentBracketView>

    /** Organizer reports the winner of one unpaired match; the bracket advances. */
    suspend fun reportResult(
        tournamentId: String,
        matchId: String,
        winnerId: String,
    ): AppResult<TournamentBracketView>
}
