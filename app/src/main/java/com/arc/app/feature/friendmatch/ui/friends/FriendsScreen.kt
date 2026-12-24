package com.arc.app.feature.friendmatch.ui.friends

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.arc.app.feature.friendmatch.ui.common.FmErrorBanner
import com.arc.app.feature.friendmatch.ui.common.FmLiveAnnouncement
import com.arc.app.feature.friendmatch.ui.common.FmPrimaryButton
import com.arc.app.feature.friendmatch.ui.common.FmSecondaryButton
import com.arc.app.feature.friendmatch.ui.common.FmTopBar
import com.arc.app.feature.friendmatch.ui.common.FriendCardUi
import com.arc.app.feature.friendmatch.ui.common.FriendRequestCardUi
import com.arc.app.feature.friendmatch.ui.safety.SafetySource
import com.arc.app.feature.friendmatch.ui.safety.SafetyTarget

/** ARC-30 — Friends screen: friend lifecycle, lobby invites, block/report entry. */
@Composable
fun FriendsContent(
    state: FriendsUiState,
    onIntent: (FriendsIntent) -> Unit,
    onSendRequest: (String) -> Unit,
    onRespondRequest: (String, Boolean) -> Unit,
    onCancelRequest: (String) -> Unit,
    onRemoveFriend: (String) -> Unit,
    onInviteToLobby: (String, String) -> Unit,
    onOpenSafety: (SafetyTarget, SafetySource) -> Unit,
    onBack: () -> Unit,
) {
    var recipientId by remember { mutableStateOf("") }
    Column(modifier = Modifier.fillMaxSize()) {
        FmTopBar(
            title = "Friends",
            onBack = onBack,
            trailing = { FmSecondaryButton(text = "Refresh", onClick = { onIntent(FriendsIntent.Refresh) }) },
        )
        FmLiveAnnouncement(state.announcement)
        state.failure?.let { FmErrorBanner(failure = it, onRetry = { onIntent(FriendsIntent.Refresh) }) }
        OutlinedTextField(
            value = recipientId,
            onValueChange = { recipientId = it },
            label = { Text("Player ID to add (UUID)") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .semantics { contentDescription = "Player ID to add" },
        )
        FmSecondaryButton(
            text = "Send friend request",
            onClick = {
                if (recipientId.isNotBlank()) {
                    onSendRequest(recipientId.trim())
                    recipientId = ""
                }
            },
            enabled = recipientId.isNotBlank(),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            item { Text("Incoming requests", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(16.dp)) }
            items(items = state.incoming, key = { it.requestId }) { request ->
                IncomingRequestRow(
                    request = request,
                    onAccept = { onRespondRequest(request.requestId, true) },
                    onDecline = { onRespondRequest(request.requestId, false) },
                )
            }
            if (state.outgoing.isNotEmpty()) {
                item { Text("Sent requests", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(16.dp)) }
                items(items = state.outgoing, key = { it.requestId }) { request ->
                    OutgoingRequestRow(
                        request = request,
                        onCancel = { onCancelRequest(request.requestId) },
                    )
                }
            }
            item { Text("Friends", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(16.dp)) }
            items(items = state.friends, key = { it.user.userId }) { friend ->
                FriendRow(
                    friend = friend,
                    onInvite = { onInviteToLobby(friend.user.userId, friend.user.displayName) },
                    onRemove = { onRemoveFriend(friend.user.userId) },
                    onOpenSafety = onOpenSafety,
                )
            }
            item {
                if (state.friendsCursor != null) {
                    FmSecondaryButton(
                        text = "Load more friends",
                        onClick = { onIntent(FriendsIntent.LoadMoreFriends) },
                        enabled = !state.isLoading,
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                    )
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun IncomingRequestRow(
    request: FriendRequestCardUi,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(request.sender.displayName.ifBlank { "Arc player" }, style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FmPrimaryButton(text = "Accept", onClick = onAccept, modifier = Modifier.weight(1f).testTag("accept_button"))
                FmSecondaryButton(text = "Decline", onClick = onDecline, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun OutgoingRequestRow(request: FriendRequestCardUi, onCancel: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("To ${request.recipient.displayName.ifBlank { "Arc player" }} · ${request.status.wire}")
            FmSecondaryButton(text = "Cancel", onClick = onCancel)
        }
    }
}

@Composable
private fun FriendRow(
    friend: FriendCardUi,
    onInvite: () -> Unit,
    onRemove: () -> Unit,
    onOpenSafety: (SafetyTarget, SafetySource) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(friend.user.displayName.ifBlank { "Arc player" }, style = MaterialTheme.typography.titleMedium)
            listOfNotNull(friend.user.region, friend.user.language).joinToString(" · ").takeIf { it.isNotEmpty() }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FmPrimaryButton(text = "Invite to lobby", onClick = onInvite, modifier = Modifier.weight(1f))
                FmSecondaryButton(text = "Remove", onClick = onRemove, modifier = Modifier.weight(1f))
            }
            FmSecondaryButton(
                text = "Report / Block",
                onClick = { onOpenSafety(SafetyTarget(friend.user.userId, friend.user.displayName), SafetySource.FRIENDS) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
