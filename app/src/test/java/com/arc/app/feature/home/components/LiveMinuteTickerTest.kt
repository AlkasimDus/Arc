package com.arc.app.feature.home.components

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.arc.app.feature.home.ui.components.LiveMinuteTicker
import com.arc.app.feature.home.ui.components.MinuteTickMode
import com.arc.app.feature.home.ui.components.minuteLabel
import com.arc.app.feature.home.ui.components.msUntilNextMinuteBoundary
import com.arc.app.feature.home.ui.theme.HomeType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [LiveMinuteTicker]: boundary math, per-minute isolation (a tick recomposes the minute text and
 * never the rail around it) and disposal when the ticker leaves the composition.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-mdpi")
class LiveMinuteTickerTest {

    @get:Rule
    val compose = createComposeRule()

    /** Fixed anchor; every test drives an injected clock and never reads the wall clock. */
    private val anchor = 1_700_000_000_000L

    @Test
    fun `minute label follows the injected clock and mode`() {
        assertEquals("31'", minuteLabel(anchor + 31 * 60_000L + 30_000L, anchor, MinuteTickMode.CountUp))
        assertEquals("0'", minuteLabel(anchor - 1L, anchor, MinuteTickMode.CountUp))
        assertEquals("6'", minuteLabel(anchor - 5 * 60_000L - 30_000L, anchor, MinuteTickMode.CountDown))
        assertEquals("5'", minuteLabel(anchor - 5 * 60_000L, anchor, MinuteTickMode.CountDown))
        assertEquals("0'", minuteLabel(anchor, anchor, MinuteTickMode.CountDown))
    }

    @Test
    fun `boundary waits land exactly on the next anchor minute`() {
        assertEquals(30_000L, msUntilNextMinuteBoundary(anchor + 31 * 60_000L + 30_000L, anchor))
        assertEquals(60_000L, msUntilNextMinuteBoundary(anchor + 31 * 60_000L, anchor))
        assertEquals(10_000L, msUntilNextMinuteBoundary(anchor - 10_000L, anchor))
        assertEquals(1L, msUntilNextMinuteBoundary(anchor + 31 * 60_000L + 59_999L, anchor))
        assertTrue(msUntilNextMinuteBoundary(anchor, anchor) > 0L)
    }

    @Test
    fun `a minute tick recomposes only the ticker text, never the rail`() {
        val initialNow = anchor + 31 * 60_000L + 30_000L
        val fakeClock = longArrayOf(initialNow)
        val tickState = mutableStateOf(initialNow)
        var railCompositions = 0

        compose.setContent {
            Column {
                SideEffect { railCompositions++ }
                // Static rail chrome: must not recompose when the minute ticks.
                Text("Live . ", style = HomeType.Meta)
                LiveMinuteTicker(
                    matchId = "match-1",
                    anchorMillis = anchor,
                    nowMillis = { fakeClock[0] },
                    tickState = tickState,
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("31'").assertExists()
        val compositionsBeforeTick = railCompositions

        compose.runOnUiThread {
            fakeClock[0] += 60_000L
            tickState.value = fakeClock[0]
        }
        compose.waitForIdle()

        compose.onNodeWithText("32'").assertExists()
        assertEquals(compositionsBeforeTick, railCompositions)
    }

    @Test
    fun `disposing the ticker stops its updates`() {
        val initialNow = anchor + 31 * 60_000L + 30_000L
        val fakeClock = longArrayOf(initialNow)
        val tickState = mutableStateOf(initialNow)
        val showTicker = mutableStateOf(true)
        var railCompositions = 0

        compose.setContent {
            Column {
                SideEffect { railCompositions++ }
                if (showTicker.value) {
                    LiveMinuteTicker(
                        matchId = "match-1",
                        anchorMillis = anchor,
                        nowMillis = { fakeClock[0] },
                        tickState = tickState,
                    )
                } else {
                    Text("Live . 31'", style = HomeType.Meta)
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("31'").assertExists()

        compose.runOnUiThread { showTicker.value = false }
        compose.waitForIdle()
        compose.onNodeWithText("Live . 31'").assertExists()
        val compositionsAfterDispose = railCompositions

        // The loop is gone: stepping the clock and tick state must not wake anything.
        compose.runOnUiThread {
            fakeClock[0] += 60_000L
            tickState.value = fakeClock[0]
        }
        compose.waitForIdle()
        assertEquals(compositionsAfterDispose, railCompositions)
        compose.onNodeWithText("32'").assertDoesNotExist()
    }
}
