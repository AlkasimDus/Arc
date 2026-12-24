package com.arc.app.feature.friendmatch.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

/** ARC-21: generic push copy, deep links, suppression, and secret-key guards. */
class FriendMatchPushCopyTest {

    private val session = UUID.fromString("33333333-3333-4333-8333-333333333333")
    private val other = UUID.fromString("22222222-2222-4222-8222-222222222222")

    @Test
    fun `every notification type has generic copy`() {
        val expected = mapOf(
            FriendMatchNotificationType.MATCH_REQUEST to "You have a new match request.",
            FriendMatchNotificationType.REQUEST_ACCEPTED to "Your match request was accepted.",
            FriendMatchNotificationType.ROOM_JOINED to "A player joined your room.",
            FriendMatchNotificationType.READY_REMINDER to "Your match is waiting. Open the lobby when ready.",
            FriendMatchNotificationType.IN_GAME_REMINDER to "Your match is still waiting. Open the lobby when ready.",
            FriendMatchNotificationType.RESULT_NEEDS_CONFIRMATION to "A match result needs your confirmation.",
            FriendMatchNotificationType.RESULT_DISPUTED to "A match result was disputed.",
            FriendMatchNotificationType.NEXT_GAME_READY to "The next game is ready.",
            FriendMatchNotificationType.SERIES_COMPLETE to "Your series has finished.",
            FriendMatchNotificationType.FRIEND_REQUEST to "You have a new friend request.",
            FriendMatchNotificationType.FRIEND_ACCEPTED to "Your friend request was accepted.",
        )
        assertEquals(
            FriendMatchNotificationType.entries.toSet(),
            expected.keys,
        )
        for ((type, body) in expected) {
            val copy = friendMatchGenericCopy(type)
            assertEquals("Friend Match", copy.title)
            assertEquals(body, copy.body)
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
        assertEquals(
            "arc://friend-match/requests/$session",
            friendMatchDeepLink(FriendMatchPushEntityType.REQUEST, session),
        )
        assertEquals(
            "arc://friend-match/sessions/$session",
            friendMatchDeepLink(FriendMatchPushEntityType.SESSION, session),
        )
    }

    @Test
    fun `foreground suppression only fires on the same entity`() {
        assertTrue(shouldSuppressForForeground(session, session))
        assertFalse(shouldSuppressForForeground(session, other))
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
        assertThrows(IllegalArgumentException::class.java) {
            assertNoSecretKeys(listOf("room_password"))
        }
        // Routing keys pass the guard.
        assertNoSecretKeys(listOf("type", "entity_type", "entity_id", "deep_link", "dedupe_key"))
    }
}
