package com.arc.app.feature.friendmatch.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** ARC-25/27/29/30 — frozen DTO validation, code formatting, error copy, timeouts. */
class FriendMatchUiContractTest {

    @Test
    fun `frozen enum literals stay exact`() {
        assertEquals(
            listOf("SINGLE", "BO3", "BO5"),
            SeriesFormatUi.entries.map { it.wire },
        )
        assertEquals(
            listOf("DREAM_TEAM", "AUTHENTIC_TEAM"),
            TeamTypeUi.entries.map { it.wire },
        )
        assertEquals(
            listOf("EFOOTBALL_ANDROID"),
            PlatformUi.entries.map { it.wire },
        )
        assertEquals(
            listOf("ROOM_FULL", "ROOM_EXPIRED", "PLATFORM_MISMATCH", "BLOCKED",
                "ALREADY_IN_SESSION", "REQUEST_TAKEN", "INVALID_CODE", "NOT_PARTICIPANT",
                "CODE_NOT_SHARED", "INVALID_STATE", "INVALID_GAME", "RATE_LIMITED"),
            FriendMatchErrorCode.entries.map { it.wire },
        )
    }

    @Test
    fun `8-digit code preserves leading zeroes and formats visually`() {
        val raw = "00123456"
        assertTrue(isValidGameCode(raw))
        assertEquals("0012 3456", formatGameCode(raw))
        assertFalse(isValidGameCode("1234567"))
        assertFalse(isValidGameCode("1234 5678"))
        assertFalse(isValidGameCode("1234567a"))
    }

    @Test
    fun `password validation allows null and printable bytes only`() {
        assertTrue(isValidRoomPassword(null))
        assertTrue(isValidRoomPassword("p@ss word"))
        assertFalse(isValidRoomPassword(""))
        assertFalse(isValidRoomPassword("a".repeat(65)))
        assertFalse(isValidRoomPassword("line\nbreak"))
    }

    @Test
    fun `every stable error code has safe user copy and no invented variants`() {
        FriendMatchErrorCode.entries.forEach { code ->
            val copy = FriendMatchRpcError(code, "internal sql detail ${code.wire}", false).toErrorCopy()
            assertTrue("missing title for ${code.wire}", copy.title.isNotBlank())
            assertTrue("missing body for ${code.wire}", copy.body.isNotBlank())
            assertFalse("must not leak SQL: ${copy.body}", copy.body.contains("sql", ignoreCase = true))
            assertFalse("must not leak block side", copy.body.contains("you blocked", ignoreCase = true))
        }
        val blocked = FriendMatchRpcError(FriendMatchErrorCode.BLOCKED, "blocked_by_other", false).toErrorCopy()
        assertFalse(blocked.body.contains("blocked_by_other"))
    }

    @Test
    fun `rate limited copy honors retry after seconds`() {
        val copy = FriendMatchRpcError(FriendMatchErrorCode.RATE_LIMITED, "slow down", true, 25).toErrorCopy()
        assertTrue(copy.body.contains("25 seconds"))
        assertEquals("Retry", copy.retryLabel)
    }

    @Test
    fun `transport failures are distinct from application error codes`() {
        val offline = FriendMatchFailure.Transport(FriendMatchTransportError.Offline)
        assertTrue(offline.toErrorCopy().title.contains("Couldn't reach Arc"))
        val auth = FriendMatchFailure.Transport(FriendMatchTransportError.Auth(401))
        assertTrue(auth.toErrorCopy().title.contains("Sign in"))
    }

    @Test
    fun `generic unavailable copy has no block or membership details`() {
        assertEquals("Match unavailable", GenericUnavailableCopy.title)
        assertFalse(GenericUnavailableCopy.body.contains("block", ignoreCase = true))
        assertFalse(GenericUnavailableCopy.body.contains("session", ignoreCase = true))
    }

    @Test
    fun `rfc3339 deadline parsing is display only and returns null when invalid`() {
        val millis = parseRfc3339UtcMillis("2026-12-19T12:01:30Z")
        assertEquals(1_797_681_690_000L, millis)
        assertEquals("0:30", formatCountdown(30L))
        assertNull(secondsUntilServerDeadline(null, 0L))
        assertNull(secondsUntilServerDeadline("not-a-date", 0L))
    }
}
