package com.arc.app.feature.friendmatch.ui.stats

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arc.app.core.designsystem.ArcTheme
import com.arc.app.feature.friendmatch.ui.common.FmAsyncContent
import com.arc.app.feature.friendmatch.ui.common.FmErrorBanner
import com.arc.app.feature.friendmatch.ui.common.FmSecondaryButton
import com.arc.app.feature.friendmatch.ui.common.FmTopBar
import com.arc.app.feature.friendmatch.ui.common.PlayerStatsBucketUi
import com.arc.app.feature.friendmatch.ui.common.PlayerStatsUi
import com.arc.app.feature.friendmatch.ui.common.SeriesStatsUi
import com.arc.app.feature.friendmatch.ui.common.GameStatsUi
import com.arc.app.feature.friendmatch.ui.common.PublicPlayerUi
import com.arc.app.ui.components.ArcAvatar
import com.arc.app.ui.components.ArcSegmentedControl
import com.arc.app.ui.components.ResultPill
import com.arc.app.ui.components.StatCard as ArcStatCard
import com.arc.app.ui.components.StatRing
import com.arc.app.ui.components.WinRateBar
import com.arc.app.ui.theme.ArcColors
import com.arc.app.ui.theme.ArcShape
import com.arc.app.ui.theme.ArcTone
import com.arc.app.ui.theme.ArcType

private enum class StatsView(val label: String) { SERIES("Series"), GAMES("Games") }

/** ARC-34 — server-driven Stats; the Series/Games segment only switches the view. */
@Composable
fun StatsContent(
    state: StatsUiState,
    onIntent: (StatsIntent) -> Unit,
    onBack: () -> Unit,
    onOpenPlay: () -> Unit = {},
) {
    var view by remember { mutableStateOf(StatsView.SERIES) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArcColors.Bg),
    ) {
        FmTopBar(
            title = "Stats",
            onBack = onBack,
            trailing = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    com.arc.app.ui.components.StatusPill(label = "Private", tone = ArcTone.NEUTRAL)
                    FmSecondaryButton(text = "Refresh", onClick = { onIntent(StatsIntent.Refresh) })
                }
            },
        )
        state.failure?.let { FmErrorBanner(failure = it, onRetry = { onIntent(StatsIntent.Refresh) }) }
        val stats = state.stats
        if (stats == null) {
            FmAsyncContent(
                isLoading = state.isLoading,
                items = emptyList<Unit>(),
                emptyTitle = "No confirmed matches yet",
                emptyBody = "Play your first 1v1 and your stats will start here.",
                emptyActionLabel = "Find a 1v1",
                onEmptyAction = onOpenPlay,
            ) {}
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                ArcSegmentedControl(
                    options = StatsView.entries.map { it.label },
                    selected = view.label,
                    onSelect = { selected -> view = StatsView.entries.first { it.label == selected } },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                    contentDescription = "Stats view",
                )
                val wins = if (view == StatsView.SERIES) stats.series.wins else stats.games.wins
                val draws = if (view == StatsView.SERIES) stats.series.draws else stats.games.draws
                val losses = if (view == StatsView.SERIES) stats.series.losses else stats.games.losses
                val winRate = if (view == StatsView.SERIES) stats.series.winRate else stats.games.winRate
                val recordTitle = if (view == StatsView.SERIES) "SERIES RECORD" else "GAMES RECORD"
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    shape = ArcShape.Card,
                    colors = CardDefaults.cardColors(containerColor = ArcColors.Surface1),
                    border = BorderStroke(1.dp, ArcColors.Line),
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        StatRing(
                            percent = (winRate ?: 0.0).toFloat(),
                            centerLabel = formatWinRate(winRate),
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(recordTitle, style = ArcType.Overline)
                            Text(
                                "${wins}W · ${draws}D · ${losses}L",
                                style = ArcType.TitleSm,
                            )
                            Text("Win rate ${formatWinRate(winRate)}", style = ArcType.BodySm)
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                RecordPill('W', wins)
                                RecordPill('D', draws)
                                RecordPill('L', losses)
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    InsightCard(
                        title = "CURRENT STREAK",
                        headline = currentStreakLabel(stats.currentStreak),
                        detail = "Best ${stats.bestWinStreak}",
                        modifier = Modifier.weight(1f),
                    )
                    InsightCard(
                        title = "GOALS",
                        headline = "${stats.games.goalsFor} : ${stats.games.goalsAgainst}",
                        detail = "For · against",
                        modifier = Modifier.weight(1f),
                    )
                }
                BreakdownCard("By format", stats.byFormat, view == StatsView.GAMES)
                BreakdownCard("By team type", stats.byTeamType, view == StatsView.GAMES)
                Text(
                    text = "Only you can see your stats. Public profiles are opt-in. Confirmed games and series only.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ArcColors.Text2,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
        }
    }
}

@Composable
private fun RecordPill(result: Char, count: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        ResultPill(result = result)
        Text(count.toString(), style = ArcType.Label, color = ArcColors.Text2)
    }
}

@Composable
private fun InsightCard(
    title: String,
    headline: String,
    detail: String,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier,
        shape = ArcShape.Card,
        colors = CardDefaults.cardColors(containerColor = ArcColors.Surface1),
        border = BorderStroke(1.dp, ArcColors.Line),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(title, style = ArcType.Overline)
            Text(headline, style = ArcType.DisplayMd, maxLines = 1)
            Text(detail, style = ArcType.BodySm)
        }
    }
}

@Composable
private fun BreakdownCard(
    title: String,
    buckets: Map<String, PlayerStatsBucketUi>,
    gamesView: Boolean,
) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        shape = ArcShape.Card,
        colors = CardDefaults.cardColors(containerColor = ArcColors.Surface1),
        border = BorderStroke(1.dp, ArcColors.Line),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title.uppercase(), style = ArcType.Overline)
            if (buckets.isEmpty()) {
                Text("No confirmed results in this breakdown yet.", style = ArcType.BodySm)
            } else {
                buckets.entries
                    .sortedBy { statBucketOrder(it.key) }
                    .forEach { (key, bucket) ->
                        val wins: Int
                        val draws: Int
                        val losses: Int
                        val winRate: Double?
                        if (gamesView) {
                            wins = bucket.games.wins
                            draws = bucket.games.draws
                            losses = bucket.games.losses
                            winRate = bucket.games.winRate
                        } else {
                            wins = bucket.series.wins
                            draws = bucket.series.draws
                            losses = bucket.series.losses
                            winRate = bucket.series.winRate
                        }
                        WinRateBar(
                            percent = (winRate ?: 0.0).toFloat(),
                            label = statBucketLabel(key),
                            record = "${wins}W·${draws}D·${losses}L",
                        )
                    }
            }
        }
    }
}

private fun statBucketOrder(key: String): Int = when (key.uppercase()) {
    "SINGLE" -> 0
    "BO3" -> 1
    "BO5" -> 2
    "DREAM_TEAM" -> 0
    "AUTHENTIC_TEAM" -> 1
    else -> 3
}

private fun statBucketLabel(key: String): String = when (key.uppercase()) {
    "SINGLE" -> "Single"
    "BO3" -> "Best of 3"
    "BO5" -> "Best of 5"
    "DREAM_TEAM" -> "Dream Team"
    "AUTHENTIC_TEAM" -> "Authentic"
    else -> key.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }
}

private fun currentStreakLabel(streak: Int): String = when {
    streak > 0 -> "W$streak"
    streak < 0 -> "L${-streak}"
    else -> "—"
}

/** ARC-34 — Head-to-head shows only the pair's results and recent confirmed matches. */
@Composable
fun HeadToHeadContent(
    state: HeadToHeadUiState,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArcColors.Bg),
    ) {
        FmTopBar(title = "Head-to-head", onBack = onBack)
        state.failure?.let { FmErrorBanner(failure = it) }
        val data = state.data
        if (data == null) {
            FmAsyncContent(
                isLoading = state.isLoading,
                items = emptyList<Unit>(),
                emptyTitle = "No head-to-head data",
                emptyBody = "Only matches you both confirmed are shown here.",
            ) {}
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ArcAvatar(name = data.opponent.displayName, size = 48.dp)
                    Column {
                        Text("vs ${data.opponent.displayName.ifBlank { "Arc player" }}", style = ArcType.Title, maxLines = 1)
                    }
                }
                StatCard("Series", "${data.series.wins}W · ${data.series.draws}D · ${data.series.losses}L", "Win rate ${formatWinRate(data.series.winRate)}")
                StatCard("Games", "${data.games.wins}W · ${data.games.draws}D · ${data.games.losses}L", "Win rate ${formatWinRate(data.games.winRate)} · Goals ${data.games.goalsFor} for / ${data.games.goalsAgainst} against")
                Text("Last confirmed matches", style = ArcType.TitleSm, modifier = Modifier.padding(horizontal = 16.dp))
                val recent = data.recentMatches.items.take(5)
                if (recent.isEmpty()) {
                    Text("No confirmed matches between you yet.", style = ArcType.Body, modifier = Modifier.padding(horizontal = 16.dp))
                } else {
                    recent.forEach { item ->
                        Card(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                            shape = ArcShape.Card,
                            colors = CardDefaults.cardColors(containerColor = ArcColors.Surface1),
                            border = BorderStroke(1.dp, ArcColors.Line),
                        ) {
                            Row(modifier = Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${item.seriesFormat.wire} · ${item.seriesResult?.wire ?: "Not counted"}", style = ArcType.Body)
                                Text("${item.hostSeriesWins}–${item.joinerSeriesWins}", style = ArcType.Label)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun StatCard(title: String, headline: String, detail: String? = null) {
    ArcStatCard(title = title.uppercase(), headline = headline, detail = detail, modifier = Modifier.padding(horizontal = 16.dp))
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844, name = "Friend Match · Stats")
@Composable
private fun StatsPreview() {
    ArcTheme {
        StatsContent(
            state = StatsUiState(
                stats = PlayerStatsUi(
                    series = SeriesStatsUi(wins = 12, draws = 3, losses = 5, winRate = 0.6),
                    games = GameStatsUi(wins = 41, draws = 6, losses = 9, goalsFor = 96, goalsAgainst = 61, winRate = 0.73),
                    currentStreak = 3,
                    bestWinStreak = 6,
                    byFormat = mapOf(
                        "SINGLE" to PlayerStatsBucketUi(series = SeriesStatsUi(wins = 7, draws = 2, losses = 2, winRate = 0.64)),
                        "BO3" to PlayerStatsBucketUi(series = SeriesStatsUi(wins = 4, draws = 1, losses = 2, winRate = 0.67)),
                        "BO5" to PlayerStatsBucketUi(series = SeriesStatsUi(wins = 1, losses = 1, winRate = 0.5)),
                    ),
                ),
            ),
            onIntent = {},
            onBack = {},
        )
    }
}
