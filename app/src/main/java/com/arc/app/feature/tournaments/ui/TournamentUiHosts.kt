package com.arc.app.feature.tournaments.ui

import androidx.compose.runtime.*
import com.arc.app.feature.tournaments.domain.*
import com.arc.app.feature.tournaments.domain.bracket.BracketLabels
import kotlin.math.max

/** Route strings identical to the existing shell destinations. */
object TournamentUiRoutes {
    const val LIST = "tournaments"
    const val CHAMPION_LEAGUE = "tournaments/champion-league"
    const val DETAIL_PATTERN = "tournaments/{id}"
    const val BRACKET_PATTERN = "tournaments/{id}/bracket"
    fun detail(id: String) = "tournaments/$id"
    fun bracket(id: String) = "tournaments/$id/bracket"
}

/** Deterministic ARC-72 preview state owned by ui/ (P3 swaps in TournamentRpc). */
object Samples {
    const val YOU = "you"; const val CLUBS = 36
    val base: Long get() = System.currentTimeMillis() + 86_400_000L
    fun clubs() = (1..CLUBS).map { s ->
        if (s == CLUBS) TeamRef(YOU, "Alkasim", "AL", s) else TeamRef("club-$s", "Arc FC ${"%02d".format(s)}", "C$s".take(2), s)
    }
    fun participants(n: Int = 12) = (1..n).map { s ->
        Participant(if (s == 1) YOU else "p-$s", if (s == 1) "Alkasim" else "Player $s", if (s == 1) "AL" else "P$s".take(2), s, base + s * 60_000L)
    }
    fun tournaments() = listOf(
        Tournament("t-league", "Arc Champion League", "36 clubs, nine matchdays, one crown. Top eight reach the Round of 16.", TournamentFormat.LEAGUE_KNOCKOUT,
            "W3 · D1 · L0 · Ties on points, GD, head-to-head, then seed.", TournamentStatus.OPEN, 36, 12, base + 3_600_000L, false, true),
        Tournament("t-single", "Saturday Knockout Cup", "Single elimination, winner-only bracket — pick the winner, no scores.", TournamentFormat.SINGLE_ELIM,
            "Join order seeds the bracket. Byes advance automatically.", TournamentStatus.OPEN, 16, 16, base + 2_520_000L, false, false),
        Tournament("t-organizer", "Katsina 1v1 Showdown", "Organizer view with Start and Cancel actions.", TournamentFormat.SINGLE_ELIM,
            "Winner recorded per match.", TournamentStatus.OPEN, 8, 6, System.currentTimeMillis() + 42_000L, true, true),
        Tournament("t-started", "Sunday Elite Bracket", "Bracket is live — report results match by match.", TournamentFormat.SINGLE_ELIM,
            "Winner-only reporting; final winner becomes champion.", TournamentStatus.STARTED, 8, 8, System.currentTimeMillis() - 3_600_000L, true, true),
        Tournament("t-finished", "August Champions Cup", "Season complete — view the final ladder.", TournamentFormat.LEAGUE_KNOCKOUT,
            "W3 · D1 · L0.", TournamentStatus.FINISHED, 36, 36, System.currentTimeMillis() - 86_400_000L, false, true, YOU),
        Tournament("t-cancelled", "Midnight Sprint", "Cancelled by the organizer before kick-off.", TournamentFormat.SINGLE_ELIM,
            "Single elimination.", TournamentStatus.CANCELLED, 8, 4, System.currentTimeMillis() - 172_800_000L, false, true),
    )
    fun tournament(id: String) = tournaments().firstOrNull { it.id == id } ?: tournaments().first()
    fun bracket(): List<BracketRound> {
        val p = clubs().take(8)
        fun bm(id: String, r: Int, slot: Int, a: TeamRef?, b: TeamRef?, win: String? = null, st: MatchState = MatchState.READY, your: Boolean = false) =
            BracketMatch(id, r, slot, a?.seed, a, b?.seed, b, win, st, your)
        val qf = (0 until 4).map { i -> bm("r0m$i", 0, i, p[2 * i], p[2 * i + 1], if (i < 2) p[2 * i].id else null, if (i < 2) MatchState.DECIDED else MatchState.READY, i == 0) }
        val sf = listOf(bm("r1m0", 1, 0, p[0], p[2], p[0].id, MatchState.DECIDED, true), bm("r1m1", 1, 1, null, null, null, MatchState.PENDING))
        val fin = bm("r2m0", 2, 0, null, null, null, MatchState.TBD)
        val bye = BracketMatch("r0bye", 0, 4, 9, p[0], null, null, p[0].id, MatchState.BYE)
        return listOf(BracketRound(BracketLabels.roundTitle(5), qf + bye), BracketRound(BracketLabels.roundTitle(2), sf), BracketRound(BracketLabels.roundTitle(1), listOf(fin)))
    }
    fun season(): LeagueSeason {
        val clubs = clubs()
        val standings = clubs.map { c ->
            val s = c.seed ?: 1; val w = when { s <= 8 -> 7; s <= 24 -> 4; else -> 1 }; val d = 1; val l = 9 - w - d
            val gf = w * 3 + d; val ga = l * 2 + d
            StandingsRow(s, c, 9, w, d, l, gf, ga, gf - ga, w * 3 + d,
                when { s <= 8 -> Zone.TOP_8; s <= 24 -> Zone.MID_9_24; else -> Zone.BOTTOM_25_36 })
        }
        val you = clubs.last()
        val fixtures = (1..9).flatMap { day -> (0 until CLUBS / 2).map { slot ->
            val h = clubs[(day * 3 + slot * 2) % (CLUBS - 1)]
            val a = clubs[(CLUBS - 2 - (h.seed ?: 1) + slot) % (CLUBS - 1)]
            val opp = if (h.id == you.id) a else h
            val played = day <= 3
            Fixture("md${day}m$slot", day, opp, if (h.id == you.id) HomeAway.HOME else HomeAway.AWAY,
                if (h.id == you.id) "Arc Arena" else "Away Ground", base + day * 86_400_000L + slot * 60_000L,
                if (played) "${2 + slot % 3}-${slot % 2}" else null, if (played) (if (slot % 2 == 0) "W" else "D") else null,
                if (played) FixtureStatus.FINISHED else FixtureStatus.SCHEDULED, h, a)
        } }
        val ko = buildList {
            (0 until 4).forEach { add(KnockoutTie("po$it", Round.PLAYOFF, "Winner: ${9 + it}v${24 - it}", true)) }
            (0 until 8).forEach { add(KnockoutTie("r16$it", Round.ROUND_OF_16, "Winner: PO${it + 1} v ${it + 1}", true)) }
            (0 until 4).forEach { add(KnockoutTie("qf$it", Round.QUARTER_FINAL, "Winner: R16-${2 * it + 1} v R16-${2 * it + 2}", true)) }
            (0 until 2).forEach { add(KnockoutTie("sf$it", Round.SEMI_FINAL, "Winner: QF${2 * it + 1} v QF${2 * it + 2}", true)) }
            add(KnockoutTie("f", Round.FINAL, "Winner: SF1 v SF2", true))
        }
        return LeagueSeason("acl-2026", "Arc Champion League · 2026 Season", standings, fixtures, ko, base + 86_400_000L)
    }
}

@Composable fun S1Host(onNavigate: (String) -> Unit) {
    var s by remember { mutableStateOf(S1State(result = TournamentResult.Success(Samples.tournaments()))) }
    S1Screen(s, { s = s.copy(tab = it, status = null) }, { onNavigate(TournamentUiRoutes.detail(it)) },
        { onNavigate(TournamentUiRoutes.CHAMPION_LEAGUE) },
        { s = s.copy(result = TournamentResult.Success(Samples.tournaments())) },
        { s = s.copy(sheet = it) }, { s = s.copy(sort = it) }, { s = s.copy(status = it) })
}
@Composable fun S2Host(tournamentId: String, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    var t by remember(tournamentId) { mutableStateOf(Samples.tournament(tournamentId)) }
    var people by remember(tournamentId) { mutableStateOf(Samples.participants(t.participantCount)) }
    var s by remember(tournamentId) { mutableStateOf(S2State(now = System.currentTimeMillis())) }
    fun commit(u: Tournament) { t = u; s = s.copy(result = TournamentResult.Success(u), participants = people, dialog = null) }
    S2Screen(s.copy(result = TournamentResult.Success(t), participants = people), System.currentTimeMillis(), onBack,
        { s = s.copy(result = TournamentResult.Success(t)) }, { s = s.copy(tab = it) }, { s = s.copy(dialog = it) },
        { d -> when (d) {
            S2Dlg.JOIN -> if (t.participantCount < t.maxParticipants) {
                people = people + Participant(Samples.YOU, "Alkasim", "AL", people.size + 1, System.currentTimeMillis())
                commit(t.copy(isParticipant = true, participantCount = people.size))
            }
            S2Dlg.LEAVE -> { people = people.filterNot { it.id == Samples.YOU }; commit(t.copy(isParticipant = false, participantCount = people.size)) }
            S2Dlg.START -> commit(t.copy(status = TournamentStatus.STARTED))
            S2Dlg.CANCEL -> commit(t.copy(status = TournamentStatus.CANCELLED))
        } }, { onNavigate(TournamentUiRoutes.bracket(t.id)) }, { onNavigate(TournamentUiRoutes.CHAMPION_LEAGUE) })
}
@Composable fun S3Host(tournamentId: String, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    val t = remember(tournamentId) { Samples.tournament(tournamentId) }; val players = remember { Samples.clubs().associateBy { it.id } }
    var rounds by remember { mutableStateOf(Samples.bracket()) }; var champion by remember { mutableStateOf<String?>(null) }
    var s by remember { mutableStateOf(S3State(t.id, t.name, t.status, null, players, t.isOrganizer && t.status == TournamentStatus.STARTED, t.championId)) }
    S3Screen(s.copy(result = TournamentResult.Success(rounds), championId = champion ?: t.championId,
        status = if (champion != null) TournamentStatus.FINISHED else s.status), onBack,
        { rounds = Samples.bracket() }, { s = s.copy(reportingId = it) }, { s = s.copy(reportingId = null) },
        { mid, wid -> rounds = applyWinner(rounds, mid, wid); if (rounds.last().matches.any { it.id == mid }) champion = wid; s = s.copy(reportingId = null) },
        { onNavigate(TournamentUiRoutes.detail(t.id)) })
}
private fun applyWinner(rounds: List<BracketRound>, mid: String, wid: String): List<BracketRound> {
    var rIdx = -1; var mIdx = -1
    rounds.forEachIndexed { r, rd -> rd.matches.forEachIndexed { m, x -> if (x.id == mid) { rIdx = r; mIdx = m } } }
    if (rIdx < 0) return rounds
    val src = rounds[rIdx].matches[mIdx]; if (!tReportable(src)) return rounds
    val win = if (src.playerA?.id == wid) src.playerA else src.playerB; if (win?.id != wid) return rounds
    val a = rounds.mapIndexed { r, rd -> if (r != rIdx) rd else rd.copy(matches = rd.matches.mapIndexed { m, x -> if (m == mIdx) x.copy(winnerId = wid, state = MatchState.DECIDED) else x }) }
    if (rIdx + 1 >= a.size) return a
    val next = mIdx / 2; val intoA = mIdx % 2 == 0
    return a.mapIndexed { r, rd -> if (r != rIdx + 1) rd else rd.copy(matches = rd.matches.mapIndexed { m, x ->
        if (m != next) x else if (intoA) x.copy(playerA = win, seedA = win.seed, state = MatchState.PENDING) else x.copy(playerB = win, seedB = win.seed, state = MatchState.PENDING)
    }) }
}
@Composable fun S4Host(onBack: () -> Unit) {
    val season = remember { Samples.season() }
    var s by remember { mutableStateOf(S4State(TournamentResult.Success(season), now = System.currentTimeMillis())) }
    S4Screen(s, onBack, { s = s.copy(result = TournamentResult.Success(season)) }, { s = s.copy(tab = it) }, { s = s.copy(fixtureId = it) })
}
