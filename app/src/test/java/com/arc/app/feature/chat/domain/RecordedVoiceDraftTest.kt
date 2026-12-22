package com.arc.app.feature.chat.domain

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class RecordedVoiceDraftTest {
    @Test
    fun `recorded draft contract keeps all six stable handoff fields`() {
        val localFile = File("cache/voice-drafts/account/conversation/message.m4a")
        val draft = RecordedVoiceDraft(
            conversationId = "11111111-1111-4111-8111-111111111111",
            messageId = "22222222-2222-4222-8222-222222222222",
            localFile = localFile,
            durationMs = 1_500,
            startedAtMs = 10_000L,
            peaks = listOf(0, 500, 1_000),
        )

        assertEquals("11111111-1111-4111-8111-111111111111", draft.conversationId)
        assertEquals("22222222-2222-4222-8222-222222222222", draft.messageId)
        assertEquals(localFile, draft.localFile)
        assertEquals(1_500, draft.durationMs)
        assertEquals(10_000L, draft.startedAtMs)
        assertEquals(listOf(0, 500, 1_000), draft.peaks)
    }
}
