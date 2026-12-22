package com.arc.app.feature.tournaments.domain.bracket

/**
 * Bracket shape generator — participants (join order) → full single-elimination
 * structure for 2..64 players with byes for non-power-of-2 counts
 * (docs/06-architecture.md §6; FR-TO-03).
 *
 * Seeding: standard bracket order, so top seeds receive byes. Round 0 is fully
 * seated (players + bye markers); later rounds start [Slot.Tbd]. Bye winners are
 * seated forward in-memory; the SQL `start_tournament` loop re-derives the same
 * result ("loops until stable" — docs/08-db-verification.md), defense in depth.
 */
object BracketGenerator {

    const val MIN_PARTICIPANTS = 2
    const val MAX_PARTICIPANTS = 64

    fun generate(participantIds: List<String>): BracketState {
        require(participantIds.size in MIN_PARTICIPANTS..MAX_PARTICIPANTS) {
            "participants must be $MIN_PARTICIPANTS..$MAX_PARTICIPANTS, was ${participantIds.size}"
        }

        val n = participantIds.size
        val bracketSize = generateSequence(1) { it * 2 }.first { it >= n }
        val roundCount = Integer.numberOfTrailingZeros(bracketSize) // bracketSize = 2^k
        val order = seedOrder(bracketSize)

        fun seat(position: Int): Slot {
            val seed = order[position]
            return if (seed > n) Slot.Bye else Slot.Player(participantIds[seed - 1], seed)
        }

        val round0 = Round(
            index = 0,
            matches = (0 until bracketSize / 2).map { m ->
                Match(
                    id = matchId(0, m),
                    roundIndex = 0,
                    slotA = seat(2 * m),
                    slotB = seat(2 * m + 1),
                )
            },
        )

        val laterRounds = (1 until roundCount).map { r ->
            Round(
                index = r,
                matches = (0 until bracketSize / 2 / (1 shl r)).map { m ->
                    Match(id = matchId(r, m), roundIndex = r, slotA = Slot.Tbd, slotB = Slot.Tbd)
                },
            )
        }

        // Seat bye winners forward (idempotent with SQL's bye loop — docs/08).
        var rounds: List<Round> = listOf(round0) + laterRounds
        round0.matches.forEachIndexed { m, match ->
            if (match.hasBye) {
                val winner = listOf(match.slotA, match.slotB)
                    .filterIsInstance<Slot.Player>().single().participantId
                rounds = rounds.withWinner(0, m, winner)
            }
        }
        return BracketState(rounds = rounds)
    }

    /**
     * Standard single-elimination position order: seed 1 at the top, each pair
     * (s, size+1-s) meeting as early as possible. e.g. size 8 → [1,8,4,5,2,7,3,6].
     */
    private fun seedOrder(size: Int): List<Int> {
        var order = listOf(1)
        while (order.size < size) {
            val newSize = order.size * 2
            order = order.flatMap { seed -> listOf(seed, newSize + 1 - seed) }
        }
        return order
    }
}
