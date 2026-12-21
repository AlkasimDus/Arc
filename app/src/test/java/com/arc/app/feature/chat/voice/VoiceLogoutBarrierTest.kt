package com.arc.app.feature.chat.voice

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Test

class VoiceLogoutBarrierTest {
    private val account = "account"

    @Test fun `marker is recorded before stopping media or cancelling writers`() = runTest {
        val writers = VoiceWriterAdmission(); val media = VoiceMediaRegistry(); val events = mutableListOf<String>()
        assertTrue(writers.open(account)); assertTrue(media.open(account))
        assertTrue(media.register(account, object : VoiceMediaHandle {
            override suspend fun stopAndJoin() { events.add("stop") }
        }))
        val entered = CompletableDeferred<Unit>()
        val worker = launch {
            writers.withWriter(account) {
                entered.complete(Unit)
                try { awaitCancellation() } finally { events.add("worker-stopped") }
            }
        }
        entered.await()
        val barrier = VoiceLogoutBarrier(account, writers, media) { events.add("marker") }
        assertEquals(VoiceDrainResult.SAFE_TO_CLEAN, barrier.closeAndDrain(1_000))
        worker.join()
        assertEquals("marker", events.first())
        assertTrue(events.containsAll(listOf("stop", "worker-stopped")))
    }

    @Test fun `cancel during marker completes marker but never drains`() = runTest {
        val writers = VoiceWriterAdmission(); val media = VoiceMediaRegistry()
        assertTrue(writers.open(account)); assertTrue(media.open(account))
        val entered = CompletableDeferred<Unit>(); val release = CompletableDeferred<Unit>()
        var marked = false; var stopped = false
        assertTrue(media.register(account, object : VoiceMediaHandle {
            override suspend fun stopAndJoin() { stopped = true }
        }))
        val barrier = VoiceLogoutBarrier(account, writers, media) {
            entered.complete(Unit); release.await(); marked = true
        }
        val closing = launch { barrier.closeAndDrain(1_000) }
        entered.await(); closing.cancel(); release.complete(Unit); closing.join()
        assertTrue(marked); assertFalse(stopped); assertFalse(writers.open(account))
        assertEquals(VoiceDrainResult.SAFE_TO_CLEAN, barrier.closeAndDrain(1_000))
        assertTrue(stopped)
    }

    @Test fun `cancel mid drain keeps marker and admission closed until retry`() = runTest {
        val writers = VoiceWriterAdmission(); val media = VoiceMediaRegistry()
        assertTrue(writers.open(account)); assertTrue(media.open(account))
        val entered = CompletableDeferred<Unit>(); val release = CompletableDeferred<Unit>()
        val worker = launch {
            writers.withWriter(account) {
                try { awaitCancellation() } finally { entered.complete(Unit); withContext(NonCancellable) { release.await() } }
            }
        }
        kotlinx.coroutines.yield()
        var markers = 0
        val barrier = VoiceLogoutBarrier(account, writers, media) { markers++ }
        val closing = launch { barrier.closeAndDrain(1_000) }
        entered.await(); closing.cancelAndJoin()
        assertEquals(1, markers); assertFalse(writers.open(account)); assertFalse(media.open(account))
        release.complete(Unit); worker.join()
        assertEquals(VoiceDrainResult.SAFE_TO_CLEAN, barrier.closeAndDrain(1_000))
        assertEquals(1, markers)
    }

    @Test fun `journal failure and timeout do not permit cleanup`() = runTest {
        val writers = VoiceWriterAdmission(); val media = VoiceMediaRegistry()
        assertTrue(writers.open(account)); assertTrue(media.open(account))
        var shouldFail = true
        val barrier = VoiceLogoutBarrier(account, writers, media) { if (shouldFail) throw IOException("disk") }
        assertEquals(VoiceDrainResult.JOURNAL_FAILURE, barrier.closeAndDrain(1_000))
        assertFalse(writers.open(account)); assertFalse(media.open(account))
        assertTrue(media.register(account, object : VoiceMediaHandle { override suspend fun stopAndJoin() {} }).not())
        shouldFail = false
        assertEquals(VoiceDrainResult.TIMEOUT, barrier.closeAndDrain(0))
        assertFalse(writers.open(account)); assertFalse(media.open(account))
        assertEquals(VoiceDrainResult.SAFE_TO_CLEAN, barrier.closeAndDrain(1_000))
    }
    @Test fun `invalid admission state remains fail closed across retries`() = runTest {
        val writers = VoiceWriterAdmission(); val media = VoiceMediaRegistry()
        assertTrue(writers.open(account)); assertTrue(media.open(account))
        // Simulate another owner closing both admissions before this barrier.
        assertTrue(writers.closeAdmission(account)); assertTrue(media.closeAdmission(account))
        var markers = 0
        val barrier = VoiceLogoutBarrier(account, writers, media) { markers++ }
        assertEquals(VoiceDrainResult.INVALID_STATE, barrier.closeAndDrain(1_000))
        assertEquals(VoiceDrainResult.INVALID_STATE, barrier.closeAndDrain(1_000))
        assertEquals(1, markers)
        assertFalse(writers.open(account)); assertFalse(media.open(account))
    }

}
