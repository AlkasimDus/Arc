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

}
