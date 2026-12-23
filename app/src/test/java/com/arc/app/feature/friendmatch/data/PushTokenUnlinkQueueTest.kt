package com.arc.app.feature.friendmatch.data

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.UUID

/** ARC-21: logout token-unlink queue deduplication, ownership, and retry. */
class PushTokenUnlinkQueueTest {

    private val userA = UUID.fromString("11111111-1111-4111-8111-111111111111")
    private val userB = UUID.fromString("22222222-2222-4222-8222-222222222222")

    @Test
    fun `enqueue deduplicates per user and token`() {
        val queue = PushTokenUnlinkQueue()
        queue.enqueue(userA, "fcm-a")
        queue.enqueue(userA, "fcm-a")
        queue.enqueue(userB, "fcm-b")
        assertEquals(2, queue.snapshot().size)
    }

    @Test
    fun `flush only removes entries for the current owner`() = runTest {
        val queue = PushTokenUnlinkQueue()
        queue.enqueue(userA, "fcm-a")
        queue.enqueue(userB, "fcm-b")
        val attempted = mutableListOf<String>()
        val removed = queue.flush(userA) { attempted += it }
        assertEquals(1, removed)
        assertEquals(listOf("fcm-a"), attempted)
        assertEquals(listOf(PushTokenUnlinkEntry(userB, "fcm-b")), queue.snapshot())
    }

    @Test
    fun `failed deactivation stays queued`() = runTest {
        val queue = PushTokenUnlinkQueue()
        queue.enqueue(userA, "fcm-a")
        val removed = queue.flush(userA) { throw IllegalStateException("offline") }
        assertEquals(0, removed)
        assertEquals(1, queue.snapshot().size)
    }
}
