package com.arc.app.feature.friendmatch.ui.matchhub

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.tooling.preview.Preview
import com.arc.app.core.designsystem.ArcTheme
import com.arc.app.feature.friendmatch.ui.common.FmErrorBanner
import com.arc.app.feature.friendmatch.ui.common.FmLiveAnnouncement
import com.arc.app.feature.friendmatch.ui.common.FmMessageBanner
import com.arc.app.feature.friendmatch.ui.common.FmPrimaryButton
import com.arc.app.feature.friendmatch.ui.common.FriendMatchErrorCode
import com.arc.app.feature.friendmatch.ui.common.FriendMatchFailure
import com.arc.app.feature.friendmatch.ui.common.toErrorCopy
import com.arc.app.feature.friendmatch.ui.common.FriendMatchFiltersSheet
import com.arc.app.feature.friendmatch.ui.common.FriendMatchQuickAccess
import com.arc.app.feature.friendmatch.ui.common.FriendMatchQuickTab
import com.arc.app.feature.friendmatch.ui.common.MatchSessionUi
import com.arc.app.feature.friendmatch.ui.common.SessionStatusUi
import com.arc.app.feature.friendmatch.ui.common.SeriesFormatUi
import com.arc.app.feature.friendmatch.ui.roomboard.RoomBoardIntent
import com.arc.app.feature.friendmatch.ui.roomboard.RoomBoardUiState
import com.arc.app.feature.friendmatch.ui.roomboard.RoomListingCard
import com.arc.app.ui.components.ArcButton
import com.arc.app.ui.components.ArcButtonVariant
import com.arc.app.ui.components.ArcFilterChip
import com.arc.app.ui.components.ArcMark
import com.arc.app.ui.components.ArcSegmentedControl
import com.arc.app.ui.theme.ArcColors
import com.arc.app.ui.theme.ArcShape
import com.arc.app.ui.theme.ArcType

/** Friend Match Play board — visual entry point for discovery and session access. */
@Composable
fun MatchHubContent(
    activeSession: MatchSessionUi?,
    roomsState: RoomBoardUiState,
    seriesEnabled: Boolean,
    overlayPermissionGranted: Boolean,
    overlayEnabled: Boolean,
    onRoomsIntent: (RoomBoardIntent) -> Unit,
    onJoin: (String) -> Unit,
    onOpenRooms: () -> Unit,
    onOpenRequests: () -> Unit,
    onOpenCreateRoom: () -> Unit,
    onOpenFriends: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenLobby: (String?) -> Unit,
) {
    var showFilters by remember { mutableStateOf(false) }
    val hasActiveSession = activeSession != null && activeSession.status !in setOf(
        SessionStatusUi.COMPLETED,
        SessionStatusUi.CANCELED,
        SessionStatusUi.EXPIRED,
    )
    val joinFailureCode = (roomsState.inlineFailure as? FriendMatchFailure.Rpc)?.error?.code

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArcColors.Bg),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ArcMark(size = 32.dp)
                Text("ARC · FRIEND MATCH", style = ArcType.Overline, color = ArcColors.Text2)
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onOpenFriends, modifier = Modifier.testTag("friends_action")) {
                    Icon(
                        imageVector = Icons.Filled.Person,
                        contentDescription = "Friends",
                        tint = ArcColors.Text2,
                    )
                }
                IconButton(onClick = onOpenNotifications, modifier = Modifier.testTag("notifications_action")) {
                    Icon(
                        imageVector = Icons.Filled.Notifications,
                        contentDescription = "Notifications",
                        tint = ArcColors.Text2,
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 16.dp, top = 2.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Find a 1v1", style = ArcType.Title.copy(fontSize = 23.sp, lineHeight = 28.sp))
                    Text(
                        "Mobile · same platform only",
                        style = ArcType.BodySm,
                        color = ArcColors.Text2,
                    )
                }
                ArcButton(
                    text = "＋ Create",
                    onClick = onOpenCreateRoom,
                    variant = ArcButtonVariant.TONAL_ORANGE,
                    a11yLabel = "Create a room",
                    modifier = Modifier.testTag("create_cta"),
                )
            }
            FriendMatchQuickAccess(
                selected = FriendMatchQuickTab.PLAY,
                onPlay = onOpenRooms,
                onLobby = { onOpenLobby(activeSession?.sessionId) },
                onMatches = onOpenHistory,
                onStats = onOpenStats,
            )

            ArcSegmentedControl(
                options = listOf("Rooms", "Requests"),
                selected = "Rooms",
                onSelect = { selected -> if (selected == "Requests") onOpenRequests() },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                contentDescription = "Play board section",
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ArcFilterChip(
                        label = "All formats",
                        selected = roomsState.filters.seriesFormat == null,
                        onClick = { onRoomsIntent(RoomBoardIntent.SetFormat(null)) },
                        modifier = Modifier.testTag("play_filter_chip"),
                    )
                    val formats = if (seriesEnabled) {
                        listOf(SeriesFormatUi.SINGLE, SeriesFormatUi.BO3, SeriesFormatUi.BO5)
                    } else {
                        listOf(SeriesFormatUi.SINGLE)
                    }
                    formats.forEach { format ->
                        ArcFilterChip(
                            label = formatLabel(format),
                            selected = roomsState.filters.seriesFormat == format,
                            onClick = { onRoomsIntent(RoomBoardIntent.SetFormat(format)) },
                            modifier = Modifier.testTag("play_filter_chip"),
                        )
                    }
                }
                IconButton(
                    onClick = { showFilters = true },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("filters_action")
                        .semantics { contentDescription = "Open room filters" },
                ) {
                    val activeFilters = roomsState.filters.teamType != null || roomsState.filters.region != null || roomsState.filters.language != null
                    FilterGlyph(tint = if (activeFilters) ArcColors.Orange else ArcColors.Text2)
                }
            }

            FmLiveAnnouncement(roomsState.announcement)
            if (roomsState.staleNotice) {
                FmMessageBanner(
                    title = "Board may be out of date",
                    body = "Refresh to see the latest open rooms.",
                    actionLabel = "Refresh",
                    onAction = { onRoomsIntent(RoomBoardIntent.Refresh) },
                    tone = com.arc.app.feature.friendmatch.ui.common.FmStatusTone.CAUTION,
                )
            }
            roomsState.inlineFailure?.takeIf {
                joinFailureCode != FriendMatchErrorCode.ALREADY_IN_SESSION &&
                    joinFailureCode != FriendMatchErrorCode.BLOCKED
            }?.let { failure ->
                FmErrorBanner(
                    failure = failure,
                    onRetry = {
                        if (failure.toErrorCopy().refreshBoard) {
                            onRoomsIntent(RoomBoardIntent.Refresh)
                        } else {
                            onRoomsIntent(RoomBoardIntent.ClearJoinFailure)
                        }
                    },
                )
            }
            if (!overlayPermissionGranted || !overlayEnabled) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Overlay is optional · code exchange stays inside Arc",
                        style = ArcType.Micro,
                        color = ArcColors.Text3,
                        modifier = Modifier.weight(1f),
                    )
                    com.arc.app.feature.friendmatch.ui.common.FmSecondaryButton(
                        text = "Settings",
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("overlay_settings_action"),
                    )
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when {
                    roomsState.isLoading && roomsState.rooms.isEmpty() -> {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            CircularProgressIndicator(color = ArcColors.OrangeFill)
                            Text("Finding open rooms…", style = ArcType.BodySm, modifier = Modifier.padding(top = 12.dp))
                        }
                    }
                    roomsState.rooms.isEmpty() -> FriendMatchPitchEmptyState(
                        onCreateRoom = onOpenCreateRoom,
                        onPostRequest = onOpenRequests,
                        modifier = Modifier.fillMaxSize(),
                    )
                    else -> LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        if (hasActiveSession) {
                            val resumableSession = activeSession!!
                            item(key = "active-session") {
                                ActiveSessionCard(
                                    session = resumableSession,
                                    onClick = { onOpenLobby(resumableSession.sessionId) },
                                )
                            }
                        }
                        items(items = roomsState.rooms, key = { it.listingId }) { room ->
                            RoomListingCard(
                                room = room,
                                isJoining = roomsState.joiningListingId == room.listingId,
                                nowMillis = System.currentTimeMillis(),
                                onJoin = { onJoin(room.listingId) },
                            )
                        }
                        item {
                            if (roomsState.nextCursor != null) {
                                com.arc.app.feature.friendmatch.ui.common.FmSecondaryButton(
                                    text = if (roomsState.isLoading) "Loading more…" else "Load more rooms",
                                    onClick = { onRoomsIntent(RoomBoardIntent.LoadMore) },
                                    enabled = !roomsState.isLoading,
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                        }
                    }
                }
            }
        }
    }

    if (joinFailureCode == FriendMatchErrorCode.ALREADY_IN_SESSION) {
        val copy = roomsState.inlineFailure!!.toErrorCopy()
        AlertDialog(
            onDismissRequest = { onRoomsIntent(RoomBoardIntent.ClearJoinFailure) },
            title = { Text(copy.title) },
            text = { Text(copy.body) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRoomsIntent(RoomBoardIntent.ClearJoinFailure)
                        onOpenLobby(activeSession?.sessionId)
                    },
                ) { Text("Go to lobby") }
            },
            dismissButton = {
                TextButton(onClick = { onRoomsIntent(RoomBoardIntent.ClearJoinFailure) }) { Text("Stay") }
            },
        )
    }
    if (joinFailureCode == FriendMatchErrorCode.BLOCKED) {
        val copy = roomsState.inlineFailure!!.toErrorCopy()
        AlertDialog(
            onDismissRequest = { onRoomsIntent(RoomBoardIntent.ClearJoinFailure) },
            title = { Text(copy.title) },
            text = { Text(copy.body) },
            confirmButton = {
                TextButton(onClick = { onRoomsIntent(RoomBoardIntent.ClearJoinFailure) }) { Text("OK") }
            },
        )
    }

    if (showFilters) {
        FriendMatchFiltersSheet(
            filters = roomsState.filters,
            onApply = {
                onRoomsIntent(RoomBoardIntent.SetFilters(it))
                showFilters = false
            },
            onDismiss = { showFilters = false },
        )
    }
}

@Composable
private fun FilterGlyph(tint: androidx.compose.ui.graphics.Color) {
    Canvas(Modifier.size(20.dp)) {
        val stroke = 1.7.dp.toPx()
        val left = 2.dp.toPx()
        val right = size.width - left
        val rows = listOf(5.dp.toPx(), size.height / 2f, size.height - 5.dp.toPx())
        val knobXs = listOf(size.width * 0.34f, size.width * 0.68f, size.width * 0.44f)
        rows.forEachIndexed { index, y ->
            drawLine(tint, Offset(left, y), Offset(right, y), stroke)
            drawCircle(
                color = tint,
                radius = 2.2.dp.toPx(),
                center = Offset(knobXs[index], y),
            )
        }
    }
}

@Composable
private fun ActiveSessionCard(session: MatchSessionUi, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
        shape = ArcShape.Card,
        colors = CardDefaults.cardColors(containerColor = ArcColors.Surface1),
        border = androidx.compose.foundation.BorderStroke(1.dp, ArcColors.OrangeBorder),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Match in progress", style = ArcType.TitleSm)
                Text(
                    "${session.seriesFormat.wire} · Game ${session.currentGameNo} of ${session.maxGames} · ${session.hostSeriesWins}–${session.joinerSeriesWins}",
                    style = ArcType.BodySm,
                    color = ArcColors.Text2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text("Resume ›", style = ArcType.Label, color = ArcColors.Orange)
        }
    }
}

@Composable
private fun FriendMatchPitchEmptyState(
    onCreateRoom: () -> Unit,
    onPostRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = ArcShape.Sheet,
            colors = CardDefaults.cardColors(containerColor = ArcColors.Surface1),
            border = androidx.compose.foundation.BorderStroke(1.dp, ArcColors.Line),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(132.dp)
                        .testTag("empty_pitch_illustration")
                        .semantics { contentDescription = "Line-art football pitch" },
                ) {
                    val stroke = 1.5.dp.toPx()
                    val inset = 8.dp.toPx()
                    val width = size.width - inset * 2
                    val height = size.height - inset * 2
                    val line = ArcColors.Cyan.copy(alpha = 0.55f)
                    drawRoundRect(
                        color = line,
                        topLeft = Offset(inset, inset),
                        size = Size(width, height),
                        cornerRadius = CornerRadius(12.dp.toPx()),
                        style = Stroke(stroke),
                    )
                    drawLine(line, Offset(size.width / 2, inset), Offset(size.width / 2, size.height - inset), stroke)
                    drawCircle(line, radius = height * 0.20f, center = Offset(size.width / 2, size.height / 2), style = Stroke(stroke))
                    val boxWidth = width * 0.16f
                    val boxHeight = height * 0.54f
                    drawRect(
                        color = line,
                        topLeft = Offset(inset, (size.height - boxHeight) / 2),
                        size = Size(boxWidth, boxHeight),
                        style = Stroke(stroke),
                    )
                    drawRect(
                        color = line,
                        topLeft = Offset(size.width - inset - boxWidth, (size.height - boxHeight) / 2),
                        size = Size(boxWidth, boxHeight),
                        style = Stroke(stroke),
                    )
                    drawArc(
                        color = ArcColors.OrangeFill.copy(alpha = 0.8f),
                        startAngle = -65f,
                        sweepAngle = 130f,
                        useCenter = false,
                        topLeft = Offset(size.width / 2 - 13.dp.toPx(), size.height / 2 - 13.dp.toPx()),
                        size = Size(26.dp.toPx(), 26.dp.toPx()),
                        style = Stroke(2.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
                Text("No open 1v1 rooms yet", style = ArcType.TitleSm)
                Text(
                    "Create a room or post a match request. We’ll help you find your next opponent.",
                    style = ArcType.BodySm,
                    color = ArcColors.Text2,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FmPrimaryButton(
                        text = "Create room",
                        onClick = onCreateRoom,
                        modifier = Modifier.weight(1f),
                    )
                    com.arc.app.feature.friendmatch.ui.common.FmSecondaryButton(
                        text = "Post request",
                        onClick = onPostRequest,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

private fun formatLabel(format: SeriesFormatUi): String = when (format) {
    SeriesFormatUi.SINGLE -> "Single"
    SeriesFormatUi.BO3 -> "Best of 3"
    SeriesFormatUi.BO5 -> "Best of 5"
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844, name = "Friend Match · Play")
@Composable
private fun MatchHubPreview() {
    ArcTheme {
        MatchHubContent(
            activeSession = null,
            roomsState = RoomBoardUiState(),
            seriesEnabled = true,
            overlayPermissionGranted = false,
            overlayEnabled = false,
            onRoomsIntent = {},
            onJoin = {},
            onOpenRooms = {},
            onOpenRequests = {},
            onOpenCreateRoom = {},
            onOpenFriends = {},
            onOpenNotifications = {},
            onOpenHistory = {},
            onOpenStats = {},
            onOpenSettings = {},
            onOpenLobby = {},
        )
    }
}
