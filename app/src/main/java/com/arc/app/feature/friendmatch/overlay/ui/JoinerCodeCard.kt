package com.arc.app.feature.friendmatch.overlay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.arc.app.R
import com.arc.app.feature.friendmatch.ui.common.PrivateGameCodeUi
import com.arc.app.feature.friendmatch.ui.common.formatGameCode
import kotlinx.coroutines.delay

private const val COPIED_MILLIS = 1_500L
private const val HIDDEN_CODE = "••••••••"

/** Joiner, not in the room yet: reveal the code, copy it, join in eFootball. */
@Composable
internal fun ColumnScope.JoinerCode(
    state: OverlayUiState,
    secrets: OverlaySecretMemory,
    nowMillis: Long,
    secondsLeft: Long?,
    callbacks: OverlayWidgetCallbacks,
) {
    val code = secrets.code?.takeIf { isRevealVisible(state, secrets, nowMillis) }
    if (code == null && state.local.notice == OverlayNotice.CODE_NOT_SHARED) {
        JoinerWaitingForCode(state, secondsLeft, callbacks)
        return
    }
    PanelContent(
        footer = {
            PairLayout(
                first = { modifier ->
                    if (code != null) {
                        CopyButton(code.code, callbacks, modifier)
                    } else {
                        RevealButton(state, stringResource(R.string.fm_overlay_reveal_code), callbacks, modifier)
                    }
                },
                second = { modifier -> InRoomButton(state, callbacks, modifier) },
            )
        },
    ) {
        CodeCard(code, revealSecondsLeft(secrets.revealed_at_millis, nowMillis), secondsLeft, callbacks)
        OverlayNoticeRow(state)
        OverlayNote(stringResource(R.string.fm_overlay_joiner_steps))
        OverlayNote(stringResource(R.string.fm_overlay_code_note), OverlayGlyph.SHIELD)
    }
}

@Composable
private fun InRoomButton(state: OverlayUiState, callbacks: OverlayWidgetCallbacks, modifier: Modifier = Modifier) {
    OverlayButton(
        stringResource(R.string.fm_overlay_in_room),
        onClick = { callbacks.onAction(OverlayAction.MARK_IN_ROOM) },
        modifier = modifier.testTag("overlay_in_room"),
        style = OverlayButtonStyle.TONAL,
        glyph = OverlayGlyph.CHECK,
        enabled = state.local.canAct,
        isPending = state.local.pendingAction == OverlayAction.MARK_IN_ROOM,
    )
}

@Composable
private fun RevealButton(
    state: OverlayUiState,
    text: String,
    callbacks: OverlayWidgetCallbacks,
    modifier: Modifier = Modifier,
) {
    OverlayButton(
        text,
        onClick = { callbacks.onAction(OverlayAction.REVEAL_CODE) },
        modifier = modifier.testTag("overlay_reveal_code"),
        glyph = OverlayGlyph.KEY,
        enabled = state.local.canAct,
        isPending = state.local.pendingAction == OverlayAction.REVEAL_CODE,
    )
}

/** Copies the digits only. The button answers for 1.5 s; the code itself is never repeated in it. */
@Composable
private fun CopyButton(code: String, callbacks: OverlayWidgetCallbacks, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    var isCopied by remember { mutableStateOf(false) }
    LaunchedEffect(isCopied) {
        if (isCopied) {
            delay(COPIED_MILLIS)
            isCopied = false
        }
    }
    OverlayButton(
        stringResource(if (isCopied) R.string.fm_overlay_copied else R.string.fm_overlay_copy_code),
        onClick = {
            callbacks.onAction(OverlayAction.COPY_CODE)
            callbacks.onCopy(code)
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            isCopied = true
        },
        modifier = modifier.testTag("overlay_copy_code"),
        glyph = if (isCopied) OverlayGlyph.CHECK else OverlayGlyph.COPY,
    )
}

@Composable
private fun CodeCard(
    code: PrivateGameCodeUi?,
    hidesInSeconds: Int,
    stageSecondsLeft: Long?,
    callbacks: OverlayWidgetCallbacks,
) = OverlayCard(tone = OverlayTone.ORANGE) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.fm_overlay_room_number),
            style = OverlayType.Overline,
            color = OverlayColors.Text2,
            modifier = Modifier.weight(1f),
        )
        if (code != null) HideCountdown(hidesInSeconds) else OverlayCountdown(stageSecondsLeft)
    }
    if (code == null) {
        CodeDigits(HIDDEN_CODE, stringResource(R.string.fm_overlay_code_hidden))
    } else {
        // Digit by digit, or a screen reader would say “forty-eight million”.
        CodeDigits(code.code, stringResource(R.string.fm_overlay_code_spoken, code.code.toList().joinToString(" ")))
        AutoHideBar(hidesInSeconds)
        code.password?.let { password ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.fm_overlay_password_value, password),
                    style = OverlayType.Body,
                    modifier = Modifier.weight(1f),
                )
                OverlayIconButton(
                    OverlayGlyph.COPY,
                    stringResource(R.string.fm_overlay_copy_password),
                    onClick = { callbacks.onCopy(password) },
                )
            }
        }
    }
}

/** Grouped `4 4`. Large text puts the groups on two lines rather than shrinking the digits. */
@Composable
private fun CodeDigits(digits: String, spoken: String) {
    val groups = formatGameCode(digits).split(" ")
    // A number reads from left to right in every language.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        val modifier = Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = spoken }
        if (isLargeText()) {
            Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
                groups.forEach { Text(it, style = OverlayType.Code, maxLines = 1) }
            }
        } else {
            Row(modifier, horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally)) {
                groups.forEach { Text(it, style = OverlayType.Code, maxLines = 1) }
            }
        }
    }
}

@Composable
private fun HideCountdown(seconds: Int) {
    val spoken = pluralStringResource(R.plurals.fm_overlay_hides_in, seconds, seconds)
    Row(
        modifier = Modifier.clearAndSetSemantics { contentDescription = spoken },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OverlayIcon(OverlayGlyph.CLOCK, tint = OverlayColors.Text2, size = 14.dp)
        Text(
            stringResource(R.string.fm_overlay_seconds_short, seconds),
            style = OverlayType.Label,
            color = OverlayColors.Text2,
        )
    }
}

/** The same 30 seconds as a bar. It moves once a second, with the number next to it. */
@Composable
private fun AutoHideBar(secondsLeft: Int) {
    Box(
        Modifier.testTag("overlay_auto_hide").fillMaxWidth().height(4.dp)
            .background(OverlayColors.Surface3, OverlayShapes.Pill),
    ) {
        Box(
            Modifier.fillMaxWidth(secondsLeft * 1_000f / OverlayRevealAutoHideMillis).height(4.dp)
                .background(OverlayColors.Orange, OverlayShapes.Pill),
        )
    }
}

/** The reveal came back empty. The server cannot tell when that changes, so the player asks again. */
@Composable
private fun ColumnScope.JoinerWaitingForCode(
    state: OverlayUiState,
    secondsLeft: Long?,
    callbacks: OverlayWidgetCallbacks,
) = PanelContent(
    footer = { RevealButton(state, stringResource(R.string.fm_overlay_check_again), callbacks) },
) {
    OverlayWaiting(stringResource(R.string.fm_overlay_waiting_code), secondsLeft)
    OverlayCard { OverlayNote(stringResource(R.string.fm_overlay_joiner_meanwhile)) }
}

/** Joiner, in the room. They may still need the code again, for example after a dropped connection. */
@Composable
internal fun ColumnScope.JoinerInRoom(
    state: OverlayUiState,
    secrets: OverlaySecretMemory,
    nowMillis: Long,
    secondsLeft: Long?,
    callbacks: OverlayWidgetCallbacks,
) {
    val code = secrets.code?.takeIf { isRevealVisible(state, secrets, nowMillis) }
    PanelContent(
        footer = {
            if (code != null) {
                CopyButton(code.code, callbacks)
            } else {
                OverlayLink(
                    stringResource(R.string.fm_overlay_show_code_again),
                    onClick = { callbacks.onAction(OverlayAction.REVEAL_CODE) },
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    enabled = state.local.canAct,
                )
            }
        },
    ) {
        OverlayStatusRow(OverlayGlyph.CHECK, OverlayColors.Green, stringResource(R.string.fm_overlay_you_are_in_room))
        OverlayWaiting(stringResource(R.string.fm_overlay_waiting_start, state.match.opponentName), secondsLeft)
        if (code != null) {
            CodeCard(code, revealSecondsLeft(secrets.revealed_at_millis, nowMillis), secondsLeft, callbacks)
        }
        OverlayNoticeRow(state)
    }
}
