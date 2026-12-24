package com.arc.app.feature.friendmatch.ui.board

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.arc.app.R
import com.arc.app.core.designsystem.ArcColors
import kotlinx.coroutines.delay

/**
 * One clock for a whole screen, ticking once a second and only while the screen is visible. Pass
 * `ServerClock::nowMs` for [nowMs], because a phone with a wrong clock would show wrong deadlines.
 *
 * Hand the returned [State] down unread. Reading `.value` in a screen or a row makes that whole
 * scope recompose every second.
 */
@Composable
fun rememberBoardClock(nowMs: () -> Long): State<Long> {
    val now = remember(nowMs) { mutableLongStateOf(nowMs()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(now, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now.longValue = nowMs()
                // Up to the next full second, so that the ticks do not drift and skip a number.
                delay(SECOND_MS - now.longValue.mod(SECOND_MS))
            }
        }
    }
    return now
}

/** Time left, and the only composable of a row that recomposes on a tick (docs/05 §6 countdown). */
@Composable
fun CountdownText(expiresAtMs: Long, now: State<Long>, modifier: Modifier = Modifier) {
    val secondsLeft by remember(expiresAtMs, now) { derivedStateOf { secondsUntil(expiresAtMs, now.value) } }
    val spoken = when {
        secondsLeft == 0L -> stringResource(R.string.fm_board_expired)
        secondsLeft < MINUTE -> stringResource(R.string.fm_board_expires_soon)
        else -> stringResource(R.string.fm_board_expires_minutes, (secondsLeft / MINUTE).toInt())
    }
    Text(
        text = if (secondsLeft == 0L) spoken else formatCountdown(secondsLeft),
        color = Color(if (secondsLeft < MINUTE) ArcColors.WARNING else ArcColors.ORANGE_500),
        // Tabular figures: the row must not wobble while the digits change.
        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
        // Spoken in minutes, or a screen reader would announce a new number every second.
        modifier = modifier.clearAndSetSemantics { contentDescription = spoken },
    )
}

/** Rounded up: a listing with half a second left is still open. */
internal fun secondsUntil(expiresAtMs: Long, nowMs: Long): Long =
    ((expiresAtMs - nowMs + SECOND_MS - 1) / SECOND_MS).coerceAtLeast(0)

internal fun formatCountdown(seconds: Long): String {
    val clock = "%02d:%02d".format(java.util.Locale.ROOT, seconds / MINUTE % MINUTE, seconds % MINUTE)
    val hours = seconds / HOUR
    return if (hours > 0) "$hours:$clock" else clock
}

private const val SECOND_MS = 1_000L
private const val MINUTE = 60L
private const val HOUR = 3_600L
