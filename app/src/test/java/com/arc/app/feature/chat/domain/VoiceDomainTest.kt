package com.arc.app.feature.chat.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Phase 6 design v1.2 §6 — voice limits mirror the server CHECKs (A1 §1)
 * and the XOR content rule `messages_body_audio_exclusive`.
 */
class VoiceDomainTest {

    private val peaks = List(60) { 500 }

    // ── validateVoice limits ────────────────────────────────────────────────

    @Test
    fun `valid voice passes at mid-range values`() {
        assertNull(validateVoice(durationMs = 5000, sizeBytes = 240_000, peaks = peaks))
    }

    @Test
    fun `duration bounds pass at exactly 1000 and 60000`() {
        assertNull(validateVoice(1000, 1000, peaks))
        assertNull(validateVoice(60000, 1000, peaks))
    }

    @Test
    fun `duration below floor is TooShort and above ceiling is TooLong`() {
        assertEquals(VoiceError.TooShort, validateVoice(999, 1000, peaks))
        assertEquals(VoiceError.TooLong, validateVoice(60001, 1000, peaks))
    }

    @Test
    fun `size cap is 1 MB inclusive (owner Q2 decision)`() {
        assertNull(validateVoice(5000, VOICE_MAX_BYTES, peaks))
        assertEquals(VoiceError.TooLarge, validateVoice(5000, VOICE_MAX_BYTES + 1, peaks))
    }

    @Test
    fun `peaks must be non-empty within count and value bounds`() {
        assertEquals(VoiceError.BadPeaks, validateVoice(5000, 1000, emptyList()))
        assertEquals(VoiceError.BadPeaks, validateVoice(5000, 1000, List(121) { 1 }))
        assertEquals(VoiceError.BadPeaks, validateVoice(5000, 1000, listOf(1001)))
        assertEquals(VoiceError.BadPeaks, validateVoice(5000, 1000, listOf(-1)))
        assertNull(validateVoice(5000, 1000, List(120) { 1000 }))
    }

    @Test
    fun `voice key shape requires one slash and m4a suffix`() {
        val good = "3f1d1a5a-0000-4000-8000-000000000001/9c2e2b6b-0000-4000-8000-000000000002.m4a"
        assertNull(validateVoice(5000, 1000, peaks, key = good))
        assertEquals(VoiceError.BadKey, validateVoice(5000, 1000, peaks, key = "no-slash.m4a"))
        assertEquals(VoiceError.BadKey, validateVoice(5000, 1000, peaks, key = "a/b/c.m4a"))
        assertEquals(VoiceError.BadKey, validateVoice(5000, 1000, peaks, key = "a/b.wav"))
    }

    // ── XOR content rule (server CHECK mirror) ──────────────────────────────

    @Test
    fun `exactly one content source passes`() {
        assertNull(validateExclusiveContent(bodyPresent = true, audioPresent = false))
        assertNull(validateExclusiveContent(bodyPresent = false, audioPresent = true))
    }

    @Test
    fun `both or neither content sources are ContentConflict`() {
        assertEquals(VoiceError.ContentConflict, validateExclusiveContent(true, true))
        assertEquals(VoiceError.ContentConflict, validateExclusiveContent(false, false))
    }

    @Test
    fun `Message and MessageDraft default to text-only (no audio)`() {
        val m = Message(
            id = "id", conversationId = "c", senderId = "s",
            body = "hi", createdAt = 1L, status = MessageStatus.SENT,
        )
        assertEquals(null, m.audio)
        val d = newMessageDraft("c", "s", "hi")
        assertEquals(null, d.audio)
    }
}
