package com.arc.app.feature.chat.voice

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** At most 120 half-second buckets, normalized to the C1-approved 0..1000 range. */
class WaveformSampler {
    private val buckets = IntArray(120)
    private var lastBucket = -1
    fun add(elapsedMs: Long, amplitude: Int) {
        if (elapsedMs !in 0L until 60_000L) return
        val index = (elapsedMs / 500).toInt()
        val normalized = (amplitude.coerceIn(0, 32767).toLong() * 1000 / 32767).toInt()
        buckets[index] = maxOf(buckets[index], normalized)
        lastBucket = maxOf(lastBucket, index)
    }
    fun peaks(): List<Int> = if (lastBucket < 0) emptyList() else buckets.take(lastBucket + 1)
}

/** Run on the recorder's serialized thread; caller cancels on stop, cancel, failure or disposal. */
fun sampleRecordingAmplitude(
    scope: CoroutineScope,
    engine: VoiceRecorderEngine,
    elapsedMs: () -> Long,
    sampler: WaveformSampler,
    onFailure: (Throwable) -> Unit,
): Job = scope.launch {
    while (true) {
        try { sampler.add(elapsedMs(), engine.amplitude()) }
        catch (error: Exception) { onFailure(error); break }
        delay(50)
    }
}
