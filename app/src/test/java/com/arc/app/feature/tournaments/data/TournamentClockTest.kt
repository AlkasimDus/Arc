package com.arc.app.feature.tournaments.data

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TournamentClockTest {
    @Test fun `server time corrects wall drift and advances monotonically between samples`() {
        var mono = 100L
        var wall = 1_000L
        val clock = TournamentClock({ mono }, { wall })
        assertEquals(1_000L, clock.serverTime())
        clock.sync(10_000L)
        mono += 250
        wall = 1_000_000
        assertEquals(10_250L, clock.serverTime())
        assertEquals(750L, clock.remainingMillis(11_000L))
        assertEquals(0L, clock.remainingMillis(9_000L))
        clock.sync(10_500L)
        assertEquals(10_500L, clock.serverTime())
    }

    @Test fun `coarse http dates do not jitter an already synced clock`() {
        var mono = 100L
        val clock = TournamentClock({ mono }, { 1_000L })
        clock.sync(10_000L)
        mono += 1_000
        clock.sync(11_500L, precisionMillis = 1_000)
        assertEquals(11_000L, clock.serverTime())
        clock.sync(15_000L, precisionMillis = 1_000)
        assertEquals(15_500L, clock.serverTime())
    }

    @Test fun `countdown emits immediately and ends at zero`() = runBlocking {
        val clock = TournamentClock()
        assertEquals(0L, clock.observeCountdown(clock.serverTime() - 1).first())
        val values = withTimeout(1_000) { clock.observeCountdown(clock.serverTime() + 30, tickMillis = 5).toList() }
        assertTrue(values.first() > 0)
        assertEquals(0L, values.last())
        assertTrue(values.zipWithNext().all { (a, b) -> a > b })
    }

    @Test fun `http date and iso timestamps are parsed without device timezone drift`() {
        assertEquals(1_767_225_600_000L, TournamentClock.fromHttpDate("Thu, 01 Jan 2026 00:00:00 GMT"))
        assertEquals(1_767_225_600_123L, timestamp("2026-01-01T01:00:00.123456+01:00"))
        assertEquals(1_767_225_600_000L, timestamp("2026-01-01T00:00:00Z"))
        assertEquals(1_767_225_600_000L, timestamp("1767225600"))
        assertEquals(1_767_225_600_000L, timestamp("1767225600000"))
    }
}
