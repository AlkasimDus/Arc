package com.arc.app.feature.tournaments.data

import com.arc.app.feature.tournaments.domain.*

/**
 * International-standard showcase seed: ONE tournament (Arc Champions Cup),
 * 36 varied players, 18 scored fixtures across 9 matchdays, and a fully named
 * knockout bracket (no "Winner: 9v24" placeholders). Owned by data; the UI
 * renders this projection verbatim.
 */
object ArcChampionsCupSeed {
    const val TOURNAMENT_ID = "arc-champions-cup"
    const val YOU_ID = "p-9"
    const val YOU_SEED = 9
    private const val PRIZE = "\$500"
    private const val PLAYERS = 64
    private const val REGISTERED = 48
    private const val DAY = 86_400_000L
    private const val KICKOFF = 1798302480000L // Sat 26 Dec 2026 16:28 UTC

    /** "name,points,won,drawn,gf,ga" — 9 played each, all rows distinct. */
    private val ROWS = listOf(
        "KaiserFC,15,5,0,16,8", "NeoKeeper,13,4,1,14,7", "RiftRovers,12,4,0,13,7",
        "VoltStrikers,11,3,2,12,7", "AtlasUnited,11,3,2,11,7", "NovaPulse,10,3,1,12,9",
        "IronVale,10,3,1,10,8", "StormBreakers,9,3,0,11,10", "ZenithFC,8,2,2,9,9",
        "ShadowFox,8,2,2,8,9", "TitanCore,7,2,1,9,11", "BlueHarbor,7,2,1,8,11",
        "CrimsonAce,6,2,0,8,12", "SolarFalcon,6,1,3,7,12", "FrostByte,5,1,2,7,13",
        "GoldVipers,5,1,2,6,13", "ApexLegion,5,1,2,5,12", "EchoKnights,4,1,1,6,13",
        "PulseRangers,4,1,1,5,12", "DarkMatter,4,1,1,4,11", "OmegaFive,4,0,4,6,14",
        "SwiftHawks,4,0,4,5,13", "DeltaNine,4,0,4,4,12", "LunarWolves,3,1,0,5,13",
        "CobaltFire,3,0,3,6,15", "RedPhoenix,3,0,3,5,14", "SilverLions,3,0,3,4,13",
        "NordicStorm,3,0,3,3,12", "UrbanFury,2,0,2,5,15", "PrimeCardinals,2,0,2,4,14",
        "SableRiders,2,0,2,3,13", "CopperShields,2,0,2,2,12", "VortexNine,1,0,1,4,15",
        "MeteorCity,1,0,1,3,14", "GraniteRovers,1,0,1,2,13", "AlkasimXI,1,0,1,1,12",
    )

    fun teams(): List<TeamRef> = ROWS.mapIndexed { i, row ->
        val name = row.substringBefore(',')
        TeamRef("p-${i + 1}", name, name.take(3).uppercase(), i + 1)
    }

    fun tournament(): Tournament = Tournament(
        id = TOURNAMENT_ID,
        name = "Arc Champions Cup",
        description = "$PRIZE prize · $PLAYERS players · Sat 26 Dec",
        format = TournamentFormat.LEAGUE_KNOCKOUT,
        rules = "League phase · Round of 16 · Quarter-finals · Semi-finals · Final",
        status = TournamentStatus.OPEN,
        maxParticipants = PLAYERS,
        participantCount = REGISTERED,
        startsAt = KICKOFF,
        isParticipant = false,
    )

    fun standings(): List<StandingsRow> {
        val teams = teams()
        return ROWS.mapIndexed { i, row ->
            val p = row.split(',')
            val pts = p[1].toInt(); val w = p[2].toInt(); val d = p[3].toInt(); val gf = p[4].toInt(); val ga = p[5].toInt()
            val seed = i + 1
            val zone = when { seed <= 8 -> Zone.TOP_8; seed <= 24 -> Zone.MID_9_24; else -> Zone.BOTTOM_25_36 }
            StandingsRow(seed, teams[i], 9, w, d, 9 - w - d, gf, ga, gf - ga, pts, zone)
        }
    }

    /** 18 fixtures across MD1–MD9; MD8 is LIVE, MD9 upcoming. */
    private val SCORES = listOf(
        "2-0", "3-1", "1-1", "3-1", "2-1", "1-0", "0-2", "3-2", "2-2",
        "1-0", "2-0", "1-3", "3-0", "2-1", "0-0", "2-1", "1-1", "0-0",
    )

    fun fixtures(): List<Fixture> {
        val t = teams()
        val pairs = listOf(
            0 to 14, 1 to 15, 2 to 3, 0 to 4, 5 to 6, 7 to 8,
            1 to 9, 2 to 10, 3 to 11, 4 to 12, 0 to 13, 6 to 16,
            5 to 17, 7 to 18, 8 to 19, 1 to 2, 0 to 1, 3 to 4,
        )
        return pairs.mapIndexed { i, (h, a) ->
            val day = i / 2 + 1
            val score = SCORES[i]
            val home = t[h]; val away = t[a]
            val status = when {
                day <= 7 -> FixtureStatus.FINISHED
                day == 8 -> FixtureStatus.LIVE
                else -> FixtureStatus.SCHEDULED
            }
            val chip = if (status == FixtureStatus.FINISHED) {
                val (hg, ag) = score.split('-').map { it.toInt() }
                when { hg > ag -> "W"; hg == ag -> "D"; else -> "L" }
            } else null
            Fixture(
                id = "md$day-m$i", matchday = day, opponent = away,
                kickoffAt = KICKOFF + (day - 8) * DAY, score = score, resultChip = chip,
                status = status, homeTeam = home, awayTeam = away,
            )
        }
    }

    /** Named knockout ladder with real results (R16 → QF → SF → Final). */
    private val BRACKET_SCORES = mapOf(
        "r16-0" to "2-0", "r16-1" to "3-1", "r16-2" to "1-0", "r16-3" to "2-1",
        "r16-4" to "3-2", "r16-5" to "2-0", "r16-6" to "1-1", "r16-7" to "0-2",
        "qf-0" to "2-1", "qf-1" to "3-0", "qf-2" to "1-0", "qf-3" to "2-2",
        "sf-0" to "2-0", "sf-1" to "1-1", "f-0" to "3-1",
    )

    fun bracketScores(): Map<String, String> = BRACKET_SCORES

    fun bracket(): List<BracketRound> {
        val t = teams()
        fun pair(i: Int) = t[2 * i] to t[2 * i + 1]
        fun match(id: String, round: Int, slot: Int, a: TeamRef, b: TeamRef, win: String? = null, yours: Boolean = false) =
            BracketMatch(id, round, slot, a.seed, a, b.seed, b, win,
                if (win != null) MatchState.DECIDED else MatchState.READY, yours,
                when (round) { 0 -> Round.ROUND_OF_16; 1 -> Round.QUARTER_FINAL; 2 -> Round.SEMI_FINAL; else -> Round.FINAL })
        val r16 = (0 until 8).map { i ->
            val (a, b) = pair(i)
            val win = if (i < 4) a.id else b.id
            match("r16-$i", 0, i, a, b, win, a.id == YOU_ID || b.id == YOU_ID)
        }
        val qf = (0 until 4).map { i ->
            val a = if (i % 2 == 0) t[2 * i] else t[2 * i + 1]
            val b = if (i % 2 == 0) t[2 * i + 1] else t[2 * i + 2]
            match("qf-$i", 1, i, a, b, if (i < 2) a.id else null, a.id == YOU_ID || b.id == YOU_ID)
        }
        val sf = listOf(
            match("sf-0", 2, 0, t[0], t[2], t[0].id, true),
            match("sf-1", 2, 1, t[4], t[6], null),
        )
        val fin = match("f-0", 3, 0, t[0], t[4], null, true)
        return listOf(
            BracketRound("Round of 16", r16), BracketRound("Quarter-finals", qf),
            BracketRound("Semi-finals", sf), BracketRound("Final", listOf(fin)),
        )
    }

    /**
     * Detail Overview projection for the shipped "Arc Champions Cup" frame
     * (docs/13-tournament-overview.md): hero subtitle + prize/players/kickoff,
     * the four group rows with their letter crests, and the group's next two
     * kick-offs. [about] and [endDate] are kept for the About surface that the
     * Table tab will host later; the Overview frame does not render them.
     */
    data class GroupStandingRow(
        val rank: Int,
        val team: String,
        val played: Int,
        val won: Int,
        val drawn: Int,
        val lost: Int,
        val gd: Int,
        val points: Int,
        /** Single-letter crest (A/B/C/D) printed in the navy disc — owner frame. */
        val crest: String = team.trim().take(1).uppercase(),
    )

    data class UpcomingFixture(
        val home: String,
        val whenLabel: String,
        val away: String,
        val homeCrest: String = home.trim().take(1).uppercase(),
        val awayCrest: String = away.trim().take(1).uppercase(),
        /** Kickoff line 1 of the orange block ("4:00 PM"). */
        val timeLabel: String = whenLabel.substringBefore(" / ").trim(),
        /** Kickoff line 2 of the orange block ("Sat, 26 Dec"). */
        val dateLabel: String = whenLabel.substringAfter(" / ", "").trim(),
    )

    data class TournamentOverview(
        val subtitle: String,
        val about: String,
        val prize: String,
        val players: Int,
        val startDate: String,
        val endDate: String,
        val groupStandings: List<GroupStandingRow>,
        val upcoming: UpcomingFixture,
        /** The group's next two kick-offs, in the order the owner frame lists them. */
        val upcomingFixtures: List<UpcomingFixture> = listOf(upcoming),
    )

    fun overview(): TournamentOverview = TournamentOverview(
        subtitle = "Battle for Glory • Play. Compete. Win.",
        about = "The Arc Champions Cup is the ultimate eFootball tournament bringing " +
            "together the best players to compete for glory and a $500 prize pool. " +
            "Be part of the action!",
        prize = PRIZE,
        players = PLAYERS,
        startDate = "Sat, 26 Dec",
        endDate = "TBD",
        groupStandings = listOf(
            GroupStandingRow(1, "Alpha FC", 3, 3, 0, 0, 7, 9),
            GroupStandingRow(2, "Beta United", 3, 2, 0, 1, 2, 6),
            GroupStandingRow(3, "City Stars", 3, 1, 0, 2, -1, 3),
            GroupStandingRow(4, "Dream FC", 3, 0, 0, 3, -8, 0),
        ),
        upcoming = UpcomingFixture("Alpha FC", "4:00 PM / Sat, 26 Dec", "Beta United"),
        upcomingFixtures = listOf(
            UpcomingFixture("Alpha FC", "4:00 PM / Sat, 26 Dec", "Beta United"),
            UpcomingFixture("City Stars", "6:00 PM / Sat, 26 Dec", "Dream FC"),
        ),
    )

    data class MatchEvent(val minute: Int, val side: String, val player: String, val description: String)
    data class MatchStat(val label: String, val home: Int, val away: Int)

    fun matchDetail(id: String): MatchDetail? {
        val f = fixtures().firstOrNull { it.id == id } ?: return null
        return MatchDetail(
            id = f.id, tournamentId = TOURNAMENT_ID, homeTeam = f.homeTeam, awayTeam = f.awayTeam,
            status = f.status, kickoffAt = f.kickoffAt, matchday = f.matchday,
            homeScore = f.score?.substringBefore('-')?.toIntOrNull(),
            awayScore = f.score?.substringAfter('-')?.toIntOrNull(),
            winnerId = f.homeTeam?.id?.takeIf { f.resultChip == "W" },
        )
    }

    fun events(id: String): List<MatchEvent> = listOf(
        MatchEvent(12, "home", "K. Sadiq", "Goal · Assist: M. Bello"),
        MatchEvent(34, "away", "T. Okafor", "Yellow card"),
        MatchEvent(58, "home", "M. Bello", "Goal · Volley"),
        MatchEvent(71, "away", "R. Musa", "Goal · Penalty"),
        MatchEvent(88, "home", "K. Sadiq", "Substitution"),
    )

    fun stats(id: String): List<MatchStat> = listOf(
        MatchStat("Possession", 58, 42), MatchStat("Shots", 14, 9),
        MatchStat("On target", 7, 4), MatchStat("Corners", 6, 3), MatchStat("Pass accuracy", 84, 76),
    )
}
