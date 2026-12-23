package com.arc.app.feature.friendmatch.data.session

import kotlin.math.abs

/**
 * Server time for countdowns. Phones with a wrong clock are common, and on one that runs five
 * minutes fast every ready check would look expired on arrival.
 *
 * It runs on a monotonic source, so changing the device clock mid-session cannot move a deadline.
 */
class ServerClock(
    private val monotonicMs: () -> Long,
    deviceWallMs: Long,
) {
    @Volatile
    private var offsetMs: Long = deviceWallMs - monotonicMs()

    @Volatile
    private var synced = false

    fun nowMs(): Long = monotonicMs() + offsetMs

    fun elapsedMs(): Long = monotonicMs()

    /**
     * Feeds one response `Date` header, which has one-second resolution. Differences within that
     * resolution are ignored so visible countdowns never jitter.
     */
    fun observeServerDate(serverDateMs: Long) {
        val measured = serverDateMs + HEADER_RESOLUTION_MS / 2 - monotonicMs()
        if (synced && abs(measured - offsetMs) <= RESYNC_TOLERANCE_MS) return
        offsetMs = measured
        synced = true
    }

    private companion object {
        const val HEADER_RESOLUTION_MS = 1_000L
        const val RESYNC_TOLERANCE_MS = 2_000L
    }
}
