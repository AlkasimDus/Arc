package com.arc.app.feature.championleague.domain

/**
 * Arc Champion League — domain model (docs/04 SCR-09, notebook spec2026-12-17).
 *
 * League phase mimics the UEFA Champions League league stage:
 *36 players,4 seed pots (9 each), every player faces exactly2 opponents
 * from each pot (8 matches total), standard football scoring.
 * Final placement:1–8 direct to Round of16 ·9–24 playoff ·25–36 eliminated.
 */

/** A league participant. [seedOrder]1 = first joined (docs/07: seed = rank by joined_at). */
data class LeaguePlayer(
    val id: String,
    val name: String,
    val seedOrder: Int,
)

/** One league fixture on a matchday (1-based). */
data class LeagueFixture(
    val matchday: Int,
    val homeId: String,
    val awayId: String,
)

/** A played match result (league or knockout). */
data class MatchResult(
    val homeId: String,
    val awayId: String,
    val homeGoals: Int,
    val awayGoals: Int,
)

/** Qualification zone by final league placement (UCL league-stage style). */
enum class LeagueZone { DIRECT_R16, PLAYOFF, ELIMINATED }

/** Aggregated league-table row. */
data class LeagueStanding(
    val player: LeaguePlayer,
    val played: Int,
    val won: Int,
    val drawn: Int,
    val lost: Int,
    val gf: Int,
    val ga: Int,
    val points: Int,
    val zone: LeagueZone,
) {
    val goalDifference: Int get() = gf - ga
}

/** League phase output: fixtures grouped by matchday. */
data class LeagueSchedule(
    val fixtures: List<LeagueFixture>,
    val matchdays: Int,
)

/** Playoff (9th–24th place) pairing. */
data class PlayoffPair(
    val matchday: Int,
    val home: LeagueStanding, // e.g.9th place
    val away: LeagueStanding, // e.g.24th place
)

/** One knockout tie (best-of bracket slot). */
data class KnockoutTie(
    val round: KnockoutRound,
    val slot: Int, //0-based within round
    val home: KnockoutTeam,
    val away: KnockoutTeam,
)

enum class KnockoutRound { PLAYOFF, R16, QUARTER_FINAL, SEMI_FINAL, FINAL }

/** A team in the knockout tree — either a league finisher or a playoff winner. */
data class KnockoutTeam(
    val id: String,
    val name: String,
    /** League placement (1..36) if known, else the placement it advanced from. */
    val seed: Int,
) {
    companion object {
        fun fromStanding(s: LeagueStanding, placement: Int) =
            KnockoutTeam(id = s.player.id, name = s.player.name, seed = placement)
    }
}

/** Full knockout ladder: playoff → R16 → QF → SF → Final (real UCL structure). */
data class KnockoutTree(
    val playoffs: List<KnockoutTie>,
    val r16: List<KnockoutTie>,
    val quarterFinals: List<KnockoutTie>,
    val semiFinals: List<KnockoutTie>,
    val final: KnockoutTie,
) {
    val totalTies: Int
        get() = playoffs.size + r16.size + quarterFinals.size + semiFinals.size +1
}
