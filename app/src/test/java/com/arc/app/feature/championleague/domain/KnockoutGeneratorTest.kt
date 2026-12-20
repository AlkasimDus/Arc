package com.arc.app.feature.championleague.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KnockoutGeneratorTest {

    /** Standings in final placement order1..36. */
    private fun standings(): List<LeagueStanding> =
        (1..36).map {
            LeagueStanding(
                player = LeaguePlayer("p%02d".format(it), "Player $it", it),
                played =8, won =4, drawn =0, lost =4,
                gf =10, ga =10, points =12,
                zone = when (it) {
                    in 1..8 -> LeagueZone.DIRECT_R16
                    in 9..24 -> LeagueZone.PLAYOFF
                    else -> LeagueZone.ELIMINATED
                },
            )
        }

    @Test
    fun `playoff pairs are the seeded9v24 through16v17 ties`() {
        val tree = KnockoutGenerator.generate(standings())
        assertEquals(8, tree.playoffs.size)
        tree.playoffs.forEachIndexed { k, tie ->
            assertEquals(KnockoutRound.PLAYOFF, tie.round)
            assertEquals(9 + k, tie.home.seed)
            assertEquals(24 - k, tie.away.seed)
            assertEquals("p%02d".format(9 + k), tie.home.id)
            assertEquals("p%02d".format(24 - k), tie.away.id)
        }
    }

    @Test
    fun `r16 seats the top8 against the corresponding playoff winners`() {
        val tree = KnockoutGenerator.generate(standings())
        assertEquals(8, tree.r16.size)
        tree.r16.forEachIndexed { k, tie ->
            assertEquals(KnockoutRound.R16, tie.round)
            assertEquals(k +1, tie.home.seed)
            assertEquals("p%02d".format(k +1), tie.home.id)
            assertEquals("winner:playoff:$k", tie.away.id)
            assertTrue(tie.away.name.startsWith("Winner:"))
        }
    }

    @Test
    fun `ladder counts are playoff8 r168 qf4 sf2 final1 (23 ties =167 matches with league)`() {
        val tree = KnockoutGenerator.generate(standings())
        assertEquals(8, tree.playoffs.size)
        assertEquals(8, tree.r16.size)
        assertEquals(4, tree.quarterFinals.size)
        assertEquals(2, tree.semiFinals.size)
        assertEquals(KnockoutRound.FINAL, tree.final.round)
        assertEquals(23, tree.totalTies)
        assertEquals(
            LeagueFixtureGenerator.LEAGUE_MATCHES + tree.totalTies,
           167,
        )
    }

    @Test
    fun `bracket slots chain winners through qf sf and final`() {
        val tree = KnockoutGenerator.generate(standings())
        tree.quarterFinals.forEachIndexed { i, tie ->
            assertEquals(KnockoutRound.QUARTER_FINAL, tie.round)
            assertEquals("winner:r16:${2 * i}", tie.home.id)
            assertEquals("winner:r16:${2 * i +1}", tie.away.id)
        }
        tree.semiFinals.forEachIndexed { i, tie ->
            assertEquals("winner:quarter_final:${2 * i}", tie.home.id)
            assertEquals("winner:quarter_final:${2 * i +1}", tie.away.id)
        }
        assertEquals("winner:semi_final:0", tree.final.home.id)
        assertEquals("winner:semi_final:1", tree.final.away.id)
    }
}
