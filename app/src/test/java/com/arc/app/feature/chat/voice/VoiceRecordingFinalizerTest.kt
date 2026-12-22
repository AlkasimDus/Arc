package com.arc.app.feature.chat.voice

import com.arc.app.feature.chat.domain.RecordedVoiceDraft
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.IOException

class VoiceRecordingFinalizerTest {
    private val draft = VoiceDraftMetadata(
        accountId = "11111111-1111-4111-8111-111111111111",
        conversationId = "22222222-2222-4222-8222-222222222222",
        messageId = "33333333-3333-4333-8333-333333333333",
        localPath = File("local-voice-draft.m4a"),
        startedAtMs = 100L,
        durationMs = 1_500,
        peaks = listOf(0, 500, 1_000),
    )

    private class FakeDraftRepository : VoiceDraftRepository {
        val saved = mutableListOf<VoiceDraftMetadata>()
        var failOnSave = Int.MAX_VALUE
        override fun createRecordingFile(accountId: String, conversationId: String, messageId: String) =
            File("$messageId.m4a")
        override suspend fun save(draft: VoiceDraftMetadata) {
            if (saved.size == failOnSave) throw IOException("persistence failed")
            saved += draft
        }
        override suspend fun restore(accountId: String, conversationId: String): VoiceDraftMetadata? = null
        override suspend fun clear(accountId: String, conversationId: String) = Unit
    }

    @Test fun `phase commits precede one handoff invocation`() = runTest {
        val store = FakeDraftRepository()
        val offers = mutableListOf<RecordedVoiceDraft>()
        val finalizer = VoiceRecordingFinalizer(store, VoiceDraftHandoff { offers += it; false })
        assertEquals(VoiceDraftFinalizationResult.PendingHandoff, finalizer.finalize(draft))
        assertEquals(listOf(VoiceDraftPhase.FINALIZED, VoiceDraftPhase.ENQUEUE_PENDING), store.saved.map { it.phase })
        assertEquals(1, offers.size)
        assertEquals(
            RecordedVoiceDraft(
                conversationId = draft.conversationId,
                messageId = draft.messageId,
                localFile = draft.localPath,
                durationMs = draft.durationMs,
                startedAtMs = draft.startedAtMs,
                peaks = draft.peaks,
            ),
            offers.single(),
        )
    }

    @Test fun `persistence failure prevents queue handoff`() = runTest {
        val store = FakeDraftRepository().apply { failOnSave = 1 }
        var offers = 0
        val finalizer = VoiceRecordingFinalizer(store, VoiceDraftHandoff { offers++; true })
        try {
            finalizer.finalize(draft)
            fail("expected persistence failure")
        } catch (_: IOException) { }
        assertEquals(1, store.saved.size)
        assertEquals(0, offers)
    }

    @Test fun `accepted seam is still only a handoff and does not clear local metadata`() = runTest {
        val store = FakeDraftRepository()
        var offers = 0
        val result = VoiceRecordingFinalizer(store, VoiceDraftHandoff { offers++; true }).finalize(draft)
        assertEquals(VoiceDraftFinalizationResult.Offered, result)
        assertEquals(1, offers)
        assertEquals(VoiceDraftPhase.ENQUEUE_PENDING, store.saved.last().phase)
    }
}
