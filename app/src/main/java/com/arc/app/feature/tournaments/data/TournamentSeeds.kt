package com.arc.app.feature.tournaments.data

import com.arc.app.core.domain.AppResult
import com.arc.app.feature.championleague.data.InMemoryChampionLeagueRepository
import com.arc.app.feature.championleague.domain.KnockoutGenerator
import com.arc.app.feature.championleague.domain.LeagueFixture
import com.arc.app.feature.championleague.domain.LeaguePlayer
import com.arc.app.feature.championleague.domain.LeagueStandings
import com.arc.app.feature.championleague.domain.LeagueZone
import com.arc.app.feature.championleague.domain.MatchResult
import com.arc.app.feature.tournaments.domain.*
import com.arc.app.feature.tournaments.domain.bracket.BracketSlotView

/** Existing demo data, reused rather than duplicated; never substitutes for a live tournament id. */
internal class TournamentSeeds(
    private val mock: MockTournamentRepository = MockTournamentRepository(),
    private val league: InMemoryChampionLeagueRepository = InMemoryChampionLeagueRepository(),
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {
    private val known = setOf("t-kano-weekend", "t-rookie-rumble", "t-kano-masters", "t-friday-knockout", "t-harmattan-league", "t-rainy-season")
    private val accounts = mutableMapOf<String, MockTournamentRepository>()
    private fun mock(owner: String): MockTournamentRepository = synchronized(accounts) { if (owner == "guest") mock else accounts.getOrPut(owner) { MockTournamentRepository() } }
    private val players by lazy { league.players.associateBy { it.id } }
    private val results by lazy { league.results.associateBy { it.homeId to it.awayId } }
    private val standings by lazy { LeagueStandings.compute(league.players, league.fixtures, league.results) }
    private val knockout by lazy { KnockoutGenerator.generate(standings) }
    private val nextMatchday by lazy { nowMillis() + DAY }

    fun isTournament(id: String) = id in known
    fun isSeason(id: String) = id in setOf(SEASON_ID, "arc-champion-league", "tournaments/champion-league", "s4", "season-1", "arc-champion-league-season-1")
    fun isMatch(id: String) = id.startsWith("league:") || id.startsWith("fixture:") || id.startsWith("knockout:") || known.any { id.startsWith("$it:") } || Regex("r[0-9]+m[0-9]+").matches(id)

    suspend fun tournaments(tab: TournamentTab, owner: String = "guest"): List<Tournament> {
        val filter = if (tab == TournamentTab.OPEN) TournamentFilter.OPEN else TournamentFilter.MINE
        val cards = (mock(owner).getTournaments(filter) as? AppResult.Success)?.data.orEmpty()
        return cards.mapNotNull { tournament(it.id, owner) }
    }

    suspend fun tournament(id: String, owner: String = "guest"): Tournament? {
        if (!isTournament(id)) return null
        val d = (mock(owner).getTournament(id) as? AppResult.Success)?.data ?: return null
        val champion = if (d.status == TournamentStatus.FINISHED) (mock(owner).getBracket(id) as? AppResult.Success)?.data?.rounds?.lastOrNull()?.matches?.lastOrNull()?.winnerId else null
        return Tournament(d.id, d.name, d.description, TournamentFormat.fromWire(d.format) ?: TournamentFormat.SINGLE_ELIM, d.rulesText, d.status,
            d.maxParticipants, d.participantCount, d.startsAtMillis, d.isCreator, d.youJoined, champion)
    }

    suspend fun bracket(id: String, owner: String = "guest"): List<BracketRound>? {
        if (!isTournament(id)) return null
        val view = (mock(owner).getBracket(id) as? AppResult.Success)?.data ?: return null
        return view.rounds.map { round -> BracketRound(roundTitle(round.matches.size), round.matches.mapIndexed { slot, match ->
            val a = (match.slotA as? BracketSlotView.Seated)?.player; val b = (match.slotB as? BracketSlotView.Seated)?.player
            val state = when {
                match.isBye -> MatchState.BYE
                match.winnerId != null -> MatchState.DECIDED
                a != null && b != null -> MatchState.READY
                else -> MatchState.TBD
            }
            BracketMatch(matchKey(id, match.id), round.index, slot, a?.seed, a?.let { TeamRef(it.participantId, it.displayName, initials(it.displayName), it.seed) },
                b?.seed, b?.let { TeamRef(it.participantId, it.displayName, initials(it.displayName), it.seed) }, match.winnerId, state,
                a?.isYou == true || b?.isYou == true, roundAt(round.index, view.rounds.size))
        }) }
    }

    fun season(id: String): LeagueSeason? {
        if (!isSeason(id)) return null
        val rows = standings.map { row ->
            StandingsRow(row.player.seedOrder, team(row.player), row.played, row.won, row.drawn, row.lost, row.gf, row.ga, row.goalDifference, row.points,
                when (row.zone) { LeagueZone.DIRECT_R16 -> Zone.TOP_8; LeagueZone.PLAYOFF -> Zone.MID_9_24; LeagueZone.ELIMINATED -> Zone.BOTTOM_25_36 })
        }
        val fixtures = league.fixtures.map(::fixture)
        val ties = (knockout.playoffs + knockout.r16 + knockout.quarterFinals + knockout.semiFinals + knockout.final).map { tie ->
            val round = when (tie.round) {
                com.arc.app.feature.championleague.domain.KnockoutRound.PLAYOFF -> Round.PLAYOFF
                com.arc.app.feature.championleague.domain.KnockoutRound.R16 -> Round.ROUND_OF_16
                com.arc.app.feature.championleague.domain.KnockoutRound.QUARTER_FINAL -> Round.QUARTER_FINAL
                com.arc.app.feature.championleague.domain.KnockoutRound.SEMI_FINAL -> Round.SEMI_FINAL
                com.arc.app.feature.championleague.domain.KnockoutRound.FINAL -> Round.FINAL
            }
            KnockoutTie(knockoutKey(tie.round.name.lowercase(), tie.slot), round, "${tie.home.name} vs ${tie.away.name}", tie.home.id.startsWith("winner:") || tie.away.id.startsWith("winner:"))
        }
        return LeagueSeason(id, "Arc Champion League", rows, fixtures, ties, nextMatchday)
    }

    suspend fun match(id: String, owner: String = "guest"): MatchDetail? {
        val parts = id.split(":")
        val f = if (parts.size == 3 && parts[0] in setOf("league", "fixture")) league.fixtures.firstOrNull { it.homeId == parts[1] && it.awayId == parts[2] } else null
        if (f != null) {
            val r = results[f.homeId to f.awayId]
            return MatchDetail(id, SEASON_ID, team(players.getValue(f.homeId)), team(players.getValue(f.awayId)), fixtureStatus(f, r), kickoffAt = kickoff(f.matchday), matchday = f.matchday,
                homeScore = r?.homeGoals, awayScore = r?.awayGoals, winnerId = r?.let { when { it.homeGoals > it.awayGoals -> it.homeId; it.awayGoals > it.homeGoals -> it.awayId; else -> null } })
        }
        if (parts.size == 3 && parts[0] == "knockout") {
            val tie = (knockout.playoffs + knockout.r16 + knockout.quarterFinals + knockout.semiFinals + knockout.final).firstOrNull { knockoutKey(it.round.name.lowercase(), it.slot) == id } ?: return null
            fun ref(t: com.arc.app.feature.championleague.domain.KnockoutTeam) = if (t.id.startsWith("winner:")) null else TeamRef(t.id, t.name, initials(t.name), t.seed)
            val round = when (tie.round) { com.arc.app.feature.championleague.domain.KnockoutRound.PLAYOFF -> Round.PLAYOFF; com.arc.app.feature.championleague.domain.KnockoutRound.R16 -> Round.ROUND_OF_16; com.arc.app.feature.championleague.domain.KnockoutRound.QUARTER_FINAL -> Round.QUARTER_FINAL; com.arc.app.feature.championleague.domain.KnockoutRound.SEMI_FINAL -> Round.SEMI_FINAL; com.arc.app.feature.championleague.domain.KnockoutRound.FINAL -> Round.FINAL }
            return MatchDetail(id, SEASON_ID, ref(tie.home), ref(tie.away), round = round)
        }
        val tournament = if (parts.size == 2 && isTournament(parts[0])) parts[0] else if (Regex("r[0-9]+m[0-9]+").matches(id)) "t-friday-knockout" else return null
        val matchId = if (parts.size == 2) parts[1] else id
        val view = (mock(owner).getBracket(tournament) as? AppResult.Success)?.data ?: return null
        val m = view.rounds.flatMap { it.matches }.firstOrNull { it.id == matchId } ?: return null
        val a = (m.slotA as? BracketSlotView.Seated)?.player; val b = (m.slotB as? BracketSlotView.Seated)?.player
        return MatchDetail(id, tournament, a?.let { TeamRef(it.participantId, it.displayName, initials(it.displayName), it.seed) }, b?.let { TeamRef(it.participantId, it.displayName, initials(it.displayName), it.seed) },
            if (m.winnerId != null) FixtureStatus.FINISHED else FixtureStatus.SCHEDULED, round = roundAt(m.roundIndex, view.rounds.size), winnerId = m.winnerId,
            canReportResult = view.canReport && m.isReportable)
    }

    suspend fun join(id: String, owner: String = "guest"): Boolean = if (!isTournament(id)) false else mock(owner).joinTournament(id) is AppResult.Success
    suspend fun leave(id: String, owner: String = "guest"): Boolean = if (!isTournament(id)) false else mock(owner).leaveTournament(id) is AppResult.Success
    suspend fun start(id: String, owner: String = "guest"): Boolean = if (!isTournament(id)) false else mock(owner).startTournament(id) is AppResult.Success
    suspend fun cancel(id: String, owner: String = "guest"): Boolean = if (!isTournament(id)) false else mock(owner).cancelTournament(id) is AppResult.Success
    suspend fun report(tournamentId: String, matchId: String, winnerId: String, owner: String = "guest"): Boolean {
        if (!isTournament(tournamentId)) return false
        return mock(owner).reportResult(tournamentId, matchId.removePrefix("$tournamentId:"), winnerId) is AppResult.Success
    }

    private fun fixture(f: LeagueFixture): Fixture {
        val home = team(players.getValue(f.homeId)); val away = team(players.getValue(f.awayId)); val r = results[f.homeId to f.awayId]
        val yours = listOf(f.homeId, f.awayId).contains(InMemoryChampionLeagueRepository.PLAYER_YOU)
        val opponent = if (!yours) null else if (f.homeId == InMemoryChampionLeagueRepository.PLAYER_YOU) away else home
        val homeAway = if (!yours) null else if (f.homeId == InMemoryChampionLeagueRepository.PLAYER_YOU) HomeAway.HOME else HomeAway.AWAY
        val chip = if (r != null && yours) when { r.homeGoals == r.awayGoals -> "D"; (f.homeId == InMemoryChampionLeagueRepository.PLAYER_YOU) == (r.homeGoals > r.awayGoals) -> "W"; else -> "L" } else null
        return Fixture(fixtureKey(f.homeId, f.awayId), f.matchday, opponent, homeAway, kickoffAt = kickoff(f.matchday), score = r?.let { "${it.homeGoals} – ${it.awayGoals}" }, resultChip = chip, status = fixtureStatus(f, r), homeTeam = home, awayTeam = away)
    }
    private fun fixtureStatus(f: LeagueFixture, result: MatchResult?): FixtureStatus = when { result != null -> FixtureStatus.FINISHED; f.matchday <= InMemoryChampionLeagueRepository.PLAYED_MATCHDAYS -> FixtureStatus.POSTPONED; else -> FixtureStatus.SCHEDULED }
    private fun kickoff(matchday: Int) = nextMatchday + (matchday - InMemoryChampionLeagueRepository.PLAYED_MATCHDAYS - 1) * DAY
    private fun team(p: LeaguePlayer) = TeamRef(p.id, p.name, initials(p.name), p.seedOrder)
    private fun initials(name: String) = CountdownFormat.initialsOf(name)

    companion object {
        private const val DAY = 24 * 60 * 60 * 1_000L
        const val SEASON_ID = "champion-league"
        fun fixtureKey(home: String, away: String) = "league:$home:$away"
        fun matchKey(tournament: String, id: String) = "$tournament:$id"
        private fun knockoutKey(round: String, slot: Int) = "knockout:$round:$slot"
    }
}
