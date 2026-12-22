package com.arc.app.feature.chat.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Phase 5 Step 3 — unique client uuids never double-render; every ingest
 * path merges canonically by (createdAt, id) (docs/09 §4/§5, R2).
 */
class ChatMergeTest {

    private fun msg(
        id: String,
        at: Long,
        status: MessageStatus = MessageStatus.SENT,
        body: String = "body-$id",
    ) = Message(
        id = id,
        conversationId = "c1",
        senderId = "peer",
        body = body,
        createdAt = at,
        status = status,
    )

    @Test
    fun `new messages insert in created-then-id order`() {
        val merged = mergeMessages(
            listOf(msg("a", at = 100), msg("c", at = 300)),
            listOf(msg("b", at = 200)),
        )
        assertEquals(listOf("a", "b", "c"), merged.map { it.id })
    }

    @Test
    fun `duplicate id never adds a second entry`() {
        val row = msg("dup", at = 100, body = "original")
        val merged = mergeMessages(listOf(row), listOf(row.copy(body = "echo")))
        assertEquals(1, merged.size)
        // Held row wins when both carry the same (confirmed) status.
        assertEquals("original", merged[0].body)
    }

    @Test
    fun `server-confirmed replaces pending optimistic`() {
        val optimistic = msg("m1", at = 500, status = MessageStatus.PENDING, body = "draft")
        val server = msg("m1", at = 500, status = MessageStatus.SENT, body = "draft")
        val merged = upsertMessage(listOf(optimistic), server)
        assertEquals(1, merged.size)
        assertEquals(MessageStatus.SENT, merged[0].status)
    }

    @Test
    fun `server-confirmed replaces failed optimistic`() {
        val failed = msg("m1", at = 500, status = MessageStatus.FAILED, body = "draft")
        val server = msg("m1", at = 500, status = MessageStatus.SENT, body = "draft")
        val merged = upsertMessage(listOf(failed), server)
        assertEquals(MessageStatus.SENT, merged[0].status)
    }

    @Test
    fun `unacked duplicate never downgrades a confirmed row`() {
        val confirmed = msg("m1", at = 500, status = MessageStatus.READ)
        val stale = msg("m1", at = 500, status = MessageStatus.PENDING)
        val merged = upsertMessage(listOf(confirmed), stale)
        assertEquals(MessageStatus.READ, merged[0].status)
    }

    @Test
    fun `equal createdAt tiebreaks by uuid ascending`() {
        val merged = mergeMessages(
            listOf(msg("b-id", at = 100), msg("a-id", at = 100)),
            emptyList(),
        )
        assertEquals(listOf("a-id", "b-id"), merged.map { it.id })
    }

    @Test
    fun `overlapping pages union without duplicates`() {
        val existing = listOf(msg("p1", at = 10), msg("p2", at = 20))
        val page = listOf(msg("p2", at = 20), msg("p3", at = 30), msg("p1", at = 10))
        val merged = mergeMessages(existing, page)
        assertEquals(listOf("p1", "p2", "p3"), merged.map { it.id })
    }

    @Test
    fun `out-of-order arrivals end up canonically ordered`() {
        val merged = mergeMessages(
            listOf(msg("later", at = 900)),
            listOf(msg("middle", at = 500), msg("earliest", at = 100)),
        )
        assertEquals(listOf("earliest", "middle", "later"), merged.map { it.id })
    }
}
