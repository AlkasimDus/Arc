package com.arc.app.feature.championleague.domain

/**
 * League table computation — standard football scoring (W3/D1/L0).
 *
 * Ordering (product decision2026-12-17): points → goal difference →
 * head-to-head (mini round-robin among the tied group) → joined_at seed order.
 * Zones: placements1–8 direct R16 ·9–24 playoff ·25–36 eliminated.
 */
object LeagueStandings {

    fun compute(
        players: List<LeaguePlayer>,
        fixtures: List<LeagueFixture>,
        results: List<MatchResult>,
    ): List<LeagueStanding> {
        val byId = players.associateBy { it.id }
        val resultMap = results.associate { (it.homeId to it.awayId) to it }

        data class Acc(
            var p: Int =0, var w: Int =0, var d: Int =0, var l: Int =0,
            var gf: Int =0, var ga: Int =0,
        )
        val acc = players.associate { it.id to Acc() }.toMutableMap()

        for (f in fixtures) {
            val r = resultMap[f.homeId to f.awayId] ?: continue
            val home = acc[r.homeId] ?: continue
            val away = acc[r.awayId] ?: continue
            home.p++; away.p++
            home.gf += r.homeGoals; home.ga += r.awayGoals
            away.gf += r.awayGoals; away.ga += r.homeGoals
            when {
                r.homeGoals > r.awayGoals -> { home.w++; away.l++ }
                r.homeGoals < r.awayGoals -> { away.w++; home.l++ }
                else -> { home.d++; away.d++ }
            }
        }

        val unsorted = players.map { pl ->
            val a = acc.getValue(pl.id)
            LeagueStanding(
                player = pl,
                played = a.p, won = a.w, drawn = a.d, lost = a.l,
                gf = a.gf, ga = a.ga,
                points = a.w *3 + a.d,
                zone = LeagueZone.DIRECT_R16, // assigned after ordering
            )
        }

        val ordered = unsorted.sortedWith(
            Comparator { a, b ->
                val byPts = b.points - a.points
                if (byPts !=0) byPts
                else {
                    val byGd = b.goalDifference - a.goalDifference
                    if (byGd !=0) byGd
                    else a.player.seedOrder - b.player.seedOrder
                }
            },
        )
        // Refine tied groups (equal points AND equal GD) by head-to-head mini-table.
        val refined = ordered.toMutableList()
        var i =0
        while (i < refined.size) {
            var j = i +1
            while (j < refined.size &&
                refined[j].points == refined[i].points &&
                refined[j].goalDifference == refined[i].goalDifference
            ) j++
            if (j - i >1) {
                val group = refined.subList(i, j).sortedBy { it.player.seedOrder }
                val h2hOrder = sortByHeadToHead(group, fixtures, resultMap)
                for (k in h2hOrder.indices) refined[i + k] = h2hOrder[k]
            }
            i = j
        }

        return refined.mapIndexed { index, s ->
            val zone = when (index +1) {
                in 1..8 -> LeagueZone.DIRECT_R16
                in 9..24 -> LeagueZone.PLAYOFF
                else -> LeagueZone.ELIMINATED
            }
            s.copy(zone = zone)
        }
    }

    private fun sortByHeadToHead(
        group: List<LeagueStanding>,
        fixtures: List<LeagueFixture>,
        resultMap: Map<Pair<String, String>, MatchResult>,
    ): List<LeagueStanding> {
        if (group.size ==1) return group
        val ids = group.map { it.player.id }.toSet()
        // Mini-table points/gd using only matches among the group.
        val pts = ids.associateWith {0 }.toMutableMap()
        val gd = ids.associateWith {0 }.toMutableMap()
        for (f in fixtures) {
            if (f.homeId !in ids || f.awayId !in ids) continue
            val r = resultMap[f.homeId to f.awayId] ?: continue
            gd[f.homeId] = gd.getValue(f.homeId) + (r.homeGoals - r.awayGoals)
            gd[f.awayId] = gd.getValue(f.awayId) + (r.awayGoals - r.homeGoals)
            when {
                r.homeGoals > r.awayGoals -> pts[f.homeId] = pts.getValue(f.homeId) +3
                r.homeGoals < r.awayGoals -> pts[f.awayId] = pts.getValue(f.awayId) +3
                else -> {
                    pts[f.homeId] = pts.getValue(f.homeId) +1
                    pts[f.awayId] = pts.getValue(f.awayId) +1
                }
            }
        }
        return group.sortedWith(
            Comparator { a, b ->
                val byPts = pts.getValue(b.player.id) - pts.getValue(a.player.id)
                if (byPts !=0) byPts
                else {
                    val byGd = gd.getValue(b.player.id) - gd.getValue(a.player.id)
                    if (byGd !=0) byGd
                    else a.player.seedOrder - b.player.seedOrder
                }
            },
        )
    }
}
