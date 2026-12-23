package com.arc.app.feature.friendmatch.domain.session

import kotlin.random.Random

/**
 * Exponential backoff, 1 s → 30 s (docs/06 §7). Jitter spreads each wait over the upper half of its
 * step, so a server restart does not bring every client back in the same instant.
 */
class ReconnectBackoff(
    private val baseMs: Long = 1_000L,
    private val maxMs: Long = 30_000L,
    private val random: Random = Random.Default,
) {
    /** @param attempt zero-based count of consecutive failures. */
    fun delayMs(attempt: Int): Long {
        val shift = attempt.coerceIn(0, MAX_SHIFT)
        val step = (baseMs shl shift).coerceAtMost(maxMs)
        return step / 2 + random.nextLong(step / 2 + 1)
    }

    private companion object {
        const val MAX_SHIFT = 20
    }
}
