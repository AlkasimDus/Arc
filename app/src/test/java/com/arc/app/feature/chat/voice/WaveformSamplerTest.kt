package com.arc.app.feature.chat.voice

import org.junit.Assert.*
import org.junit.Test

class WaveformSamplerTest {
    @Test fun `samples are bounded normalized and bucketed by peak`() {
        val sampler = WaveformSampler()
        sampler.add(0, -1); sampler.add(100, 32767); sampler.add(501, 16384)
        sampler.add(59_999, 100_000); sampler.add(60_000, 1)
        val peaks = sampler.peaks()
        assertEquals(120, peaks.size); assertEquals(1000, peaks[0]); assertEquals(500, peaks[1]); assertEquals(1000, peaks[119])
    }
    @Test fun `empty and negative timestamps are ignored`() {
        val sampler = WaveformSampler(); sampler.add(-1, 300)
        assertTrue(sampler.peaks().isEmpty())
    }
}
