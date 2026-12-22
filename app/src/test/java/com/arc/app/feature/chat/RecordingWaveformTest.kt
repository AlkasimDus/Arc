package com.arc.app.feature.chat

import org.junit.Assert.assertEquals
import org.junit.Test

class RecordingWaveformTest {
    @Test fun `recording waveform uses measured peaks and clamps their range`() {
        assertEquals(listOf(0f, 0f, 0.5f, 1f, 1f), recordingWaveformPeaks(listOf(-4, 0, 500, 1000, 3000)))
    }
    @Test fun `no samples means no fabricated waveform`() {
        assertEquals(emptyList<Float>(), recordingWaveformPeaks(emptyList()))
    }
}
