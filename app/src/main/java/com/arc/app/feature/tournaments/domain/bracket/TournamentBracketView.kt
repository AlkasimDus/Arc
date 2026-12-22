package com.arc.app.feature.tournaments.domain.bracket

import com.arc.app.feature.tournaments.domain.TournamentStatus

/**
 * SCR-11 display projection: [BracketState] resolved against participant
 * names/identity so the screen renders without touching the engine types
 * directly. Produced by the bracket repository (mock until the admin phase).
 */
data class BracketPlayer(
    val participantId: String,
    val displayName: String,
    val seed: Int,
    val isYou: Boolean,
)

/** One side of a match card: seated player, bye ("Advance") or pending. */
sealed interface BracketSlotView {
    data class Seated(val player: BracketPlayer) : BracketSlotView
    data object Advance : BracketSlotView
    data object Pending : BracketSlotView
}

data class BracketMatchView(
    val id: String,
    val roundIndex: Int,
    val slotA: BracketSlotView,
    val slotB: BracketSlotView,
    val winnerId: String?,
) {
    val isBye: Boolean
        get() = slotA is BracketSlotView.Advance || slotB is BracketSlotView.Advance

    /** Both sides seated and no winner yet — the only reportable state. */
    val isReportable: Boolean
        get() = winnerId == null &&
            slotA is BracketSlotView.Seated &&
            slotB is BracketSlotView.Seated
}

data class BracketRoundView(
    val index: Int,
    val matches: List<BracketMatchView>,
)

data class TournamentBracketView(
    val tournamentId: String,
    val tournamentName: String,
    val tournamentStatus: TournamentStatus,
    /** Null when the bracket does not exist yet (OPEN / cancelled). */
    val bracketStatus: BracketStatus?,
    val rounds: List<BracketRoundView>,
    /** Organizer + started + bracket still in progress (FR-TO-04). */
    val canReport: Boolean,
    /** Your earliest unplayed match — auto-highlighted per docs/04 SCR-11. */
    val yourNextMatchId: String?,
) {
    /** True when there is a bracket to draw (started / finished tournaments). */
    val hasBracket: Boolean get() = rounds.isNotEmpty()
}

object BracketLabels {
    /**
     * Round heading:1 → Final,2 → Semi-finals,4 → Quarter-finals,
     * otherwise "Round of N" where N = remaining players (matches ×2).
     */
    fun roundTitle(matchCount: Int): String = when (matchCount) {
        1 -> "Final"
        2 -> "Semi-finals"
        4 -> "Quarter-finals"
        else -> "Round of ${matchCount *2}"
    }
}
