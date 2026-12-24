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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.arc.app.feature.friendmatch.ui.common.FmAsyncContent
import com.arc.app.feature.friendmatch.ui.common.FmErrorBanner
import com.arc.app.feature.friendmatch.ui.common.FmSecondaryButton
import com.arc.app.feature.friendmatch.ui.common.FmTopBar
import com.arc.app.feature.friendmatch.ui.common.PlayerStatsBucketUi
import com.arc.app.ui.components.ArcAvatar
import com.arc.app.ui.components.StatCard as ArcStatCard
import com.arc.app.ui.components.StatRing
import com.arc.app.ui.theme.ArcColors
import com.arc.app.ui.theme.ArcShape
import com.arc.app.ui.theme.ArcTone
import com.arc.app.ui.theme.ArcType

/** ARC-34 — Stats cards and head-to-head screen; no on-device stat recalculation. */
@Composable
fun StatsContent(
    state: StatsUiState,
    onIntent: (StatsIntent) -> Unit,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArcColors.Bg),
    ) {
        FmTopBar(
            title = "My stats",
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
                emptyTitle = "Stats unavailable",
                emptyBody = "Confirmed results will appear here once your first series finishes.",
                emptyActionLabel = "Refresh",
                onEmptyAction = { onIntent(StatsIntent.Refresh) },
            ) {}
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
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
                            percent = (stats.series.winRate ?: 0.0).toFloat(),
                            centerLabel = formatWinRate(stats.series.winRate),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text("SERIES RECORD", style = ArcType.Overline)
                            Text("${stats.series.wins}W · ${stats.series.draws}D · ${stats.series.losses}L", style = ArcType.DisplayMd)
                            Text("Win rate ${formatWinRate(stats.series.winRate)}", style = ArcType.BodySm)
                        }
                    }
                }
                ArcStatCard(
                    "Games",
                    "${stats.games.wins}W · ${stats.games.draws}D · ${stats.games.losses}L",
                    "Win rate ${formatWinRate(stats.games.winRate)} · Goals ${stats.games.goalsFor} for / ${stats.games.goalsAgainst} against",
                )
                ArcStatCard("Streaks", formatStreak(stats.currentStreak, stats.bestWinStreak))
                BreakdownCard("By format", stats.byFormat)
                BreakdownCard("By team type", stats.byTeamType)
                Text(
                    text = "Only confirmed games and series count. Void, disputed, and unconfirmed results are not counted.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }
    }
}

@Composable
private fun StatCard(title: String, headline: String, detail: String? = null) {
    ArcStatCard(title = title.uppercase(), headline = headline, detail = detail, modifier = Modifier.padding(horizontal = 16.dp))
}

@Composable
private fun BreakdownCard(title: String, buckets: Map<String, PlayerStatsBucketUi>) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        shape = ArcShape.Card,
        colors = CardDefaults.cardColors(containerColor = ArcColors.Surface1),
        border = BorderStroke(1.dp, ArcColors.Line),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title.uppercase(), style = ArcType.Overline)
            if (buckets.isEmpty()) {
                Text("No confirmed results in this breakdown yet.", style = ArcType.BodySm)
            } else {
                buckets.forEach { (key, bucket) ->
                    Text(
                        text = "$key: series ${bucket.series.wins}-${bucket.series.draws}-${bucket.series.losses} (${formatWinRate(bucket.series.winRate)}) · games ${bucket.games.wins}-${bucket.games.draws}-${bucket.games.losses}",
                        style = ArcType.Body,
                    )
                }
            }
        }
    }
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
