package com.arc.app.feature.friendmatch.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.util.UUID

/** ARC-21: privacy-safe push payloads, dedupe, and foreground suppression. */
class FriendMatchPushTest {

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
        assertEquals("arc://friend-match/sessions/$session", payload.deepLink)
        assertEquals("Friend Match", payload.title)
        assertEquals("Your match is still waiting. Open the lobby when ready.", payload.body)
        val serialized = payload.toString().lowercase()
        assertFalse(serialized.contains("password"))
        assertFalse(serialized.contains("room_code"))
        assertFalse(serialized.contains("01234567"))
    }

    @Test
    fun `every notification type has generic copy`() {
        for (type in FriendMatchNotificationType.entries) {
            val copy = friendMatchGenericCopy(type)
            assertEquals("Friend Match", copy.title)
            assertFalse(copy.body.lowercase().contains("password"))
        }
    }

    @Test
    fun `deep links use bare uuid segments`() {
        assertEquals(
            "arc://friend-match/listings/$session",
            friendMatchDeepLink(FriendMatchPushEntityType.LISTING, session),
        )
        assertEquals(
            "arc://friend-match/friends/$session",
            friendMatchDeepLink(FriendMatchPushEntityType.FRIEND_REQUEST, session),
        )
    }

    @Test
    fun `foreground suppression only fires on the same entity`() {
        assertTrue(shouldSuppressForForeground(session, session))
        assertFalse(shouldSuppressForForeground(session, recipient))
        assertFalse(shouldSuppressForForeground(session, null))
    }

    @Test
    fun `secret keys are rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            assertNoSecretKeys(listOf("type", "room_code"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            assertNoSecretKeys(listOf("push_token"))
        }
    }
}
