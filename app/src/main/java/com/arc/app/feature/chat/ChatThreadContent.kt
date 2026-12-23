package com.arc.app.feature.chat

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arc.app.R
import com.arc.app.core.designsystem.ArcColors
import com.arc.app.core.domain.AppError
import kotlinx.coroutines.launch

/**
 * SCR-17 / SCR-23 — pure chat thread surface (docs/04 §E): WhatsApp-style
 * header, day dividers, grouped bubbles with inline time + status ticks,
 * voice bubbles, typing indicator, failed-send retry, pagination spinner,
 * mic↔send input bar and the recording strip. Pure state → intents only;
 * sending/realtime wiring lands Phase 4/5.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatThreadContent(
    state: ChatThreadUiState,
    onIntent: (ChatThreadIntent) -> Unit,
    modifier: Modifier = Modifier,
    onLoadOlder: () -> Unit = {},
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val lastMessageKey = state.dayGroups.lastOrNull()?.messages?.lastOrNull()?.id

    // Newest-first UX: land on the latest bubble, follow new sends (docs/04 SCR-17).
    LaunchedEffect(lastMessageKey) {
        if (lastMessageKey != null) {
            val count = threadItemCount(state)
            if (count > 0) listState.scrollToItem(count - 1)
        }
    }
    // Older history when the list sits at the top (FR-CH-02 pagination).
    LaunchedEffect(state.isLoading, state.isLoadingMore, state.hasMore) {
        if (state.isLoading || state.isLoadingMore || !state.hasMore) return@LaunchedEffect
        if (state.dayGroups.isEmpty()) return@LaunchedEffect
        if (listState.firstVisibleItemIndex <= 1) onLoadOlder()
    }

    Column(modifier = modifier.fillMaxSize()) {
        ThreadHeader(state, onIntent)
        if (state.voiceHandoffRetryAvailable) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(ArcColors.WARNING).copy(alpha = 0.12f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = stringResource(R.string.chat_voice_handoff_retry),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(ArcColors.GREY_900),
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = { onIntent(ChatThreadIntent.RetryVoiceHandoff) },
                    enabled = !state.voiceHandoffRetrying,
                ) {
                    Text(stringResource(R.string.chat_retry_voice_handoff))
                }
            }
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.isLoading -> ThreadSkeleton()
                state.error != null -> ThreadError(
                    error = state.error,
                    onRetry = { onIntent(ChatThreadIntent.Retry) },
                )
                else -> Box(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = 8.dp),
                    ) {
                        if (state.isLoadingMore) {
                            item(key = "loading-more") { LoadingMoreRow() }
                        }
                        state.dayGroups.forEach { group ->
                            item(key = "divider-${group.label}") { DayDivider(group.label) }
                            group.messages.forEach { message ->
                                item(key = message.id) {
                                    MessageRow(
                                        message = message,
                                        onLongPress = { onIntent(ChatThreadIntent.LongPress(message.id)) },
                                        onRetry = { onIntent(ChatThreadIntent.RetrySend(message.id)) },
                                        onVoicePlayback = { onIntent(ChatThreadIntent.ToggleVoicePlayback(message.id)) },
                                    )
                                }
                            }
                        }
                        if (state.isPeerTyping) {
                            item(key = "typing") { TypingRow() }
                        }
                    }
                    if (state.dayGroups.isEmpty()) {
                        Text(
                            text = stringResource(R.string.chat_thread_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(ArcColors.GREY_600),
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(32.dp),
                        )
                    }
                }
            }
            if (state.showJumpBottom) {
                val jumpLabel = stringResource(R.string.chat_jump_bottom)
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp)
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color(ArcColors.GREY_100))
                        .clickable {
                            onIntent(ChatThreadIntent.JumpBottom)
                            scope.launch {
                                val count = threadItemCount(state)
                                if (count > 0) listState.scrollToItem(count - 1)
                            }
                        }
                        .semantics { contentDescription = jumpLabel },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowDown,
                        contentDescription = null,
                        tint = Color(ArcColors.NAVY_900),
                    )
                }
            }
        }
        if (state.isRecording) {
            RecordingStrip(state, onIntent)
        } else {
            InputBar(state, onIntent)
        }
    }

    // SCR-25 confirm dialogs (block / report).
    if (state.showBlockDialog) {
        ChatBlockDialog(
            name = state.peerName,
            onConfirm = { onIntent(ChatThreadIntent.ConfirmBlock) },
            onDismiss = { onIntent(ChatThreadIntent.DismissBlock) },
        )
    }
    if (state.showReportDialog) {
        ChatReportDialog(
            onConfirm = { onIntent(ChatThreadIntent.ConfirmReport) },
            onDismiss = { onIntent(ChatThreadIntent.DismissReport) },
        )
    }
    // SCR-24 long-press action sheet (Copy / Report only — docs/09 §1).
    val selectedId = state.selectedMessageId
    if (state.showActions && selectedId != null) {
        ModalBottomSheet(
            onDismissRequest = { onIntent(ChatThreadIntent.DismissActions) },
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                Text(
                    text = stringResource(R.string.chat_menu_copy),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onIntent(ChatThreadIntent.CopyMessage(selectedId)) }
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                )
                Text(
                    text = stringResource(R.string.chat_menu_report),
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color(ArcColors.ERROR),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onIntent(ChatThreadIntent.ReportMessage(selectedId)) }
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                )
            }
        }
    }
}

/** Item count mirrors the LazyColumn above — used for scroll targeting. */
private fun threadItemCount(state: ChatThreadUiState): Int =
    (if (state.isLoadingMore) 1 else 0) +
        state.dayGroups.sumOf { 1 + it.messages.size } +
        (if (state.isPeerTyping) 1 else 0)

@Composable
private fun ThreadHeader(state: ChatThreadUiState, onIntent: (ChatThreadIntent) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 8.dp),
    ) {
        IconButton(onClick = { onIntent(ChatThreadIntent.Back) }) {
            Icon(
                imageVector = Icons.Filled.ArrowBack,
                contentDescription = stringResource(R.string.chat_back),
            )
        }
        ChatAvatar(initials = state.peerInitials)
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = state.peerName,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .clickable { onIntent(ChatThreadIntent.OpenProfile) },
        )
        Box {
            IconButton(onClick = { onIntent(ChatThreadIntent.OpenHeaderMenu) }) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = stringResource(R.string.chat_overflow),
                )
            }
            DropdownMenu(
                expanded = state.showMenu,
                onDismissRequest = { onIntent(ChatThreadIntent.DismissMenu) },
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.chat_block_confirm)) },
                    onClick = { onIntent(ChatThreadIntent.RequestBlock) },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.chat_menu_report)) },
                    onClick = { onIntent(ChatThreadIntent.RequestReportUser) },
                )
            }
        }
    }
}

@Composable
private fun DayDivider(label: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = Color(ArcColors.GREY_600),
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(Color(ArcColors.GREY_100))
                .padding(horizontal = 12.dp, vertical = 4.dp),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageRow(
    message: ChatMessageUi,
    onLongPress: () -> Unit,
    onRetry: () -> Unit,
    onVoicePlayback: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp),
        horizontalAlignment = if (message.isOutgoing) Alignment.End else Alignment.Start,
    ) {
        val bubbleShape = if (message.isGroupLast && message.isOutgoing) {
            RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 4.dp)
        } else if (message.isGroupLast) {
            RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 4.dp, bottomEnd = 18.dp)
        } else {
            RoundedCornerShape(18.dp)
        }
        Surface(
            shape = bubbleShape,
            color = if (message.isOutgoing) Color(ArcColors.NAVY_700) else Color(ArcColors.NAVY_800),
            modifier = Modifier.combinedClickable(onClick = { }, onLongClick = onLongPress),
        ) {
            if (message.voice != null) {
                VoiceBubbleBody(message, onVoicePlayback)
            } else {
                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                    Text(
                        text = message.body.orEmpty(),
                        style = if (message.isEmojiLarge) {
                            MaterialTheme.typography.titleLarge.copy(fontSize = 32.sp)
                        } else {
                            MaterialTheme.typography.bodyMedium
                        },
                        color = Color(ArcColors.TEXT_ON_DARK),
                    )
                    if (message.isGroupLast) {
                        MetaRow(message)
                    }
                }
            }
        }
        if (message.isFailed) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .sizeIn(minHeight = 48.dp)
                    .clickable(enabled = message.canRetry, onClick = onRetry)
                    .semantics { role = Role.Button }
                    .padding(top = 2.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = null,
                    tint = Color(ArcColors.ERROR),
                    modifier = Modifier.size(14.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(
                        if (message.canRetry) R.string.chat_voice_send_retryable else R.string.chat_voice_send_failed,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(ArcColors.ERROR),
                )
            }
        }
    }
}

@Composable
private fun voicePlaybackFailureString(reason: String?): Int = when (reason) {
    "SESSION_CLOSED", "UNAUTHORIZED" -> R.string.chat_voice_playback_session_failed
    "NETWORK_FAILURE", "DOWNLOAD_FAILED", "SIGNED_URL_FAILED", "SIGNED_URL_EXPIRED" ->
        R.string.chat_voice_playback_network_failed
    "NOT_FOUND" -> R.string.chat_voice_playback_missing
    "INVALID_KEY", "INVALID_CONTENT" -> R.string.chat_voice_playback_invalid
    "CAPACITY_EXCEEDED", "STORAGE_FAILURE" -> R.string.chat_voice_playback_storage_failed
    else -> R.string.chat_voice_playback_failed
}

@Composable
private fun MetaRow(message: ChatMessageUi) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.padding(top = 2.dp),
    ) {
        Text(
            text = message.timeLabel,
            style = MaterialTheme.typography.bodySmall,
            color = Color(ArcColors.TEXT_ON_DARK).copy(alpha = 0.7f),
        )
        val status = message.status
        if (status != StatusGlyph.NONE && message.isOutgoing) {
            val label = when (status) {
                StatusGlyph.SENT -> stringResource(R.string.chat_status_sent)
                StatusGlyph.DELIVERED -> stringResource(R.string.chat_status_delivered)
                StatusGlyph.READ -> stringResource(R.string.chat_status_read)
                StatusGlyph.NONE -> null
            }
            StatusTicks(
                glyph = status,
                tint = if (status == StatusGlyph.READ) {
                    Color(ArcColors.ORANGE_500)
                } else {
                    Color(ArcColors.GREY_600)
                },
                modifier = Modifier.size(14.dp),
                contentDescription = label,
            )
        }
    }
}

@Composable
private fun VoiceBubbleBody(message: ChatMessageUi, onPlayback: () -> Unit) {
    val voice = message.voice ?: return
    val playLabel = stringResource(
        when {
            voice.playbackFailed -> R.string.chat_voice_retry_playback
            voice.isPlaying -> R.string.chat_voice_pause
            else -> R.string.chat_voice_play
        },
    )
    Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (message.isOutgoing) {
                VoiceAvatar()
                Spacer(modifier = Modifier.width(8.dp))
            }
            if (voice.isUnavailable) {
                Text(
                    text = stringResource(R.string.chat_voice_unavailable),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(ArcColors.TEXT_ON_DARK),
                    modifier = Modifier.weight(1f),
                )
            } else {
                IconButton(onClick = onPlayback) {
                    if (voice.isPlaying) {
                        ChatPauseIcon(
                            modifier = Modifier.size(24.dp),
                            tint = Color(ArcColors.ORANGE_500),
                            contentDescription = playLabel,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = playLabel,
                            tint = Color(ArcColors.TEXT_ON_DARK),
                        )
                    }
                }
            }
            VoiceWaveform(
                peaks = voice.peaks,
                progress = voice.progress,
                modifier = Modifier
                    .weight(1f)
                    .height(32.dp),
            )
            if (!message.isOutgoing) {
                Spacer(modifier = Modifier.width(8.dp))
                VoiceAvatar()
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = voice.durationLabel,
                style = MaterialTheme.typography.bodySmall,
                color = Color(ArcColors.TEXT_ON_DARK).copy(alpha = 0.7f),
                modifier = Modifier.weight(1f),
            )
            if (message.isGroupLast) {
                MetaRow(message)
            }
        }
        val sendStatus = when (message.voiceSendState) {
            VoiceSendState.Queued -> stringResource(R.string.chat_voice_status_queued)
            VoiceSendState.Uploading -> stringResource(R.string.chat_voice_status_uploading)
            VoiceSendState.Verifying -> stringResource(R.string.chat_voice_status_verifying)
            VoiceSendState.Inserting -> stringResource(R.string.chat_voice_status_sending)
            VoiceSendState.Sent, null, is VoiceSendState.Failed -> null
        }
        if (sendStatus != null) {
            Text(
                text = sendStatus,
                style = MaterialTheme.typography.bodySmall,
                color = Color(ArcColors.TEXT_ON_DARK).copy(alpha = 0.7f),
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        if (voice.playbackFailed) {
            Text(
                text = stringResource(voicePlaybackFailureString(voice.playbackFailureReason)),
                style = MaterialTheme.typography.bodySmall,
                color = Color(ArcColors.ERROR),
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

@Composable
private fun VoiceAvatar() {
    Box {
        ChatAvatar(initials = "", size = 36.dp)
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .size(16.dp)
                .clip(CircleShape)
                .background(Color(ArcColors.ORANGE_500)),
            contentAlignment = Alignment.Center,
        ) {
            ChatMicIcon(
                modifier = Modifier.size(10.dp),
                tint = Color(ArcColors.WHITE),
            )        }
    }
}

@Composable
private fun TypingRow() {
    val transition = rememberInfiniteTransition(label = "typing")
    val alpha by transition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(500), RepeatMode.Reverse),
        label = "typing-alpha",
    )
    val typingLabel = stringResource(R.string.chat_typing)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 4.dp, bottomEnd = 18.dp))
            .background(Color(ArcColors.NAVY_800))
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .semantics { contentDescription = typingLabel },
    ) {
        repeat(3) {
            Box(
                modifier = Modifier
                    .padding(horizontal = 3.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(Color(ArcColors.GREY_400)),
            )
        }
    }
}

@Composable
private fun LoadingMoreRow() {
    val label = stringResource(R.string.chat_loading_more)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(
            modifier = Modifier
                .size(24.dp)
                .semantics { contentDescription = label },
            color = Color(ArcColors.ORANGE_500),
            strokeWidth = 2.dp,
        )
    }
}

@Composable
private fun InputBar(state: ChatThreadUiState, onIntent: (ChatThreadIntent) -> Unit) {
    Row(
        verticalAlignment = Alignment.Bottom,
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(ArcColors.WHITE))
            .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(ArcColors.GREY_50))
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            ) {
                if (state.inputText.isEmpty()) {
                    Text(
                        text = stringResource(R.string.chat_thread_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(ArcColors.GREY_400),
                    )
                }
                BasicTextField(
                    value = state.inputText,
                    onValueChange = { onIntent(ChatThreadIntent.InputChanged(it)) },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = Color(ArcColors.GREY_900),
                    ),
                    cursorBrush = SolidColor(Color(ArcColors.ORANGE_500)),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (state.inputText.length >= 900) {
                Text(
                    text = stringResource(R.string.chat_char_counter, state.inputText.length),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (state.inputText.length >= 1000) {
                        Color(ArcColors.WARNING)
                    } else {
                        Color(ArcColors.GREY_600)
                    },
                    modifier = Modifier
                        .align(Alignment.End)
                        .padding(top = 2.dp, end = 4.dp),
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        val hasText = state.inputText.isNotBlank()
        val sendLabel = stringResource(R.string.chat_send)
        val recordLabel = stringResource(R.string.chat_record_voice)
        val actionEnabled = hasText || state.canRecordVoice
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(Color(ArcColors.ORANGE_500).copy(alpha = if (actionEnabled) 1f else 0.45f))
                .clickable(enabled = actionEnabled) {
                    if (hasText) {
                        onIntent(ChatThreadIntent.Send)
                    } else {
                        onIntent(ChatThreadIntent.StartRecording)
                    }
                }
                .semantics {
                    contentDescription = if (hasText) sendLabel else recordLabel
                },
            contentAlignment = Alignment.Center,
        ) {
            if (hasText) {
                Icon(
                    imageVector = Icons.Filled.Send,
                    contentDescription = null,
                    tint = Color(ArcColors.NAVY_900),
                )
            } else {
                ChatMicIcon(
                    modifier = Modifier.size(24.dp),
                    tint = Color(ArcColors.NAVY_900),
                )
            }
        }
    }
}

@Composable
private fun RecordingStrip(state: ChatThreadUiState, onIntent: (ChatThreadIntent) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(ArcColors.WHITE))
            .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        Text(
            text = formatClock(state.recordSeconds),
            style = MaterialTheme.typography.bodySmall,
            color = Color(ArcColors.GREY_900),
            modifier = Modifier.padding(start = 8.dp, end = 8.dp),
        )
        VoiceWaveform(
            peaks = recordingWaveformPeaks(state.recordingPeaks),
            progress = 0f,
            modifier = Modifier
                .weight(1f)
                .height(32.dp),
        )
        IconButton(onClick = { onIntent(ChatThreadIntent.CancelRecording) }) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = stringResource(R.string.chat_recording_cancel),
                tint = Color(ArcColors.ERROR),
            )
        }
        IconButton(onClick = { onIntent(ChatThreadIntent.LockRecording) }) {
            Icon(
                imageVector = Icons.Filled.Lock,
                contentDescription = stringResource(R.string.chat_recording_lock),
                tint = Color(ArcColors.NAVY_900),
            )
        }
        val recordingSendLabel = stringResource(R.string.chat_recording_send)
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(Color(ArcColors.ORANGE_500))
                .clickable { onIntent(ChatThreadIntent.SendRecording) }
                .semantics { contentDescription = recordingSendLabel },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Send,
                contentDescription = null,
                tint = Color(ArcColors.NAVY_900),
            )
        }
    }
}

@Composable
private fun ThreadSkeleton() {
    Column(modifier = Modifier.fillMaxSize()) {
        repeat(5) { index ->
            val outgoing = index % 2 == 1
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = if (outgoing) Arrangement.End else Arrangement.Start,
            ) {
                Box(
                    modifier = Modifier
                        .width(if (outgoing) 180.dp else 220.dp)
                        .height(44.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(ArcColors.GREY_100)),
                )
            }
        }
    }
}

@Composable
private fun ThreadError(error: AppError, onRetry: () -> Unit) {
    val message = when (error) {
        is AppError.Http -> if (error.statusCode == 403 || error.statusCode == 404) {
            stringResource(R.string.chat_unavailable)
        } else {
            stringResource(R.string.error_network)
        }
        AppError.Network -> stringResource(R.string.error_network)
        AppError.Serialization, AppError.Unknown -> stringResource(R.string.chat_unavailable)
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
    ) {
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

internal fun recordingWaveformPeaks(peaks: List<Int>): List<Float> =
    peaks.map { it.coerceIn(0, 1000) / 1000f }

/** m:ss clock label for the recording timer (docs/04 SCR-23). */
internal fun formatClock(totalSeconds: Int): String {
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%d:%02d".format(minutes, seconds)
}
