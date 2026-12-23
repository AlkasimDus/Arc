package com.arc.app.feature.friendmatch.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.util.UUID

/** ARC-21: privacy-safe push payload construction and dedupe keys. */
class FriendMatchPushPayloadTest {

    private val recipient = UUID.fromString("22222222-2222-4222-8222-222222222222")
    private val session = UUID.fromString("33333333-3333-4333-8333-333333333333")
    private val notification = UUID.fromString("44444444-4444-4444-8444-444444444444")

    @Test
    fun `dedupe key matches the SQL and JS derivations`() {
        val key60 = friendMatchDedupeKey(
            recipient, FriendMatchNotificationType.IN_GAME_REMINDER,
            FriendMatchPushEntityType.SESSION, session, "host_code_reminder_60s",
        )
        val key5m = friendMatchDedupeKey(
            recipient, FriendMatchNotificationType.IN_GAME_REMINDER,
            FriendMatchPushEntityType.SESSION, session, "host_code_reminder_5m",
        )
        assertEquals(UUID.fromString("460a8eb5-1f4e-4305-8e49-59f56e8cfb04"), key60)
        assertEquals(UUID.fromString("14dc1770-f91a-4bb4-82a9-cdc396b90b42"), key5m)
        assertNotEquals(key60, key5m)
    }

    @Test
    fun `payload is secret free and carries only routing plus generic copy`() {
        val payload = FriendMatchPushPayload.build(
            notificationId = notification,
            recipientId = recipient,
            type = FriendMatchNotificationType.IN_GAME_REMINDER,
            entityType = FriendMatchPushEntityType.SESSION,
            entityId = session,
            stateTransition = "host_code_reminder_60s",
        )
        assertEquals(notification, payload.notificationId)
        assertEquals(UUID.fromString("460a8eb5-1f4e-4305-8e49-59f56e8cfb04"), payload.dedupeKey)
        assertEquals(FriendMatchNotificationType.IN_GAME_REMINDER, payload.type)
        assertEquals(FriendMatchPushEntityType.SESSION, payload.entityType)
        assertEquals(session, payload.entityId)
        assertEquals("arc://friend-match/sessions/$session", payload.deepLink)
        assertEquals("Friend Match", payload.title)
        assertEquals("Your match is still waiting. Open the lobby when ready.", payload.body)
        for (field in listOf(
            payload.title, payload.body, payload.deepLink,
            payload.notificationId.toString(), payload.dedupeKey.toString(),
            payload.entityId.toString(), payload.type.name, payload.entityType.name,
        )) {
            assertFalse(field.lowercase().contains("password"))
            assertFalse(field.lowercase().contains("room_code"))
        }
    }
}
