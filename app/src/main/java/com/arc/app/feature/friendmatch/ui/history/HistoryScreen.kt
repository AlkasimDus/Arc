package com.arc.app.feature.friendmatch.ui.history

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.arc.app.feature.friendmatch.ui.common.FmAsyncContent
import com.arc.app.feature.friendmatch.ui.common.FmErrorBanner
import com.arc.app.feature.friendmatch.ui.common.FmLiveAnnouncement
import com.arc.app.feature.friendmatch.ui.common.FmMinTouchTarget
import com.arc.app.feature.friendmatch.ui.common.FmSecondaryButton
import com.arc.app.feature.friendmatch.ui.common.FmStatusChip
import com.arc.app.feature.friendmatch.ui.common.FmStatusTone
import com.arc.app.feature.friendmatch.ui.common.FmTopBar
import com.arc.app.feature.friendmatch.ui.common.MatchHistoryItemUi
import com.arc.app.feature.friendmatch.ui.common.NotCountedLabel
import com.arc.app.feature.friendmatch.ui.common.ParticipantRoleUi
import com.arc.app.feature.friendmatch.ui.common.SeriesResultUi
import com.arc.app.feature.friendmatch.ui.safety.SafetySource
import com.arc.app.feature.friendmatch.ui.safety.SafetyTarget
import com.arc.app.ui.components.ArcAvatar
import com.arc.app.ui.components.FormatChip
import com.arc.app.ui.components.ResultPill
import com.arc.app.ui.theme.ArcColors
import com.arc.app.ui.theme.ArcShape
import com.arc.app.ui.theme.ArcType

/** ARC-34 — My Matches: series cards expand to per-game confirmed scores. */
@Composable
fun HistoryContent(
    state: HistoryUiState,
    onIntent: (HistoryIntent) -> Unit,
    onOpenHeadToHead: (String) -> Unit,
    onOpenSafety: (SafetyTarget, SafetySource) -> Unit,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArcColors.Bg),
    ) {
        FmTopBar(
            title = "My matches",
            onBack = onBack,
            trailing = {
                FmSecondaryButton(text = "Refresh", onClick = { onIntent(HistoryIntent.Refresh) })
            },
        )
        FmLiveAnnouncement(state.announcement)
        state.failure?.let { FmErrorBanner(failure = it, onRetry = { onIntent(HistoryIntent.Refresh) }) }
        FmAsyncContent(
            isLoading = state.isLoading && state.items.isEmpty(),
            items = state.items,
            emptyTitle = "No matches yet",
            emptyBody = "Completed series with confirmed results will appear here.",
            emptyActionLabel = "Refresh",
            onEmptyAction = { onIntent(HistoryIntent.Refresh) },
        ) {
            val months = state.items.groupBy { it.completedAt?.take(7) ?: "Recent" }.toList()
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                months.forEach { (month, rows) ->
                    item(key = "month-$month") {
                        Text(
                            text = month.uppercase(),
                            style = ArcType.Overline,
                            color = ArcColors.Text3,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                        )
                    }
                    items(items = rows, key = { it.sessionId }) { item ->
                        val expanded = item.sessionId in state.expandedSessionIds
                        HistoryItemCard(
                            item = item,
                            expanded = expanded,
                            onToggle = { onIntent(HistoryIntent.ToggleExpanded(item.sessionId)) },
                            onOpenHeadToHead = { onOpenHeadToHead(item.opponent.userId) },
                            onOpenSafety = onOpenSafety,
                        )
                    }
                }
                item {
                    if (state.nextCursor != null) {
                        FmSecondaryButton(
                            text = if (state.isLoading) "Loading…" else "Load more matches",
                            onClick = { onIntent(HistoryIntent.LoadMore) },
                            enabled = !state.isLoading,
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun HistoryItemCard(
    item: MatchHistoryItemUi,
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpenHeadToHead: () -> Unit,
    onOpenSafety: (SafetyTarget, SafetySource) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp).testTag("history_row"),
        shape = ArcShape.Card,
        colors = CardDefaults.cardColors(containerColor = ArcColors.Surface1),
        border = BorderStroke(1.dp, ArcColors.Line),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ArcAvatar(name = item.opponent.displayName)
                when (item.seriesResult) {
                    SeriesResultUi.WIN -> ResultPill(result = 'W')
                    SeriesResultUi.LOSS -> ResultPill(result = 'L')
                    SeriesResultUi.DRAW -> ResultPill(result = 'D')
                    null -> Unit
                }
                Text(
                    text = "vs ${item.opponent.displayName.ifBlank { "Arc player" }}",
                    style = ArcType.TitleSm,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                FormatChip(format = item.seriesFormat)
                FmStatusChip(
                    label = resultLabel(item.seriesResult),
                    tone = when (item.seriesResult) {
                        SeriesResultUi.WIN -> FmStatusTone.POSITIVE
                        SeriesResultUi.LOSS -> FmStatusTone.NEGATIVE
                        SeriesResultUi.DRAW -> FmStatusTone.NEUTRAL
                        null -> FmStatusTone.CAUTION
                    },
                )
            }
            Text(
                text = "${item.seriesFormat.wire} · ${item.teamType.wire.replace('_', ' ')} · ${item.myRole.wire}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "Series score ${item.hostSeriesWins}–${item.joinerSeriesWins} (host–joiner)",
                style = MaterialTheme.typography.bodyMedium,
            )
            if (item.seriesResult == null || item.status == com.arc.app.feature.friendmatch.ui.common.SessionStatusUi.DISPUTED) {
                Text(
                    text = "Unconfirmed, disputed, or void results: $NotCountedLabel.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FmSecondaryButton(
                    text = if (expanded) "Hide games" else "Show games",
                    onClick = onToggle,
                    modifier = Modifier.heightIn(min = FmMinTouchTarget).weight(1f),
                )
                if (item.opponent.userId.isNotBlank()) {
                    FmSecondaryButton(
                        text = "Head-to-head",
                        onClick = onOpenHeadToHead,
                        modifier = Modifier.heightIn(min = FmMinTouchTarget).weight(1f),
                    )
                }
            }
            if (expanded) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = ArcColors.Line)
                if (item.games.isEmpty()) {
                    Text("No confirmed games in this series.", style = MaterialTheme.typography.bodySmall)
                } else {
                    item.games.forEach { game ->
                        val perspective = if (item.myRole == ParticipantRoleUi.HOST) {
                            "${game.hostScore}–${game.joinerScore}"
                        } else {
                            "${game.joinerScore}–${game.hostScore}"
                        }
                        Text(
                            text = "Game ${game.gameNo}: $perspective (you–opponent) · Confirmed",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                FmSecondaryButton(
                    text = "Report / Block opponent",
                    onClick = {
                        onOpenSafety(
                            SafetyTarget(item.opponent.userId, item.opponent.displayName),
                            SafetySource.HISTORY,
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

private fun resultLabel(result: SeriesResultUi?): String = when (result) {
    SeriesResultUi.WIN -> "Win"
    SeriesResultUi.LOSS -> "Loss"
    SeriesResultUi.DRAW -> "Draw"
    null -> "Not counted"
}
