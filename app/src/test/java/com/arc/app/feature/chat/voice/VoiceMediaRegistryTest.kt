package com.arc.app.feature.chat.voice

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class VoiceMediaRegistryTest {
    @Test fun `closed admission prevents new media until drain and cleanup`() = runTest {
        val registry = VoiceMediaRegistry(); var stops = 0
        val handle = object : VoiceMediaHandle { override suspend fun stopAndJoin() { stops++ } }
        assertTrue(registry.open("account")); assertTrue(registry.register("account", handle))
        assertFalse(registry.register("other", handle)); assertTrue(registry.closeAdmission("account"))
        assertFalse(registry.register("account", handle)); assertFalse(registry.open("account"))
        assertFalse(registry.cleanupCompleted("account"))
        assertTrue(registry.stopAndDrain("account", 1_000)); assertEquals(1, stops)
        assertFalse(registry.open("account")); assertTrue(registry.cleanupCompleted("account"))
        assertTrue(registry.open("other"))
    }

    @Test fun `stop failure remains registered and blocks cleanup until retry succeeds`() = runTest {
        val registry = VoiceMediaRegistry(); var shouldFail = true; var attempts = 0
        val handle = object : VoiceMediaHandle {
            override suspend fun stopAndJoin() { attempts++; if (shouldFail) throw IOException("stop failed") }
        }
        assertTrue(registry.open("account")); assertTrue(registry.register("account", handle))
        assertTrue(registry.closeAdmission("account"))
        try { registry.stopAndDrain("account", 1_000); fail("expected stop failure") } catch (_: IOException) { }
        assertFalse(registry.cleanupCompleted("account")); assertFalse(registry.open("other"))
        shouldFail = false; assertTrue(registry.stopAndDrain("account", 1_000))
        assertEquals(2, attempts); assertTrue(registry.cleanupCompleted("account"))
    }

    @Test fun `timed out media stop remains pending until retry`() = runTest {
        val registry = VoiceMediaRegistry(); var hang = true
        val handle = object : VoiceMediaHandle {
            override suspend fun stopAndJoin() { if (hang) awaitCancellation() }
        }
        assertTrue(registry.open("account")); assertTrue(registry.register("account", handle))
        assertTrue(registry.closeAdmission("account"))
        assertFalse(registry.stopAndDrain("account", 10)); assertFalse(registry.cleanupCompleted("account"))
        hang = false; assertTrue(registry.stopAndDrain("account", 1_000))
        assertTrue(registry.cleanupCompleted("account"))
    }
    @Test fun `unregister racing cancelled drain cannot hide live handle`() = runTest {
        val registry = VoiceMediaRegistry()
        val entered = CompletableDeferred<Unit>()
        var attempts = 0
        val handle = object : VoiceMediaHandle {
            override suspend fun stopAndJoin() {
                attempts++
                if (attempts == 1) { entered.complete(Unit); awaitCancellation() }
            }
        }
        assertTrue(registry.open("account")); assertTrue(registry.register("account", handle))
        assertTrue(registry.closeAdmission("account"))
        val drain = launch { registry.stopAndDrain("account", 1_000) }
        entered.await()
        registry.unregister(handle)
        drain.cancelAndJoin()
        assertFalse(registry.cleanupCompleted("account"))
        assertTrue(registry.stopAndDrain("account", 1_000))
        assertEquals(2, attempts)
        assertTrue(registry.cleanupCompleted("account"))
    }

}
