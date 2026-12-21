package com.arc.app.feature.chat.voice

import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Test

class VoiceDraftHandoffTest {
    @Test fun `temporary handoff never claims to enqueue a draft`() = runTest {
        val draft = VoiceDraftMetadata(
            accountId = "account", conversationId = "conversation", messageId = "message",
            localPath = File("recording.m4a"), startedAtMs = 1, durationMs = 1_000,
            peaks = listOf(0), phase = VoiceDraftPhase.ENQUEUE_PENDING,
        )
        assertFalse(VoiceDraftHandoffModule.provideVoiceDraftHandoff().offer(draft))
    }
}
