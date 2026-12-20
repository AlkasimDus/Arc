package com.arc.app.feature.championleague

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arc.app.R
import com.arc.app.core.designsystem.ArcColors
import com.arc.app.feature.championleague.domain.KnockoutTie
import com.arc.app.feature.championleague.domain.KnockoutTree
import com.arc.app.feature.championleague.domain.LeagueFixture
import com.arc.app.feature.championleague.domain.LeagueStanding
import com.arc.app.feature.championleague.domain.LeagueZone
import com.arc.app.feature.championleague.domain.MatchResult

/**
 * SCR-09 — Arc Champion League (product decision2026-12-17: users join and
 * play, never create; the site is admin-managed). Table with zone colouring,
 * fixtures by matchday, the real UCL knockout ladder and the join flow —
 * mock/seeded data until the admin phase wires Supabase.
 *
 * [ChampionLeagueContent] is the pure, Robolectric-testable surface.
 */
@Composable
fun ChampionLeagueScreen(onBack: () -> Unit) {
    val viewModel: ChampionLeagueViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ChampionLeagueContent(
        state = state,
        onIntent = viewModel::onIntent,
        onBack = onBack,
    )
}

@Composable
fun ChampionLeagueContent(
    state: ChampionLeagueUiState,
    onIntent: (ChampionLeagueIntent) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal =4.dp, vertical =8.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cl_back),
                    modifier = Modifier
                        .size(40.dp)
                        .clickable { onBack() }
                        .padding(8.dp),
                )
                Text(
                    text = stringResource(R.string.cl_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(start =4.dp),
                )
            }
        },
    ) { innerPadding ->
        Column(modifier = Modifier.padding(innerPadding)) {
            if (!state.joined) {
                JoinBanner(onJoin = { onIntent(ChampionLeagueIntent.Join) })
            }
            PrimaryTabRow(selectedTabIndex = state.selectedTab.ordinal) {
                Tab(
                    selected = state.selectedTab == LeagueTab.STANDINGS,
                    onClick = { onIntent(ChampionLeagueIntent.SelectTab(LeagueTab.STANDINGS)) },
                    text = { Text(stringResource(R.string.cl_tab_table)) },
                )
                Tab(
                    selected = state.selectedTab == LeagueTab.FIXTURES,
                    onClick = { onIntent(ChampionLeagueIntent.SelectTab(LeagueTab.FIXTURES)) },
                    text = { Text(stringResource(R.string.cl_tab_fixtures)) },
                )
                Tab(
                    selected = state.selectedTab == LeagueTab.KNOCKOUT,
                    onClick = { onIntent(ChampionLeagueIntent.SelectTab(LeagueTab.KNOCKOUT)) },
                    text = { Text(stringResource(R.string.cl_tab_bracket)) },
                )
            }
            when (state.selectedTab) {
                LeagueTab.STANDINGS -> StandingsTable(state.standings)
                LeagueTab.FIXTURES -> FixturesPanel(state, onIntent)
                LeagueTab.KNOCKOUT -> KnockoutPanel(state.knockout)
            }
        }
    }
}

@Composable
private fun JoinBanner(onJoin: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.cl_join_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(R.string.cl_join_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = onJoin) {
                Text(stringResource(R.string.cl_join_action))
            }
        }
    }
}

// ---------------------------------------------------------------- Standings

@Composable
private fun StandingsTable(standings: List<LeagueStanding>) {
    Column(modifier = Modifier.fillMaxSize()) {
        ZoneLegend()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal =12.dp, vertical =6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatCell(stringResource(R.string.cl_col_rank), width =28.dp, isHeader = true)
            Text(
                text = stringResource(R.string.cl_col_player),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            StatCell(stringResource(R.string.cl_col_p), width =26.dp, isHeader = true)
            StatCell(stringResource(R.string.cl_col_w), width =26.dp, isHeader = true)
            StatCell(stringResource(R.string.cl_col_d), width =26.dp, isHeader = true)
            StatCell(stringResource(R.string.cl_col_l), width =26.dp, isHeader = true)
            StatCell(stringResource(R.string.cl_col_gd), width =34.dp, isHeader = true)
            StatCell(stringResource(R.string.cl_col_pts), width =34.dp, isHeader = true)
        }
        LazyColumn(
            contentPadding = PaddingValues(bottom =16.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(standings.withIndex().toList(), key = { it.value.player.id }) { entry ->
                StandingRow(rank = entry.index +1, standing = entry.value)
            }
        }
    }
}

@Composable
private fun ZoneLegend() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal =12.dp, vertical =6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LegendDot(Color(ArcColors.ORANGE_300), stringResource(R.string.cl_zone_r16))
        LegendDot(Color(ArcColors.NAVY_700), stringResource(R.string.cl_zone_playoff))
        LegendDot(Color(ArcColors.GREY_200), stringResource(R.string.cl_zone_out))
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(color),
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(text = label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun StandingRow(rank: Int, standing: LeagueStanding) {
    val stripColor = when (standing.zone) {
        LeagueZone.DIRECT_R16 -> Color(ArcColors.ORANGE_300)
        LeagueZone.PLAYOFF -> Color(ArcColors.NAVY_700)
        LeagueZone.ELIMINATED -> Color(ArcColors.GREY_200)
    }
    val you = standing.player.id == "you"
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp),
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .fillMaxHeight()
                .background(stripColor),
        )
        StatCell(rank.toString(), width =28.dp)
        Text(
            text = standing.player.name,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (you) FontWeight.Bold else FontWeight.Normal,
            color = if (you) Color(ArcColors.ORANGE_300) else MaterialTheme.colorScheme.onSurface,
            maxLines =1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(start =8.dp),
        )
        StatCell(standing.played.toString(), width =26.dp)
        StatCell(standing.won.toString(), width =26.dp)
        StatCell(standing.drawn.toString(), width =26.dp)
        StatCell(standing.lost.toString(), width =26.dp)
        StatCell(standing.goalDifference.toString(), width =34.dp)
        StatCell(standing.points.toString(), width =34.dp, bold = true)
    }
}

@Composable
private fun StatCell(
    text: String,
    width: Dp,
    isHeader: Boolean = false,
    bold: Boolean = false,
) {
    Box(modifier = Modifier.width(width), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (isHeader || bold) FontWeight.Bold else FontWeight.Normal,
            color = if (isHeader) MaterialTheme.colorScheme.onSurfaceVariant
            else MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
    }
}

// ---------------------------------------------------------------- Fixtures

@Composable
private fun FixturesPanel(state: ChampionLeagueUiState, onIntent: (ChampionLeagueIntent) -> Unit) {
    val resultMap = state.results.associateBy { it.homeId to it.awayId }
    Column(modifier = Modifier.fillMaxSize()) {
        LazyRow(
            contentPadding = PaddingValues(horizontal =12.dp, vertical =8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.testTag("matchday_chips"),
        ) {
            items((1..state.matchdays).toList()) { md ->
                MatchdayChip(
                    label = stringResource(R.string.cl_matchday_short, md),
                    selected = md == state.selectedMatchday,
                    onClick = { onIntent(ChampionLeagueIntent.SelectMatchday(md)) },
                )
            }
        }
        val dayFixtures = state.fixtures.filter { it.matchday == state.selectedMatchday }
        LazyColumn(
            contentPadding = PaddingValues(horizontal =12.dp, vertical =4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(dayFixtures, key = { "${it.homeId}-${it.awayId}" }) { fixture ->
                FixtureRow(
                    fixture = fixture,
                    result = resultMap[fixture.homeId to fixture.awayId],
                    homeName = state.playerNames[fixture.homeId] ?: fixture.homeId,
                    awayName = state.playerNames[fixture.awayId] ?: fixture.awayId,
                    playedMatchdays = state.playedMatchdays,
                )
            }
        }
    }
}

@Composable
private fun FixtureRow(
    fixture: LeagueFixture,
    result: MatchResult?,
    homeName: String,
    awayName: String,
    playedMatchdays: Int,
) {
    val center = when {
        result != null -> "${result.homeGoals} – ${result.awayGoals}"
        fixture.matchday <= playedMatchdays -> stringResource(R.string.cl_postponed)
        else -> stringResource(R.string.cl_upcoming)
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal =12.dp, vertical =10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = homeName,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.End,
                maxLines =1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = center,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal =8.dp),
            )
            Text(
                text = awayName,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Start,
                maxLines=1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun MatchdayChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        color = if (selected) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(50),
        modifier = Modifier.clickable { onClick() },
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal =12.dp, vertical =6.dp),
        )
    }
}

// ---------------------------------------------------------------- Knockout

private sealed interface BracketRow {
    data class Header(val label: String) : BracketRow
    data class Tie(val tie: KnockoutTie) : BracketRow
}

@Composable
private fun KnockoutPanel(knockout: KnockoutTree?) {
    if (knockout == null) return
    val playoffLabel = stringResource(R.string.cl_round_playoff)
    val r16Label = stringResource(R.string.cl_round_r16)
    val qfLabel = stringResource(R.string.cl_round_qf)
    val sfLabel = stringResource(R.string.cl_round_sf)
    val finalLabel = stringResource(R.string.cl_round_final)
    val rows = buildList {
        fun section(label: String, ties: List<KnockoutTie>) {
            add(BracketRow.Header(label))
            ties.forEach { add(BracketRow.Tie(it)) }
        }
        section(playoffLabel, knockout.playoffs)
        section(r16Label, knockout.r16)
        section(qfLabel, knockout.quarterFinals)
        section(sfLabel, knockout.semiFinals)
        section(finalLabel, listOf(knockout.final))
    }
    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxSize()
            // UEFA-style knockout board — Arc navy + orange accents.
            .background(Color(ArcColors.NAVY_900), RoundedCornerShape(12.dp))
            .testTag("bracket_list"),
    ) {
        items(rows.size) { index ->
            when (val row = rows[index]) {
                is BracketRow.Header -> RoundHeader(row.label)
                is BracketRow.Tie -> TieCard(row.tie)
            }
        }
    }
}

@Composable
private fun RoundHeader(label: String) {
    Column(modifier = Modifier.padding(top =10.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = Color(ArcColors.WHITE),
        )
        Box(
            modifier = Modifier
                .width(28.dp)
                .height(3.dp)
                .background(Color(ArcColors.ORANGE_500), RoundedCornerShape(2.dp)),
        )
    }
}

@Composable
private fun TieCard(tie: KnockoutTie) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(ArcColors.NAVY_800)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal =12.dp, vertical =4.dp)) {
            TeamLine(tie.home)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color(ArcColors.NAVY_600)),
            )
            TeamLine(tie.away)
        }
    }
}

@Composable
private fun TeamLine(team: com.arc.app.feature.championleague.domain.KnockoutTeam) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical =6.dp),
    ) {
        Surface(
            color = Color(ArcColors.NAVY_600),
            shape = RoundedCornerShape(4.dp),
        ) {
            Text(
                text = team.seed.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = Color(ArcColors.TEXT_ON_DARK),
                modifier = Modifier.padding(horizontal =6.dp, vertical =2.dp),
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = team.name,
            style = MaterialTheme.typography.bodyMedium,
            color = Color(ArcColors.TEXT_ON_DARK),
            maxLines =1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
