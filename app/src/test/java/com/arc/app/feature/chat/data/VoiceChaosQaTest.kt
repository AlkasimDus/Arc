package com.arc.app.feature.chat.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException

/**
 * ARC-6 / ARC-2 voice races at the [VoiceSendFlow] level (no network):
 * three accounts uploading voice simultaneously never cross-insert or
 * duplicate (ARC-6); an offline upload failure inserts nothing and the
 * retry after reconnect uploads once and inserts exactly once (ARC-2).
 */
class VoiceChaosQaTest {

    private class GatedGateway : VoiceStorageGateway {
        private val lock = Any()
        val objects = mutableMapOf<String, ByteArray>()
        val uploadCalls = mutableListOf<String>()
        var failUploadsWith: Exception? = null
        var gate: CompletableDeferred<Unit>? = null
        var entered = 0
        var expectedEntries = Int.MAX_VALUE
        var allEntered: CompletableDeferred<Unit>? = null

        override suspend fun exists(path: String): Boolean {
            synchronized(lock) {
                entered++
                if (entered == expectedEntries) allEntered?.complete(Unit)
            }
            gate?.await()
            return synchronized(lock) { objects.containsKey(path) }
        }

        override suspend fun upload(path: String, bytes: ByteArray) {
            failUploadsWith?.let { throw it }
            synchronized(lock) {
                uploadCalls += path
                if (path in objects) throw VoiceUploadConflict()
                objects[path] = bytes.copyOf()
            }
        }

        override suspend fun download(path: String): ByteArray =
            synchronized(lock) { objects.getValue(path) }
    }

    @Test
    fun `three accounts uploading voice simultaneously insert exactly once each`() = runTest {
        val gateway = GatedGateway()
        val flow = VoiceSendFlow(gateway)
        val inserts = mutableMapOf<String, Int>()
        val lock = Any()
        gateway.gate = CompletableDeferred()
        gateway.expectedEntries = 3
        gateway.allEntered = CompletableDeferred()

        val sends = (1..3).map { i ->
            async {
                flow.send("conv/msg$i.m4a", "voice-$i".toByteArray()) {
                    synchronized(lock) { inserts["msg$i"] = (inserts["msg$i"] ?: 0) + 1 }
                }
            }
        }
        gateway.allEntered!!.await()
        assertEquals(3, gateway.entered)
        gateway.gate!!.complete(Unit)
        val outcomes = sends.map { it.await() }

        assertTrue(outcomes.all { it is VoiceSendOutcome.Uploaded })
        assertEquals(3, gateway.uploadCalls.size)
        assertEquals(mapOf("msg1" to 1, "msg2" to 1, "msg3" to 1), inserts)
    }

    @Test
    fun `same voice key sent concurrently by three callers inserts once`() = runTest {
        val gateway = GatedGateway()
        val flow = VoiceSendFlow(gateway)
        var insertCount = 0
        val lock = Any()
        gateway.gate = CompletableDeferred()
        gateway.expectedEntries = 1
        gateway.allEntered = CompletableDeferred()

        val sends = (1..3).map {
            async {
                flow.send("conv/msg-1.m4a", "voice".toByteArray()) {
                    synchronized(lock) { insertCount++ }
                }
            }
        }
        // Owner is inside exists(); the other callers must now be turned
        // away by the single-flight reservation before the gate opens.
        gateway.allEntered!!.await()
        advanceUntilIdle()
        gateway.gate!!.complete(Unit)
        val outcomes = sends.map { it.await() }

        assertEquals(1, outcomes.count { it is VoiceSendOutcome.Uploaded })
        assertEquals(2, outcomes.count { it is VoiceSendOutcome.InFlight })
        assertEquals(1, gateway.uploadCalls.size)
        assertEquals(1, insertCount)
    }

    @Test
    fun `offline upload failure inserts nothing and reconnect retry inserts once`() = runTest {
        val gateway = GatedGateway()
        val flow = VoiceSendFlow(gateway)
        var insertCount = 0
        val key = "conv/msg-1.m4a"
        val bytes = "voice-bytes".toByteArray()

        gateway.failUploadsWith = IOException("offline")
        try {
            flow.send(key, bytes) { insertCount++ }
            fail("offline upload must propagate the failure")
        } catch (expected: IOException) {
            assertEquals("offline", expected.message)
        }
        assertEquals(0, insertCount)
        assertTrue(gateway.objects.isEmpty())

        gateway.failUploadsWith = null
        val retry = flow.send(key, bytes) { insertCount++ }
        assertTrue(retry is VoiceSendOutcome.Uploaded)
        assertEquals(1, gateway.uploadCalls.size)
        assertEquals(1, insertCount)

        // Duplicate retry after success: object reused by SHA-256, no re-upload.
        val again = flow.send(key, bytes) { insertCount++ }
        assertTrue(again is VoiceSendOutcome.Reused)
        assertEquals(1, gateway.uploadCalls.size)
        assertEquals(2, insertCount) // per-attempt insert; repository dedups by PK 409->fetch
    }
}
