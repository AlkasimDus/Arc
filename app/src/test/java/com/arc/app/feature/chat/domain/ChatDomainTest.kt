package com.arc.app.feature.chat.domain

import com.arc.app.feature.chat.StatusGlyph
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** FR-CH-06 validation + docs/09 §4/§12 mapping rules — pure JVM. */
class ChatDomainTest {

    // ── prepareDraft (FR-CH-06) ──────────────────────────────────────────────

    @Test
    fun `strips control characters but keeps emoji and text`() {
        val prepared = prepareDraft("hel\u0001lo\u0007 \nwor\u009Fld")
        assertEquals("hello world", prepared.body)
        assertNull(prepared.error)
    }

    @Test
    fun `emoji survive stripping intact`() {
        val prepared = prepareDraft("  \u2764\ufe0f  ")
        assertEquals("\u2764\ufe0f", prepared.body)
        assertNull(prepared.error)
    }

    @Test
    fun `blank after strip is Empty error`() {
        assertEquals(DraftError.Empty, prepareDraft("   \n\u0001  ").error)
        assertEquals(DraftError.Empty, prepareDraft("").error)
    }

    @Test
    fun `cap is1000 chars — over is TooLong, at cap passes`() {
        assertEquals(DraftError.TooLong, prepareDraft("x".repeat(1001)).error)
        assertNull(prepareDraft("x".repeat(1000)).error)
    }

    @Test
    fun `newMessageDraft carries a fresh uuid and payload`() {
        val a = newMessageDraft("c1", "u1", "hi")
        val b = newMessageDraft("c1", "u1", "hi")
        assertTrue(a.id != b.id)
        assertEquals("c1", a.conversationId)
        assertEquals("hi", a.body)
    }

    // ── loadedStatus (docs/09 §12.1) ────────────────────────────────────────

    @Test
    fun `own message reads once peer last_read covers its timestamp`() {
        assertEquals(
            MessageStatus.READ,
            loadedStatus(me = "me", senderId = "me", peerLastReadAt = 1000L, createdAt = 1000L),
        )
        assertEquals(
            MessageStatus.READ,
            loadedStatus(me = "me", senderId = "me", peerLastReadAt = 1001L, createdAt = 1000L),
        )
        assertEquals(
            MessageStatus.SENT,
            loadedStatus(me = "me", senderId = "me", peerLastReadAt = 999L, createdAt = 1000L),
        )
        assertEquals(
            MessageStatus.SENT,
            loadedStatus(me = "me", senderId = "me", peerLastReadAt = null, createdAt = 1000L),
        )
    }

    @Test
    fun `incoming messages get no receipt status`() {
        assertEquals(
            MessageStatus.SENT,
            loadedStatus(me = "me", senderId = "peer", peerLastReadAt = 9999L, createdAt = 1L),
        )
    }

    // ── time labels ──────────────────────────────────────────────────────────

    private fun at(hour: Int, dayOffset: Int = 0): Long {
        val c = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, 30)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, dayOffset)
        }
        return c.timeInMillis
    }

    private val labels = TimeLabels(today = "Today", yesterday = "Yesterday", now = at(12))

    @Test
    fun `list time formats today as hour and minute`() {
        val expected = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(at(21)))
        assertEquals(expected, formatListTime(at(21), labels))
    }

    @Test
    fun `list time uses words for yesterday and date otherwise`() {
        assertEquals("Yesterday", formatListTime(at(9, dayOffset = -1), labels))
        assertEquals("", formatListTime(null, labels))
        val older = at(9, dayOffset = -3)
        val expected = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(older))
        assertEquals(expected, formatListTime(older, labels))
    }

    @Test
    fun `day label is Today Yesterday or weekday date`() {
        assertEquals("Today", dayLabel(at(1), labels))
        assertEquals("Yesterday", dayLabel(at(1, dayOffset = -1), labels))
        val older = at(1, dayOffset = -5)
        val expected = SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(Date(older))
        assertEquals(expected, dayLabel(older, labels))
    }

    // ── mapThread (docs/04 SCR-17 grouping) ──────────────────────────────────

    private fun msg(
        id: String,
        sender: String,
        createdAt: Long,
        body: String = "body $id",
        status: MessageStatus = MessageStatus.SENT,
    ) = Message(
        id = id,
        conversationId = "c1",
        senderId = sender,
        body = body,
        createdAt = createdAt,
        status = status,
    )

    @Test
    fun `consecutive same-sender messages keep meta only on the group's last`() {
        val base = at(10)
        val groups = mapThread(
            me = "me",
            peerLastReadAt = null,
            messages = listOf(
                msg("1", "me", base),
                msg("2", "me", base + 60_000),
                msg("3", "me", base + 120_000),
            ),
            labels = labels,
        )
        assertEquals(1, groups.size)
        assertEquals("Today", groups[0].label)
        assertFalse(groups[0].messages[0].isGroupLast)
        assertFalse(groups[0].messages[0].isGroupLast)
        assertEquals(StatusGlyph.NONE, groups[0].messages[0].status)
        assertTrue(groups[0].messages[2].isGroupLast)
        assertEquals(StatusGlyph.SENT, groups[0].messages[2].status)
    }

    @Test
    fun `sender change or gap starts a new bubble group`() {
        val base = at(10)
        val groups = mapThread(
            me = "me",
            peerLastReadAt = null,
            messages = listOf(
                msg("1", "me", base),
                msg("2", "peer", base + 60_000),
                msg("3", "me", base + 60 * 60_000), // >30 min after msg2
            ),
            labels = labels,
        )
        val day = groups.single()
        assertTrue(day.messages[0].isGroupLast) // peer reply ended it
        assertTrue(day.messages[1].isGroupLast)
        assertTrue(day.messages[2].isGroupLast)
        assertTrue(day.messages[0].isOutgoing) // me
        assertFalse(day.messages[1].isOutgoing) // peer
        assertTrue(day.messages[2].isOutgoing) // me
    }

    @Test
    fun `messages bucket into day sections with divider labels`() {
        val groups = mapThread(
            me = "me",
            peerLastReadAt = null,
            messages = listOf(
                msg("old", "me", at(10, dayOffset = -1)),
                msg("new", "me", at(10)),
            ),
            labels = labels,
        )
        assertEquals(2, groups.size)
        assertEquals("Yesterday", groups[0].label)
        assertEquals("Today", groups[1].label)
    }

    @Test
    fun `read receipt maps own message to orange READ tick`() {
        val groups = mapThread(
            me = "me",
            peerLastReadAt = at(11),
            messages = listOf(msg("1", "me", at(10), status = MessageStatus.READ)),
            labels = labels,
        )
        assertEquals(StatusGlyph.READ, groups[0].messages[0].status)
    }

    @Test
    fun `emoji-only body renders large`() {
        val groups = mapThread(
            me = "me",
            peerLastReadAt = null,
            messages = listOf(msg("1", "peer", at(10), body = "\u2764\ufe0f \ud83d\ude00")),
            labels = labels,
        )
        assertTrue(groups[0].messages[0].isEmojiLarge)
        val textGroups = mapThread(
            me = "me",
            peerLastReadAt = null,
            messages = listOf(msg("2", "peer", at(10), body = "hello \u2764")),
            labels = labels,
        )
        assertFalse(textGroups[0].messages[0].isEmojiLarge)
    }

    @Test
    fun `inbox row maps peer name initials preview and unread`() {
        val row = Conversation(
            id = "c1",
            peerId = "u2",
            peerName = "Adam",
            peerUsername = "adam.dev",
            preview = "See you",
            lastMessageAt = at(20),
            unreadCount = 3,
        ).toInboxRowUi(labels)
        assertEquals("Adam", row.name)
        assertEquals("A", row.initials)
        assertEquals("See you", row.preview)
        assertEquals(3, row.unreadCount)
        assertEquals(StatusGlyph.NONE, row.previewGlyph)
        assertFalse(row.isVoicePreview)
    }

    @Test
    fun `null rpc preview with a message timestamp maps durationless voice label`() {
        val row = Conversation(
            id = "c-voice",
            peerId = "u2",
            peerName = "Adam",
            peerUsername = "adam.dev",
            preview = null,
            lastMessageAt = at(20),
            unreadCount = 0,
        ).toInboxRowUi(labels)

        assertTrue(row.isVoicePreview)
        assertNull(row.voiceDurationLabel)
    }

    @Test
    fun `empty conversation with null preview is not labeled voice`() {
        val row = Conversation(
            id = "c-empty",
            peerId = "u2",
            peerName = "Adam",
            peerUsername = "adam.dev",
            preview = null,
            lastMessageAt = null,
            unreadCount = 0,
        ).toInboxRowUi(labels)

        assertFalse(row.isVoicePreview)
    }
}
