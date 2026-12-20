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
        assertEquals(VoiceError.BadKey, validateVoice(5000, 1000, peaks, key = "not-a-uuid/9c2e2b6b-0000-4000-8000-000000000002.m4a"))
        assertEquals(VoiceError.BadKey, validateVoice(5000, 1000, peaks, key = "3f1d1a5a-0000-4000-8000-000000000001/not-a-uuid.m4a"))
    }

    @Test
    fun `voice message maps to a voice bubble with normalized peaks`() {
        val message = Message(
            id = "message", conversationId = "conversation", senderId = "me",
            body = null, createdAt = 1L, status = MessageStatus.SENT,
            audio = VoiceAudio("3f1d1a5a-0000-4000-8000-000000000001/9c2e2b6b-0000-4000-8000-000000000002.m4a", 6_000, listOf(0, 500, 1000)),
        )
        val bubble = message.toBubbleUi("me", null, TimeLabels("Today", "Yesterday", 2L))
        assertEquals(null, bubble.body)
        assertEquals("0:06", bubble.voice?.durationLabel)
        assertEquals(listOf(0f, 0.5f, 1f), bubble.voice?.peaks)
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
    fun `Message retains optional voice audio while MessageDraft is text-only`() {
        val m = Message(
            id = "id", conversationId = "c", senderId = "s",
            body = "hi", createdAt = 1L, status = MessageStatus.SENT,
        )
        assertEquals(null, m.audio)
        val d = newMessageDraft("c", "s", "hi")
        assertEquals("hi", d.body)
    }
}
