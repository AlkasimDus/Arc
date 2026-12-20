package com.arc.app.feature.tournaments.data

import com.arc.app.core.domain.AppResult
import com.arc.app.feature.tournaments.domain.TournamentCard
import com.arc.app.feature.tournaments.domain.TournamentFilter

/**
 * Tournaments list data access (docs/06-architecture.md §5).
 * Every call returns an [AppResult] carrying [com.arc.app.core.domain.AppError]
 * on failure — no raw exceptions cross this boundary (docs/06 §7).
 */
interface TournamentRepository {
    suspend fun getTournaments(filter: TournamentFilter): AppResult<List<TournamentCard>>
}
