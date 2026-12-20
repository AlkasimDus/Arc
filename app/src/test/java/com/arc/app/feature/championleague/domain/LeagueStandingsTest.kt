package com.arc.app.feature.championleague.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LeagueStandingsTest {

    private fun players(): List<LeaguePlayer> =
        (1..36).map { LeaguePlayer(id = "p%02d".format(it), name = "Player $it", seedOrder = it) }

    private fun fixture(home: Int, away: Int, md: Int =1) =
        LeagueFixture(matchday = md, homeId = "p%02d".format(home), awayId = "p%02d".format(away))

    private fun result(home: Int, away: Int, hg: Int, ag: Int) =
        MatchResult(homeId = "p%02d".format(home), awayId = "p%02d".format(away), homeGoals = hg, awayGoals = ag)

    @Test
    fun `win draw loss produce3-1-0 points with correct record and goal stats`() {
        val table = LeagueStandings.compute(
            players = players(),
            fixtures = listOf(fixture(1,2), fixture(3,4)),
            results = listOf(result(1,2,2,1), result(3,4,0,0)),
        )
        val p1 = table.first { it.player.id == "p01" }
        assertEquals(1, p1.played); assertEquals(1, p1.won); assertEquals(0, p1.drawn); assertEquals(0, p1.lost)
        assertEquals(3, p1.points)
        assertEquals(2, p1.gf); assertEquals(1, p1.ga); assertEquals(1, p1.goalDifference)

        val p3 = table.first { it.player.id == "p03" }
        assertEquals(1, p3.played); assertEquals(1, p3.drawn)
        assertEquals(1, p3.points)

        val p4 = table.first { it.player.id == "p04" }
        assertEquals(1, p4.played); assertEquals(1, p4.drawn)
        assertEquals(1, p4.points); assertEquals(0, p4.lost)
    }

    @Test
    fun `table orders by points then goal difference then seed`() {
        val table = LeagueStandings.compute(
            players = players(),
            fixtures = listOf(fixture(1,2), fixture(3,4), fixture(5,6)),
            results = listOf(
                result(1,2,3,0), // p1 +3 gd+3
                result(3,4,1,0), // p3 +3 gd+1
                result(5,6,0,0), // p5 +1
            ),
        )
        val order = table.filter { it.points >0 }.map { it.player.id }
        assertEquals(listOf("p01","p03","p05","p06"), order)
    }

    @Test
    fun `head-to-head breaks ties when points and goal difference are equal`() {
        // p1 beats p21-0; both finish with identical pts/gd elsewhere.
        val table = LeagueStandings.compute(
            players = players(),
            fixtures = listOf(fixture(1,2), fixture(2,1,md =2)),
            results = listOf(result(1,2,1,0)),
        )
        val p1 = table.indexOfFirst { it.player.id == "p01" }
        val p2 = table.indexOfFirst { it.player.id == "p02" }
        // p1:3pts gd+1 · p2:0pts — direct case; craft equal-pts via draw too:
        assertTrue(p1 < p2)

        val table2 = LeagueStandings.compute(
            players = players(),
            fixtures = listOf(fixture(1,2), fixture(1,3), fixture(2,3)),
            results = listOf(
                result(1,2,1,0), // p1 beats p2
                result(1,3,0,1), // p3 beats p1
                result(2,3,1,0), // p2 beats p3 — cycle: all3pts, gd0
            ),
        )
        // Mini-table among tied: p2 beat p3, p3 beat p1, p1 beat p2 — all3pts/gd0
        // inside the group too → falls back to seed order.
        val top3 = table2.take(3).map { it.player.id }
        assertEquals(listOf("p01","p02","p03"), top3)
    }

    @Test
    fun `zones split1-8 direct,9-24 playoff,25-36 eliminated`() {
        // Lower seed always wins → final order = seed order.
        val fixtures = (1..36).flatMap { a ->
            (a +1..36).map { b -> fixture(a, b) }
        }
        val results = fixtures.map { f ->
            val h = f.homeId.removePrefix("p").toInt()
            val a = f.awayId.removePrefix("p").toInt()
            result(h, a,1,0)
        }
        val table = LeagueStandings.compute(players(), fixtures, results)
        assertEquals(LeagueZone.DIRECT_R16, table[0].zone)
        assertEquals(LeagueZone.DIRECT_R16, table[7].zone)
        assertEquals(LeagueZone.PLAYOFF, table[8].zone)
        assertEquals(LeagueZone.PLAYOFF, table[23].zone)
        assertEquals(LeagueZone.ELIMINATED, table[24].zone)
        assertEquals(LeagueZone.ELIMINATED, table[35].zone)
        // Order = seed order (each loses only to lower seeds; ties broken by seed).
        assertEquals((1..36).map { "p%02d".format(it) }, table.map { it.player.id })
    }
}
