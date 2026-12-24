package com.arc.app.feature.friendmatch.overlay.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.arc.app.R
import com.arc.app.feature.friendmatch.ui.common.LocalFmReducedMotion
import com.arc.app.feature.friendmatch.ui.common.fmPoliteAnnouncement

/** Nothing to do here until the other player acts. */
@Composable
internal fun OverlayWaiting(text: String, secondsLeft: Long?) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PulsingDots()
        OverlayHeading(text, Modifier.fmPoliteAnnouncement())
        OverlayCountdown(secondsLeft)
    }
}

/** Runs only while the panel is open, and the panel folds itself away after 15 idle seconds. */
@Composable
private fun PulsingDots() {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (LocalFmReducedMotion.current) {
            repeat(DOTS) { Dot { 1f } }
        } else {
            val transition = rememberInfiniteTransition(label = "waiting")
            repeat(DOTS) { index ->
                val alpha by transition.animateFloat(
                    initialValue = 0.3f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(DOT_MILLIS),
                        repeatMode = RepeatMode.Reverse,
                        initialStartOffset = StartOffset(index * DOT_MILLIS / DOTS),
                    ),
                    label = "dot",
                )
                Dot { alpha }
            }
        }
    }
}

/** [alpha] is read while drawing, so the animation does not recompose anything. */
@Composable
private fun Dot(alpha: () -> Float) {
    Box(
        Modifier.size(8.dp).graphicsLayer { this.alpha = alpha() }.background(OverlayColors.Text2, CircleShape),
    )
}

private const val DOTS = 3
private const val DOT_MILLIS = 600

/** Before a game, and again after a voided one: both players have to say they are ready. */
@Composable
internal fun ColumnScope.OverlayReadyCheck(
    state: OverlayUiState,
    secondsLeft: Long?,
    callbacks: OverlayWidgetCallbacks,
) {
    val match = state.match
    PanelContent(
        footer = {
            if (!match.isReady) {
                OverlayButton(
                    stringResource(R.string.fm_overlay_ready),
                    onClick = { callbacks.onAction(OverlayAction.NEXT_GAME) },
                    modifier = Modifier.testTag("overlay_ready"),
                    glyph = OverlayGlyph.CHECK,
                    enabled = state.local.canAct,
                    isPending = state.local.pendingAction == OverlayAction.NEXT_GAME,
                )
            }
        },
    ) {
        if (match.attemptNo > 1) {
            OverlayStatusRow(
                OverlayGlyph.ALERT,
                OverlayColors.Yellow,
                stringResource(R.string.fm_overlay_voided, match.gameNo),
            )
        }
        if (match.isReady) {
            OverlayWaiting(stringResource(R.string.fm_overlay_waiting_for, match.opponentName), secondsLeft)
        } else {
            OverlayHeading(stringResource(R.string.fm_overlay_ready_title, match.gameNo))
            OverlayNote(stringResource(R.string.fm_overlay_ready_body))
            OverlayCountdown(secondsLeft)
        }
        OverlayNoticeRow(state)
    }
}
