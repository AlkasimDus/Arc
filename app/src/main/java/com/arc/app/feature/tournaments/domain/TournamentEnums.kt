package com.arc.app.feature.tournaments.domain

/** Tournament formats use stable wire names; the UI consumes the enum, not raw strings. */
enum class TournamentFormat(val wireValue: String) {
    LEAGUE_KNOCKOUT("league_knockout"),
    SINGLE_ELIM("single_elim"),
    DOUBLE_ELIM("double_elim"),
    ROUND_ROBIN("round_robin");

    companion object {
        fun fromWire(value: String): TournamentFormat? = when (value) {
            // Existing V1 database spelling (docs/07-database.md §2.2).
            "single_elimination" -> SINGLE_ELIM
            else -> entries.firstOrNull { it.wireValue == value }
        }
    }
}

/** S1 list selector; distinct from the format-driven tournament tabs. */
enum class TournamentTab { OPEN, MINE }

/** The three tabs explicitly named for the Arc Champion League (S4). */
enum class LeagueTab { STANDINGS, FIXTURES, KNOCKOUT }

/** Format-driven tabs. The bracket is a separate S3 surface for elimination formats. */
enum class Tab { STANDINGS, FIXTURES, KNOCKOUT, BRACKET }

/** S4 placement bands, inclusive at both ends. */
enum class Zone { TOP_8, MID_9_24, BOTTOM_25_36 }

typealias LeagueZone = Zone

/** Fixture lifecycle; a result chip is separate from the fixture's lifecycle. */
enum class FixtureStatus {
    SCHEDULED,
    LIVE,
    FINISHED,
    POSTPONED,
    CANCELLED;

    companion object {
        val UPCOMING: FixtureStatus = SCHEDULED
        val IN_PROGRESS: FixtureStatus = LIVE
        val COMPLETED: FixtureStatus = FINISHED
    }
}

enum class HomeAway { HOME, AWAY }

/** Knockout rounds shown in S3/S4. Earlier rounds are available for larger brackets. */
enum class Round {
    PLAYOFF,
    ROUND_OF_64,
    ROUND_OF_32,
    ROUND_OF_16,
    QUARTER_FINAL,
    SEMI_FINAL,
    FINAL;

    companion object {
        val PLAYOFFS: Round = PLAYOFF
        val R64: Round = ROUND_OF_64
        val R32: Round = ROUND_OF_32
        val R16: Round = ROUND_OF_16
        val QF: Round = QUARTER_FINAL
        val SF: Round = SEMI_FINAL
    }
}

/** Winner-only bracket states (no match score is stored in a bracket match). */
enum class MatchState { PENDING, READY, DECIDED, BYE, TBD }

/** Error codes from the frozen P1 repository contract. */
enum class TournamentErrorCode {
    NETWORK,
    AUTH_REQUIRED,
    NOT_FOUND,
    FORBIDDEN,
    TOURNAMENT_FULL,
    INVALID_PHASE,
    INVALID_WINNER,
    RATE_LIMITED,
}
