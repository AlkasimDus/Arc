package com.arc.app.feature.tournaments.data

import com.arc.app.feature.tournaments.domain.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TournamentWireTest {
    private val team = TeamRef("u-1", "Kano Striker", "KS", 1, "avatar")

    @Test fun `tournament and bracket codecs preserve identity flags and states`() {
        val tournament = Tournament("t", "Cup", "description", TournamentFormat.SINGLE_ELIM, "rules", TournamentStatus.OPEN, 8, 3, 1_767_225_600_000L, true, true, "u-1")
        assertEquals(tournament, TournamentCodecs.tournament.decode(TournamentCodecs.tournament.encode(tournament)))
        val rounds = listOf(BracketRound("Final", listOf(BracketMatch("m", 0, 0, 1, team, null, null, "u-1", MatchState.BYE, true, Round.FINAL))))
        assertEquals(rounds, TournamentCodecs.bracket.decode(TournamentCodecs.bracket.encode(rounds)))
        val list = listOf(tournament)
        assertEquals(list, TournamentCodecs.tournaments.decode(TournamentCodecs.tournaments.encode(list)))
    }

    @Test fun `season and match codecs round trip without losing scores or winner only flags`() {
        val fixture = Fixture("f", 6, team, HomeAway.HOME, "Kano", 1_767_225_600_000L, "2 – 1", "W", FixtureStatus.FINISHED, team, TeamRef("u-2", "Away"))
        val season = LeagueSeason("s", "Season", listOf(StandingsRow(1, team, 3, 2, 1, 0, 5, 2, 3, 7, Zone.TOP_8)), listOf(fixture), listOf(KnockoutTie("k", Round.FINAL, "Winner: 1v2", true)), 1_767_225_600_000L)
        assertEquals(season, TournamentCodecs.season.decode(TournamentCodecs.season.encode(season)))
        val detail = MatchDetail("m", "t", team, TeamRef("u-2", "Away"), FixtureStatus.FINISHED, 1_767_225_600_000L, "Kano", 6, Round.FINAL, 2, 1, "u-1", true)
        assertEquals(detail, TournamentCodecs.match.decode(TournamentCodecs.match.encode(detail)))
        val winnerOnly = detail.copy(homeScore = null, awayScore = null)
        assertEquals(winnerOnly, TournamentCodecs.match.decode(TournamentCodecs.match.encode(winnerOnly)))
    }

    @Test fun `wire parsing accepts legacy format and unknown fields safely`() {
        val dto = tournamentJson.decodeFromString(TournamentDto.serializer(), """{"id":"t","name":"Cup","format":"single_elimination","status":"open","max_participants":8,"starts_at":"2026-01-01T00:00:00Z","future_field":"ignored"}""")
        assertEquals(TournamentFormat.SINGLE_ELIM, dto.domain().format)
        assertEquals(1_767_225_600_000L, dto.domain().startsAt)
        assertEquals(Round.ROUND_OF_16, roundOf("R16"))
        assertEquals(Round.PLAYOFF, roundOf("PLAYOFFS"))
        assertNull(roundOf("unknown"))
        assertTrue(fixtureStatus("completed") == FixtureStatus.FINISHED)
    }

    @Test fun `transport failures map to the frozen error codes`() {
        assertEquals(TournamentErrorCode.AUTH_REQUIRED, tournamentError(null, null, 401).code)
        assertEquals(TournamentErrorCode.FORBIDDEN, tournamentError("not_tournament_creator", null).code)
        assertEquals(TournamentErrorCode.NOT_FOUND, tournamentError("tournament_not_found", null).code)
        assertEquals(TournamentErrorCode.TOURNAMENT_FULL, tournamentError("participant_limit_exceeded", null).code)
        assertEquals(TournamentErrorCode.INVALID_PHASE, tournamentError("tournament_not_open", null).code)
        assertEquals(TournamentErrorCode.INVALID_WINNER, tournamentError("winner_must_be_a_slot_player", null).code)
        assertEquals(TournamentErrorCode.RATE_LIMITED, tournamentError(null, null, 429).code)
        assertEquals(TournamentErrorCode.NETWORK, tournamentError(null, null, 503).code)
    }
}
