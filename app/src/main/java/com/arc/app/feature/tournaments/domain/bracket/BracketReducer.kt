package com.arc.app.feature.tournaments.domain.bracket

/**
 * The single authority over bracket state transitions (docs/06-architecture.md §6):
 * `(state, matchResult) → next state`, validating legality with the same rules
 * the SQL `report_match_result` RPC enforces (defense in depth, FR-TO-04):
 * rejects double-reporting, reports for unknown/unpaired/bye matches,
 * winners outside the match, and any report after the tournament is finished.
 *
 * On success: winner recorded, advanced into the next round's consuming slot;
 * a final-round report flips status to FINISHED.
 */
object BracketReducer {

    fun reduce(state: BracketState, matchId: String, winnerId: String): ReduceOutcome {
        // Post-tournament edits are always rejected (docs/06 §6), checked first.
        if (state.status == BracketStatus.FINISHED) {
            return ReduceOutcome.Err(BracketError.TournamentFinished)
        }

        val (roundIndex, matchIndex) = locate(state, matchId)
            ?: return ReduceOutcome.Err(BracketError.UnknownMatch)
        val match = state.rounds[roundIndex].matches[matchIndex]

        if (match.hasBye) return ReduceOutcome.Err(BracketError.ByeMatch)
        if (match.winnerId != null) return ReduceOutcome.Err(BracketError.MatchAlreadyReported)
        if (!match.isPaired) return ReduceOutcome.Err(BracketError.UnpairedMatch)

        val slotA = match.slotA as Slot.Player
        val slotB = match.slotB as Slot.Player
        if (winnerId != slotA.participantId && winnerId != slotB.participantId) {
            return ReduceOutcome.Err(BracketError.WinnerNotInMatch)
        }

        val newRounds = state.rounds.withWinner(roundIndex, matchIndex, winnerId)
        val isFinal = roundIndex == state.rounds.lastIndex
        return ReduceOutcome.Ok(
            BracketState(
                rounds = newRounds,
                status = if (isFinal) BracketStatus.FINISHED else BracketStatus.IN_PROGRESS,
            ),
        )
    }

    private fun locate(state: BracketState, matchId: String): Pair<Int, Int>? =
        state.rounds.firstNotNullOfOrNull { round ->
            val idx = round.matches.indexOfFirst { it.id == matchId }
            if (idx >= 0) round.index to idx else null
        }
}
