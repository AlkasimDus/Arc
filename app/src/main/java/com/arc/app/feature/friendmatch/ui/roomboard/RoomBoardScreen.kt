package com.arc.app.feature.friendmatch.ui.roomboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arc.app.core.designsystem.ArcTheme
import com.arc.app.feature.friendmatch.ui.common.FmAsyncContent
import com.arc.app.feature.friendmatch.ui.common.FriendMatchFiltersSheet
import com.arc.app.feature.friendmatch.ui.common.FmCountdownHint
import com.arc.app.feature.friendmatch.ui.common.FmErrorBanner
import com.arc.app.feature.friendmatch.ui.common.FmLiveAnnouncement
import com.arc.app.feature.friendmatch.ui.common.FmMessageBanner
import com.arc.app.feature.friendmatch.ui.common.FmMinTouchTarget
import com.arc.app.feature.friendmatch.ui.common.FmPrimaryButton
import com.arc.app.feature.friendmatch.ui.common.FmRulesSummary
import com.arc.app.feature.friendmatch.ui.common.FmSecondaryButton
import com.arc.app.feature.friendmatch.ui.common.FmStatusChip
import com.arc.app.feature.friendmatch.ui.common.FmStatusTone
import com.arc.app.feature.friendmatch.ui.common.FmTopBar
import com.arc.app.feature.friendmatch.ui.common.FriendMatchErrorCode
import com.arc.app.feature.friendmatch.ui.common.FriendMatchFailure
import com.arc.app.feature.friendmatch.ui.common.FriendMatchFilters
import com.arc.app.feature.friendmatch.ui.common.ListingStatusUi
import com.arc.app.feature.friendmatch.ui.common.MatchRulesUi
import com.arc.app.feature.friendmatch.ui.common.PublicPlayerUi
import com.arc.app.feature.friendmatch.ui.common.RoomListingCardUi
import com.arc.app.feature.friendmatch.ui.common.SeriesFormatUi
import com.arc.app.feature.friendmatch.ui.common.TeamTypeUi
import com.arc.app.feature.friendmatch.ui.common.toErrorCopy
import com.arc.app.ui.components.ArcAvatar
import com.arc.app.ui.components.ArcFilterChip
import com.arc.app.ui.components.FormatChip
import com.arc.app.ui.components.TtlProgress
import com.arc.app.ui.theme.ArcColors
import com.arc.app.ui.theme.ArcShape

/**
 * ARC-25 — open-room board.
 *
 * Cards are rendered strictly from secret-free [RoomListingCardUi] snapshots;
 * `room_code` and `room_password` never appear in this package. All join
 * actions delegate to the idempotent server RPC via [onJoin].
 */
@Composable
fun RoomBoardContent(
    state: RoomBoardUiState,
    seriesEnabled: Boolean,
    nowMillis: Long = System.currentTimeMillis(),
    onIntent: (RoomBoardIntent) -> Unit,
    onJoin: (String) -> Unit,
    onBack: () -> Unit,
    onCreateRoom: () -> Unit,
    onOpenLobby: () -> Unit = {},
) {
    var showFilters by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArcColors.Bg),
    ) {
        FmTopBar(title = "Find a 1v1", onBack = onBack, trailing = {
            FmSecondaryButton(
                text = "Create",
                onClick = onCreateRoom,
                a11yLabel = "Create a room",
                modifier = Modifier.testTag("create_cta"),
            )
        })
        Text(
            text = "Mobile · same platform only",
            style = MaterialTheme.typography.bodySmall,
            color = ArcColors.Text3,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        )
        FmLiveAnnouncement(state.announcement)
        if (state.staleNotice) {
            FmMessageBanner(
                title = "Board may be out of date",
                body = "Refresh to see the latest open rooms.",
                actionLabel = "Refresh",
                onAction = { onIntent(RoomBoardIntent.Refresh) },
                tone = FmStatusTone.CAUTION,
            )
        }
        val joinFailureCode = (state.inlineFailure as? FriendMatchFailure.Rpc)?.error?.code
        state.inlineFailure?.takeIf {
            joinFailureCode != FriendMatchErrorCode.ALREADY_IN_SESSION &&
                joinFailureCode != FriendMatchErrorCode.BLOCKED
        }?.let { failure ->
            FmErrorBanner(
                failure = failure,
                onRetry = {
                    if (failure.toErrorCopy().refreshBoard) {
                        onIntent(RoomBoardIntent.Refresh)
                    } else {
                        onIntent(RoomBoardIntent.ClearJoinFailure)
                    }
                },
            )
        }
        if (joinFailureCode == FriendMatchErrorCode.ALREADY_IN_SESSION) {
            val copy = state.inlineFailure!!.toErrorCopy()
            AlertDialog(
                onDismissRequest = { onIntent(RoomBoardIntent.ClearJoinFailure) },
                title = { Text(copy.title) },
                text = { Text(copy.body) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            onIntent(RoomBoardIntent.ClearJoinFailure)
                            onOpenLobby()
                        },
                    ) { Text("Go to lobby") }
                },
                dismissButton = {
                    TextButton(onClick = { onIntent(RoomBoardIntent.ClearJoinFailure) }) { Text("Stay") }
                },
            )
        }
        if (joinFailureCode == FriendMatchErrorCode.BLOCKED) {
            val copy = state.inlineFailure!!.toErrorCopy()
            AlertDialog(
                onDismissRequest = { onIntent(RoomBoardIntent.ClearJoinFailure) },
                title = { Text(copy.title) },
                text = { Text(copy.body) },
                confirmButton = {
                    TextButton(onClick = { onIntent(RoomBoardIntent.ClearJoinFailure) }) { Text("OK") }
                },
            )
        }
        FilterRow(
            filters = state.filters,
            seriesEnabled = seriesEnabled,
            onIntent = onIntent,
            onOpenFilters = { showFilters = true },
        )
        FmAsyncContent(
            isLoading = state.isLoading && state.rooms.isEmpty(),
            items = state.rooms,
            emptyTitle = "No open rooms",
            emptyBody = "Post a room or a match request to find an opponent.",
            emptyActionLabel = "Create room",
            onEmptyAction = onCreateRoom,
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(items = state.rooms, key = { it.listingId }) { room ->
                    RoomListingCard(
                        room = room,
                        isJoining = state.joiningListingId == room.listingId,
                        nowMillis = nowMillis,
                        onJoin = { onJoin(room.listingId) },
                    )
                }
                item {
                    if (state.nextCursor != null) {
                        FmSecondaryButton(
                            text = if (state.isLoading) "Loading more…" else "Load more rooms",
                            onClick = { onIntent(RoomBoardIntent.LoadMore) },
                            enabled = !state.isLoading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
    if (showFilters) {
        FriendMatchFiltersSheet(
            filters = state.filters,
            onApply = { onIntent(RoomBoardIntent.SetFilters(it)); showFilters = false },
            onDismiss = { showFilters = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterRow(
    filters: FriendMatchFilters,
    seriesEnabled: Boolean,
    onIntent: (RoomBoardIntent) -> Unit,
    onOpenFilters: () -> Unit,
) {
    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text(text = "FORMAT", style = MaterialTheme.typography.labelSmall, color = ArcColors.Text3)
        Spacer(Modifier.height(4.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ArcFilterChip(
                label = "All formats",
                selected = filters.seriesFormat == null,
                onClick = { onIntent(RoomBoardIntent.SetFormat(null)) },
                modifier = Modifier.testTag("filter_chip"),
            )
            val formats = if (seriesEnabled) {
                listOf(SeriesFormatUi.SINGLE, SeriesFormatUi.BO3, SeriesFormatUi.BO5)
            } else {
                listOf(SeriesFormatUi.SINGLE)
            }
            formats.forEach { format ->
                ArcFilterChip(
                    label = format.wire,
                    selected = filters.seriesFormat == format,
                    onClick = { onIntent(RoomBoardIntent.SetFormat(format)) },
                    a11yLabel = "Filter by ${format.wire}",
                    modifier = Modifier.testTag("filter_chip"),
                )
            }
            FmSecondaryButton(
                text = "Filters",
                onClick = onOpenFilters,
                a11yLabel = "Open additional room filters",
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(text = "TEAM TYPE", style = MaterialTheme.typography.labelSmall, color = ArcColors.Text3)
        Spacer(Modifier.height(4.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ArcFilterChip(
                label = "All teams",
                selected = filters.teamType == null,
                onClick = { onIntent(RoomBoardIntent.SetTeamType(null)) },
                modifier = Modifier.testTag("filter_chip"),
            )
            TeamTypeUi.entries.forEach { team ->
                ArcFilterChip(
                    label = team.wire.replace('_', ' '),
                    selected = filters.teamType == team,
                    onClick = { onIntent(RoomBoardIntent.SetTeamType(team)) },
                    modifier = Modifier.testTag("filter_chip"),
                )
            }
        }
        if (filters.hasActiveFilter) {
            TextButton(
                onClick = { onIntent(RoomBoardIntent.ClearFilters) },
                modifier = Modifier.heightIn(min = FmMinTouchTarget),
            ) { Text("Clear filters", color = ArcColors.Orange) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RoomListingCard(
    room: RoomListingCardUi,
    isJoining: Boolean,
    nowMillis: Long,
    onJoin: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .testTag("board_listing_card")
            .semantics {
                contentDescription = "Room hosted by ${room.host.displayName}, ${room.seriesFormat.wire}"
            },
        shape = ArcShape.Card,
        colors = CardDefaults.cardColors(containerColor = ArcColors.Surface1),
        border = BorderStroke(1.dp, ArcColors.Line),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ArcAvatar(name = room.host.displayName)
                Text(
                    text = room.host.displayName.ifBlank { "Arc player" },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                FormatChip(format = room.seriesFormat)
            }
            Spacer(Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                com.arc.app.ui.components.RuleTag(text = room.teamType.wire.replace('_', ' '))
                com.arc.app.ui.components.RuleTag(text = "${room.rules.matchLengthMinutes} min")
            }
            Spacer(Modifier.height(6.dp))
            FmRulesSummary(
                seriesFormat = room.seriesFormat,
                teamType = room.teamType,
                rules = room.rules,
                platform = room.platform,
                region = room.region,
                language = room.language,
                expiresAt = room.expiresAt,
                ttlSeconds = room.ttlSeconds,
                nowMillis = nowMillis,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FmCountdownHint(expiresAt = room.expiresAt, prefix = "Expires in", nowMillis = nowMillis)
                val seconds = com.arc.app.feature.friendmatch.ui.common.secondsUntilServerDeadline(room.expiresAt, nowMillis)
                    ?: room.ttlSeconds?.toLong()
                if (seconds != null) {
                    val ttl = room.ttlSeconds?.toFloat() ?: 900f
                    TtlProgress(progress = (seconds.toFloat() / ttl).coerceIn(0f, 1f))
                }
                Spacer(Modifier.weight(1f))
                FmStatusChip(
                    label = room.status.wire,
                    tone = if (room.status == ListingStatusUi.OPEN) FmStatusTone.POSITIVE else FmStatusTone.NEUTRAL,
                )
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = ArcColors.Line)
            FmPrimaryButton(
                text = if (isJoining) "Joining…" else "Join room",
                onClick = onJoin,
                enabled = !isJoining && room.status == ListingStatusUi.OPEN,
                modifier = Modifier.fillMaxWidth().testTag("join_button"),
                a11yLabel = "Join ${room.host.displayName}'s room",
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844, name = "Friend Match · Room Board")
@Composable
private fun RoomBoardPreview() {
    ArcTheme {
        RoomBoardContent(
            state = RoomBoardUiState(
                filters = FriendMatchFilters(seriesFormat = SeriesFormatUi.BO3),
                rooms = listOf(
                    RoomListingCardUi(
                        listingId = "preview-listing",
                        host = PublicPlayerUi(userId = "preview-host", displayName = "Youssef M."),
                        seriesFormat = SeriesFormatUi.BO3,
                        teamType = TeamTypeUi.DREAM_TEAM,
                        rules = MatchRulesUi(
                            matchLengthMinutes = 6,
                            extraTime = true,
                            penalties = true,
                            maxSubstitutions = 3,
                        ),
                        region = "West Africa",
                        language = "en",
                        ttlSeconds = 780,
                    ),
                ),
            ),
            seriesEnabled = true,
            onIntent = {},
            onJoin = {},
            onBack = {},
            onCreateRoom = {},
        )
    }
}
