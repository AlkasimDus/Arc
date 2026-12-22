package com.arc.app.feature.chat.data

import com.arc.app.feature.chat.domain.MessageStatus
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.realtime.RealtimeChannel
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 5 Step 2 — realtime source units: topic naming, channel-status
 * mapping, and `postgres_changes` INSERT record → domain [Message] parsing.
 */
class RealtimeChatSourceTest {

    @Test
    fun `channel id carries the conversation topic for the realtime prefix`() {
        assertEquals("conversation-c-42", realtimeChannelId("c-42"))
    }

    // ── Step 4 — detection matrix ────────────────────────────────────────────

    @Test
    fun `dead or connecting socket dominates the sync state`() {
        assertEquals(
            ChatSyncState.OFFLINE,
            mapSyncState(Realtime.Status.DISCONNECTED, RealtimeChannel.Status.SUBSCRIBED),
        )
        assertEquals(
            ChatSyncState.OFFLINE,
            mapSyncState(Realtime.Status.DISCONNECTED, RealtimeChannel.Status.UNSUBSCRIBED),
        )
        assertEquals(
            ChatSyncState.CONNECTING,
            mapSyncState(Realtime.Status.CONNECTING, RealtimeChannel.Status.SUBSCRIBED),
        )
    }

    @Test
    fun `connected socket maps via the channel state`() {
        assertEquals(
            ChatSyncState.LIVE,
            mapSyncState(Realtime.Status.CONNECTED, RealtimeChannel.Status.SUBSCRIBED),
        )
        assertEquals(
            ChatSyncState.CONNECTING,
            mapSyncState(Realtime.Status.CONNECTED, RealtimeChannel.Status.UNSUBSCRIBED),
        )
        assertEquals(
            ChatSyncState.CONNECTING,
            mapSyncState(Realtime.Status.CONNECTED, RealtimeChannel.Status.SUBSCRIBING),
        )
        assertEquals(
            ChatSyncState.CONNECTING,
            mapSyncState(Realtime.Status.CONNECTED, RealtimeChannel.Status.UNSUBSCRIBING),
        )
    }

    // ── Step 4 — recovery decisions ──────────────────────────────────────────

    @Test
    fun `reconnect action matrix covers socket and channel failures`() {
        assertEquals(
            ReconnectAction.CONNECT,
            nextReconnectAction(Realtime.Status.DISCONNECTED, RealtimeChannel.Status.SUBSCRIBED),
        )
        assertEquals(
            ReconnectAction.NONE,
            nextReconnectAction(Realtime.Status.CONNECTING, RealtimeChannel.Status.UNSUBSCRIBED),
        )
        assertEquals(
            ReconnectAction.RESUBSCRIBE,
            nextReconnectAction(Realtime.Status.CONNECTED, RealtimeChannel.Status.UNSUBSCRIBED),
        )
        assertEquals(
            ReconnectAction.NONE,
            nextReconnectAction(Realtime.Status.CONNECTED, RealtimeChannel.Status.SUBSCRIBED),
        )
        assertEquals(
            ReconnectAction.NONE,
            nextReconnectAction(Realtime.Status.CONNECTED, RealtimeChannel.Status.SUBSCRIBING),
        )
        assertEquals(
            ReconnectAction.NONE,
            nextReconnectAction(Realtime.Status.CONNECTED, RealtimeChannel.Status.UNSUBSCRIBING),
        )
    }

    @Test
    fun `kick cadence is capped then cooled down`() {
        // First ticks: kick every poll (fast recovery window).
        (0..RECONNECT_ATTEMPT_CAP).forEach { assertTrue("kick at $it", shouldReconnectKick(it)) }
        // Cooldown: only once per RECONNECT_COOLDOWN_POLLS ticks, forever.
        (RECONNECT_ATTEMPT_CAP + 1 until RECONNECT_ATTEMPT_CAP + RECONNECT_COOLDOWN_POLLS)
            .forEach { assertFalse("no kick at $it", shouldReconnectKick(it)) }
        assertTrue(
            shouldReconnectKick(RECONNECT_ATTEMPT_CAP + RECONNECT_COOLDOWN_POLLS),
        )
        assertTrue(shouldReconnectKick(RECONNECT_ATTEMPT_CAP + 10 * RECONNECT_COOLDOWN_POLLS))
    }

    @Test
    fun `insert record maps to a sent domain message`() {
        val record = buildJsonObject {
            put("id", "11111111-1111-4111-8111-111111111111")
            put("conversation_id", "c-42")
            put("sender_id", "peer-1")
            put("body", "hello from the wire")
            put("created_at", "2026-12-18T00:40:17.288219+00:00")
        }

        val message = insertToMessage(record)!!

        assertEquals("11111111-1111-4111-8111-111111111111", message.id)
        assertEquals("c-42", message.conversationId)
        assertEquals("peer-1", message.senderId)
        assertEquals("hello from the wire", message.body)
        assertNull(message.audio)
        assertEquals(MessageStatus.SENT, message.status)
        // Full consumption of the sub-second timestamp (parseIso8601 contract).
        val expected = parseIso8601("2026-12-18T00:40:17.288+00:00")!!
        assertEquals(expected, message.createdAt)
    }

    @Test
    fun `null body voice insert maps audio metadata`() {
        val conversationId = "11111111-1111-4111-8111-111111111111"
        val messageId = "22222222-2222-4222-8222-222222222222"
        val audioKey = "$conversationId/$messageId.m4a"
        val record = buildJsonObject {
            put("id", messageId)
            put("conversation_id", conversationId)
            put("sender_id", "peer-1")
            put("body", JsonNull)
            put("audio_url", audioKey)
            put("audio_duration_ms", 2_400)
            put("audio_peaks", buildJsonArray {
                add(kotlinx.serialization.json.JsonPrimitive(0))
                add(kotlinx.serialization.json.JsonPrimitive(300))
                add(kotlinx.serialization.json.JsonPrimitive(900))
            })
            put("created_at", "2026-12-18T00:40:17.288219+00:00")
        }

        val message = insertToMessage(record)!!
        assertNull(message.body)
        assertEquals(audioKey, message.audio?.url)
        assertEquals(2_400, message.audio?.durationMs)
        assertEquals(listOf(0, 300, 900), message.audio?.peaks)
        assertEquals(MessageStatus.SENT, message.status)
    }

    @Test
    fun `insert rejects null body without audio and mixed text audio payload`() {
        val nullBody = buildJsonObject {
            put("id", "bad-null")
            put("conversation_id", "c-42")
            put("sender_id", "peer-1")
            put("body", JsonNull)
            put("created_at", "2026-12-18T00:40:17.288219+00:00")
        }
        val mixedId = "33333333-3333-4333-8333-333333333333"
        val mixedConversationId = "44444444-4444-4444-8444-444444444444"
        val mixed = buildJsonObject {
            put("id", mixedId)
            put("conversation_id", mixedConversationId)
            put("sender_id", "peer-1")
            put("body", "text")
            put("audio_url", "$mixedConversationId/$mixedId.m4a")
            put("audio_duration_ms", 2_000)
            put("audio_peaks", buildJsonArray {
                add(kotlinx.serialization.json.JsonPrimitive(20))
            })
            put("created_at", "2026-12-18T00:40:17.288219+00:00")
        }
        assertNull(insertToMessage(nullBody))
        assertNull(insertToMessage(mixed))
    }

    @Test
    fun `incomplete voice metadata is skipped`() {
        val conversationId = "55555555-5555-4555-8555-555555555555"
        val messageId = "66666666-6666-4666-8666-666666666666"
        val record = buildJsonObject {
            put("id", messageId)
            put("conversation_id", conversationId)
            put("sender_id", "peer-1")
            put("body", JsonNull)
            put("audio_url", "$conversationId/$messageId.m4a")
            put("created_at", "2026-12-18T00:40:17.288219+00:00")
        }
        assertNull(insertToMessage(record))
    }

    @Test
    fun `incomplete insert records are skipped instead of crashing the stream`() {
        assertNull(insertToMessage(JsonObject(emptyMap())))
        assertNull(
            insertToMessage(
                buildJsonObject {
                    put("id", "x")
                    put("conversation_id", "c")
                    put("sender_id", "s")
                    put("body", "b")
                    // created_at missing → unparseable
                },
            ),
        )
        assertNull(
            insertToMessage(
                buildJsonObject {
                    put("id", "x")
                    put("conversation_id", "c")
                    put("sender_id", "s")
                    put("created_at", "2026-12-18T00:40:17.288219+00:00")
                },
            ),
        )
    }
}
