package com.arc.app.feature.friendmatch.ui.roomboard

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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.arc.app.feature.friendmatch.ui.common.FmAsyncContent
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
import com.arc.app.feature.friendmatch.ui.common.FriendMatchFilters
import com.arc.app.feature.friendmatch.ui.common.ListingStatusUi
import com.arc.app.feature.friendmatch.ui.common.RoomListingCardUi
import com.arc.app.feature.friendmatch.ui.common.SeriesFormatUi
import com.arc.app.feature.friendmatch.ui.common.TeamTypeUi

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
) {
    Column(modifier = Modifier.fillMaxSize()) {
        FmTopBar(title = "Open rooms", onBack = onBack, trailing = {
            FmSecondaryButton(
                text = "Refresh",
                onClick = { onIntent(RoomBoardIntent.Refresh) },
                modifier = Modifier.semantics { a11yLabel = "Refresh room board" },
            )
        })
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
        state.inlineFailure?.let { failure ->
            FmErrorBanner(
                failure = failure,
                onRetry = {
                    if (failure.copy().refreshBoard) {
                        onIntent(RoomBoardIntent.Refresh)
                    } else {
                        onIntent(RoomBoardIntent.JoinFinished)
                    }
                },
            )
        }
        FilterRow(
            filters = state.filters,
            seriesEnabled = seriesEnabled,
            onIntent = onIntent,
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
}

@Composable
private fun FilterRow(
    filters: FriendMatchFilters,
    seriesEnabled: Boolean,
    onIntent: (RoomBoardIntent) -> Unit,
) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(text = "Format", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FmSecondaryButton(
                text = "All formats",
                onClick = { onIntent(RoomBoardIntent.SetFormat(null)) },
                enabled = filters.seriesFormat != null,
            )
            val formats = if (seriesEnabled) {
                listOf(SeriesFormatUi.SINGLE, SeriesFormatUi.BO3, SeriesFormatUi.BO5)
            } else {
                listOf(SeriesFormatUi.SINGLE)
            }
            formats.forEach { format ->
                FmSecondaryButton(
                    text = format.wire,
                    onClick = { onIntent(RoomBoardIntent.SetFormat(format)) },
                    enabled = filters.seriesFormat != format,
                    modifier = Modifier.semantics { a11yLabel = "Filter by ${format.wire}" },
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(text = "Team type", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FmSecondaryButton(
                text = "All teams",
                onClick = { onIntent(RoomBoardIntent.SetTeamType(null)) },
                enabled = filters.teamType != null,
            )
            TeamTypeUi.entries.forEach { team ->
                FmSecondaryButton(
                    text = team.wire.replace('_', ' '),
                    onClick = { onIntent(RoomBoardIntent.SetTeamType(team)) },
                    enabled = filters.teamType != team,
                )
            }
        }
        if (filters.hasActiveFilter) {
            TextButton(
                onClick = { onIntent(RoomBoardIntent.ClearFilters) },
                modifier = Modifier.heightIn(min = FmMinTouchTarget),
            ) { Text("Clear filters") }
        }
    }
}

@Composable
private fun RoomListingCard(
    room: RoomListingCardUi,
    isJoining: Boolean,
    nowMillis: Long,
    onJoin: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .semantics {
                contentDescription = "Room hosted by ${room.host.displayName}, ${room.seriesFormat.wire}"
            },
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = room.host.displayName.ifBlank { "Arc player" },
                    style = MaterialTheme.typography.titleMedium,
                )
                FmStatusChip(
                    label = room.status.wire,
                    tone = if (room.status == ListingStatusUi.OPEN) FmStatusTone.POSITIVE else FmStatusTone.NEUTRAL,
                )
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
            FmCountdownHint(expiresAt = room.expiresAt, prefix = "Expires in", nowMillis = nowMillis)
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            FmPrimaryButton(
                text = if (isJoining) "Joining…" else "Join room",
                onClick = onJoin,
                enabled = !isJoining && room.status == ListingStatusUi.OPEN,
                modifier = Modifier.fillMaxWidth(),
                a11yLabel = "Join ${room.host.displayName}'s room",
            )
        }
    }
}
