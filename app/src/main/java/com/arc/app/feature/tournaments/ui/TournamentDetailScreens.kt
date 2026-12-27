package com.arc.app.feature.tournaments.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.arc.app.feature.tournaments.data.ArcChampionsCupSeed
import com.arc.app.feature.tournaments.domain.*
import kotlin.math.roundToInt

private val TableCols = listOf("P", "W", "D", "L", "GD", "Pts")
private val RoundLabels = listOf("R16", "QF", "SF", "Final")

@Composable
fun UNextMatchBanner() {
    Row(Modifier.fillMaxWidth().heightIn(64.dp).background(UC.Navy), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(4.dp).height(48.dp).background(UC.Orange))
        Spacer(Modifier.width(US.GapItem))
        Column(Modifier.weight(1f)) {
            Text("YOUR NEXT MATCH", style = UT.Cap.copy(color = Color.White), maxLines = 1)
            Text("vs ShadowFox · MD2", style = UT.on(Color.White, UT.BodySm), maxLines = 1)
        }
        Text("1d 23h", style = UT.on(UC.Orange, UT.ScoreSm), maxLines = 1)
        Spacer(Modifier.width(US.Pad))
    }
}

/** TABLE: navy header, alternating rows, zone strips, 24dp avatar + name, tabular numbers. */
@Composable
fun UTableView(rows: List<StandingsRow>, youSeed: Int = ArcChampionsCupSeed.YOU_SEED) {
    Column(Modifier.fillMaxSize()) {
        UNextMatchBanner()
        Row(Modifier.fillMaxWidth().height(40.dp).background(UC.Navy).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("#", style = UT.on(Color.White, UT.NumBold), modifier = Modifier.width(24.dp))
            Text("Player", style = UT.on(Color.White, UT.NumBold), modifier = Modifier.weight(1f))
            TableCols.forEach { Text(it, style = UT.on(Color.White, UT.NumBold), textAlign = TextAlign.End,
                maxLines = 1, softWrap = false, modifier = Modifier.width(uNumCell(it))) }
        }
        LazyColumn(Modifier.weight(1f)) {
            items(rows, key = { it.seed }) { r -> UStandingRow(r, r.seed == youSeed) }
        }
    }
}

@Composable
private fun UStandingRow(r: StandingsRow, you: Boolean) = Row(
    Modifier.fillMaxWidth().height(48.dp).background(if (r.seed % 2 == 0) UC.Track else UC.Canvas)
        .semantics(mergeDescendants = true) { contentDescription = "Rank ${r.seed}, ${r.club.name}, ${r.points} points" },
    verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.width(4.dp).fillMaxHeight().background(uZoneColor(r.seed)))
    Spacer(Modifier.width(4.dp))
    Text("${r.seed}", style = UT.Num, modifier = Modifier.width(22.dp))
    Box(Modifier.size(24.dp).clip(CircleShape).background(if (you) UC.OrangeTint else UC.Navy), Alignment.Center) {
        Text(r.club.initials ?: r.club.name.take(2), style = UT.Cap.copy(fontSize = 9.sp, color = if (you) UC.Orange else Color.White), maxLines = 1)
    }
    Spacer(Modifier.width(8.dp))
    Text(r.club.name + if (you) " (You)" else "", style = UT.Body.copy(fontWeight = if (you) FontWeight.Bold else FontWeight.Normal),
        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    listOf(r.played, r.won, r.drawn, r.lost, r.gd, r.points).forEachIndexed { i, v ->
        Text(if (i == 4 && v > 0) "+$v" else "$v", style = if (i == 5) UT.NumBold else UT.Num,
            textAlign = TextAlign.End, maxLines = 1, softWrap = false, modifier = Modifier.width(uNumCell(TableCols[i])))
    }
    Spacer(Modifier.width(8.dp))
}

/** FIXTURES: MD1–MD9 chips, crest–name LEFT / score CENTER / name–crest RIGHT, status below score. */
@Composable
fun UFixturesView(fixtures: List<Fixture>, selectedMd: Int, onMd: (Int) -> Unit, onFixture: (String) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(US.Touch).horizontalScroll(rememberScrollState()).padding(horizontal = US.Pad),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            (1..9).forEach { md ->
                val on = md == selectedMd
                Box(Modifier.size(width = 56.dp, height = 40.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (on) UC.Orange else UC.Track)
                    .clickable { onMd(md) }
                    .semantics(mergeDescendants = true) { role = Role.Tab; this.selected = on; contentDescription = "MD$md" }, Alignment.Center) {
                    Text("MD$md", style = UT.Cap.copy(color = if (on) Color.White else UC.Secondary, fontWeight = FontWeight.Bold), maxLines = 1)
                }
            }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = US.Pad, vertical = US.GapItem),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(fixtures.filter { it.matchday == selectedMd }, key = { it.id }) { f -> UFixtureRow(f, onFixture) }
        }
    }
}

@Composable
private fun UFixtureRow(f: Fixture, onClick: (String) -> Unit) = Row(
    Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(16.dp)).background(UC.Canvas)
        .border(1.dp, UC.Line, RoundedCornerShape(16.dp)).clickable { onClick(f.id) }
        .semantics(mergeDescendants = true) { role = Role.Button; contentDescription = "${f.homeTeam?.name} vs ${f.awayTeam?.name}" }
        .padding(horizontal = US.GapItem), verticalAlignment = Alignment.CenterVertically) {
    Text(f.homeTeam?.name ?: "—", style = UT.BodySm.copy(fontWeight = FontWeight.SemiBold, color = UC.Navy),
        maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
    Spacer(Modifier.width(8.dp))
    UCrest(f.homeTeam?.name, 24.dp)
    Column(Modifier.width(74.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(f.score ?: "–", style = UT.Score, maxLines = 1)
        val (badge, fill) = when (f.status) {
            FixtureStatus.LIVE -> "LIVE" to UC.Red
            FixtureStatus.FINISHED -> "FT" to UC.Muted
            FixtureStatus.POSTPONED -> "Postponed" to UC.Amber
            else -> "20:00" to UC.Secondary
        }
        Text(badge, style = UT.Cap.copy(fontSize = 10.sp, color = fill, fontWeight = FontWeight.Bold), maxLines = 1)
    }
    Spacer(Modifier.width(8.dp))
    UCrest(f.awayTeam?.name, 24.dp)
    Spacer(Modifier.width(8.dp))
    Text(f.awayTeam?.name ?: "—", style = UT.BodySm.copy(fontWeight = FontWeight.SemiBold, color = UC.Navy),
        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
}

/** BRACKET: horizontal pannable ladder with 2dp orthogonal connector lines between rounds. */
private val CardW = 152.dp; private val WireW = 28.dp; private val HeadH = 44.dp
private val CardH = 72.dp; private val CardGap = 12.dp

@Composable
fun UBracketView(rounds: List<BracketRound>, scores: Map<String, String>, yourIds: Set<String>, onMatch: (String) -> Unit) {
    val maxRows = rounds.maxOfOrNull { it.matches.size } ?: 1
    val height = HeadH + maxRows * (CardH + CardGap)
    val width = rounds.size * (CardW + WireW)
    val startY = { count: Int -> HeadH + (height - HeadH - count * (CardH + CardGap)) / 2 }
    Box(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
        Box(Modifier.size(width, height)) {
            Canvas(Modifier.matchParentSize().testTag("bracket_connectors")) {
                val stroke = 2.dp.toPx()
                rounds.forEachIndexed { r, round ->
                    if (r == rounds.lastIndex) return@forEachIndexed
                    val next = rounds[r + 1]
                    val x0 = (r * (CardW + WireW) + CardW).toPx()
                    val x1 = ((r + 1) * (CardW + WireW)).toPx()
                    val mid = (x0 + x1) / 2f
                    val a0 = startY(round.matches.size)
                    val b0 = startY(next.matches.size)
                    round.matches.forEachIndexed { i, m ->
                        val ya = (a0 + i * (CardH + CardGap) + CardH / 2).toPx()
                        val target = (i / 2).coerceAtMost(maxOf(0, next.matches.size - 1))
                        val yb = (b0 + target * (CardH + CardGap) + CardH / 2).toPx()
                        val feed = next.matches.getOrNull(target)
                        val yours = m.isYourMatch || m.id in yourIds || feed?.isYourMatch == true || feed?.id in yourIds
                        val color = when {
                            yours -> UC.Violet
                            m.winnerId != null -> UC.Orange
                            else -> UC.Line
                        }
                        drawLine(color, Offset(x0, ya), Offset(mid, ya), stroke)
                        drawLine(color, Offset(mid, ya), Offset(mid, yb), stroke)
                        drawLine(color, Offset(mid, yb), Offset(x1, yb), stroke)
                    }
                }
            }
            rounds.forEachIndexed { r, round ->
                val x = r * (CardW + WireW)
                val y = startY(round.matches.size)
                Column(Modifier.offset(x = x, y = 0.dp).width(CardW)) {
                    Box(Modifier.fillMaxWidth().height(HeadH).background(UC.Navy), Alignment.Center) {
                        Text(RoundLabels.getOrElse(r) { "R${r + 1}" }, style = UT.on(Color.White, UT.Section), maxLines = 1)
                    }
                }
                round.matches.forEachIndexed { i, m ->
                    val yours = m.isYourMatch || m.id in yourIds
                    UBracketCard(m, scores[m.id], yours, Modifier.offset(x = x, y = y + i * (CardH + CardGap))) { onMatch(m.id) }
                }
            }
        }
    }
}

@Composable
private fun UBracketCard(m: BracketMatch, score: String?, yours: Boolean, modifier: Modifier, onClick: () -> Unit) = Column(
    modifier.size(CardW, CardH).clip(RoundedCornerShape(16.dp)).background(UC.Canvas)
        .border(if (yours) 2.dp else 1.dp, if (yours) UC.Violet else UC.Line, RoundedCornerShape(16.dp))
        .clickable(onClick = onClick)
        .semantics(mergeDescendants = true) { role = Role.Button; contentDescription = "Match ${m.id}" }
        .padding(horizontal = 8.dp, vertical = 4.dp), verticalArrangement = Arrangement.Center) {
    if (yours) Text("YOU", style = UT.Cap.copy(fontSize = 9.sp, color = UC.Violet, fontWeight = FontWeight.Bold), maxLines = 1)
    UBracketTeam(m.seedA, m.playerA?.name, score?.substringBefore('-'), m.winnerId == m.playerA?.id)
    Spacer(Modifier.height(2.dp))
    UBracketTeam(m.seedB, m.playerB?.name, score?.substringAfter('-'), m.winnerId == m.playerB?.id)
}

@Composable
private fun UBracketTeam(seed: Int?, name: String?, score: String?, win: Boolean) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(18.dp).clip(CircleShape).background(if (win) UC.Orange else UC.Track), Alignment.Center) {
        Text("${seed ?: '-'}", style = UT.Cap.copy(fontSize = 9.sp, color = if (win) Color.White else UC.Secondary), maxLines = 1)
    }
    Spacer(Modifier.width(4.dp))
    Text(name ?: "TBD", style = UT.Cap.copy(fontWeight = if (win) FontWeight.Bold else FontWeight.Normal, color = UC.Navy),
        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    if (score != null) Text(score, style = UT.ScoreSm.copy(fontSize = 13.sp, color = if (win) UC.Orange else UC.Secondary), maxLines = 1)
}

/** MATCH DETAIL: navy 80dp header, events timeline, dual horizontal stat bars. */
@Composable
fun UMatchDetailView(detail: MatchDetail, onBack: () -> Unit) {
    val events = ArcChampionsCupSeed.events(detail.id)
    val stats = ArcChampionsCupSeed.stats(detail.id)
    val (statusLabel, statusColor) = when (detail.status) {
        FixtureStatus.LIVE -> "LIVE" to UC.Red
        FixtureStatus.POSTPONED -> "Postponed" to UC.Amber
        FixtureStatus.FINISHED -> "FT" to UC.Green
        else -> "Upcoming" to UC.Secondary
    }
    URoot {
        Row(Modifier.fillMaxWidth().height(80.dp).background(UC.Navy).padding(horizontal = US.Pad), verticalAlignment = Alignment.CenterVertically) {
            UIconButtonDark("Back", onBack)
            Spacer(Modifier.width(4.dp))
            UCrest(detail.homeTeam?.name, 48.dp)
            Spacer(Modifier.width(8.dp))
            Text(detail.homeTeam?.name ?: "—", style = UT.on(Color.White, UT.BodySm.copy(fontWeight = FontWeight.SemiBold)),
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${detail.homeScore ?: '-'} : ${detail.awayScore ?: '-'}", style = UT.on(Color.White, UT.Score), maxLines = 1)
                UPill(statusLabel, statusColor, Color.White, statusLabel)
            }
            Text(detail.awayTeam?.name ?: "—", style = UT.on(Color.White, UT.BodySm.copy(fontWeight = FontWeight.SemiBold)),
                maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            UCrest(detail.awayTeam?.name, 48.dp)
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(US.Pad), verticalArrangement = Arrangement.spacedBy(US.GapItem)) {
            item { Text("Events", style = UT.Section) }
            items(events, key = { "${it.minute}-${it.player}" }) { e ->
                Row(Modifier.fillMaxWidth().heightIn(56.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(32.dp).clip(CircleShape).background(if (e.description.startsWith("Goal")) UC.Orange else UC.Track), Alignment.Center) {
                        Text("${e.minute}'", style = UT.Cap.copy(fontSize = 11.sp, color = if (e.description.startsWith("Goal")) Color.White else UC.Navy), maxLines = 1)
                    }
                    Spacer(Modifier.width(US.GapItem))
                    Column(Modifier.weight(1f)) {
                        Text(e.player, style = UT.Body.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
                        Text(e.description, style = UT.BodySm, maxLines = 1)
                    }
                    UPill(e.side.uppercase(), if (e.side == "home") UC.OrangeTint else UC.VioletTint,
                        if (e.side == "home") UC.Orange else UC.Violet, "${e.side} event")
                }
            }
            item { Spacer(Modifier.height(US.GapItem)); Text("Match stats", style = UT.Section) }
            items(stats, key = { it.label }) { st ->
                Column(Modifier.fillMaxWidth().heightIn(48.dp), verticalArrangement = Arrangement.Center) {
                    Row(Modifier.fillMaxWidth()) {
                        Text("${st.home}", style = UT.NumBold, modifier = Modifier.width(36.dp))
                        Text(st.label, style = UT.BodySm, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                        Text("${st.away}", style = UT.NumBold, textAlign = TextAlign.End, modifier = Modifier.width(36.dp))
                    }
                    Row(Modifier.fillMaxWidth().height(10.dp)) {
                        Box(Modifier.weight(1f), Alignment.CenterEnd) {
                            Box(Modifier.fillMaxWidth((st.home.toFloat() / (st.home + st.away)).coerceIn(0f, 1f)).height(10.dp)
                                .clip(RoundedCornerShape(topStart = 5.dp, bottomStart = 5.dp)).background(UC.Orange))
                        }
                        Spacer(Modifier.width(2.dp))
                        Box(Modifier.weight(1f), Alignment.CenterStart) {
                            Box(Modifier.fillMaxWidth((st.away.toFloat() / (st.home + st.away)).coerceIn(0f, 1f)).height(10.dp)
                                .clip(RoundedCornerShape(topEnd = 5.dp, bottomEnd = 5.dp)).background(UC.Violet))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UIconButtonDark(label: String, onClick: () -> Unit) {
    Box(Modifier.size(US.Touch).clip(CircleShape).clickable(onClick = onClick)
        .semantics { role = Role.Button; contentDescription = label }, Alignment.Center) {
        Text("←", style = UT.on(Color.White, UT.Title), maxLines = 1)
    }
}

/** Shared UEFA season hub with Table / Fixtures / Bracket tabs and match detail drill-down. */
@Composable
fun UDetailHub(initialTab: Int = 0, onBack: () -> Unit) {
    var tab by remember { mutableIntStateOf(initialTab) }
    var matchId by remember { mutableStateOf<String?>(null) }
    val detail = matchId?.let { ArcChampionsCupSeed.matchDetail(it) }
    if (detail != null) { UMatchDetailView(detail, onBack = { matchId = null }); return }
    URoot {
        UTopBar("Arc Champions Cup", onBack)
        UUnderlineTabs(listOf("Table", "Fixtures", "Bracket"), tab) { tab = it }
        when (tab) {
            0 -> UTableView(ArcChampionsCupSeed.standings())
            1 -> UFixturesView(ArcChampionsCupSeed.fixtures(), 8, { }) { matchId = it }
            2 -> UBracketView(ArcChampionsCupSeed.bracket(), ArcChampionsCupSeed.bracketScores(), setOf("r16-4", "qf-2")) { matchId = it }
        }
    }
}
