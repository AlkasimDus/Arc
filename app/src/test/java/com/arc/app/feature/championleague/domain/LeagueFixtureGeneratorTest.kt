package com.arc.app.feature.championleague.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LeagueFixtureGeneratorTest {

    private fun players(): List<LeaguePlayer> =
        (1..LeagueFixtureGenerator.PLAYER_COUNT).map {
            LeaguePlayer(id = "p%02d".format(it), name = "Player $it", seedOrder = it)
        }

    @Test
    fun `generates144 matches with each player facing2 opponents from every pot`() {
        val schedule = LeagueFixtureGenerator.generate(players())

        assertEquals(LeagueFixtureGenerator.LEAGUE_MATCHES, schedule.fixtures.size)
        assertTrue("matchdays should be8 or9, was ${schedule.matchdays}", schedule.matchdays in 8..9)

        val opponents = players().associate { it.id to mutableListOf<String>() }
        for (f in schedule.fixtures) {
            assertTrue("self match", f.homeId != f.awayId)
            opponents.getValue(f.homeId) += f.awayId
            opponents.getValue(f.awayId) += f.homeId
        }

        val byId = players().associateBy { it.id }
        for ((id, opps) in opponents) {
            assertEquals("player $id match count", LeagueFixtureGenerator.MATCHES_PER_PLAYER, opps.size)
            assertEquals("player $id duplicate opponents", opps.size, opps.toSet().size)
            val counts = opps.groupingBy { LeagueFixtureGenerator.potOf(byId.getValue(it).seedOrder) }
                .eachCount()
            assertEquals(
                "player $id opponents per pot",
                mapOf(1 to 2,2 to 2,3 to 2,4 to 2),
                counts,
            )
        }
    }

    @Test
    fun `no pairing repeats and each player plays at most once per matchday`() {
        val schedule = LeagueFixtureGenerator.generate(players())

        val pairs = schedule.fixtures.map {
            setOf(it.homeId, it.awayId)
        }
        assertEquals("duplicate pairings", pairs.size, pairs.toSet().size)

        val perDay = mutableMapOf<String, MutableSet<String>>()
        for (f in schedule.fixtures) {
            val home = perDay.getOrPut(f.matchday.toString()) { mutableSetOf() }
            assertTrue("home plays twice on day ${f.matchday}", home.add(f.homeId))
            val away = perDay.getValue(f.matchday.toString())
            assertTrue("away plays twice on day ${f.matchday}", away.add(f.awayId))
        }
    }

    @Test
    fun `generation is deterministic`() {
        val a = LeagueFixtureGenerator.generate(players())
        val b = LeagueFixtureGenerator.generate(players().shuffled())
        assertEquals(a, b)
    }
}
