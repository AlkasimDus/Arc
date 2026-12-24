package com.arc.app.feature.friendmatch.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** ARC-47 / ARC-48 — server join codes keep the exact, privacy-safe ui.md §7 copy. */
class FriendMatchJoinErrorCopyTest {
    @Test
    fun `join errors map to their exact user facing copy and actions`() {
        val cases = mapOf(
            FriendMatchErrorCode.ROOM_FULL to "Someone just took the last slot. Check other open rooms.",
            FriendMatchErrorCode.ROOM_EXPIRED to "This room closed. The host may have started or left.",
            FriendMatchErrorCode.PLATFORM_MISMATCH to
                "Friend Match only works on the same platform. This room is Mobile only.",
            FriendMatchErrorCode.BLOCKED to "This room isn't available.",
            FriendMatchErrorCode.ALREADY_IN_SESSION to "You're already in a lobby. Leave it to join another.",
        )

        cases.forEach { (code, expectedBody) ->
            val copy = FriendMatchRpcError(code, "server supplied text is not shown", retryable = false).toErrorCopy()
            assertEquals("Wrong body for ${code.wire}", expectedBody, copy.body)
        }

        val full = FriendMatchRpcError(FriendMatchErrorCode.ROOM_FULL, "full", false).toErrorCopy()
        assertEquals("Refresh rooms", full.retryLabel)
        assertTrue(full.refreshBoard)

        val expired = FriendMatchRpcError(FriendMatchErrorCode.ROOM_EXPIRED, "expired", false).toErrorCopy()
        assertEquals("Back to rooms", expired.retryLabel)
        assertTrue(expired.refreshBoard)

        val platform = FriendMatchRpcError(FriendMatchErrorCode.PLATFORM_MISMATCH, "platform", false).toErrorCopy()
        assertEquals("Show compatible rooms", platform.retryLabel)
        assertTrue(platform.refreshBoard)

        val blocked = FriendMatchRpcError(FriendMatchErrorCode.BLOCKED, "blocked", false).toErrorCopy()
        assertNull(blocked.retryLabel)
        assertFalse(blocked.body.contains("blocked", ignoreCase = true))

        val alreadyInSession = FriendMatchRpcError(
            FriendMatchErrorCode.ALREADY_IN_SESSION,
            "already in session",
            retryable = false,
        ).toErrorCopy()
        assertEquals("You're already in a lobby", alreadyInSession.title)
        assertNull(alreadyInSession.retryLabel) // UI provides Go to lobby / Stay in a dialog.
    }
}
