package com.arc.app.feature.championleague.domain

/**
 * Builds the knockout ladder from final (or projected) league placements —
 * faithful to the real UEFA Champions League structure:
 *
 * - Playoff:9th–24th place, seeded (9v24,10v23,…,16v17) →8 ties.
 * - Round of16: league top8 (seeded1–8) vs the8 playoff winners
 *   (seed k faces the winner of playoff pair k).
 * - Quarter-finals: adjacent R16 winners (1v2,3v4,5v6,7v8 bracket halves).
 * - Semi-finals: adjacent QF winners. - Final: adjacent SF winners.
 *
 * Totals: playoff8 + R168 + QF4 + SF2 + F1 =23 ties
 * (league144 +23 =167 matches for the whole competition).
 */
object KnockoutGenerator {

    const val PLAYOFF_FIRST =9
    const val PLAYOFF_LAST =24

    fun generate(standings: List<LeagueStanding>): KnockoutTree {
        // Pre-join the table holds the35 NPCs (your slot fills in on join);
        // everything the ladder indexes (top8 + placements9–24) exists from24 up.
        require(standings.size >=24) {
            "need at least24 standings for the ladder, got ${standings.size}"
        }

        val playoffs = (0 until 8).map { k ->
            val homePlace = PLAYOFF_FIRST + k //9..16
            val awayPlace = PLAYOFF_LAST - k //24..17
            KnockoutTie(
                round = KnockoutRound.PLAYOFF,
                slot = k,
                home = KnockoutTeam.fromStanding(standings[homePlace -1], homePlace),
                away = KnockoutTeam.fromStanding(standings[awayPlace -1], awayPlace),
            )
        }

        val r16 = (0 until 8).map { k ->
            val topPlace = k +1
            KnockoutTie(
                round = KnockoutRound.R16,
                slot = k,
                home = KnockoutTeam.fromStanding(standings[topPlace -1], topPlace),
                away = winnerOf(playoffs[k]),
            )
        }

        val qf = (0 until 4).map { i ->
            KnockoutTie(KnockoutRound.QUARTER_FINAL, i, winnerOf(r16[2 * i]), winnerOf(r16[2 * i +1]))
        }
        val sf = (0 until 2).map { i ->
            KnockoutTie(KnockoutRound.SEMI_FINAL, i, winnerOf(qf[2 * i]), winnerOf(qf[2 * i +1]))
        }
        val final = KnockoutTie(KnockoutRound.FINAL,0, winnerOf(sf[0]), winnerOf(sf[1]))

        return KnockoutTree(playoffs, r16, qf, sf, final)
    }

    /** Placeholder team standing in for "winner of <tie>" until it is played. */
    fun winnerOf(tie: KnockoutTie): KnockoutTeam = KnockoutTeam(
        id = "winner:${tie.round.name.lowercase()}:${tie.slot}",
        name = "Winner: ${tie.home.seed}v${tie.away.seed}",
        seed = minOf(tie.home.seed, tie.away.seed),
    )
}
