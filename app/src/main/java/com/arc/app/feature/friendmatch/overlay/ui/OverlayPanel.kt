package com.arc.app.feature.friendmatch.overlay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.arc.app.R
import com.arc.app.feature.friendmatch.ui.common.OverlayPanelUi
import com.arc.app.feature.friendmatch.ui.common.ParticipantRoleUi
import com.arc.app.feature.friendmatch.ui.common.fmPoliteAnnouncement

/** The expanded overlay (ui.md §5.6): one header for every state, one state below it. */
@Composable
internal fun OverlayPanel(
    state: OverlayUiState,
    secrets: OverlaySecretMemory,
    nowMillis: Long,
    secondsLeft: Long?,
    callbacks: OverlayWidgetCallbacks,
) {
    Column(
        modifier = Modifier
            .testTag("overlay_panel")
            .fillMaxWidth()
            .clip(OverlayShapes.Panel)
            .background(OverlayColors.Glass)
            .border(1.dp, OverlayColors.GlassEdge, OverlayShapes.Panel),
    ) {
        PanelHeader(state, callbacks)
        if (state.local.isReconnecting) ReconnectingRow(callbacks)
        // Inside the panel instead of a dialog or a popup menu: those would open a window of their
        // own, without the protections of this one.
        when {
            state.end_session_confirmation -> EndSessionConfirmation(state, callbacks)
            state.local.isMenuOpen -> OverlayMenu(callbacks)
            else -> PanelState(state, secrets, nowMillis, secondsLeft, callbacks)
        }
    }
}

@Composable
private fun ColumnScope.PanelState(
    state: OverlayUiState,
    secrets: OverlaySecretMemory,
    nowMillis: Long,
    secondsLeft: Long?,
    callbacks: OverlayWidgetCallbacks,
) {
    val isHost = state.role == ParticipantRoleUi.HOST
    when (state.panel) {
        null -> Unit
        OverlayPanelUi.WAITING -> OverlayReadyCheck(state, secondsLeft, callbacks)
        OverlayPanelUi.CODE_ENTRY -> HostCodeEntry(state, secrets, nowMillis, secondsLeft, callbacks)
        OverlayPanelUi.CODE_CARD -> JoinerCode(state, secrets, nowMillis, secondsLeft, callbacks)
        OverlayPanelUi.IN_ROOM ->
            if (isHost) {
                HostStartGame(state, secondsLeft, callbacks)
            } else {
                JoinerInRoom(state, secrets, nowMillis, secondsLeft, callbacks)
            }
        OverlayPanelUi.PLAYING -> OverlayPlaying(state, secondsLeft, callbacks)
        OverlayPanelUi.RESULT_ENTRY -> OverlayResultEntry(state, callbacks)
        OverlayPanelUi.RESULT_PENDING -> OverlayConfirm(state, secondsLeft, callbacks)
        OverlayPanelUi.DISPUTED -> OverlayDisputed(callbacks)
        OverlayPanelUi.NEXT_GAME -> OverlayBetweenGames(state, secondsLeft, callbacks)
        OverlayPanelUi.COMPLETE -> OverlaySeriesEnd(state, callbacks)
        OverlayPanelUi.ERROR -> OverlayMatchClosed(state, callbacks)
    }
}

@Composable
private fun PanelHeader(state: OverlayUiState, callbacks: OverlayWidgetCallbacks) {
    val match = state.match
    Column(
        // The whole header is the handle; the bar only shows that there is one.
        modifier = Modifier.pointerInput(callbacks) {
            detectDragGestures(onDragStart = { callbacks.onDragStart() }) { change, _ -> change.consume() }
        },
    ) {
        Box(
            Modifier
                .align(Alignment.CenterHorizontally)
                .padding(top = 8.dp)
                .size(width = 36.dp, height = 4.dp)
                .background(OverlayColors.LineStrong, OverlayShapes.Pill),
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArcMark(size = 24.dp)
            Column(
                Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 4.dp).semantics(mergeDescendants = true) {},
            ) {
                Text(seriesTitle(match), style = OverlayType.Micro, color = OverlayColors.Text2)
                Text(
                    stringResource(R.string.fm_overlay_score_line, match.ownWins, match.opponentWins, match.opponentName),
                    style = OverlayType.Label,
                    // “Game 2 confirmed” changes this line, so a screen reader hears the new score.
                    modifier = Modifier.fmPoliteAnnouncement(),
                )
            }
            OverlayIconButton(
                OverlayGlyph.CHEVRON_DOWN,
                stringResource(R.string.fm_overlay_minimize),
                onClick = { callbacks.onAction(OverlayAction.COLLAPSE) },
                modifier = Modifier.testTag("overlay_minimize"),
            )
            OverlayIconButton(
                OverlayGlyph.MORE,
                stringResource(R.string.fm_overlay_more),
                onClick = { callbacks.onEdit(OverlayEdit.Menu(!state.local.isMenuOpen)) },
            )
        }
    }
}

@Composable
private fun seriesTitle(match: OverlayMatchUi): String =
    if (match.maxGames == 1) {
        stringResource(R.string.fm_overlay_single_game)
    } else {
        stringResource(R.string.fm_overlay_series_title, match.maxGames, match.gameNo)
    }

@Composable
private fun ReconnectingRow(callbacks: OverlayWidgetCallbacks) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OverlayStatusRow(
            OverlayGlyph.CLOCK,
            OverlayColors.Yellow,
            stringResource(R.string.fm_overlay_reconnecting),
            Modifier.weight(1f),
        )
        OverlayLink(stringResource(R.string.fm_overlay_retry), { callbacks.onAction(OverlayAction.RETRY) })
    }
}

@Composable
private fun ColumnScope.OverlayMenu(callbacks: OverlayWidgetCallbacks) = PanelContent {
    OverlayButton(
        stringResource(R.string.fm_overlay_open_game), callbacks::onOpenGame, style = OverlayButtonStyle.TONAL,
    )
    // Chat, report and block need a keyboard and more room than a panel over a game has.
    OverlayButton(
        stringResource(R.string.fm_overlay_open_arc_for_more), callbacks::onBackToArc, style = OverlayButtonStyle.TONAL,
    )
    OverlayButton(
        stringResource(R.string.fm_overlay_hide_keep_match),
        onClick = { callbacks.onAction(OverlayAction.HIDE_IN_ARC) },
        style = OverlayButtonStyle.TONAL,
    )
    OverlayButton(
        stringResource(R.string.fm_overlay_end_session),
        onClick = { callbacks.onAction(OverlayAction.END_SESSION) },
        modifier = Modifier.testTag("overlay_end_session"),
        style = OverlayButtonStyle.DANGER,
    )
}

@Composable
private fun ColumnScope.EndSessionConfirmation(state: OverlayUiState, callbacks: OverlayWidgetCallbacks) = PanelContent(
    footer = {
        PairLayout(
            first = { modifier ->
                OverlayButton(
                    stringResource(R.string.fm_overlay_keep_playing),
                    onClick = { callbacks.onEdit(OverlayEdit.CancelConfirmation) },
                    modifier = modifier,
                    style = OverlayButtonStyle.TONAL,
                )
            },
            second = { modifier ->
                OverlayButton(
                    stringResource(R.string.fm_overlay_end_session),
                    onClick = { callbacks.onAction(OverlayAction.END_SESSION) },
                    modifier = modifier.testTag("overlay_end_session_confirm"),
                    style = OverlayButtonStyle.DANGER,
                    enabled = state.local.canAct,
                )
            },
        )
    },
) {
    OverlayHeading(stringResource(R.string.fm_overlay_end_title))
    OverlayNote(stringResource(R.string.fm_overlay_end_body, state.match.opponentName))
}
