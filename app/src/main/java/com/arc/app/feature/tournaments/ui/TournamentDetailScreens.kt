package com.arc.app.feature.tournaments.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.arc.app.R
import com.arc.app.core.designsystem.ArcCard
import com.arc.app.core.designsystem.ArcColors
import com.arc.app.core.designsystem.ArcDetailTopBar
import com.arc.app.core.designsystem.ArcHairline
import com.arc.app.core.designsystem.ArcInk
import com.arc.app.core.designsystem.ArcInk2
import com.arc.app.core.designsystem.ArcInk3
import com.arc.app.core.designsystem.ArcOrange
import com.arc.app.core.designsystem.ArcPeach
import com.arc.app.core.designsystem.ArcPrimaryButton
import com.arc.app.core.designsystem.ArcTopBarAction
import com.arc.app.core.designsystem.ArcTrack
import com.arc.app.core.designsystem.ArcType
import com.arc.app.core.designsystem.ArcWhite
import com.arc.app.feature.tournaments.data.ArcChampionsCupSeed
import com.arc.app.feature.tournaments.data.ArcChampionsCupSeed.GroupStandingRow
import com.arc.app.feature.tournaments.data.ArcChampionsCupSeed.TournamentOverview
import com.arc.app.feature.tournaments.domain.*

private val TableCols = listOf("P", "W", "D", "L", "GD", "Pts")
private val RoundLabels = listOf("R16", "QF", "SF", "FINAL")

private val ZoneColW = 3.dp
private val ZoneGap = 6.dp
private val RankColW = 22.dp

/** Slim white next-match card: orange 6dp dot, muted label, ink fixture, orange countdown. */
@Composable
fun UNextMatchBanner() {
    Row(Modifier.fillMaxWidth().padding(horizontal = US.Pad, vertical = 8.dp).heightIn(56.dp)
        .clip(RoundedCornerShape(US.CardRadius)).background(UC.Card)
        .border(1.dp, UC.Hairline, RoundedCornerShape(US.CardRadius)).padding(horizontal = US.Pad),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(UC.Orange))
        Spacer(Modifier.width(US.GapItem))
        Column(Modifier.weight(1f)) {
            Text("YOUR NEXT MATCH", style = UT.Overline, maxLines = 1)
            Text("vs ShadowFox · MD2", style = UT.Body.copy(fontSize = 14.sp), maxLines = 1)
        }
        Text("1d 23h", style = UT.Num.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium, color = UC.Orange), maxLines = 1)
    }
}

/**
 * TABLE (minimalist): header on canvas, uppercase 11sp muted labels, every row
 * white with a 1dp hairline divider (no zebra), 3dp rounded zone bar, 28dp flat
 * crest, 14sp secondary numerics and 15sp bold ink Pts only.
 */
@Composable
fun UTableView(rows: List<StandingsRow>, youSeed: Int = ArcChampionsCupSeed.YOU_SEED) {
    Column(Modifier.fillMaxSize()) {
        UNextMatchBanner()
        Row(Modifier.fillMaxWidth().height(36.dp).padding(horizontal = US.Pad), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(ZoneColW + ZoneGap))
            Text("#", style = UT.Overline, modifier = Modifier.width(RankColW))
            Spacer(Modifier.width(4.dp + 28.dp + 8.dp))
            Text("PLAYER", style = UT.Overline, modifier = Modifier.weight(1f), maxLines = 1)
            TableCols.forEach { Text(it.uppercase(), style = UT.Overline, textAlign = TextAlign.End,
                maxLines = 1, softWrap = false, modifier = Modifier.width(uNumCell(it))) }
        }
        LazyColumn(Modifier.weight(1f)) {
            items(rows, key = { it.seed }) { r -> UStandingRow(r, r.seed == youSeed) }
        }
    }
}

@Composable
private fun UStandingRow(r: StandingsRow, you: Boolean) = Row(
    Modifier.fillMaxWidth().height(56.dp).background(UC.Card).hairlineBottom()
        .semantics(mergeDescendants = true) { contentDescription = "Rank ${r.seed}, ${r.club.name}, ${r.points} points" }
        .padding(horizontal = US.Pad),
    verticalAlignment = Alignment.CenterVertically) {
    val zone = uZoneColor(r.seed)
    Box(Modifier.width(ZoneColW), Alignment.CenterStart) {
        if (zone != null) Box(Modifier.width(ZoneColW).height(28.dp).clip(CircleShape).background(zone))
    }
    Spacer(Modifier.width(ZoneGap))
    Text("${r.seed}", style = UT.Num, maxLines = 1, modifier = Modifier.width(RankColW))
    Spacer(Modifier.width(4.dp))
    UCrest(r.club.initials ?: r.club.name, 28.dp)
    Spacer(Modifier.width(8.dp))
    Text(r.club.name + if (you) " (You)" else "", style = UT.Body.copy(fontSize = 14.sp),
        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    listOf(r.played, r.won, r.drawn, r.lost, r.gd, r.points).forEachIndexed { i, v ->
        Text(if (i == 4 && v > 0) "+$v" else "$v", style = if (i == 5) UT.NumBold else UT.Num,
            textAlign = TextAlign.End, maxLines = 1, softWrap = false, modifier = Modifier.width(uNumCell(TableCols[i])))
    }
}

/** FIXTURES: MD1–MD9 chips, white rows with 1dp hairlines, crest+name / big score / name+crest. */
@Composable
fun UFixturesView(fixtures: List<Fixture>, selectedMd: Int, onMd: (Int) -> Unit, onFixture: (String) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(US.Touch).horizontalScroll(rememberScrollState()).padding(horizontal = US.Pad),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            (1..9).forEach { md ->
                val on = md == selectedMd
                val shape = RoundedCornerShape(12.dp)
                Box(Modifier.size(width = 56.dp, height = US.Touch).clip(shape)
                    .background(if (on) UC.Orange else UC.Card)
                    .border(1.dp, if (on) UC.Orange else UC.Hairline, shape)
                    .clickable { onMd(md) }
                    .semantics(mergeDescendants = true) { role = Role.Tab; this.selected = on; contentDescription = "MD$md" }, Alignment.Center) {
                    Text("MD$md", style = UT.Cap.copy(color = if (on) Color.White else UC.Muted), maxLines = 1)
                }
            }
        }
        LazyColumn(Modifier.weight(1f)) {
            items(fixtures.filter { it.matchday == selectedMd }, key = { it.id }) { f -> UFixtureRow(f, onFixture) }
        }
    }
}

@Composable
private fun UFixtureRow(f: Fixture, onClick: (String) -> Unit) = Column(
    Modifier.fillMaxWidth().background(UC.Card).hairlineBottom()
        .clickable { onClick(f.id) }
        .semantics(mergeDescendants = true) { role = Role.Button; contentDescription = "${f.homeTeam?.name} vs ${f.awayTeam?.name}" }
        .padding(horizontal = US.Pad)) {
    Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(f.homeTeam?.name ?: "—", style = UT.Body.copy(fontSize = 13.sp),
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        UCrest(f.homeTeam?.name, 28.dp)
        Column(Modifier.width(76.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(f.score ?: "–", style = UT.Score, maxLines = 1)
            when (f.status) {
                FixtureStatus.LIVE -> UStatusText("LIVE", dot = UC.Red, ink = UC.Red, size = 10.sp)
                FixtureStatus.FINISHED -> UStatusText("FT", ink = UC.Muted, size = 10.sp)
                FixtureStatus.POSTPONED -> UStatusText("Postponed", dot = UC.Amber, ink = UC.Amber, size = 10.sp)
                else -> UStatusText("20:00", ink = UC.Muted, size = 10.sp)
            }
        }
        Spacer(Modifier.width(8.dp))
        UCrest(f.awayTeam?.name, 28.dp)
        Spacer(Modifier.width(8.dp))
        Text(f.awayTeam?.name ?: "—", style = UT.Body.copy(fontSize = 13.sp),
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    }
}

/** BRACKET: uppercase muted headers, white 12dp hairline cards, 1.5dp connectors, violet user path. */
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
                val stroke = 1.5.dp.toPx()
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
                        val color = if (yours) UC.Violet else UC.Line
                        drawLine(color, Offset(x0, ya), Offset(mid, ya), stroke)
                        drawLine(color, Offset(mid, ya), Offset(mid, yb), stroke)
                        drawLine(color, Offset(mid, yb), Offset(x1, yb), stroke)
                    }
                }
            }
            rounds.forEachIndexed { r, round ->
                val x = r * (CardW + WireW)
                val y = startY(round.matches.size)
                Box(Modifier.offset(x = x, y = 0.dp).width(CardW).height(HeadH), Alignment.CenterStart) {
                    Text(RoundLabels.getOrElse(r) { "R${r + 1}" }.uppercase(), style = UT.Overline, maxLines = 1)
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
    modifier.size(CardW, CardH).clip(RoundedCornerShape(12.dp)).background(UC.Card)
        .border(1.dp, if (yours) UC.Violet else UC.Hairline, RoundedCornerShape(12.dp))
        .clickable(onClick = onClick)
        .semantics(mergeDescendants = true) { role = Role.Button; contentDescription = "Match ${m.id}" }
        .padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.Center) {
    if (yours) Text("YOU", style = UT.Cap.copy(fontSize = 10.sp, color = UC.Violet), maxLines = 1)
    UBracketTeam(m.seedA, m.playerA?.name, score?.substringBefore('-'))
    Spacer(Modifier.height(4.dp))
    UBracketTeam(m.seedB, m.playerB?.name, score?.substringAfter('-'))
}

@Composable
private fun UBracketTeam(seed: Int?, name: String?, score: String?) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(18.dp).clip(CircleShape).background(UC.Track), Alignment.Center) {
        Text("${seed ?: '-'}", style = UT.Cap.copy(fontSize = 9.sp, color = UC.Secondary), maxLines = 1)
    }
    Spacer(Modifier.width(6.dp))
    Text(name ?: "TBD", style = UT.Body.copy(fontSize = 12.sp, color = UC.Navy),
        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    if (score != null) Text(score, style = UT.Num.copy(fontSize = 13.sp, color = UC.Navy), maxLines = 1)
}

/** MATCH DETAIL: white header with 40dp crests + 32sp Sora hero score + text status pill; white lists. */
@Composable
fun UMatchDetailView(detail: MatchDetail, onBack: () -> Unit) {
    val events = ArcChampionsCupSeed.events(detail.id)
    val stats = ArcChampionsCupSeed.stats(detail.id)
    val (statusLabel, statusDot, statusInk) = when (detail.status) {
        FixtureStatus.LIVE -> Triple("LIVE", UC.Red, UC.Red)
        FixtureStatus.POSTPONED -> Triple("Postponed", UC.Amber, UC.Amber)
        FixtureStatus.FINISHED -> Triple("FT", null, UC.Muted)
        else -> Triple("Upcoming", null, UC.Muted)
    }
    URoot {
        Row(Modifier.fillMaxWidth().height(80.dp).background(UC.Canvas).hairline().padding(horizontal = US.Pad),
            verticalAlignment = Alignment.CenterVertically) {
            UIconButton("Back", onBack)
            Spacer(Modifier.width(4.dp))
            UCrest(detail.homeTeam?.name, 40.dp)
            Spacer(Modifier.width(8.dp))
            Text(detail.homeTeam?.name ?: "—", style = UT.Body.copy(fontSize = 13.sp),
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${detail.homeScore ?: '-'} : ${detail.awayScore ?: '-'}", style = UT.HeroScore, maxLines = 1)
                Row(Modifier.clip(RoundedCornerShape(10.dp)).background(UC.Card)
                    .border(1.dp, UC.Hairline, RoundedCornerShape(10.dp)).padding(horizontal = 8.dp, vertical = 2.dp)
                    .semantics { contentDescription = statusLabel }, verticalAlignment = Alignment.CenterVertically) {
                    UStatusText(statusLabel, dot = statusDot, ink = statusInk, size = 10.sp)
                }
            }
            Text(detail.awayTeam?.name ?: "—", style = UT.Body.copy(fontSize = 13.sp),
                maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            UCrest(detail.awayTeam?.name, 40.dp)
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(US.Pad), verticalArrangement = Arrangement.spacedBy(US.GapItem)) {
            item { Text("EVENTS", style = UT.Overline) }
            item {
                Column(Modifier.clip(RoundedCornerShape(US.CardRadius)).background(UC.Card)
                    .border(1.dp, UC.Hairline, RoundedCornerShape(US.CardRadius))) {
                    events.forEachIndexed { i, e ->
                        Row(Modifier.fillMaxWidth().heightIn(56.dp).padding(horizontal = US.Pad)
                            .then(if (i < events.lastIndex) Modifier.hairlineBottom() else Modifier),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text("${e.minute}'", style = UT.Num, maxLines = 1, modifier = Modifier.width(32.dp))
                            Spacer(Modifier.width(4.dp))
                            Column(Modifier.weight(1f)) {
                                Text(e.player, style = UT.Body.copy(fontSize = 14.sp), maxLines = 1)
                                Text(e.description, style = UT.BodySm, maxLines = 1)
                            }
                            Text(e.side.uppercase(), style = UT.Overline.copy(fontSize = 10.sp),
                                modifier = Modifier.semantics { contentDescription = "${e.side} event" }, maxLines = 1)
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(US.GapItem)); Text("MATCH STATS", style = UT.Overline) }
            item {
                Column(Modifier.clip(RoundedCornerShape(US.CardRadius)).background(UC.Card)
                    .border(1.dp, UC.Hairline, RoundedCornerShape(US.CardRadius)).padding(horizontal = US.Pad)) {
                    stats.forEachIndexed { i, st ->
                        Column(Modifier.fillMaxWidth().heightIn(56.dp)
                            .then(if (i < stats.lastIndex) Modifier.hairlineBottom() else Modifier),
                            verticalArrangement = Arrangement.Center) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("${st.home}", style = UT.Num.copy(color = UC.Navy), modifier = Modifier.width(36.dp))
                                Text(st.label, style = UT.BodySm, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                                Text("${st.away}", style = UT.Num.copy(color = UC.Navy),
                                    textAlign = TextAlign.End, modifier = Modifier.width(36.dp))
                            }
                            Spacer(Modifier.height(8.dp))
                            val total = (st.home + st.away).coerceAtLeast(1)
                            Row(Modifier.fillMaxWidth().height(4.dp)) {
                                Box(Modifier.weight(1f), Alignment.CenterEnd) {
                                    Box(Modifier.fillMaxWidth((st.home.toFloat() / total).coerceIn(0f, 1f)).height(4.dp)
                                        .clip(RoundedCornerShape(2.dp)).background(UC.Navy))
                                }
                                Spacer(Modifier.width(4.dp))
                                Box(Modifier.weight(1f), Alignment.CenterStart) {
                                    Box(Modifier.fillMaxWidth((st.away.toFloat() / total).coerceIn(0f, 1f)).height(4.dp)
                                        .clip(RoundedCornerShape(2.dp)).background(UC.Line))
                                }
                            }
                        }
                    }
                }
            }
        }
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

/**
 * ARC-80 — rebuilt Tournament Detail (owner reference image 2, top -> bottom):
 * ArcDetailTopBar (back left, share + 3-dot right), summary header, local
 * [TournamentPillTabs] (Overview | Table | Fixtures | Bracket | Teams) and the
 * Overview body: hero banner, 4-stat grid, about quote, segmented control,
 * Group Standings, Upcoming Fixtures and the full-width View Bracket CTA.
 * Table / Fixtures / Bracket reuse the existing screens; Bracket keeps its
 * match-detail drill-down.
 */
@Composable
fun UDetailScreen(onBack: () -> Unit, onNavigate: (String) -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    var matchId by remember { mutableStateOf<String?>(null) }
    val match = matchId?.let { ArcChampionsCupSeed.matchDetail(it) }
    if (match != null) {
        UMatchDetailView(match, onBack = { matchId = null })
        return
    }
    URoot {
        Column(Modifier.fillMaxSize()) {
            ArcDetailTopBar(
                title = "Arc Champions Cup",
                onBack = onBack,
                actions = {
                    ArcTopBarAction(Icons.Filled.Share, "Share", {})
                    ArcTopBarAction(Icons.Filled.MoreVert, "More options", {})
                },
            )
            USummaryHeader(ArcChampionsCupSeed.tournament(), ArcChampionsCupSeed.overview())
            TournamentPillTabs(
                tabs = listOf("Overview", "Table", "Fixtures", "Bracket", "Teams"),
                selectedIndex = tab,
                onSelected = { tab = it },
            )
            when (tab) {
                0 -> UOverviewContent(ArcChampionsCupSeed.overview(), onNavigate)
                1 -> UTableView(ArcChampionsCupSeed.standings())
                2 -> UFixturesView(ArcChampionsCupSeed.fixtures(), 8, { }) { matchId = it }
                3 -> UBracketView(
                    ArcChampionsCupSeed.bracket(),
                    ArcChampionsCupSeed.bracketScores(),
                    setOf("r16-4", "qf-2"),
                ) { matchId = it }
                4 -> UTeamsView(ArcChampionsCupSeed.teams())
            }
        }
    }
}

/** Summary header: navy logo tile, UPCOMING pill, title, subtitle, meta row. */
@Composable
private fun USummaryHeader(t: Tournament, ov: TournamentOverview) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = US.Pad).padding(vertical = US.GapItem),
    ) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(US.CardRadius)).background(UC.Card)
                .border(1.dp, UC.Hairline, RoundedCornerShape(US.CardRadius)).padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                UArcLogo(72.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    UTournamentStatus("UPCOMING")
                    Text(t.name, style = ArcType.DisplayMd, color = ArcInk, maxLines = 1)
                    Text(ov.subtitle, style = ArcType.BodySm, color = ArcInk2, maxLines = 1)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                UMetaItem(R.drawable.ic_home_trophy, "${ov.prize} Prize")
                UMetaItem(R.drawable.ic_home_people, "${ov.players} Players")
                UMetaItem(R.drawable.ic_home_calendar, ov.startDate)
            }
        }
    }
}

@Composable
private fun UMetaItem(iconRes: Int, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            painterResource(iconRes),
            null,
            tint = ArcInk2,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(label, style = ArcType.BodySm, color = ArcInk2, maxLines = 1)
    }
}

/** Overview body: hero banner, stat grid, about quote, segmented, groups, fixtures, CTA. */
@Composable
private fun UOverviewContent(ov: TournamentOverview, onNavigate: (String) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        // Hero banner: navy gradient, orange diagonal accent bottom-right, silver trophy left.
        Box(
            Modifier.fillMaxWidth().padding(horizontal = US.Pad).padding(vertical = US.GapItem)
                .clip(RoundedCornerShape(US.CardRadius))
                .background(Brush.linearGradient(listOf(ArcInk, Color(ArcColors.NAVY_700))))
                .then(Modifier.heroDiagonalAccent()),
        ) {
            Row(
                Modifier.fillMaxSize().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                USilverTrophy(56.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "ARC CHAMPIONS CUP",
                        style = ArcType.Label,
                        color = ArcWhite.copy(alpha = 0.7f),
                        maxLines = 1,
                    )
                    Text("Tournament Overview", style = ArcType.DisplayMd, color = ArcWhite, maxLines = 1)
                    Text(
                        "${ov.players} Players • ${ov.prize} Prize • ${ov.startDate}",
                        style = ArcType.BodySm,
                        color = ArcWhite.copy(alpha = 0.8f),
                        maxLines = 1,
                    )
                }
            }
        }

        // 4-stat grid: light track tiles, r16, no border.
        Column(Modifier.fillMaxWidth().padding(horizontal = US.Pad), verticalArrangement = Arrangement.spacedBy(US.GapItem)) {
            repeat(2) { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(US.GapItem)) {
                    repeat(2) { col ->
                        UStatTile(
                            modifier = Modifier.weight(1f),
                            icon = if (row * 2 + col == 0) R.drawable.ic_home_people
                            else if (row * 2 + col == 1) R.drawable.ic_home_trophy
                            else if (row * 2 + col == 2) R.drawable.ic_home_calendar
                            else null, // clock drawn by canvas below
                            iconTint = if (row * 2 + col == 1) ArcOrange else ArcInk2,
                            clock = row * 2 + col == 3,
                            value = listOf(
                                ov.players.toString(), ov.prize, ov.startDate, ov.endDate,
                            )[row * 2 + col],
                            label = listOf("Players", "Prize Pool", "Start Date", "End Date")[row * 2 + col],
                        )
                    }
                }
            }
        }

        // About section with orange 3dp left-border quote block.
        Column(Modifier.fillMaxWidth().padding(horizontal = US.Pad).padding(top = US.GapItem)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("About This Tournament", style = sectionTitle, color = ArcInk, modifier = Modifier.weight(1f))
                Text("View Details ->", style = ArcType.Label, color = ArcOrange, maxLines = 1)
            }
            Spacer(Modifier.height(US.GapItem))
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(ArcCard)
                    .padding(14.dp)
                    .quoteLeftBorder(),
            ) {
                Text(ov.about, style = ArcType.Body, color = ArcInk2, maxLines = Int.MAX_VALUE)
            }
        }

        // Segmented control (TournamentPillTabs reused), Standings active orange.
        TournamentPillTabs(
            tabs = listOf("Standings", "Fixtures", "Bracket"),
            selectedIndex = 0,
            onSelected = {},
            activeFill = ArcOrange,
        )

        // Group Standings.
        UGroupStandingsCard(ov.groupStandings)

        // Upcoming Fixtures.
        UUpcomingFixturesCard(ov.upcoming)

        // Full-width View Bracket CTA.
        Column(Modifier.fillMaxWidth().padding(horizontal = US.Pad).padding(top = US.GapItem)) {
            ArcPrimaryButton(
                text = "View Bracket",
                onClick = { onNavigate(TournamentUiRoutes.bracket(ArcChampionsCupSeed.TOURNAMENT_ID)) },
                modifier = Modifier.fillMaxWidth(),
                leadingIcon = Icons.Filled.PlayArrow,
                leadingIconContentDescription = "Play bracket",
            )
        }
    }
}

private val sectionTitle = ArcType.DisplayMd.copy(fontSize = 20.sp, lineHeight = 26.sp)

/** Orange 3dp left-border quote block (drawBehind — no new tokens). */
private fun Modifier.quoteLeftBorder() = drawBehind {
    val w = 3.dp.toPx()
    drawRect(
        ArcOrange,
        topLeft = Offset(0f, 0f),
        size = Size(w, this.size.height),
    )
}

/** Light-track stat tile: icon + Sora-bold value + Inter-muted label. */
@Composable
private fun UStatTile(
    icon: Int?,
    iconTint: Color,
    clock: Boolean,
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.clip(RoundedCornerShape(US.CardRadius)).background(ArcTrack)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) {
            Icon(painterResource(icon), null, tint = iconTint, modifier = Modifier.size(20.dp))
        } else if (clock) {
            UIconClock(iconTint, 20.dp)
        }
        Text(value, style = ArcType.TitleSm, color = ArcInk, maxLines = 1)
        Text(label, style = ArcType.Label, color = ArcInk3, maxLines = 1)
    }
}

/** Group Standings card: header row + table with peach Pts column. */
@Composable
private fun UGroupStandingsCard(rows: List<GroupStandingRow>) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = US.Pad).padding(top = US.GapItem),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Group Standings", style = sectionTitle, color = ArcInk, modifier = Modifier.weight(1f))
            Text("All Groups ->", style = ArcType.Label, color = ArcOrange, maxLines = 1)
        }
        Spacer(Modifier.height(US.GapItem))
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(US.CardRadius)).background(UC.Card)
                .border(1.dp, UC.Hairline, RoundedCornerShape(US.CardRadius)),
        ) {
            Row(
                Modifier.fillMaxWidth().height(36.dp).padding(horizontal = US.Pad),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("#", style = ArcType.TabLabel, modifier = Modifier.width(28.dp))
                Text("Team", style = ArcType.TabLabel, modifier = Modifier.weight(1f))
                listOf("P", "W", "D", "L", "GD", "Pts").forEach {
                    Text(it, style = ArcType.TabLabel, textAlign = TextAlign.End,
                        maxLines = 1, softWrap = false, modifier = Modifier.width(40.dp))
                }
            }
            rows.forEachIndexed { i, r ->
                Row(
                    Modifier.fillMaxWidth().height(40.dp)
                        .then(if (i < rows.lastIndex) Modifier.hairlineBottom() else Modifier)
                        .padding(horizontal = US.Pad),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${r.rank}", style = ArcType.BodySm, color = ArcInk3, maxLines = 1, modifier = Modifier.width(28.dp))
                    Text(r.team, style = ArcType.BodySm, color = ArcInk, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    listOf(r.played, r.won, r.drawn, r.lost).forEach {
                        Text("$it", style = ArcType.BodySm, color = ArcInk2, textAlign = TextAlign.End,
                            maxLines = 1, softWrap = false, modifier = Modifier.width(40.dp))
                    }
                    Text(if (r.gd > 0) "+${r.gd}" else "${r.gd}", style = ArcType.BodySm,
                        color = ArcInk2, textAlign = TextAlign.End, maxLines = 1, softWrap = false,
                        modifier = Modifier.width(40.dp))
                    Box(
                        Modifier.width(44.dp).height(32.dp).clip(RoundedCornerShape(8.dp))
                            .background(ArcPeach),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(r.points.toString(), style = ArcType.Label, color = ArcInk, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** Upcoming Fixtures card: home | peach time pill | away. */
@Composable
private fun UUpcomingFixturesCard(fixture: ArcChampionsCupSeed.UpcomingFixture) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = US.Pad).padding(top = US.GapItem),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Upcoming Fixtures", style = sectionTitle, color = ArcInk, modifier = Modifier.weight(1f))
            Text("View All ->", style = ArcType.Label, color = ArcOrange, maxLines = 1)
        }
        Spacer(Modifier.height(US.GapItem))
        Row(
            Modifier.fillMaxWidth().heightIn(56.dp).clip(RoundedCornerShape(US.CardRadius))
                .background(UC.Card).border(1.dp, UC.Hairline, RoundedCornerShape(US.CardRadius))
                .padding(horizontal = US.Pad),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(fixture.home, style = ArcType.BodySm, color = ArcInk, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Box(
                Modifier.clip(RoundedCornerShape(12.dp)).background(ArcPeach)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(fixture.whenLabel, style = ArcType.Label, color = ArcInk, maxLines = 1)
            }
            Spacer(Modifier.width(8.dp))
            Text(fixture.away, style = ArcType.BodySm, color = ArcInk, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }
    }
}

/** Teams tab: seeded roster list (crest + name + seed). */
@Composable
private fun UTeamsView(teams: List<TeamRef>) {
    Column(Modifier.fillMaxSize()) {
        Text(
            "Teams (${teams.size})",
            style = sectionTitle,
            color = ArcInk,
            modifier = Modifier.fillMaxWidth().padding(horizontal = US.Pad).padding(top = US.GapItem),
        )
        LazyColumn(Modifier.fillMaxSize()) {
            items(teams, key = { it.id }) { t ->
                Row(
                    Modifier.fillMaxWidth().height(56.dp).background(UC.Card).hairlineBottom()
                        .padding(horizontal = US.Pad),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    UCrest(t.name, 28.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(t.name, style = ArcType.BodySm, color = ArcInk, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text("#${t.seed}", style = ArcType.BodySm, color = ArcInk3, maxLines = 1)
                }
            }
        }
    }
}

/** Orange diagonal accent in the bottom-right corner of the hero banner. */
private fun Modifier.heroDiagonalAccent() = drawBehind {
    val band = 96.dp.toPx()
    val path = Path().apply {
        moveTo(size.width, size.height)
        lineTo(size.width - band, size.height)
        lineTo(size.width, size.height - band)
        close()
    }
    drawPath(path, color = ArcOrange)
}

/** Silver trophy vector placeholder (frozen ArcHairline silver on the navy hero). */
@Composable
private fun USilverTrophy(size: Dp = 56.dp) {
    Canvas(Modifier.size(size)) {
        val u = size.toPx() / 24f
        val silver = ArcHairline
        val stroke = Stroke(width = 1.4f * u)
        drawRoundRect(silver, topLeft = Offset(5f * u, 2f * u), size = Size(14f * u, 10f * u),
            cornerRadius = CornerRadius(3.5f * u, 3.5f * u), style = stroke)
        drawArc(silver, 110f, 140f, false, topLeft = Offset(0.5f * u, 3.5f * u),
            size = Size(4f * u, 6f * u), style = stroke)
        drawArc(silver, 60f, 140f, false, topLeft = Offset(19.5f * u, 3.5f * u),
            size = Size(4f * u, 6f * u), style = stroke)
        drawRoundRect(silver, topLeft = Offset(10f * u, 12f * u), size = Size(4f * u, 3f * u),
            cornerRadius = CornerRadius(1f * u, 1f * u), style = stroke)
        drawRoundRect(silver, topLeft = Offset(6f * u, 15f * u), size = Size(12f * u, 2.5f * u),
            cornerRadius = CornerRadius(1.5f * u, 1.5f * u), style = stroke)
    }
}

/** Clock glyph for the End Date stat (core icons carry no clock). */
@Composable
private fun UIconClock(tint: Color = ArcInk2, size: Dp = 20.dp) {
    Canvas(Modifier.size(size)) {
        val u = size.toPx() / 24f
        val stroke = Stroke(width = 1.8f * u, cap = StrokeCap.Round)
        drawCircle(tint, radius = 9f * u, center = Offset(12f * u, 12f * u), style = stroke)
        drawLine(tint, Offset(12f * u, 12f * u), Offset(12f * u, 5f * u),
            strokeWidth = 1.8f * u, cap = StrokeCap.Round)
        drawLine(tint, Offset(12f * u, 12f * u), Offset(16f * u, 13.5f * u),
            strokeWidth = 1.8f * u, cap = StrokeCap.Round)
    }
}
