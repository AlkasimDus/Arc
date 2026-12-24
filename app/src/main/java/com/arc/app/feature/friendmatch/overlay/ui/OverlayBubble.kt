package com.arc.app.feature.friendmatch.overlay.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.arc.app.R
import com.arc.app.feature.friendmatch.ui.common.LocalFmReducedMotion
import com.arc.app.feature.friendmatch.ui.common.formatCountdown
import kotlinx.coroutines.delay

private val BubbleSize = 58.dp
private val BadgeSize = 22.dp

/** Room for the pulse and for a badge that sits on the edge of the circle. */
private val HaloMargin = 7.dp
private const val IDLE_AFTER_MILLIS = 3_000L
private const val IDLE_ALPHA = 0.78f
private const val PULSE_MILLIS = 1_800
private const val PULSES = 3

/** The collapsed overlay (ui.md §5.6): Arc's mark, a halo and a badge that says what comes next. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun OverlayBubble(state: OverlayUiState, secondsLeft: Long?, callbacks: OverlayWidgetCallbacks) {
    val look = overlayLook(state)
    val haptics = LocalHapticFeedback.current
    val label = stringResource(
        R.string.fm_overlay_bubble_label,
        stringResource(look.label, state.match.opponentName),
    )
    val expandLabel = stringResource(R.string.fm_overlay_expand)
    val menuLabel = stringResource(R.string.fm_overlay_more)
    val endLabel = stringResource(R.string.fm_overlay_end_session)
    val expand = { callbacks.onAction(OverlayAction.EXPAND) }

    var isIdle by remember { mutableStateOf(false) }
    LaunchedEffect(state.last_interaction_millis, look) {
        isIdle = false
        delay(IDLE_AFTER_MILLIS)
        isIdle = true
    }

    Box(
        modifier = Modifier
            .testTag("overlay_bubble")
            .alpha(if (isIdle) IDLE_ALPHA else 1f)
            .pointerInput(callbacks) {
                detectDragGestures(onDragStart = { callbacks.onDragStart() }) { change, _ -> change.consume() }
            }
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                // A ripple would be cut to a square; the panel opening is the feedback.
                indication = null,
                role = Role.Button,
                onClickLabel = expandLabel,
                onLongClickLabel = menuLabel,
                onLongClick = {
                    expand()
                    callbacks.onEdit(OverlayEdit.Menu(isOpen = true))
                },
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    expand()
                },
            )
            .semantics(mergeDescendants = true) {
                contentDescription = label
                customActions = listOf(
                    CustomAccessibilityAction(expandLabel) {
                        expand()
                        true
                    },
                    CustomAccessibilityAction(endLabel) {
                        // In the panel, because that is where it asks for confirmation.
                        expand()
                        callbacks.onAction(OverlayAction.END_SESSION)
                        true
                    },
                )
            }
            .size(BubbleSize + HaloMargin * 2),
    ) {
        Halo(look, Modifier.align(Alignment.Center))
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .size(BubbleSize)
                .background(OverlayColors.Glass, CircleShape)
                .border(2.5.dp, look.tone.color, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            ArcMark(size = 32.dp)
        }
        Badge(look, secondsLeft.takeIf { look.showsCountdown }, Modifier.align(Alignment.TopEnd))
    }
}

/**
 * A ring outside the bubble; while a game is live it also pulses, but only a few times. This sits on
 * top of a game for ten minutes, and an endless animation would cost it frames and battery.
 */
@Composable
private fun Halo(look: OverlayLook, modifier: Modifier = Modifier) {
    val isReduced = LocalFmReducedMotion.current
    val pulse = remember { Animatable(1f) }
    LaunchedEffect(look.isLive, isReduced) {
        pulse.snapTo(1f)
        if (look.isLive && !isReduced) {
            repeat(PULSES) {
                pulse.snapTo(0f)
                pulse.animateTo(1f, tween(PULSE_MILLIS, easing = LinearOutSlowInEasing))
            }
        }
    }
    Box(
        modifier
            .size(BubbleSize + HaloMargin * 2)
            .graphicsLayer {
                val scale = 0.84f + 0.16f * pulse.value
                scaleX = scale
                scaleY = scale
                alpha = if (pulse.isRunning) 1f - 0.6f * pulse.value else 0.4f
            }
            .border(3.dp, look.tone.color, CircleShape),
    )
}

@Composable
private fun Badge(look: OverlayLook, secondsLeft: Long?, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .defaultMinSize(minWidth = BadgeSize, minHeight = BadgeSize)
            .background(look.tone.color, OverlayShapes.Pill)
            .border(2.dp, OverlayColors.Bg, OverlayShapes.Pill)
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OverlayIcon(look.glyph, tint = OverlayColors.OrangeInk, size = 13.dp)
        if (secondsLeft != null) {
            Text(
                text = formatCountdown(secondsLeft),
                style = OverlayType.Micro,
                color = OverlayColors.OrangeInk,
                maxLines = 1,
                // The panel says it in minutes; here it would be read out again and again.
                modifier = Modifier.clearAndSetSemantics { },
            )
        }
    }
}
