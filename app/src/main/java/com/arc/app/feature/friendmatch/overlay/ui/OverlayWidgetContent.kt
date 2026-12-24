package com.arc.app.feature.friendmatch.overlay.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import com.arc.app.feature.friendmatch.ui.common.LocalFmReducedMotion
import com.arc.app.feature.friendmatch.ui.common.OverlaySurfaceUi

/**
 * ARC-32, restyled for ui.md §5.6 and §6 (ARC-45): the bubble and the panel. Put it inside
 * [OverlayTheme].
 *
 * It only draws. State comes from [OverlayUiState], secrets from [OverlaySecretMemory], and
 * neither is kept, saved or logged here.
 *
 * @param nowMillis on the same clock as the times in [state] and [secrets].
 * @param secondsLeft until the server ends the current stage, or null when nothing is running out.
 */
@Composable
fun OverlayWidgetContent(
    state: OverlayUiState,
    callbacks: OverlayWidgetCallbacks,
    nowMillis: Long,
    secrets: OverlaySecretMemory = OverlaySecretMemory(),
    secondsLeft: Long? = null,
) {
    if (state.surface == OverlaySurfaceUi.HIDDEN) return
    Box(
        Modifier.pointerInput(callbacks) {
            // The first pass sees every touch, including those that a button or the scrolling keeps.
            awaitPointerEventScope {
                while (true) {
                    awaitPointerEvent(PointerEventPass.Initial)
                    callbacks.onInteraction()
                }
            }
        },
    ) {
        key(state.surface) {
            Entrance {
                if (state.surface == OverlaySurfaceUi.BUBBLE) {
                    OverlayBubble(state, secondsLeft, callbacks)
                } else {
                    OverlayPanel(state, secrets, nowMillis, secondsLeft, callbacks)
                }
            }
        }
    }
}

/** ui.md §2.6: 0.96 to 1 with a fade in 180 ms, or a shorter fade alone with reduced motion. */
@Composable
private fun Entrance(content: @Composable () -> Unit) {
    val isReduced = LocalFmReducedMotion.current
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(if (isReduced) 100 else 180)) }
    Box(
        Modifier.graphicsLayer {
            alpha = progress.value
            val scale = if (isReduced) 1f else 0.96f + 0.04f * progress.value
            scaleX = scale
            scaleY = scale
        },
    ) { content() }
}
