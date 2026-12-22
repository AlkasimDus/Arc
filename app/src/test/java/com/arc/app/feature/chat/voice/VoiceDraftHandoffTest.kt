package com.arc.app.feature.chat.voice

import com.arc.app.feature.chat.domain.RecordedVoiceDraft
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceDraftHandoffTest {
    @Test
    fun `handoff offers the canonical six-field recorded draft`() = runTest {
        val draft = RecordedVoiceDraft(
            conversationId = "11111111-1111-4111-8111-111111111111",
            messageId = "22222222-2222-4222-8222-222222222222",
            localFile = File("voice-drafts/11111111/22222222.m4a"),
            durationMs = 1_500,
            startedAtMs = 10_000L,
            peaks = listOf(0, 500, 1_000),
        )
        var received: RecordedVoiceDraft? = null
        val handoff = VoiceDraftHandoff { received = it; true }

        assertTrue(handoff.offer(draft))
        assertEquals(draft, received)
    }
}
