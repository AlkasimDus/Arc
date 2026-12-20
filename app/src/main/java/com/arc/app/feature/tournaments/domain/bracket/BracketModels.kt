package com.arc.app.feature.tournaments.domain.bracket

/**
 * Bracket engine models — pure Kotlin, zero dependencies (docs/06-architecture.md §6).
 * Mirrors the `matches` table shape (docs/07-database.md): slot NULL = [Tbd],
 * one-slot match = [Bye] (docs/07 §Bye).
 */
sealed interface Slot {
    /** A seated participant. [seed] = join order (1-based, FR-TO-03 V1 default). */
    data class Player(val participantId: String, val seed: Int) : Slot

    /** No opponent — auto-advance (SCR-11 shows these as "Advance"). */
    data object Bye : Slot

    /** Winner of a prior match not yet determined (later rounds start here). */
    data object Tbd : Slot
}

data class Match(
    val id: String,
    val roundIndex: Int,
    val slotA: Slot,
    val slotB: Slot,
    val winnerId: String? = null,
) {
    /** Both opponents seated — the only state a result may be reported for. */
    val isPaired: Boolean
        get() = slotA is Slot.Player && slotB is Slot.Player

    /** Bye match: one side absent; winner is auto-set at generation. */
    val hasBye: Boolean
        get() = slotA is Slot.Bye || slotB is Slot.Bye
}

data class Round(val index: Int, val matches: List<Match>)

enum class BracketStatus { IN_PROGRESS, FINISHED }

data class BracketState(
    val rounds: List<Round>,
    val status: BracketStatus = BracketStatus.IN_PROGRESS,
)

/**
 * Reducer rejection reasons — the defense-in-depth mirror of the SQL
 * `report_match_result` guards (docs/07-database.md §RPCs).
 */
sealed interface BracketError {
    data object UnknownMatch : BracketError
    data object MatchAlreadyReported : BracketError
    data object TournamentFinished : BracketError
    data object ByeMatch : BracketError
    data object UnpairedMatch : BracketError
    data object WinnerNotInMatch : BracketError
}

sealed interface ReduceOutcome {
    data class Ok(val state: BracketState) : ReduceOutcome
    data class Err(val error: BracketError) : ReduceOutcome
}

/** Stable match identity: `r{roundIndex}m{matchIndex}`. */
internal fun matchId(roundIndex: Int, matchIndex: Int) = "r${roundIndex}m${matchIndex}"

/**
 * Immutable single-authority update: sets the winner of `r{roundIndex}m{matchIndex}`
 * and seats them into the consuming slot of the next round (position math mirrored
 * by SQL `report_match_result` — docs/07 §RPCs). No-op on the final round.
 */
internal fun List<Round>.withWinner(
    roundIndex: Int,
    matchIndex: Int,
    winnerId: String,
): List<Round> {
    val seed = flatMap { round -> round.matches.flatMap { listOf(it.slotA, it.slotB) } }
        .filterIsInstance<Slot.Player>()
        .first { it.participantId == winnerId }
        .seed

    val updated = map { round ->
        if (round.index != roundIndex) round
        else round.copy(
            matches = round.matches.mapIndexed { i, m ->
                if (i == matchIndex) m.copy(winnerId = winnerId) else m
            },
        )
    }

    if (roundIndex + 1 >= updated.size) return updated

    val nextMatchIndex = matchIndex / 2
    val intoSlotA = matchIndex % 2 == 0
    return updated.map { round ->
        if (round.index != roundIndex + 1) round
        else round.copy(
            matches = round.matches.mapIndexed { i, m ->
                when {
                    i != nextMatchIndex -> m
                    intoSlotA -> m.copy(slotA = Slot.Player(winnerId, seed))
                    else -> m.copy(slotB = Slot.Player(winnerId, seed))
                }
            },
        )
    }
}
