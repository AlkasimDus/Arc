package com.arc.app.feature.friendmatch.ui.lobby

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.arc.app.feature.friendmatch.ui.common.FmConfirmDialog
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
import com.arc.app.feature.friendmatch.ui.common.JoinMethodUi
import com.arc.app.feature.friendmatch.ui.common.ParticipantRoleUi
import com.arc.app.feature.friendmatch.ui.common.SessionStatusUi
import com.arc.app.feature.friendmatch.ui.common.formatGameCode
import com.arc.app.feature.friendmatch.ui.common.secondsUntilServerDeadline
import com.arc.app.feature.friendmatch.ui.safety.SafetySource
import com.arc.app.feature.friendmatch.ui.safety.SafetyTarget
import com.arc.app.ui.components.FormatChip
import com.arc.app.ui.components.RuleTag
import com.arc.app.ui.theme.ArcColors
import com.arc.app.ui.theme.ArcShape
import com.arc.app.ui.theme.ArcType
import kotlinx.coroutines.delay
import java.util.UUID

/**
 * ARC-27 — server-backed match lobby with the in-app fallback code card.
 *
 * The code card is memory-only: it is revealed only on an explicit
 * `fm_get_game_code` call, auto-hides after 30 seconds and on background,
 * and is never stored in saved state, DataStore, notifications, or logs.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MatchLobbyContent(
    state: LobbyUiState,
    nowMillis: Long = System.currentTimeMillis(),
    overlayPermissionGranted: Boolean,
    efootballConfigured: Boolean,
    onIntent: (LobbyIntent) -> Unit,
    onServerIntent: (LobbyIntent) -> Unit,
    onOpenOverlayOnboarding: () -> Unit,
    onOpenSafety: (SafetyTarget, SafetySource) -> Unit,
    onBack: () -> Unit,
) {
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        onIntent(LobbyIntent.Backgrounded)
    }
    LaunchedEffect(state.revealedAtMillis, state.revealedCode) {
        val revealedAt = state.revealedAtMillis
        if (revealedAt != null) {
            delay(CodeRevealAutoHideMillis)
            onIntent(LobbyIntent.AutoHideCode)
        }
    }

    val session = state.session
    val role = lobbyRole(state)
    val revealed = visibleRevealedCode(state, nowMillis)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArcColors.Bg),
    ) {
        FmTopBar(
            title = "Match lobby",
            onBack = onBack,
            trailing = {
                FmSecondaryButton(
                    text = "Refresh",
                    onClick = { onServerIntent(LobbyIntent.Refresh) },
                )
            },
        )
        FmLiveAnnouncement(state.announcement)
        if (state.reconnecting) {
            FmMessageBanner(
                title = "Reconnecting",
                body = "Connection interrupted. Match state is fetched from the server.",
                actionLabel = "Try now",
                onAction = { onServerIntent(LobbyIntent.Reconnect) },
                tone = FmStatusTone.CAUTION,
            )
        }
        state.failure?.let { failure ->
            FmErrorBanner(
                failure = failure,
                onRetry = { onServerIntent(LobbyIntent.Refresh) },
            )
        }
        if (state.isLoading && session == null) {
            com.arc.app.feature.friendmatch.ui.common.FmLoadingState("Loading match…")
        } else if (session == null) {
            FmMessageBanner(
                title = "Match unavailable",
                body = "This link may have expired or is no longer available.",
                tone = FmStatusTone.NEUTRAL,
                actionLabel = "Back",
                onAction = onBack,
            )
        } else Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // State timeline & countdown (display hint, never authority).
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FmStatusChip(
                    label = statusDisplayLabel(session.status),
                    tone = statusTone(session.status),
                )
                val seconds = secondsUntilServerDeadline(session.expiresAt, nowMillis)
                    ?: displayDeadlineSeconds(session.status)
                FmCountdownHint(expiresAt = session.expiresAt, prefix = "Deadline", nowMillis = nowMillis)
                if (seconds != null && session.expiresAt == null) {
                    Text(
                        text = "Typical window: ${com.arc.app.feature.friendmatch.ui.common.formatCountdown(seconds)}",
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
            Text(
                text = "Attempt: ${attemptDisplayLabel(state.attempt)}",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp),
            )

            // ui.md §5.4 flow strip: Play → Code → In room → Kick-off.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val steps = listOf("① Play", "② Code", "③ In room", "④ Kick-off")
                val currentStep = when (session.status) {
                    SessionStatusUi.READY_CHECK -> 0
                    SessionStatusUi.CODE_EXCHANGE -> 1
                    SessionStatusUi.IN_GAME -> 3
                    else -> 2
                }
                steps.forEachIndexed { index, label ->
                    Text(
                        text = label,
                        style = ArcType.Overline,
                        color = if (index <= currentStep) ArcColors.Orange else ArcColors.Text3,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // Series header & scoreboard.
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                shape = ArcShape.Card,
                colors = CardDefaults.cardColors(containerColor = ArcColors.Surface1),
                border = BorderStroke(1.dp, ArcColors.Line),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${session.seriesFormat.wire} · ${session.teamType.wire.replace('_', ' ')} · Game ${session.currentGameNo} of ${session.maxGames}",
                            style = ArcType.TitleSm,
                            modifier = Modifier.weight(1f),
                        )
                        FormatChip(format = session.seriesFormat)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("${session.host.displayName} (Host): ${session.hostSeriesWins}", style = ArcType.Body, modifier = Modifier.testTag("player_tile"))
                        Text(
                            text = "${session.hostSeriesWins} : ${session.joinerSeriesWins}",
                            style = ArcType.Score,
                            maxLines = 1,
                            softWrap = false,
                        )
                        Text("${session.joiner.displayName} (Joiner): ${session.joinerSeriesWins}", style = ArcType.Body, modifier = Modifier.testTag("player_tile"))
                    }
                    Text(
                        text = "First to ${session.winsNeeded} wins the series",
                        style = ArcType.BodySm,
                        color = ArcColors.Text2,
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = ArcColors.Line)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        RuleTag(text = "${session.rules.matchLengthMinutes} min")
                        RuleTag(text = if (session.rules.extraTime) "Extra time" else "No extra time")
                        RuleTag(text = if (session.rules.penalties) "Penalties" else "No penalties")
                        RuleTag(text = "${session.rules.maxSubstitutions} subs")
                    }
                    FmRulesSummary(
                        seriesFormat = session.seriesFormat,
                        teamType = session.teamType,
                        rules = session.rules,
                        platform = session.platform,
                    )
                }
            }

            resultFeedback(state)?.let { feedback ->
                FmMessageBanner(title = "Result status", body = feedback, tone = FmStatusTone.CAUTION)
            }

            // Readiness / Play check.
            if (session.status == SessionStatusUi.READY_CHECK) {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    shape = ArcShape.Card,
                    colors = CardDefaults.cardColors(containerColor = ArcColors.Surface1),
                    border = BorderStroke(1.dp, ArcColors.Line),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Ready check", style = ArcType.Title)
                        Text("Host: ${if (session.hostReady) "Ready" else "Not ready"} · Joiner: ${if (session.joinerReady) "Ready" else "Not ready"}")
                        val myReady = when (role) {
                            ParticipantRoleUi.HOST -> session.hostReady
                            ParticipantRoleUi.JOINER -> session.joinerReady
                            null -> false
                        }
                        FmPrimaryButton(
                            text = if (myReady) "Ready ✓" else "Play",
                            onClick = { onServerIntent(LobbyIntent.SetReady(!myReady, UUID.randomUUID().toString())) },
                            enabled = role != null && !myReady,
                            a11yLabel = "Mark yourself ready to play",
                            modifier = Modifier.fillMaxWidth().testTag("play_button"),
                        )
                        if (role == ParticipantRoleUi.HOST && canRemoveParticipant(state)) {
                            FmSecondaryButton(
                                text = "Remove joiner before code reveal",
                                onClick = { onIntent(LobbyIntent.AskRemove) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            // Code exchange: host sets code; joiner reveals on demand.
            if (session.status == SessionStatusUi.CODE_EXCHANGE || session.status == SessionStatusUi.IN_GAME) {
                CodeExchangeCard(
                    state = state,
                    role = role,
                    revealed = revealed,
                    nowMillis = nowMillis,
                    onIntent = onIntent,
                    onServerIntent = onServerIntent,
                )
            }

            // In-game host controls.
            if (role == ParticipantRoleUi.HOST && session.status == SessionStatusUi.IN_GAME) {
                FmSecondaryButton(
                    text = "Send in-game reminder",
                    onClick = { onServerIntent(LobbyIntent.SendReminder(UUID.randomUUID().toString())) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
            }

            // Result entry / confirmation / dispute.
            ResultControlsCard(
                state = state,
                onIntent = onIntent,
                onServerIntent = onServerIntent,
            )

            // Next game opt-in.
            if (session.status == SessionStatusUi.NEXT_GAME_READY) {
                val myNextReady = when (role) {
                    ParticipantRoleUi.HOST -> session.hostNextReady
                    ParticipantRoleUi.JOINER -> session.joinerNextReady
                    null -> false
                }
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Next game", style = MaterialTheme.typography.titleMedium)
                        Text("Host: ${if (session.hostNextReady) "Ready" else "Waiting"} · Joiner: ${if (session.joinerNextReady) "Ready" else "Waiting"}")
                        FmPrimaryButton(
                            text = if (myNextReady) "Waiting for opponent" else "Start next game",
                            onClick = { onServerIntent(LobbyIntent.StartNextGame(UUID.randomUUID().toString())) },
                            enabled = !myNextReady && role != null,
                            modifier = Modifier.fillMaxWidth().testTag("in_room_button"),
                        )
                    }
                }
            }

            if (session.status == SessionStatusUi.COMPLETED) {
                FmMessageBanner(
                    title = "Series complete",
                    body = "Final series score: ${session.hostSeriesWins}–${session.joinerSeriesWins}. View stats or return to the hub.",
                    tone = FmStatusTone.POSITIVE,
                )
            }

            // Overlay permission onboarding CTA (user-initiated active-session flow only).
            if (role != null && !overlayPermissionGranted && !state.overlayPromptShown) {
                FmSecondaryButton(
                    text = "Set up overlay (optional)",
                    onClick = onOpenOverlayOnboarding,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
            }
            if (efootballConfigured && role != null) {
                Text(
                    text = "Open eFootball from your device when both players are ready. Arc never launches it in the background.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }

            // Preset quick chat.
            QuickChatCard(
                messages = state.quickChat,
                onSelect = { onIntent(LobbyIntent.QuickChatSelected(it)) },
            )

            // Safety and session actions.
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FmSecondaryButton(
                    text = "Leave",
                    onClick = { onIntent(LobbyIntent.AskLeave) },
                    modifier = Modifier.weight(1f),
                )
                val opponent = if (role == ParticipantRoleUi.HOST) session.joiner else session.host
                if (opponent.userId.isNotBlank()) {
                    FmSecondaryButton(
                        text = "Report / Block",
                        onClick = {
                            onOpenSafety(
                                SafetyTarget(opponent.userId, opponent.displayName),
                                SafetySource.LOBBY,
                            )
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (role == ParticipantRoleUi.HOST) {
                FmSecondaryButton(
                    text = "Close match",
                    onClick = { onIntent(LobbyIntent.AskClose) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
            }
        }
    }

    if (state.confirmLeave) {
        FmConfirmDialog(
            title = "Leave this match?",
            body = "Leaving never confirms a result or changes stats.",
            confirmLabel = "Leave match",
            onConfirm = { onServerIntent(LobbyIntent.Leave(UUID.randomUUID().toString())) },
            onDismiss = { onIntent(LobbyIntent.DismissConfirm) },
        )
    }
    if (state.confirmClose) {
        FmConfirmDialog(
            title = "Close this match?",
            body = "Closing never confirms a result or changes stats.",
            confirmLabel = "Close match",
            onConfirm = { onServerIntent(LobbyIntent.Close(UUID.randomUUID().toString())) },
            onDismiss = { onIntent(LobbyIntent.DismissConfirm) },
        )
    }
    if (state.confirmRemove) {
        val joinerId = session?.joiner?.userId.orEmpty()
        FmConfirmDialog(
            title = "Remove the joiner?",
            body = "Only allowed before any code reveal or game start.",
            confirmLabel = "Remove",
            onConfirm = { onServerIntent(LobbyIntent.RemoveParticipant(joinerId, UUID.randomUUID().toString())) },
            onDismiss = { onIntent(LobbyIntent.DismissConfirm) },
        )
    }
}

@Composable
private fun CodeExchangeCard(
    state: LobbyUiState,
    role: ParticipantRoleUi?,
    revealed: com.arc.app.feature.friendmatch.ui.common.PrivateGameCodeUi?,
    nowMillis: Long,
    onIntent: (LobbyIntent) -> Unit,
    onServerIntent: (LobbyIntent) -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        shape = ArcShape.Card,
        colors = CardDefaults.cardColors(containerColor = ArcColors.Surface1),
        border = BorderStroke(1.dp, ArcColors.Line),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Game ${state.session?.currentGameNo ?: 1} room code", style = ArcType.Title)
            Text(
                "Every game needs a fresh code. Codes are never copied forward or sent by realtime.",
                style = MaterialTheme.typography.bodySmall,
            )
            when (role) {
                ParticipantRoleUi.HOST -> {
                    OutlinedTextField(
                        value = formatGameCode(state.codeEntry),
                        onValueChange = { onIntent(LobbyIntent.SetCodeEntry(it)) },
                        label = { Text("8-digit code") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = state.passwordEntry,
                        onValueChange = { onIntent(LobbyIntent.SetPasswordEntry(it)) },
                        label = { Text("Password (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    state.codeInputError?.let {
                        Text(text = it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    FmPrimaryButton(
                        text = "Save code",
                        onClick = {
                            onServerIntent(
                                LobbyIntent.SetHostCode(
                                    code = state.codeEntry,
                                    password = state.passwordEntry.takeIf { it.isNotEmpty() },
                                    idempotencyKey = UUID.randomUUID().toString(),
                                ),
                            )
                        },
                        enabled = canSetCode(state),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (canStartGame(state)) {
                        FmPrimaryButton(
                            text = "Start game",
                            onClick = { onServerIntent(LobbyIntent.StartGame(UUID.randomUUID().toString())) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                ParticipantRoleUi.JOINER -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        JoinMethodUi.entries.forEach { method ->
                            FmSecondaryButton(
                                text = if (method == JoinMethodUi.OVERLAY) "Overlay" else "In-app manual",
                                onClick = { onServerIntent(LobbyIntent.SetJoinMethod(method, UUID.randomUUID().toString())) },
                                enabled = state.joinMethod != method,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = revealed?.code?.let { formatGameCode(it) } ?: maskGameCode(),
                            style = ArcType.DisplayMd,
                            color = if (revealed != null) ArcColors.Orange else ArcColors.Text2,
                            maxLines = 1,
                            softWrap = false,
                        )
                        FmSecondaryButton(
                            text = "Reveal code",
                            onClick = { onServerIntent(LobbyIntent.RevealCode(UUID.randomUUID().toString())) },
                            enabled = canRevealCode(state) && revealed == null,
                        )
                    }
                    if (revealed != null) {
                        revealed.password?.let { Text("Password: $it", style = MaterialTheme.typography.bodyMedium) }
                        val remaining = com.arc.app.feature.friendmatch.ui.common.secondsUntilServerDeadline(revealed.expiresAt, nowMillis)
                        Text(
                            text = if (remaining != null) "Hides in ${com.arc.app.feature.friendmatch.ui.common.formatCountdown(remaining)}" else "Hides after 30 seconds",
                            style = MaterialTheme.typography.labelSmall,
                        )
                        FmSecondaryButton(
                            text = "Copy code",
                            onClick = {
                                clipboard.setText(AnnotatedString(revealed.code))
                                onIntent(LobbyIntent.CopyCode)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    FmPrimaryButton(
                        text = "I'm in the room",
                        onClick = { onServerIntent(LobbyIntent.MarkInRoom(UUID.randomUUID().toString())) },
                        enabled = state.session?.status == SessionStatusUi.CODE_EXCHANGE,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                null -> Text("Match unavailable for this account.", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun ResultControlsCard(
    state: LobbyUiState,
    onIntent: (LobbyIntent) -> Unit,
    onServerIntent: (LobbyIntent) -> Unit,
) {
    val session = state.session ?: return
    var hostScore by remember { mutableStateOf("") }
    var joinerScore by remember { mutableStateOf("") }
    if (session.status != SessionStatusUi.IN_GAME &&
        session.status != SessionStatusUi.RESULT_PENDING &&
        session.status != SessionStatusUi.DISPUTED
    ) return
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Game ${session.currentGameNo} result", style = MaterialTheme.typography.titleMedium)
            if (canSubmitResult(state)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = hostScore,
                        onValueChange = { hostScore = it.filter { c -> c in '0'..'9' }.take(2) },
                        label = { Text("Host goals") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = joinerScore,
                        onValueChange = { joinerScore = it.filter { c -> c in '0'..'9' }.take(2) },
                        label = { Text("Joiner goals") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                val h = hostScore.toIntOrNull()
                val j = joinerScore.toIntOrNull()
                FmPrimaryButton(
                    text = "Submit result",
                    onClick = {
                        if (h != null && j != null && h in 0..99 && j in 0..99) {
                            onServerIntent(LobbyIntent.SubmitResult(h, j, UUID.randomUUID().toString()))
                        }
                    },
                    enabled = h != null && j != null && h in 0..99 && j in 0..99,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (canConfirmOrDispute(state)) {
                val attempt = state.attempt
                Text(
                    text = "Proposed: ${attempt?.hostScore ?: "?"}–${attempt?.joinerScore ?: "?"} (${com.arc.app.feature.friendmatch.ui.common.NotCountedLabel} until confirmed)",
                    style = MaterialTheme.typography.bodyMedium,
                )
                FmPrimaryButton(
                    text = "Confirm result",
                    onClick = { onServerIntent(LobbyIntent.ConfirmResult(UUID.randomUUID().toString())) },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = state.disputeReason,
                    onValueChange = { onIntent(LobbyIntent.SetDisputeReason(it)) },
                    label = { Text("Dispute reason (1–500 characters)") },
                    modifier = Modifier.fillMaxWidth(),
                )
                FmSecondaryButton(
                    text = "Dispute result",
                    onClick = {
                        if (state.disputeReason.trim().length in 1..500) {
                            onServerIntent(LobbyIntent.DisputeResult(state.disputeReason.trim(), UUID.randomUUID().toString()))
                        }
                    },
                    enabled = state.disputeReason.trim().length in 1..500,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (session.status == SessionStatusUi.DISPUTED) {
                Text(
                    text = "Disputed results are ${com.arc.app.feature.friendmatch.ui.common.NotCountedLabel} and wait for moderator resolution.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun QuickChatCard(
    messages: List<String>,
    onSelect: (String) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Quick chat (presets only)", style = MaterialTheme.typography.titleMedium)
            PresetQuickChat.forEach { preset ->
                FmSecondaryButton(
                    text = preset,
                    onClick = { onSelect(preset) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = FmMinTouchTarget).testTag("quick_chat_chip"),
                )
            }
            messages.takeLast(3).forEach { message ->
                Text("• $message", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

private fun statusTone(status: SessionStatusUi): FmStatusTone = when (status) {
    SessionStatusUi.READY_CHECK, SessionStatusUi.CODE_EXCHANGE, SessionStatusUi.NEXT_GAME_READY -> FmStatusTone.CAUTION
    SessionStatusUi.IN_GAME, SessionStatusUi.COMPLETED -> FmStatusTone.POSITIVE
    SessionStatusUi.DISPUTED, SessionStatusUi.CANCELED, SessionStatusUi.EXPIRED -> FmStatusTone.NEGATIVE
    SessionStatusUi.RESULT_PENDING -> FmStatusTone.NEUTRAL
}
