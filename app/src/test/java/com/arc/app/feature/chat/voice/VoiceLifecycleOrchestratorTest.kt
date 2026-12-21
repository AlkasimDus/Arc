package com.arc.app.feature.chat.voice

import java.io.IOException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class VoiceLifecycleOrchestratorTest {
    @Test fun `startup then logout writes marker before cleanup and closes`() = runTest {
        val events = mutableListOf<String>()
        val lifecycle = VoiceLifecycleOrchestrator(
            pendingAccounts = { emptySet() }, markPending = { events.add("mark") },
            clearPending = { events.add("clear") }, cleanAccount = { events.add("clean") },
        )
        assertFalse(lifecycle.openSession("a"))
        assertEquals(VoiceStartupResult.Ready, lifecycle.prepareStartup())
        assertTrue(lifecycle.openSession("a"))
        assertEquals(VoiceCleanupResult.NotQuiescent, lifecycle.cleanupAndClose("a"))
        assertEquals(VoiceLogoutBarrierResult.SafeToClean, lifecycle.closeForLogout("a", 1_000))
        assertEquals(VoiceCleanupResult.Cleared, lifecycle.cleanupAndClose("a"))
        assertEquals(listOf("mark", "clean", "clear"), events)
        assertEquals(VoiceSessionState.Closed, lifecycle.state.value)
    }

    @Test fun `raw job cannot be admitted and journal failure blocks cleanup`() = runTest {
        val lifecycle = VoiceLifecycleOrchestrator(
            pendingAccounts = { emptySet() }, markPending = { throw IOException("disk") },
            clearPending = { fail("must retain marker") }, cleanAccount = { fail("must not clean") },
        )
        lifecycle.prepareStartup(); assertTrue(lifecycle.openSession("a"))
        val job = checkNotNull(currentCoroutineContext()[Job])
        assertEquals(VoiceLeaseResult.SessionClosed, lifecycle.acquireWriter("a", job))
        assertEquals(VoiceLogoutBarrierResult.JournalUnavailable, lifecycle.closeForLogout("a", 1_000))
        assertEquals(VoiceCleanupResult.NotQuiescent, lifecycle.cleanupAndClose("a"))
        assertFalse(lifecycle.openSession("b"))
    }
    @Test fun `writer lease is granted only within admitted helper scope`() = runTest {
        val lifecycle = VoiceLifecycleOrchestrator(
            pendingAccounts = { emptySet() }, markPending = {}, clearPending = {}, cleanAccount = {},
        )
        lifecycle.prepareStartup(); assertTrue(lifecycle.openSession("a"))
        lifecycle.withWriter("a") {
            val worker = checkNotNull(currentCoroutineContext()[Job])
            val granted = lifecycle.acquireWriter("a", worker)
            assertTrue(granted is VoiceLeaseResult.Granted)
            (granted as VoiceLeaseResult.Granted).lease.close()
            assertEquals(VoiceLeaseResult.SessionClosed, lifecycle.acquireWriter("b", worker))
            true
        }
        assertEquals(VoiceLogoutBarrierResult.SafeToClean, lifecycle.closeForLogout("a", 1_000))
        assertEquals(VoiceCleanupResult.Cleared, lifecycle.cleanupAndClose("a"))
        assertEquals(null, lifecycle.withWriter("a") { true })
    }

    @Test fun `media stop can query cleanup without deadlocking state lock`() = runTest {
        val lifecycle = VoiceLifecycleOrchestrator(
            pendingAccounts = { emptySet() }, markPending = {}, clearPending = {}, cleanAccount = {},
        )
        lifecycle.prepareStartup(); assertTrue(lifecycle.openSession("a"))
        assertTrue(lifecycle.registerMedia("a", object : VoiceMediaHandle {
            override suspend fun stopAndJoin() {
                assertEquals(VoiceCleanupResult.NotQuiescent, lifecycle.cleanupAndClose("a"))
            }
        }))
        assertEquals(VoiceLogoutBarrierResult.SafeToClean, lifecycle.closeForLogout("a", 1_000))
        assertEquals(VoiceCleanupResult.Cleared, lifecycle.cleanupAndClose("a"))
    }

    @Test fun `startup cleanup failure can be retried`() = runTest {
        var pending = true
        var failOnce = true
        val lifecycle = VoiceLifecycleOrchestrator(
            pendingAccounts = { if (pending) setOf("a") else emptySet() }, markPending = {},
            clearPending = { pending = false },
            cleanAccount = { if (failOnce) { failOnce = false; throw IOException("disk") } },
        )
        assertEquals(VoiceStartupResult.CleanupPending, lifecycle.prepareStartup())
        assertFalse(lifecycle.openSession("a"))
        assertEquals(VoiceStartupResult.Ready, lifecycle.prepareStartup())
        assertTrue(lifecycle.openSession("a"))
    }

}
