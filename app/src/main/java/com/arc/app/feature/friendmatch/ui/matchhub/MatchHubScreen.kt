package com.arc.app.feature.friendmatch.ui.matchhub

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.arc.app.feature.friendmatch.ui.common.FmMessageBanner
import com.arc.app.feature.friendmatch.ui.common.FmPrimaryButton
import com.arc.app.feature.friendmatch.ui.common.FmStatusChip
import com.arc.app.feature.friendmatch.ui.common.FmStatusTone
import com.arc.app.feature.friendmatch.ui.common.FmTopBar
import com.arc.app.feature.friendmatch.ui.common.MatchSessionUi
import com.arc.app.feature.friendmatch.ui.common.SessionStatusUi
import com.arc.app.ui.components.ArcMark
import com.arc.app.ui.theme.ArcColors
import com.arc.app.ui.theme.ArcShape
import com.arc.app.ui.theme.ArcType

/**
 * ARC-25 — Match Hub: Rooms, Requests, Friends, My Matches, Stats and Settings
 * navigation plus Create Room / Find Match primary actions.
 */
@Composable
fun MatchHubContent(
    activeSession: MatchSessionUi?,
    overlayPermissionGranted: Boolean,
    overlayEnabled: Boolean,
    onOpenRooms: () -> Unit,
    onOpenRequests: () -> Unit,
    onOpenCreateRoom: () -> Unit,
    onOpenFriends: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenLobby: (String) -> Unit,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArcColors.Bg),
    ) {
        FmTopBar(title = "Friend Match", onBack = onBack)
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
                ArcMark()
                Column {
                    Text("Find a 1v1", style = ArcType.Title)
                    Text(
                        "1v1 eFootball Android · Single, Bo3 and Bo5",
                        style = ArcType.BodySm,
                        color = ArcColors.Text2,
                    )
                }
            }
            if (activeSession != null && activeSession.status != SessionStatusUi.COMPLETED &&
                activeSession.status != SessionStatusUi.CANCELED &&
                activeSession.status != SessionStatusUi.EXPIRED
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    shape = ArcShape.Card,
                    colors = CardDefaults.cardColors(containerColor = ArcColors.Surface1),
                    border = BorderStroke(1.dp, ArcColors.Line),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Match in progress", style = ArcType.TitleSm)
                        FmStatusChip(
                            label = activeSession.status.wire.replace('_', ' ').lowercase()
                                .replaceFirstChar { it.uppercase() },
                            tone = FmStatusTone.CAUTION,
                        )
                        FmPrimaryButton(
                            text = "Return to lobby",
                            onClick = { onOpenLobby(activeSession.sessionId) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FmPrimaryButton(
                    text = "Create room",
                    onClick = onOpenCreateRoom,
                    modifier = Modifier.weight(1f).testTag("create_cta"),
                )
                com.arc.app.ui.components.ArcButton(
                    text = "Find match",
                    onClick = onOpenRooms,
                    variant = com.arc.app.ui.components.ArcButtonVariant.SECONDARY,
                    modifier = Modifier.weight(1f).testTag("play_button"),
                )
            }
            if (!overlayPermissionGranted || !overlayEnabled) {
                FmMessageBanner(
                    title = "Playing inside Arc",
                    body = "Overlay is optional. You can always exchange codes with the in-app card.",
                    tone = FmStatusTone.NEUTRAL,
                    actionLabel = "Overlay settings",
                    onAction = onOpenSettings,
                )
            }
            NavigationTile("Rooms", "Open lobbies, filters, TTL", onOpenRooms)
            NavigationTile("Match requests", "Post or accept a challenge", onOpenRequests)
            NavigationTile("Friends", "Requests and lobby invites", onOpenFriends)
            NavigationTile("My matches", "Series history and game scores", onOpenHistory)
            NavigationTile("My stats", "W-L-D, streaks and head-to-head", onOpenStats)
            NavigationTile("Settings", "Overlay permission and privacy", onOpenSettings)
        }
    }
}

@Composable
private fun NavigationTile(title: String, subtitle: String, onClick: () -> Unit) {
    com.arc.app.feature.friendmatch.ui.common.FmClickableCard(
        onClick = onClick,
        contentDescription = "Open $title",
    ) {
        Text(title, style = ArcType.TitleSm)
        Text(subtitle, style = ArcType.BodySm, color = ArcColors.Text2)
    }
}
