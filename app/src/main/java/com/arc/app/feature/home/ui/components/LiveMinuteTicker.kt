package com.arc.app.feature.home.ui.components

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import com.arc.app.feature.home.ui.theme.HomeType
import kotlinx.coroutines.delay

private const val MinuteMillis = 60_000L

/** How [LiveMinuteTicker] derives its minute from the anchor instant. */
enum class MinuteTickMode {
    /** Whole minutes since the anchor — the live match clock ("32'"). */
    CountUp,

    /** Whole minutes until the anchor, rounded up — a kickoff countdown ("12'"). */
    CountDown,
}

/** Floor of (now - anchor) in whole minutes; negative instants round toward negative infinity. */
private fun minuteSteps(nowMillis: Long, anchorMillis: Long): Long {
    val delta = nowMillis - anchorMillis
    return if (delta >= 0) {
        delta / MinuteMillis
    } else {
        -((-delta + MinuteMillis - 1) / MinuteMillis)
    }
}

/** The label for [nowMillis]: "31'" style, digits only so tnum applies cleanly. */
internal fun minuteLabel(nowMillis: Long, anchorMillis: Long, mode: MinuteTickMode): String {
    val steps = minuteSteps(nowMillis, anchorMillis)
    val minutes = when (mode) {
        MinuteTickMode.CountUp -> steps.coerceAtLeast(0)
        MinuteTickMode.CountDown -> (-steps).coerceAtLeast(0)
    }
    return "$minutes'"
}

/**
 * Milliseconds until the next minute boundary relative to [anchorMillis].
 * Always in (0, 60_000], so the boundary loop cannot spin.
 */
internal fun msUntilNextMinuteBoundary(nowMillis: Long, anchorMillis: Long): Long {
    val steps = minuteSteps(nowMillis, anchorMillis)
    return anchorMillis + (steps + 1) * MinuteMillis - nowMillis
}

/**
 * Isolated per-minute tick for the live rail.
 *
 * The boundary loop lives in a [LaunchedEffect] keyed by [matchId] (plus anchor and mode): leaving
 * the composition disposes it — zero leak — and switching matches restarts it. Only this minute
 * [Text] reads the ticked value, so a tick recomposes the text and never the rail around it.
 * The internal delay loop wakes at most once per minute.
 *
 * [nowMillis] defaults to the wall clock; tests inject a fake clock through the overload that
 * also accepts an external tick state.
 */
@Composable
fun LiveMinuteTicker(
    matchId: String,
    anchorMillis: Long,
    modifier: Modifier = Modifier,
    mode: MinuteTickMode = MinuteTickMode.CountUp,
    nowMillis: () -> Long = { System.currentTimeMillis() },
    style: TextStyle = HomeType.Meta.copy(fontFeatureSettings = "\"tnum\""),
) {
    LiveMinuteTicker(
        matchId = matchId,
        anchorMillis = anchorMillis,
        modifier = modifier,
        mode = mode,
        nowMillis = nowMillis,
        style = style,
        tickState = remember(matchId, anchorMillis, mode) { mutableStateOf(nowMillis()) },
    )
}

/**
 * Overload with an external [tickState] — the test seam. Tests step the minute by writing the
 * state directly instead of waiting for real delays; production wiring uses the public overload.
 */
@Composable
internal fun LiveMinuteTicker(
    matchId: String,
    anchorMillis: Long,
    modifier: Modifier = Modifier,
    mode: MinuteTickMode = MinuteTickMode.CountUp,
    nowMillis: () -> Long = { System.currentTimeMillis() },
    style: TextStyle = HomeType.Meta.copy(fontFeatureSettings = "\"tnum\""),
    tickState: MutableState<Long>,
) {
    LaunchedEffect(matchId, anchorMillis, mode, tickState) {
        while (true) {
            delay(msUntilNextMinuteBoundary(nowMillis(), anchorMillis))
            tickState.value = nowMillis()
        }
    }
    val label = remember(matchId, anchorMillis, mode, tickState) {
        derivedStateOf { minuteLabel(tickState.value, anchorMillis, mode) }
    }
    Text(
        text = label.value,
        modifier = modifier.testTag(HomeComponentTags.MinuteTicker),
        style = style,
        maxLines = 1,
        softWrap = false,
    )
}
