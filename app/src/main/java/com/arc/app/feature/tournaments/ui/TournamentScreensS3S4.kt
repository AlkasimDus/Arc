package com.arc.app.feature.tournaments.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.arc.app.feature.tournaments.domain.*
import com.arc.app.feature.tournaments.domain.bracket.BracketLabels
import java.text.DateFormat
import java.util.Date

data class S3State(val id: String = "", val name: String = "Bracket", val status: TournamentStatus = TournamentStatus.STARTED,
    val result: TournamentResult<List<BracketRound>>? = null, val players: Map<String, TeamRef> = emptyMap(),
    val canReport: Boolean = false, val championId: String? = null, val yourNextMatchId: String? = null, val reportingId: String? = null)
fun s3Phase(s: S3State): UIPhase = when (s.result) {
    null -> UIPhase.LOADING; is TournamentResult.Error -> UIPhase.ERROR
    is TournamentResult.OfflineCached -> if (s.result.data.isEmpty()) UIPhase.EMPTY else UIPhase.OFFLINE
    is TournamentResult.Success -> if (s.result.data.isEmpty()) UIPhase.EMPTY else UIPhase.POPULATED
}
private val LadderCol = 196.dp; val WireW = 28.dp; val PillH = 72.dp; val PillGap = 14.dp; val RoundHead = 44.dp

/** S3 — UEFA-style navy ladder (SCR-11): winner-only, orthogonal wires, SheetA. */
@Composable
fun S3Screen(s: S3State, onBack: () -> Unit, onRetry: () -> Unit, onRequestReport: (String) -> Unit,
             onDismissReport: () -> Unit, onReportWinner: (String, String) -> Unit, onDetail: () -> Unit) {
    val m = LocalTMetrics.current; val phase = s3Phase(s)
    val rounds = (s.result as? TournamentResult.Success)?.data ?: (s.result as? TournamentResult.OfflineCached)?.data ?: emptyList()
    TRoot {
        TColumn(TC.N950) {
            TTopBar(s.name)
            if (phase == UIPhase.OFFLINE) TOffline()
            when (phase) {
                UIPhase.LOADING -> Box(Modifier.fillMaxSize(), Alignment.Center) { TLoading("Drawing the bracket…") }
                UIPhase.ERROR -> Box(Modifier.fillMaxSize().background(TC.White)) { TError(tError((s.result as TournamentResult.Error).code, (s.result as TournamentResult.Error).message), onRetry) }
                UIPhase.EMPTY -> Column(Modifier.fillMaxSize().padding(TS.Huge), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (s.status == TournamentStatus.CANCELLED) "Tournament cancelled" else "Bracket not drawn yet", style = TT.T2, color = TC.G900)
                    Spacer(Modifier.height(TS.Sm))
                    Text(if (s.status == TournamentStatus.CANCELLED) "This tournament was cancelled, so the bracket never ran." else "Bracket generates when the organizer starts.", style = TT.B2, color = TC.G600)
                    Spacer(Modifier.height(TS.Xl)); TSecondary("Back to tournament", onDetail)
                }
                UIPhase.OFFLINE, UIPhase.POPULATED -> {
                    if (s.status == TournamentStatus.FINISHED || s.championId != null) {
                        val champ = s.championId?.let { s.players[it]?.name } ?: "Tournament winner"
                        Row(Modifier.fillMaxWidth().background(TC.N900).padding(TS.Lg, TS.Md)
                            .semantics { contentDescription = "CHAMPION $champ" }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(TS.Sm)) {
                            Box(Modifier.width(3.dp).height(28.dp).background(TC.O500))
                            Column { Text("CHAMPION", style = TT.T3, color = TC.O300); Text(champ, style = TT.B2, color = TC.White) }
                        }
                    }
                    if (m.verticalFallback) Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(TS.Lg), verticalArrangement = Arrangement.spacedBy(TS.Xl)) {
                        rounds.forEach { S3Round(it, s, onRequestReport) }
                    } else Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).background(TC.N950).padding(TS.Lg), verticalAlignment = Alignment.Top) {
                        rounds.forEachIndexed { i, r -> S3Round(r, s, onRequestReport); if (i < rounds.lastIndex) SWire(r.matches.size, rounds[i + 1].matches.size) }
                    }
                }
            }
        }
    }
    s.reportingId?.let { id -> rounds.flatMap { it.matches }.firstOrNull { it.id == id } }?.let { match ->
        TSheet("Pick the winner of this match", onDismissReport) {
            listOfNotNull(match.playerA, match.playerB).forEach { p -> TRow("Pick ${p.name} (#${p.seed ?: "-"})") { onReportWinner(match.id, p.id) } }
        }
    }
}
@Composable private fun S3Round(r: BracketRound, s: S3State, onReport: (String) -> Unit) = Column(Modifier.width(LadderCol), verticalArrangement = Arrangement.spacedBy(PillGap)) {
    Text(r.title.ifBlank { BracketLabels.roundTitle(r.matches.size) }, style = TT.T3, color = TC.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Box(Modifier.fillMaxWidth().height(3.dp).background(TC.O500))
    r.matches.forEach { match -> S3Pill(match, s.canReport, match.isYourMatch || match.id == s.yourNextMatchId) { onReport(match.id) } }
}
@Composable private fun SWire(from: Int, to: Int) = Canvas(Modifier.width(WireW).height(maxOf(from, to) * (PillH + PillGap) + RoundHead)) {
    val w = WireW.toPx(); val p = PillH.toPx(); val g = PillGap.toPx(); val h = RoundHead.toPx(); val mid = w / 2f
    repeat(from) { i ->
        val a = h + i * (p + g) + p / 2f; val b = h + (i / 2).coerceAtMost(maxOf(0, to - 1)) * (p + g) + p / 2f
        drawWire(Color(0xFF8FA2C4), a, b, w, mid)
    }
}
private fun DrawScope.drawWire(c: Color, a: Float, b: Float, w: Float, mid: Float) {
    val s = 1.5.dp.toPx()
    drawLine(c, Offset(0f, a), Offset(mid, a), s); drawLine(c, Offset(mid, a), Offset(mid, b), s); drawLine(c, Offset(mid, b), Offset(w, b), s)
}
@Composable private fun S3Pill(match: BracketMatch, canReport: Boolean, yourNext: Boolean, onReport: () -> Unit) = Column(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(TC.N800)
        .border(if (yourNext) 2.dp else 1.dp, if (yourNext) TC.O500 else TC.N700, RoundedCornerShape(12.dp))
        .semantics { contentDescription = "Match ${match.id}" + if (yourNext) ", YOUR NEXT MATCH" else "" }) {
    if (yourNext) Text("YOUR NEXT MATCH", style = TT.Cap, color = TC.O300, modifier = Modifier.padding(start = TS.Md, top = TS.Xs))
    S3Row(match.seedA, match.playerA?.name ?: if (match.state == MatchState.BYE) "Advance" else "TBD", match.winnerId != null && match.playerA?.id == match.winnerId, match.playerA == null && match.state == MatchState.BYE)
    S3Row(match.seedB, match.playerB?.name ?: if (match.state == MatchState.BYE) "Advance" else "TBD", match.winnerId != null && match.playerB?.id == match.winnerId, match.playerB == null && match.state == MatchState.BYE)
    if (canReport && tReportable(match)) Text("Report result", style = TT.Cap, color = TC.O300,
        modifier = Modifier.fillMaxWidth().heightIn(TS.Touch).clip(RoundedCornerShape(8.dp)).background(TC.N700)
            .clickable(onClick = onReport).semantics(mergeDescendants = true) { role = Role.Button; contentDescription = "Report result for match ${match.id}" }
            .padding(horizontal = TS.Md), maxLines = 1, overflow = TextOverflow.Ellipsis)
}
@Composable private fun S3Row(seed: Int?, name: String, win: Boolean, adv: Boolean) {
    val crest = if (name == "Advance" || name == "TBD") "---" else tCrest(name)
    Row(Modifier.fillMaxWidth().heightIn(36.dp).background(if (win) TC.N700 else TC.N800).padding(TS.Sm, TS.Xs), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(3.dp).height(24.dp).background(if (win) TC.O500 else Color.Transparent)); Spacer(Modifier.width(TS.Sm))
        Text(listOfNotNull(seed?.let { "#$it" }, crest, name).joinToString(" · "), style = TT.Cap.copy(fontWeight = if (win) FontWeight.Bold else FontWeight.Medium),
            color = when { adv -> TC.O300; win -> TC.White; name == "TBD" -> TC.G400; else -> Color(0xFFE4E9F2) },
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    }
}

enum class S4Tab { STANDINGS, FIXTURES, KNOCKOUT }
data class S4State(val result: TournamentResult<LeagueSeason>? = null, val tab: S4Tab = S4Tab.STANDINGS,
    val yourSeed: Int = 36, val now: Long = 0L, val fixtureId: String? = null)
fun s4Phase(s: S4State): UIPhase = when (s.result) {
    null -> UIPhase.LOADING; is TournamentResult.Error -> UIPhase.ERROR
    is TournamentResult.OfflineCached -> UIPhase.OFFLINE; is TournamentResult.Success -> UIPhase.POPULATED
}
private val S4Cols = listOf("P", "W", "D", "L", "GF", "GA", "GD", "PTS")

/** S4 — Arc Champion League season hub (SCR-09): Standings, Fixtures, Knockout. */
@Composable
fun S4Screen(s: S4State, onBack: () -> Unit, onRetry: () -> Unit, onTab: (S4Tab) -> Unit, onFixture: (String?) -> Unit) {
    val m = LocalTMetrics.current; val phase = s4Phase(s)
    val season = (s.result as? TournamentResult.Success)?.data ?: (s.result as? TournamentResult.OfflineCached)?.data
    TRoot {
        TColumn {
            TTopBar(season?.label ?: "Arc Champion League", onBack)
            if (phase == UIPhase.OFFLINE) TOffline()
            when (phase) {
                UIPhase.LOADING -> TSkeleton(5, m.v(72.dp, 56.dp))
                UIPhase.ERROR -> TError(tError((s.result as TournamentResult.Error).code, (s.result as TournamentResult.Error).message), onRetry)
                UIPhase.EMPTY -> TEmptyBox("Season not loaded", "Standings, fixtures and the knockout ladder will appear here.", "Load season", onRetry)
                UIPhase.OFFLINE, UIPhase.POPULATED -> {
                    if (season == null) TSkeleton(3) else {
                        TTabs(listOf("Standings", "Fixtures", "Knockout"), s.tab.ordinal) { onTab(S4Tab.entries[it]) }
                        val next = season.fixtures.filter { (it.kickoffAt ?: 0L) >= s.now }.minByOrNull { it.kickoffAt ?: Long.MAX_VALUE }
                        if (next != null && s.tab != S4Tab.KNOCKOUT) {
                            val sec = tSeconds(next.kickoffAt, s.now)
                            Row(Modifier.fillMaxWidth().background(TC.N800).padding(TS.Lg, TS.Md), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.width(3.dp).height(36.dp).background(TC.O500)); Spacer(Modifier.width(TS.Md))
                                Column(Modifier.weight(1f)) {
                                    Text("YOUR NEXT MATCH", style = TT.Cap, color = TC.O300)
                                    Text("MD${next.matchday} · vs ${next.opponent?.name ?: "TBD"} (${next.homeAway?.name?.take(1) ?: "-"})", style = TT.B2, color = TC.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                TCountdown(tDuration(sec), sec)
                            }
                        }
                        when (s.tab) {
                            S4Tab.STANDINGS -> Column(Modifier.weight(1f)) {
                                Row(Modifier.fillMaxWidth().background(TC.N900).padding(TS.Sm, TS.Md), verticalAlignment = Alignment.CenterVertically) {
                                    Text("#", style = TT.TabCap, color = TC.O300, modifier = Modifier.width(26.dp))
                                    Text("Club", style = TT.Cap, color = TC.White, modifier = Modifier.weight(1f))
                                    S4Cols.forEach { Text(it, style = TT.TabCap, color = TC.White, textAlign = TextAlign.End, modifier = Modifier.width(s4Cell(it))) }
                                }
                                LazyColumn { items(tOrder(season.standings), key = { it.seed }) { S4Row(it, it.seed == s.yourSeed) } }
                            }
                            S4Tab.FIXTURES -> LazyColumn(contentPadding = PaddingValues(TS.Lg), verticalArrangement = Arrangement.spacedBy(TS.Md)) {
                                tMatchdays(season.fixtures).forEach { (day, list) ->
                                    item(key = "h$day") { THeading("MD$day · ${if (day <= 7) "League" else "Playoff path"}") }
                                    items(list, key = { it.id }) { S4Fixture(it) { onFixture(it.id) } }
                                }
                            }
                            S4Tab.KNOCKOUT -> S4Knockout(season.knockout, m.verticalFallback, Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
    s.fixtureId?.let { id -> (s.result as? TournamentResult.Success)?.data?.fixtures?.firstOrNull { it.id == id } }?.let { f ->
        TSheet("Matchday ${f.matchday}", { onFixture(null) }) {
            TRow("${f.homeTeam?.name ?: "Home"} vs ${f.awayTeam?.name ?: "Away"}") { onFixture(null) }
            TRow("Venue: ${f.venue ?: "TBD"}") { onFixture(null) }
            f.score?.let { TRow("Result: $it") { onFixture(null) } }
            f.resultChip?.let { TRow("Outcome: $it") { onFixture(null) } }
        }
    }
}
@Composable private fun S4Row(r: StandingsRow, you: Boolean) {
    val zone = when (r.zone) { Zone.TOP_8 -> TC.O500; Zone.MID_9_24 -> TC.N600; else -> TC.G400 }
    Row(Modifier.fillMaxWidth().heightIn(44.dp).background(if (you) TC.OTint else TC.White).padding(TS.Sm, 0.dp)
        .semantics(mergeDescendants = true) { contentDescription = "Rank ${r.seed}, ${r.club.name}, ${r.points} points, GD ${r.gd}" }, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(3.dp).height(28.dp).background(zone)); Spacer(Modifier.width(TS.Xs))
        Text("${r.seed}", style = TT.TabCap, color = TC.G600, modifier = Modifier.width(22.dp))
        Text(r.club.name + if (you) " (You)" else "", style = TT.Cap.copy(fontWeight = if (you) FontWeight.Bold else FontWeight.Medium),
            color = TC.G900, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        listOf(r.played, r.won, r.drawn, r.lost, r.gf, r.ga, r.gd, r.points).forEachIndexed { i, v ->
            Text(if (v > 0 && i >= 6) "+$v" else "$v", style = TT.TabCap, color = if (i == 7) TC.G900 else TC.G600,
                textAlign = TextAlign.End, modifier = Modifier.width(s4Cell(S4Cols[i])))
        }
    }
}
private fun s4Cell(c: String) = if (c.length >= 3) 28.dp else 22.dp
@Composable private fun S4Fixture(f: Fixture, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(TS.Touch).clip(RoundedCornerShape(12.dp)).background(TC.White)
        .clickable(onClick = onClick).semantics(mergeDescendants = true) { role = Role.Button; contentDescription = "MD${f.matchday} vs ${f.opponent?.name ?: "TBD"}" }
        .padding(TS.Md, TS.Sm), verticalAlignment = Alignment.CenterVertically) {
    Text(f.homeAway?.name?.take(1) ?: "-", style = TT.L, color = TC.N600, modifier = Modifier.width(22.dp))
    Text(f.opponent?.name ?: "TBD", style = TT.B2, color = TC.G900, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    Text(f.venue.orEmpty(), style = TT.Cap, color = TC.G600, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(0.7f))
    f.score?.let { Text(it, style = TT.TabL, color = TC.G900) }
    f.resultChip?.let { Box(Modifier.clip(CircleShape).background(if (it == "W") TC.Success.copy(alpha = 0.14f) else TC.G100).padding(TS.Sm, TS.Xs)) {
        Text(it, style = TT.Cap, color = if (it == "W") TC.Success else TC.G600) } }
}
@Composable private fun S4Knockout(ties: List<KnockoutTie>, vertical: Boolean, modifier: Modifier) {
    val cols = listOf("Play-offs" to Round.PLAYOFF, "Round of 16" to Round.ROUND_OF_16, "Quarter-finals" to Round.QUARTER_FINAL,
        "Semi-finals" to Round.SEMI_FINAL, "Final" to Round.FINAL)
    if (vertical) Column(modifier.verticalScroll(rememberScrollState()).background(TC.N950).padding(TS.Lg), verticalArrangement = Arrangement.spacedBy(TS.Xl)) {
        cols.forEach { (t, r) -> S4KCol(t, ties.filter { it.round == r }) }
    } else Row(modifier.horizontalScroll(rememberScrollState()).background(TC.N950).padding(TS.Lg), verticalAlignment = Alignment.Top) {
        cols.forEach { (t, r) -> S4KCol(t, ties.filter { it.round == r }); Spacer(Modifier.width(TS.Md)) }
    }
}
@Composable private fun S4KCol(title: String, ties: List<KnockoutTie>) = Column(Modifier.width(178.dp), verticalArrangement = Arrangement.spacedBy(TS.Sm)) {
    Text(title, style = TT.T3, color = TC.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Box(Modifier.fillMaxWidth().height(3.dp).background(TC.O500))
    ties.forEach { t -> Text(t.label, style = TT.Cap, color = TC.G400, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().heightIn(TS.Touch).clip(RoundedCornerShape(10.dp)).background(TC.N800).padding(horizontal = TS.Md)) }
}
