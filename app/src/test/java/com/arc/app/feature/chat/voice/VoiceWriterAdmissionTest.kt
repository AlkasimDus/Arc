package com.arc.app.feature.chat.voice

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Test

class VoiceWriterAdmissionTest {
    @Test fun `close admission rejects new writers before drain and cancels existing writer`() = runTest {
        val barrier = VoiceWriterAdmission()
        assertTrue(barrier.open("account"))
        val entered = CompletableDeferred<Unit>()
        val finished = CompletableDeferred<Unit>()
        val writer = launch {
            barrier.withWriter("account") {
                entered.complete(Unit)
                try { awaitCancellation() } finally { finished.complete(Unit) }
            }
        }
        entered.await()
        assertTrue(barrier.closeAdmission("account"))
        assertNull(barrier.withWriter("account") { "should not run" })
        assertFalse(finished.isCompleted) // admission close alone is not drain
        assertTrue(barrier.cancelAndDrain("account", 1_000))
        assertTrue(finished.isCompleted)
        writer.join()
        assertFalse(barrier.open("account"))
        assertTrue(barrier.cleanupCompleted("account"))
        assertTrue(barrier.open("account"))
    }

    @Test fun `timeout keeps writers registered and prevents reopening until actually drained`() = runTest {
        val barrier = VoiceWriterAdmission(); assertTrue(barrier.open("account"))
        val entered = CompletableDeferred<Unit>(); val release = CompletableDeferred<Unit>()
        val writer = launch {
            barrier.withWriter("account") {
                entered.complete(Unit)
                try { awaitCancellation() } finally { withContext(NonCancellable) { release.await() } }
            }
        }
        entered.await(); assertTrue(barrier.closeAdmission("account"))
        assertFalse(barrier.cancelAndDrain("account", 10))
        assertFalse(barrier.open("account"))
        release.complete(Unit); writer.join()
        assertTrue(barrier.cancelAndDrain("account", 1_000))
        assertFalse(barrier.open("account"))
        assertTrue(barrier.cleanupCompleted("account"))
        assertTrue(barrier.open("account"))
    }

    @Test fun `different account cannot enter or drain`() = runTest {
        val barrier = VoiceWriterAdmission(); assertTrue(barrier.open("account"))
        assertNull(barrier.withWriter("other") { "not allowed" })
        assertFalse(barrier.closeAdmission("other"))
        assertFalse(barrier.cancelAndDrain("other", 100))
        assertEquals("ok", barrier.withWriter("account") { "ok" })
    }
    @Test fun `closing an idle session cannot reopen or finish cleanup before drain`() = runTest {
        val barrier = VoiceWriterAdmission()
        assertTrue(barrier.open("account"))
        assertTrue(barrier.closeAdmission("account"))
        assertFalse(barrier.open("account"))
        assertFalse(barrier.open("other"))
        assertFalse(barrier.cleanupCompleted("account"))
        assertTrue(barrier.cancelAndDrain("account", 1_000))
        assertFalse(barrier.cleanupCompleted("other"))
        assertFalse(barrier.open("other"))
        assertTrue(barrier.cleanupCompleted("account"))
        assertTrue(barrier.open("other"))
    }

}
