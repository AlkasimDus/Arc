package com.arc.app.feature.tournaments.domain

/**
 * SCR-10 detail models (docs/04 §C row SCR-10): everything the detail
 * screen renders beyond the list card. Identity flags ([isCreator],
 * [TournamentParticipant.isYou], [youPaired]) are resolved by the
 * repository — the screen never guesses who "me" is.
 */
data class TournamentParticipant(
    val userId: String,
    val displayName: String,
    /** Join order — doubles as V1 bracket seeding (FR-TO-03). */
    val joinedAtMillis: Long,
    val isYou: Boolean = false,
)

data class TournamentDetail(
    val id: String,
    val name: String,
    val description: String,
    val rulesText: String,
    val format: String,
    val startsAtMillis: Long,
    val status: TournamentStatus,
    val maxParticipants: Int,
    /** Sorted by join order (seeding). */
    val participants: List<TournamentParticipant>,
    val isCreator: Boolean,
    /** True when you are paired in the current bracket round (started only). */
    val youPaired: Boolean,
) {
    val participantCount: Int get() = participants.size
    val youJoined: Boolean get() = participants.any { it.isYou }
    val isFull: Boolean get() = participantCount >= maxParticipants
}

/** Phase of the start countdown — rendered by the screen via string resources. */
sealed interface StartCountdown {
    /** Time left before kick-off, broken into display units. */
    data class Until(val days: Int, val hours: Int, val minutes: Int) : StartCountdown
    data object StartingSoon : StartCountdown
    data object UnderWay : StartCountdown
    data object Hidden : StartCountdown
}

object CountdownFormat {
    /** Pure countdown derivation — unit-tested with fixed clocks (docs/06 §4). */
    fun countdownFor(
        status: TournamentStatus,
        startsAtMillis: Long,
        nowMillis: Long,
    ): StartCountdown = when (status) {
        TournamentStatus.OPEN -> {
            val remaining = startsAtMillis - nowMillis
            if (remaining <=0) StartCountdown.StartingSoon
            else {
                val days = remaining / MILLIS_PER_DAY
                val hours = (remaining % MILLIS_PER_DAY) / MILLIS_PER_HOUR
                val minutes = (remaining % MILLIS_PER_HOUR) / MILLIS_PER_MINUTE
                if (days ==0L && hours ==0L) {
                    if (minutes <=0L) StartCountdown.StartingSoon
                    else StartCountdown.Until(0,0, minutes.toInt())
                } else {
                    StartCountdown.Until(days.toInt(), hours.toInt(), minutes.toInt())
                }
            }
        }
        TournamentStatus.STARTED -> StartCountdown.UnderWay
        TournamentStatus.FINISHED, TournamentStatus.CANCELLED -> StartCountdown.Hidden
    }

    /** Avatar initials: first letters of up to two words, upper-cased. */
    fun initialsOf(displayName: String): String {
        val words = displayName.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return when {
            words.isEmpty() -> "?"
            words.size ==1 -> words[0].take(2).uppercase()
            else -> (words[0].take(1) + words[1].take(1)).uppercase()
        }
    }

    private const val MILLIS_PER_MINUTE =60_000L
    private const val MILLIS_PER_HOUR =60 * MILLIS_PER_MINUTE
    private const val MILLIS_PER_DAY =24 * MILLIS_PER_HOUR
}
