package com.arc.app.feature.tournaments.data

import com.arc.app.feature.tournaments.domain.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TournamentSeedsTest {
    private val seeds = TournamentSeeds()

    @Test fun `league seed preserves 36 entrants and W3 D1 L0 zones`() {
        val season = seeds.season(TournamentSeeds.SEASON_ID)!!
        assertEquals(36, season.standings.size)
        val you = season.standings.single { it.club.id == "you" }
        assertEquals(36, you.seed)
        assertEquals(0, you.played)
        assertEquals(listOf(8, 16, 12), listOf(Zone.TOP_8, Zone.MID_9_24, Zone.BOTTOM_25_36).map { zone -> season.standings.count { it.zone == zone } })
        season.standings.forEach { row ->
            assertEquals(row.played, row.won + row.drawn + row.lost)
            assertEquals(row.won * 3 + row.drawn, row.points)
            assertEquals(row.gf - row.ga, row.gd)
        }
    }

    @Test fun `league fixture seed preserves 144 deterministic games and match detail`() = runBlocking {
        val season = seeds.season(TournamentSeeds.SEASON_ID)!!
        assertEquals(144, season.fixtures.size)
        assertEquals(144, season.fixtures.map { it.id }.toSet().size)
        assertNotNull(season.nextMatchdayAt)
        assertTrue(season.fixtures.all { it.kickoffAt != null })
        val all = season.fixtures.flatMap { listOfNotNull(it.homeTeam?.id, it.awayTeam?.id) }
        assertEquals(36, all.toSet().size)
        assertTrue(all.groupingBy { it }.eachCount().values.all { it == 8 })
        val played = season.fixtures.first { it.status == FixtureStatus.FINISHED }
        val detail = seeds.match(played.id)!!
        assertEquals(played.homeTeam, detail.homeTeam)
        assertEquals(played.awayTeam, detail.awayTeam)
        assertNotNull(detail.homeScore)
        assertNotNull(detail.awayScore)
        assertEquals(played.kickoffAt, detail.kickoffAt)
        assertFalse(detail.canReportResult)
        val yours = season.fixtures.first { it.opponent != null && it.status == FixtureStatus.POSTPONED }
        assertEquals(FixtureStatus.POSTPONED, seeds.match(yours.id)!!.status)
        assertNull(seeds.match(yours.id)!!.winnerId)
    }

    @Test fun `knockout seed preserves 8 8 4 2 1 placeholder ladder`() = runBlocking {
        val season = seeds.season(TournamentSeeds.SEASON_ID)!!
        assertEquals(23, season.knockout.size)
        assertEquals(listOf(8, 8, 4, 2, 1), listOf(Round.PLAYOFF, Round.ROUND_OF_16, Round.QUARTER_FINAL, Round.SEMI_FINAL, Round.FINAL).map { round -> season.knockout.count { it.round == round } })
        assertTrue(season.knockout.any { it.label.contains("Winner: 9v24") })
        val tie = season.knockout.first { it.round == Round.ROUND_OF_16 }
        val match = seeds.match(tie.id)!!
        assertEquals(Round.ROUND_OF_16, match.round)
        assertNotNull(match.homeTeam)
        assertNull(match.awayTeam)
    }

    @Test fun `legacy tournament bracket and match detail remain seeded and winner only`() = runBlocking {
        val friday = seeds.bracket("t-friday-knockout")!!
        assertEquals(listOf("Round of 16", "Quarter-finals", "Semi-finals", "Final"), friday.map { it.title })
        assertEquals(listOf(8, 4, 2, 1), friday.map { it.matches.size })
        assertTrue(friday.flatMap { it.matches }.any { it.isYourMatch })
        val match = friday.first().matches.first()
        val detail = seeds.match(match.id)!!
        assertEquals("t-friday-knockout", detail.tournamentId)
        assertEquals(match.playerA, detail.homeTeam)
        assertEquals(match.playerB, detail.awayTeam)
        assertNull(detail.homeScore)
        assertNull(detail.awayScore)
        val harmattan = seeds.tournament("t-harmattan-league")!!
        assertEquals(TournamentStatus.FINISHED, harmattan.status)
        assertEquals("u-1", harmattan.championId)
        assertEquals("u-1", seeds.bracket("t-harmattan-league")!!.last().matches.single().winnerId)
    }

    @Test fun `seed registration state is isolated per account`() = runBlocking {
        assertFalse(seeds.tournament("t-kano-weekend", "a")!!.isParticipant)
        assertTrue(seeds.join("t-kano-weekend", "a"))
        assertTrue(seeds.tournament("t-kano-weekend", "a")!!.isParticipant)
        assertFalse(seeds.tournament("t-kano-weekend", "b")!!.isParticipant)
        assertTrue(seeds.leave("t-kano-weekend", "a"))
        assertFalse(seeds.tournament("t-kano-weekend", "a")!!.isParticipant)
    }
}
