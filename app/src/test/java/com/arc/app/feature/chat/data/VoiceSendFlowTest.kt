package com.arc.app.feature.chat.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 6 design v1.2 §5 — the owner-required retry/integrity/single-flight
 * behaviours, exercised against a fake gateway (no network):
 *
 *  1. first upload posts when the path is absent;
 *  2. retry after a successful upload reuses the object (no re-upload);
 *  3. retry after a failed insert reuses the object and inserts exactly once;
 *  4. HTTP 409 after an absent check re-checks and treats present as
 *     concurrent success (never an unconditional failure);
 *  5. 409 with a still-absent object propagates as a genuine failure;
 *  6. matching SHA-256 reuses; mismatched SHA-256 rejects without overwrite;
 *  7. single-flight: a second retry for an in-flight key is ignored.
 */
class VoiceSendFlowTest {

    private class FakeStorage : VoiceStorageGateway {
        val objects = LinkedHashMap<String, ByteArray>()
        var uploads = 0
        var downloads = 0
        var conflictOnce = false
        var commitOnConflict = false
        var existsStarted: CompletableDeferred<Unit>? = null
        var existsGate: CompletableDeferred<Unit>? = null

        override suspend fun exists(path: String): Boolean {
            existsStarted?.complete(Unit)
            existsGate?.await()
            return objects.containsKey(path)
        }

        override suspend fun upload(path: String, bytes: ByteArray) {
            uploads++
            if (conflictOnce) {
                conflictOnce = false
                if (commitOnConflict) objects[path] = bytes // server committed concurrently
                throw VoiceUploadConflict()
            }
            objects[path] = bytes
        }

        override suspend fun download(path: String): ByteArray {
            downloads++
            return objects.getValue(path)
        }
    }

    private val key = "3f1d1a5a-0000-4000-8000-000000000001/9c2e2b6b-0000-4000-8000-000000000002.m4a"
    private val bytes = "voice-bytes".toByteArray()

    // 1 ──────────────────────────────────────────────────────────────────────

    @Test
    fun `first upload posts object when path is absent`() = runTest {
        val storage = FakeStorage()
        val outcome = VoiceSendFlow(storage).ensureObject(key, bytes)

        assertEquals(VoiceSendOutcome.Uploaded, outcome)
        assertEquals(1, storage.uploads)
        assertEquals(0, storage.downloads)
        assertArrayEquals(bytes, storage.objects[key])
    }

    // 2 ──────────────────────────────────────────────────────────────────────

    @Test
    fun `retry after successful upload reuses existing object without re-uploading`() = runTest {
        val storage = FakeStorage()
        val flow = VoiceSendFlow(storage)
        flow.ensureObject(key, bytes) // first attempt: upload OK
        val retry = flow.ensureObject(key, bytes)

        assertTrue(retry is VoiceSendOutcome.Reused)
        assertEquals("no second object creation", 1, storage.uploads)
        assertEquals(1, storage.downloads)
    }

    // 3 ──────────────────────────────────────────────────────────────────────

    @Test
    fun `retry after failed insert reuses existing object and inserts exactly once`() = runTest {
        val storage = FakeStorage()
        val flow = VoiceSendFlow(storage)
        var insertAttempts = 0
        var insertSuccesses = 0

        // Attempt 1: upload succeeds, insert fails (e.g. rate-limit / network).
        var firstFailure: Exception? = null
        try {
            flow.send(key, bytes) {
                insertAttempts++
                throw Exception("insert failed")
            }
        } catch (e: Exception) {
            firstFailure = e
        }
        assertEquals("insert failed on attempt 1", "insert failed", firstFailure?.message)

        // Attempt 2 (retry): object already exists → verified reuse → insert succeeds.
        val outcome = flow.send(key, bytes) {
            insertAttempts++
            insertSuccesses++
        }

        assertTrue(outcome is VoiceSendOutcome.Reused)
        assertEquals("object uploaded exactly once", 1, storage.uploads)
        assertEquals("row inserted exactly once (successes)", 1, insertSuccesses)
        assertEquals(2, insertAttempts)
    }

    // 4 ──────────────────────────────────────────────────────────────────────

    @Test
    fun `upload 409 after absent check re-checks and treats present as concurrent success`() = runTest {
        val storage = FakeStorage().apply {
            conflictOnce = true
            commitOnConflict = true // server committed the ambiguous attempt
        }
        val outcome = VoiceSendFlow(storage).ensureObject(key, bytes)

        assertTrue("409 race resolved as reuse, got $outcome", outcome is VoiceSendOutcome.Reused)
        assertEquals(1, storage.downloads)
        assertArrayEquals(bytes, storage.objects[key])
    }

    // 5 ──────────────────────────────────────────────────────────────────────

    @Test
    fun `upload 409 while still absent propagates as genuine failure`() = runTest {
        val storage = FakeStorage().apply { conflictOnce = true } // no server commit
        var thrown: Throwable? = null
        try {
            VoiceSendFlow(storage).ensureObject(key, bytes)
        } catch (t: Throwable) {
            thrown = t
        }
        assertTrue(thrown is VoiceUploadConflict)
        assertEquals(0, storage.downloads)
    }

    // 6 ──────────────────────────────────────────────────────────────────────

    @Test
    fun `matching SHA-256 reuses object and inserts once`() = runTest {
        val storage = FakeStorage().apply { objects[key] = bytes }
        var inserts = 0
        val outcome = VoiceSendFlow(storage).send(key, bytes) { inserts++ }

        assertTrue(outcome is VoiceSendOutcome.Reused)
        assertEquals(0, storage.uploads)
        assertEquals(1, inserts)
    }

    @Test
    fun `verification observer fires before insert only when reusing an existing object`() = runTest {
        val storage = FakeStorage().apply { objects[key] = bytes }
        val events = mutableListOf<String>()

        val outcome = VoiceSendFlow(storage).send(
            key = key,
            localBytes = bytes,
            insert = { events += "insert" },
            onVerifying = { events += "verify" },
        )

        assertTrue(outcome is VoiceSendOutcome.Reused)
        assertEquals(listOf("verify", "insert"), events)
        assertEquals(0, storage.uploads)
    }

    @Test
    fun `mismatched SHA-256 rejects reuse and fails without overwrite`() = runTest {
        val stored = "different-content".toByteArray()
        val storage = FakeStorage().apply { objects[key] = stored }
        var inserts = 0
        val outcome = VoiceSendFlow(storage).send(key, bytes) { inserts++ }

        assertEquals(VoiceSendOutcome.ContentMismatch, outcome)
        assertEquals("insert never runs on mismatch", 0, inserts)
        assertEquals("no upload/overwrite attempt", 0, storage.uploads)
        assertArrayEquals("stored object untouched", stored, storage.objects[key])
    }

    @Test
    fun `sha256Hex matches the standard empty-string vector`() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            sha256Hex(ByteArray(0)),
        )
        // Determinism: same input, same digest.
        assertEquals(sha256Hex(bytes), sha256Hex(bytes))
    }

    // 7 ──────────────────────────────────────────────────────────────────────

    @Test
    fun `second send during upload is ignored (single-flight)`() = runTest {
        val storage = FakeStorage().apply {
            existsStarted = CompletableDeferred()
            existsGate = CompletableDeferred()
        }
        val flow = VoiceSendFlow(storage)

        val first = async { flow.ensureObject(key, bytes) }
        storage.existsStarted!!.await() // first transmit is now inside the storage call

        val second = flow.ensureObject(key, bytes) // duplicate retry while in flight
        assertEquals(VoiceSendOutcome.InFlight, second)
        assertEquals("no duplicate upload while in flight", 0, storage.uploads)

        storage.existsGate!!.complete(Unit)
        assertEquals(VoiceSendOutcome.Uploaded, first.await())
        assertEquals(1, storage.uploads)
    }

    @Test
    fun `second send during insert is ignored`() = runTest {
        val storage = FakeStorage()
        val flow = VoiceSendFlow(storage)
        val insertStarted = CompletableDeferred<Unit>()
        val insertGate = CompletableDeferred<Unit>()
        val first = async {
            flow.send(key, bytes) {
                insertStarted.complete(Unit)
                insertGate.await()
            }
        }
        insertStarted.await()

        var secondInsertCalled = false
        val second = flow.send(key, bytes) { secondInsertCalled = true }
        assertEquals(VoiceSendOutcome.InFlight, second)
        assertEquals(false, secondInsertCalled)

        insertGate.complete(Unit)
        assertEquals(VoiceSendOutcome.Uploaded, first.await())
        assertEquals(1, storage.uploads)
    }
}
