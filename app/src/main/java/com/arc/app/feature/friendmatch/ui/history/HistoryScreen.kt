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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arc.app.core.designsystem.ArcTheme
import com.arc.app.feature.friendmatch.ui.common.FmAsyncContent
import com.arc.app.feature.friendmatch.ui.common.FmErrorBanner
import com.arc.app.feature.friendmatch.ui.common.FmLiveAnnouncement
import com.arc.app.feature.friendmatch.ui.common.FmMinTouchTarget
import com.arc.app.feature.friendmatch.ui.common.FmPrimaryButton
import com.arc.app.feature.friendmatch.ui.common.FmSecondaryButton
import com.arc.app.feature.friendmatch.ui.common.FmStatusChip
import com.arc.app.feature.friendmatch.ui.common.FmStatusTone
import com.arc.app.feature.friendmatch.ui.common.FmTopBar
import com.arc.app.feature.friendmatch.ui.common.MatchHistoryItemUi
import com.arc.app.feature.friendmatch.ui.common.MatchSessionUi
import com.arc.app.feature.friendmatch.ui.common.NotCountedLabel
import com.arc.app.feature.friendmatch.ui.common.ParticipantRoleUi
import com.arc.app.feature.friendmatch.ui.common.SeriesFormatUi
import com.arc.app.feature.friendmatch.ui.common.SeriesResultUi
import com.arc.app.feature.friendmatch.ui.common.SessionStatusUi
import com.arc.app.feature.friendmatch.ui.safety.SafetySource
import com.arc.app.feature.friendmatch.ui.safety.SafetyTarget
import com.arc.app.ui.components.ArcAvatar
import com.arc.app.ui.components.ArcFilterChip
import com.arc.app.ui.components.ArcPitchIllustration
import com.arc.app.ui.components.ResultPill
import com.arc.app.ui.theme.ArcColors
import com.arc.app.ui.theme.ArcShape
import com.arc.app.ui.theme.ArcType
import java.text.SimpleDateFormat
import java.util.Locale

/** ARC-34 — Matches, grouped by month, filterable and expandable to confirmed games. */
@Composable
fun HistoryContent(
    state: HistoryUiState,
    onIntent: (HistoryIntent) -> Unit,
    onOpenHeadToHead: (String) -> Unit,
    onOpenSafety: (SafetyTarget, SafetySource) -> Unit,
    onBack: () -> Unit,
    activeSession: MatchSessionUi? = null,
    onOpenLobby: (String) -> Unit = {},
    onOpenPlay: () -> Unit = {},
) {
    var selectedFormat by remember { mutableStateOf<SeriesFormatUi?>(null) }
    val filteredItems = state.items.filter { selectedFormat == null || it.seriesFormat == selectedFormat }
    val hasActiveSession = activeSession != null && activeSession.status !in setOf(
        SessionStatusUi.COMPLETED,
        SessionStatusUi.CANCELED,
        SessionStatusUi.EXPIRED,
    )
    val contentItems = filteredItems + if (hasActiveSession) listOf(activeSession!!) else emptyList()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArcColors.Bg),
    ) {
        FmTopBar(
            title = "Matches",
            onBack = onBack,
            trailing = {
                FmSecondaryButton(text = "Refresh", onClick = { onIntent(HistoryIntent.Refresh) })
            },
        )
        FmLiveAnnouncement(state.announcement)
        state.failure?.let { FmErrorBanner(failure = it, onRetry = { onIntent(HistoryIntent.Refresh) }) }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArcFilterChip(
                label = "All",
                selected = selectedFormat == null,
                onClick = { selectedFormat = null },
                modifier = Modifier.testTag("history_filter_chip"),
            )
            SeriesFormatUi.entries.forEach { format ->
                ArcFilterChip(
                    label = formatLabel(format),
                    selected = selectedFormat == format,
                    onClick = { selectedFormat = format },
                    modifier = Modifier.testTag("history_filter_chip"),
                )
            }
        }
        FmAsyncContent(
            isLoading = state.isLoading && state.items.isEmpty() && !hasActiveSession,
            items = contentItems,
            emptyTitle = if (selectedFormat == null) "No matches yet" else "No ${formatLabel(selectedFormat!!)} matches",
            emptyBody = "Once you and an opponent confirm a result, it shows up here.",
            emptyActionLabel = if (selectedFormat == null) "Find a 1v1" else "Clear filter",
            onEmptyAction = { if (selectedFormat == null) onOpenPlay() else selectedFormat = null },
            emptyContent = {
                HistoryPitchEmptyState(
                    title = if (selectedFormat == null) "No matches yet" else "No ${formatLabel(selectedFormat!!)} matches",
                    body = "Once you and an opponent confirm a result, it shows up here.",
                    actionLabel = if (selectedFormat == null) "Find a 1v1" else "Clear filter",
                    onAction = { if (selectedFormat == null) onOpenPlay() else selectedFormat = null },
                )
            },
        ) {
            val months = filteredItems.groupBy { it.completedAt?.take(7) ?: "Recent" }.toList()
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (hasActiveSession) {
                    item(key = "active-session") {
                        ActiveMatchCard(session = activeSession!!, onResume = { onOpenLobby(activeSession.sessionId) })
                    }
                }
                months.forEach { (month, rows) ->
                    item(key = "month-$month") {
                        Text(
                            text = formatMonthHeading(month),
                            style = ArcType.Overline,
                            color = ArcColors.Text3,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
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
private fun HistoryPitchEmptyState(
    title: String,
    body: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        ArcPitchIllustration(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("history_empty_pitch"),
        )
        Text(
            text = title,
            style = ArcType.TitleSm,
            modifier = Modifier.padding(top = 16.dp),
        )
        Text(
            text = body,
            style = ArcType.BodySm,
            color = ArcColors.Text2,
            modifier = Modifier.padding(top = 8.dp),
        )
        FmPrimaryButton(
            text = actionLabel,
            onClick = onAction,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
        )
    }
}

@Composable
private fun ActiveMatchCard(session: MatchSessionUi, onResume: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
        shape = ArcShape.Card,
        colors = CardDefaults.cardColors(containerColor = ArcColors.Surface1),
        border = BorderStroke(1.dp, ArcColors.OrangeBorder),
        onClick = onResume,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FmStatusChip(label = "LIVE", tone = FmStatusTone.POSITIVE)
            Column(modifier = Modifier.weight(1f)) {
                Text("${session.seriesFormat.wire} · Game ${session.currentGameNo} of ${session.maxGames}", style = ArcType.Label)
                Text("${session.hostSeriesWins}–${session.joinerSeriesWins} series score", style = ArcType.BodySm)
            }
            Text("Resume ›", style = ArcType.Label, color = ArcColors.Orange)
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
    val myWins = if (item.myRole == ParticipantRoleUi.HOST) item.hostSeriesWins else item.joinerSeriesWins
    val opponentWins = if (item.myRole == ParticipantRoleUi.HOST) item.joinerSeriesWins else item.hostSeriesWins
    val headline = when (item.seriesResult) {
        SeriesResultUi.WIN -> "Won $myWins–$opponentWins"
        SeriesResultUi.LOSS -> "Lost $myWins–$opponentWins"
        SeriesResultUi.DRAW -> "Drawn $myWins–$opponentWins"
        null -> "Result not counted"
    }
    val resultPill = when (item.seriesResult) {
        SeriesResultUi.WIN -> 'W'
        SeriesResultUi.LOSS -> 'L'
        SeriesResultUi.DRAW -> 'D'
        null -> null
    }
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 5.dp).testTag("history_row"),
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
                if (resultPill != null) ResultPill(result = resultPill)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "$headline · ${formatLabel(item.seriesFormat)}",
                        style = ArcType.TitleSm,
                        maxLines = 2,
                    )
                    Text(
                        text = "vs ${item.opponent.displayName.ifBlank { "Arc player" }} · ${formatMatchDate(item.completedAt)} · ${item.teamType.wire.replace('_', ' ')}",
                        style = ArcType.BodySm,
                        color = ArcColors.Text2,
                        maxLines = 2,
                    )
                }
                if (item.seriesResult == null) {
                    FmStatusChip(label = "Not counted", tone = FmStatusTone.CAUTION)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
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
            if (item.seriesResult == null || item.status == SessionStatusUi.DISPUTED) {
                Text(
                    text = "Unconfirmed, disputed, or void results: $NotCountedLabel.",
                    style = ArcType.BodySm,
                    color = ArcColors.Text3,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            if (expanded) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = ArcColors.Line)
                if (item.games.isEmpty()) {
                    Text("No confirmed games in this series.", style = ArcType.BodySm)
                } else {
                    item.games.forEach { game ->
                        val myScore = if (item.myRole == ParticipantRoleUi.HOST) game.hostScore else game.joinerScore
                        val opponentScore = if (item.myRole == ParticipantRoleUi.HOST) game.joinerScore else game.hostScore
                        val result = when {
                            myScore > opponentScore -> 'W'
                            myScore < opponentScore -> 'L'
                            else -> 'D'
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            ResultPill(result = result)
                            Text("Game ${game.gameNo} · $myScore–$opponentScore", style = ArcType.Body)
                            Spacer(Modifier.weight(1f))
                            Text("Confirmed", style = ArcType.BodySm, color = ArcColors.Text3)
                        }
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
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                )
            }
        }
    }
}

private fun formatLabel(format: SeriesFormatUi): String = when (format) {
    SeriesFormatUi.SINGLE -> "Single"
    SeriesFormatUi.BO3 -> "Best of 3"
    SeriesFormatUi.BO5 -> "Best of 5"
}

private fun formatMonthHeading(month: String): String {
    if (month == "Recent") return month.uppercase(Locale.getDefault())
    val formatted = runCatching {
        val parsed = SimpleDateFormat("yyyy-MM", Locale.getDefault()).parse(month)
        parsed?.let { SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(it) }
    }.getOrNull()
    return (formatted ?: month).uppercase(Locale.getDefault())
}

private fun formatMatchDate(timestamp: String?): String {
    if (timestamp.isNullOrBlank()) return "Recently"
    return timestamp.substringBefore('T').takeIf { it.length == 10 } ?: "Recently"
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844, name = "Friend Match · Matches")
@Composable
private fun HistoryPreview() {
    ArcTheme {
        HistoryContent(
            state = HistoryUiState(
                items = listOf(
                    MatchHistoryItemUi(
                        sessionId = "preview-1",
                        opponent = com.arc.app.feature.friendmatch.ui.common.PublicPlayerUi(displayName = "Kenji T."),
                        seriesResult = SeriesResultUi.WIN,
                        hostSeriesWins = 2,
                        joinerSeriesWins = 1,
                        games = listOf(
                            com.arc.app.feature.friendmatch.ui.common.ConfirmedGameScoreUi(1, 3, 2),
                            com.arc.app.feature.friendmatch.ui.common.ConfirmedGameScoreUi(2, 1, 2),
                            com.arc.app.feature.friendmatch.ui.common.ConfirmedGameScoreUi(3, 2, 0),
                        ),
                        completedAt = "2026-12-19T09:00:00Z",
                    ),
                ),
            ),
            onIntent = {},
            onOpenHeadToHead = {},
            onOpenSafety = { _, _ -> },
            onBack = {},
        )
    }
}
