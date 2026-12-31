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
import com.arc.app.core.designsystem.ArcInk
import com.arc.app.core.designsystem.ArcInk3
import com.arc.app.core.designsystem.ArcType
import com.arc.app.feature.tournaments.data.ArcChampionsCupSeed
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
 * SCR-10 — Tournament Detail rebuilt to the shipped Figma "Arc Champions Cup"
 * frame (docs/13-tournament-overview.md): navy hero summary (badge, UPCOMING
 * pill, title, tagline, prize/players/kickoff meta, orange corner wedge), the
 * five icon tabs with an orange active underline, and an Overview body of the
 * Standing and Upcoming Fixtures cards.
 *
 * Table / Fixtures / Bracket / Teams reuse the existing minimalist views, and
 * Bracket keeps its match-detail drill-down. The frame carries no back
 * affordance: the hero badge owns the top-left corner, so [onBack] is left to
 * the system back gesture (the shell route still pops normally) and
 * [onNavigate] stays for the routes that will be pushed from here.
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
    val tournament = remember { ArcChampionsCupSeed.tournament() }
    val overview = remember { ArcChampionsCupSeed.overview() }
    Column(Modifier.fillMaxSize().background(UC.Canvas)) {
        UTournamentHero(tournament = tournament, overview = overview)
        UTournamentIconTabs(selectedIndex = tab, onSelected = { tab = it })
        when (tab) {
            0 -> UTournamentOverviewBody(
                overview = overview,
                onViewAllGroups = { tab = 1 },
                onViewAllFixtures = { tab = 2 },
                onOpenFixture = { tab = 2 },
            )
            1 -> UTableView(ArcChampionsCupSeed.standings())
            2 -> UFixturesView(ArcChampionsCupSeed.fixtures(), 8, { }) { id -> matchId = id }
            3 -> UBracketView(
                ArcChampionsCupSeed.bracket(),
                ArcChampionsCupSeed.bracketScores(),
                setOf("r16-4", "qf-2"),
            ) { id -> matchId = id }
            4 -> UTeamsView(ArcChampionsCupSeed.teams())
        }
    }
}

/** Section heading shared by the tab bodies (Sora bold, 20sp). */
private val sectionTitle = ArcType.TitleSm.copy(fontSize = 20.sp)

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
