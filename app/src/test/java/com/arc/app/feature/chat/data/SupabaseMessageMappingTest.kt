package com.arc.app.feature.chat.data

import com.arc.app.feature.chat.domain.MessageStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class SupabaseMessageMappingTest {

    @Test
    fun `text backfill row keeps body and has no voice model`() {
        val row = MessageRow(
            id = "text-1",
            conversationId = "c-1",
            senderId = "u-1",
            body = "hello",
            createdAt = "2026-12-18T00:40:17.288+00:00",
        )

        val message = row.toDomain()

        assertEquals("hello", message.body)
        assertNull(message.audio)
        assertEquals(MessageStatus.SENT, message.status)
    }

    @Test
    fun `voice backfill row maps null body and audio columns`() {
        val peaks = listOf(0, 250, 900)
        val row = MessageRow(
            id = "voice-1",
            conversationId = "c-1",
            senderId = "u-1",
            body = null,
            createdAt = "2026-12-18T00:40:17.288+00:00",
            audioUrl = "c-1/voice-1.m4a",
            audioDurationMs = 2_400,
            audioPeaks = peaks,
        )

        val message = row.toDomain()

        assertNull(message.body)
        assertEquals("c-1/voice-1.m4a", message.audio?.url)
        assertEquals(2_400, message.audio?.durationMs)
        assertSame(peaks, message.audio?.peaks)
    }

    @Test
    fun `history and backfill selection includes every audio column`() {
        assertEquals(
            listOf(
                "id", "conversation_id", "sender_id", "body", "created_at",
                "audio_url", "audio_duration_ms", "audio_peaks",
            ),
            MESSAGE_COLUMN_NAMES,
        )
    }
}
