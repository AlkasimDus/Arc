package com.arc.app.feature.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MailOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.arc.app.R
import com.arc.app.core.designsystem.ArcColors
import com.arc.app.core.designsystem.ArcEmptyState
import com.arc.app.core.domain.AppError

/**
 * SCR-16 / SCR-22 — pure chat inbox surface (docs/04 §E): WhatsApp-style
 * search + filter chips + conversation rows with preview glyphs, time and
 * unread pill. Four states: loading skeletons, content, empty, error.
 * All visuals from docs/05 tokens — no hard-coded colours.
 */
@Composable
fun ChatInboxContent(
    state: ChatInboxUiState,
    onIntent: (ChatInboxIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        Text(
            text = stringResource(R.string.chat_inbox_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
        TextField(
            value = state.query,
            onValueChange = { onIntent(ChatInboxIntent.QueryChanged(it)) },
            placeholder = { Text(stringResource(R.string.chat_search_hint)) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            FilterChip(
                selected = state.filter == ChatInboxFilter.ALL,
                onClick = { onIntent(ChatInboxIntent.FilterChanged(ChatInboxFilter.ALL)) },
                label = { Text(stringResource(R.string.chat_filter_all)) },
            )
            FilterChip(
                selected = state.filter == ChatInboxFilter.UNREAD,
                onClick = { onIntent(ChatInboxIntent.FilterChanged(ChatInboxFilter.UNREAD)) },
                label = {
                    Text(
                        stringResource(
                            R.string.chat_filter_unread,
                            state.conversations.sumOf { it.unreadCount },
                        ),
                    )
                },
            )
        }
        when {
            state.isLoading -> InboxSkeletons()
            state.error != null -> InboxError(state.error) { onIntent(ChatInboxIntent.Retry) }
            state.conversations.isEmpty() && state.query.isNotBlank() -> ArcEmptyState(
                icon = Icons.Filled.Search,
                title = stringResource(R.string.chat_search_empty_title, state.query),
                body = stringResource(R.string.chat_search_hint),
                actionLabel = stringResource(R.string.chat_search_clear),
                onAction = { onIntent(ChatInboxIntent.ClearSearch) },
            )
            state.conversations.isEmpty() -> ArcEmptyState(
                icon = Icons.Filled.MailOutline,
                title = stringResource(R.string.chat_empty_title),
                body = stringResource(R.string.chat_empty_body),
            )
            else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(state.conversations, key = { it.id }) { conversation ->
                    ConversationRow(
                        conversation = conversation,
                        onClick = { onIntent(ChatInboxIntent.OpenConversation(conversation.id)) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ConversationRow(
    conversation: ChatConversationUi,
    onClick: () -> Unit,
) {
    val unreadLabel = stringResource(R.string.chat_unread_count, conversation.unreadCount)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .semantics {
                contentDescription = conversation.name
            },
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(Color(ArcColors.NAVY_700)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = conversation.initials,
                style = MaterialTheme.typography.labelLarge,
                color = Color(ArcColors.WHITE),
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = conversation.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (conversation.unreadCount > 0) FontWeight.Bold else null,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                val voiceLabel = conversation.voiceDurationLabel
                if (conversation.isVoicePreview || voiceLabel != null) {
                    ChatMicIcon(
                        modifier = Modifier.size(14.dp),
                        tint = Color(ArcColors.GREY_600),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (voiceLabel != null) {
                            stringResource(R.string.chat_voice_preview, voiceLabel)
                        } else {
                            stringResource(R.string.chat_voice_message)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(ArcColors.GREY_600),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    val statusLabel = when (conversation.previewGlyph) {
                        StatusGlyph.SENT -> stringResource(R.string.chat_status_sent)
                        StatusGlyph.DELIVERED -> stringResource(R.string.chat_status_delivered)
                        StatusGlyph.READ -> stringResource(R.string.chat_status_read)
                        StatusGlyph.NONE -> null
                    }
                    StatusTicks(
                        glyph = conversation.previewGlyph,
                        tint = Color(ArcColors.GREY_600),
                        modifier = Modifier.size(14.dp),
                        contentDescription = statusLabel,
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = conversation.preview,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(ArcColors.GREY_600),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = conversation.timeLabel,
                style = MaterialTheme.typography.bodySmall,
                color = Color(ArcColors.GREY_600),
            )
            if (conversation.unreadCount > 0) {
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(ArcColors.ORANGE_500))
                        .semantics { contentDescription = unreadLabel },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = conversation.unreadCount.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(ArcColors.WHITE),
                    )
                }
            }
        }
    }
}

@Composable
private fun InboxSkeletons() {
    Column {
        repeat(6) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color(ArcColors.GREY_100)),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Box(
                        modifier = Modifier
                            .width(140.dp)
                            .height(14.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(Color(ArcColors.GREY_100)),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .width(200.dp)
                            .height(12.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(ArcColors.GREY_100)),
                    )
                }
            }
        }
    }
}

@Composable
private fun InboxError(error: AppError, onRetry: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
    ) {
        val message = when (error) {
            else -> stringResource(R.string.error_network)
        }
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        OutlinedButton(onClick = onRetry, modifier = Modifier.padding(top = 16.dp)) {
            Text(stringResource(R.string.chat_retry))
        }
    }
}
