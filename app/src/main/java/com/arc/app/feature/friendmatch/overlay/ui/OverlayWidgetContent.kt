package com.arc.app.feature.friendmatch.overlay.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.arc.app.feature.friendmatch.ui.common.FmConfirmDialog
import com.arc.app.feature.friendmatch.ui.common.FmMinTouchTarget
import com.arc.app.feature.friendmatch.ui.common.FmPrimaryButton
import com.arc.app.feature.friendmatch.ui.common.FmSecondaryButton
import com.arc.app.feature.friendmatch.ui.common.FmStatusChip
import com.arc.app.feature.friendmatch.ui.common.FmStatusTone
import com.arc.app.feature.friendmatch.ui.common.OverlayPanelUi
import com.arc.app.feature.friendmatch.ui.common.OverlaySurfaceUi
import com.arc.app.feature.friendmatch.ui.common.ParticipantRoleUi
import com.arc.app.feature.friendmatch.ui.common.SessionStatusUi
import com.arc.app.feature.friendmatch.ui.common.formatGameCode
import com.arc.app.feature.friendmatch.ui.common.formatCountdown
import com.arc.app.feature.friendmatch.ui.common.secondsUntilServerDeadline

/**
 * ARC-32 — collapsed edge-snapping bubble and expanded host/joiner panel.
 *
 * TalkBack labels and non-color status text accompany every state; touch
 * targets are at least 48 dp. Minimize/hide is always distinct from the
 * confirmed END_SESSION action.
 */
@Composable
fun OverlayWidgetContent(
    state: OverlayUiState,
    secrets: OverlaySecretMemory = OverlaySecretMemory(),
    nowMillis: Long = System.currentTimeMillis(),
    onAction: (OverlayAction) -> Unit,
    onCopyCode: (String) -> Unit,
    onBackToArc: () -> Unit,
    onHostCodeEntryChange: (String) -> Unit = {},
    onHostPasswordEntryChange: (String) -> Unit = {},
) {
    if (state.surface == OverlaySurfaceUi.HIDDEN) return

    Box(modifier = Modifier.fillMaxWidth()) {
        if (state.surface == OverlaySurfaceUi.BUBBLE) {
            Row(
                modifier = Modifier
                    .align(if (state.edge == OverlayEdge.START) Alignment.TopStart else Alignment.TopEnd)
                    .padding(12.dp)
                    .heightIn(min = FmMinTouchTarget),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FmSecondaryButton(
                    text = "Match ${state.current_game_no}",
                    onClick = { onAction(OverlayAction.EXPAND) },
                    a11yLabel = "Expand match overlay, ${statusText(state.server_status)}",
                )
                FmSecondaryButton(
                    text = "Hide",
                    onClick = { onAction(OverlayAction.HIDE_IN_ARC) },
                    a11yLabel = "Hide overlay in Arc without ending the match",
                )
            }
        } else {
            Card(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(8.dp),
            ) {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SeriesHeader(state = state, nowMillis = nowMillis)
                    HorizontalDivider()
                    PanelBody(
                        state = state,
                        secrets = secrets,
                        nowMillis = nowMillis,
                        onAction = onAction,
                        onCopyCode = onCopyCode,
                        onBackToArc = onBackToArc,
                        onHostCodeEntryChange = onHostCodeEntryChange,
                        onHostPasswordEntryChange = onHostPasswordEntryChange,
                    )
                    HorizontalDivider()
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FmSecondaryButton(
                            text = "Collapse",
                            onClick = { onAction(OverlayAction.COLLAPSE) },
                            modifier = Modifier.weight(1f),
                            a11yLabel = "Collapse overlay to edge bubble",
                        )
                        FmSecondaryButton(
                            text = "Hide in Arc",
                            onClick = { onAction(OverlayAction.HIDE_IN_ARC) },
                            modifier = Modifier.weight(1f),
                            a11yLabel = "Hide overlay in Arc without ending the match",
                        )
                    }
                    FmSecondaryButton(
                        text = "End session…",
                        onClick = { onAction(OverlayAction.END_SESSION) },
                        modifier = Modifier.fillMaxWidth(),
                        a11yLabel = "End session with confirmation",
                    )
                }
            }
        }
    }

    if (state.end_session_confirmation) {
        FmConfirmDialog(
            title = "End this match session?",
            body = "Ending the session cannot be undone and does not confirm a result. Use Hide in Arc to minimize without ending.",
            confirmLabel = "End session",
            onConfirm = { onAction(OverlayAction.END_SESSION) },
            onDismiss = { onAction(OverlayAction.COLLAPSE) },
        )
    }
}

@Composable
private fun SeriesHeader(state: OverlayUiState, nowMillis: Long) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            Text(
                text = "Game ${state.current_game_no} of ${state.max_games}",
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = "Host ${state.series_wins_host} – ${state.series_wins_joiner} Joiner",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        FmStatusChip(
            label = statusText(state.server_status),
            tone = toneFor(state.server_status),
        )
    }
    val seconds = secondsUntilServerDeadline(state.expires_at, nowMillis)
    if (seconds != null) {
        Text("Server deadline (estimate): ${formatCountdown(seconds)}", style = MaterialTheme.typography.labelSmall)
    }
    Text(
        text = "Panel: ${state.panel?.wire ?: "None"} · Role: ${state.role?.wire ?: "Unknown"}",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun PanelBody(
    state: OverlayUiState,
    secrets: OverlaySecretMemory,
    nowMillis: Long,
    onAction: (OverlayAction) -> Unit,
    onCopyCode: (String) -> Unit,
    onBackToArc: () -> Unit,
    onHostCodeEntryChange: (String) -> Unit,
    onHostPasswordEntryChange: (String) -> Unit,
) {
    val revealed = isRevealVisible(state, secrets, nowMillis)
    when (state.panel) {
        OverlayPanelUi.WAITING -> {
            Text("Waiting for both players to tap Play.", style = MaterialTheme.typography.bodyMedium)
            FmSecondaryButton(
                text = "Refresh state",
                onClick = { onAction(OverlayAction.RETRY) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        OverlayPanelUi.CODE_ENTRY -> {
            Text("Enter the 8-digit eFootball room code (optional password).", style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(
                value = formatGameCode(secrets.host_code_entry),
                onValueChange = onHostCodeEntryChange,
                label = { Text("8-digit code") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = secrets.host_password_entry,
                onValueChange = onHostPasswordEntryChange,
                label = { Text("Password (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            FmPrimaryButton(
                text = "Save code",
                onClick = { onAction(OverlayAction.SET_CODE) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        OverlayPanelUi.CODE_CARD, OverlayPanelUi.IN_ROOM, OverlayPanelUi.PLAYING -> {
            if (state.role == ParticipantRoleUi.JOINER) {
                Text(
                    text = if (revealed) formatGameCode(secrets.code?.code.orEmpty()) else "•••• ••••",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { contentDescription = "Room code, hidden until revealed" },
                )
                FmSecondaryButton(
                    text = if (revealed) "Revealed (hides in 30s)" else "Reveal code",
                    onClick = { onAction(OverlayAction.REVEAL_CODE) },
                    enabled = !revealed,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (revealed && secrets.code != null) {
                    secrets.code?.password?.let { Text("Password: $it", style = MaterialTheme.typography.bodyMedium) }
                    FmSecondaryButton(
                        text = "Copy code",
                        onClick = {
                            secrets.code?.code?.let(onCopyCode)
                            onAction(OverlayAction.COPY_CODE)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                FmPrimaryButton(
                    text = "Mark in room",
                    onClick = { onAction(OverlayAction.MARK_IN_ROOM) },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Text("Host controls: start the game once both players are ready.", style = MaterialTheme.typography.bodyMedium)
                FmPrimaryButton(
                    text = "Start game",
                    onClick = { onAction(OverlayAction.START_GAME) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        OverlayPanelUi.RESULT_ENTRY -> {
            Text("Submit the host and joiner scores (0–99).", style = MaterialTheme.typography.bodySmall)
            FmPrimaryButton(
                text = "Submit result",
                onClick = { onAction(OverlayAction.SUBMIT_RESULT) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        OverlayPanelUi.RESULT_PENDING -> {
            Text(
                text = "Proposed ${state.proposed_host_score ?: "?"}–${state.proposed_joiner_score ?: "?"}. Not counted until confirmed.",
                style = MaterialTheme.typography.bodyMedium,
            )
            FmPrimaryButton(
                text = "Confirm result",
                onClick = { onAction(OverlayAction.CONFIRM_RESULT) },
                modifier = Modifier.fillMaxWidth(),
            )
            FmSecondaryButton(
                text = "Dispute result",
                onClick = { onAction(OverlayAction.DISPUTE_RESULT) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        OverlayPanelUi.DISPUTED -> {
            Text("Result disputed. Not counted; awaiting moderator resolution.", style = MaterialTheme.typography.bodyMedium)
        }
        OverlayPanelUi.NEXT_GAME -> {
            Text("Both players must opt into the next logical game.", style = MaterialTheme.typography.bodyMedium)
            FmPrimaryButton(
                text = "Start next game",
                onClick = { onAction(OverlayAction.NEXT_GAME) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        OverlayPanelUi.COMPLETE -> {
            Text("Series complete. Final score ${state.series_wins_host}–${state.series_wins_joiner}.", style = MaterialTheme.typography.bodyMedium)
            FmPrimaryButton(
                text = "Back to Arc",
                onClick = {
                    onAction(OverlayAction.HIDE_IN_ARC)
                    onBackToArc()
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        OverlayPanelUi.ERROR -> {
            Text(
                text = state.error_code?.let { "Match unavailable (${it.wire})." } ?: "Match unavailable.",
                style = MaterialTheme.typography.bodyMedium,
            )
            FmSecondaryButton(
                text = "Retry",
                onClick = { onAction(OverlayAction.RETRY) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        null -> {
            Text("No active panel.", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(4.dp))
        }
    }
}

private fun statusText(status: SessionStatusUi?): String = when (status) {
    null -> "Unavailable"
    SessionStatusUi.READY_CHECK -> "Ready check"
    SessionStatusUi.CODE_EXCHANGE -> "Code exchange"
    SessionStatusUi.IN_GAME -> "In game"
    SessionStatusUi.RESULT_PENDING -> "Result pending"
    SessionStatusUi.DISPUTED -> "Disputed, not counted"
    SessionStatusUi.NEXT_GAME_READY -> "Next game ready"
    SessionStatusUi.COMPLETED -> "Complete"
    SessionStatusUi.CANCELED -> "Canceled"
    SessionStatusUi.EXPIRED -> "Expired"
}

private fun toneFor(status: SessionStatusUi?): FmStatusTone = when (status) {
    SessionStatusUi.IN_GAME, SessionStatusUi.COMPLETED -> FmStatusTone.POSITIVE
    SessionStatusUi.DISPUTED, SessionStatusUi.CANCELED, SessionStatusUi.EXPIRED -> FmStatusTone.NEGATIVE
    SessionStatusUi.RESULT_PENDING -> FmStatusTone.NEUTRAL
    else -> FmStatusTone.CAUTION
}
