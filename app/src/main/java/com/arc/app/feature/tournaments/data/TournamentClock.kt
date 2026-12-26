package com.arc.app.feature.tournaments.data

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

/** DEC-T03: countdowns follow server time, but advance on a monotonic clock between samples. */
class TournamentClock(
    private val monotonicMs: () -> Long = { System.nanoTime() / 1_000_000L },
    wallMs: () -> Long = System::currentTimeMillis,
) {
    @Volatile private var offset = wallMs() - monotonicMs()
    @Volatile private var synced = false

    fun serverTime(): Long = monotonicMs() + offset
    fun remainingMillis(deadline: Long): Long = (deadline - serverTime()).coerceAtLeast(0)

    fun sync(serverTime: Long, precisionMillis: Long = 0) {
        val measured = serverTime + precisionMillis / 2 - monotonicMs()
        if (synced && precisionMillis > 0 && abs(measured - offset) <= 2_000L) return
        offset = measured
        synced = true
    }

    fun observeCountdown(deadline: Long, tickMillis: Long = 1_000): Flow<Long> = flow {
        do {
            val remaining = remainingMillis(deadline)
            emit(remaining)
            if (remaining == 0L) break
            delay(tickMillis)
        } while (true)
    }.distinctUntilChanged()

    companion object {
        fun fromHttpDate(value: String?): Long? = value?.let {
            runCatching {
                SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("GMT")
                }.parse(it)?.time
            }.getOrNull()
        }
    }
}
