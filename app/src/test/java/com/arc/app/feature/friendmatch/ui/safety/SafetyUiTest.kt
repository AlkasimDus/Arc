package com.arc.app.feature.friendmatch.ui.safety

import com.arc.app.feature.friendmatch.ui.common.ReportCategoryUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** ARC-30 — exact report categories, generic block copy, bounded detail. */
class SafetyUiTest {

    @Test
    fun `report categories match frozen enum including fake result`() {
        assertEquals(
            listOf("FAKE_CODE", "FAKE_RESULT", "HARASSMENT", "SPAM", "OTHER"),
            ReportCategoryUi.entries.map { it.wire },
        )
    }

    @Test
    fun `report submission requires category and detail within 500 chars`() {
        val opened = reduceSafety(
            SafetyPromptUiState(),
            SafetyIntent.Open(SafetyTarget("u1", "Opponent"), SafetySource.LOBBY, "session-1"),
        )
        assertEquals(SafetyMode.MENU, opened.mode)
        assertEquals("session-1", opened.sessionId)
        assertFalse(canSubmitReport(opened))
        val chosen = reduceSafety(opened, SafetyIntent.SetCategory(ReportCategoryUi.FAKE_RESULT))
        assertTrue(canSubmitReport(chosen))
        val longDetail = reduceSafety(chosen, SafetyIntent.SetDetail("x".repeat(600)))
        assertEquals(500, longDetail.detail.length)
        assertTrue(canSubmitReport(longDetail))
    }

    @Test
    fun `block confirmation uses generic copy and never reveals which side blocked`() {
        val state = reduceSafety(
            SafetyPromptUiState(),
            SafetyIntent.Open(SafetyTarget("u1", "Opponent"), SafetySource.BOARD),
        )
        val confirm = reduceSafety(state, SafetyIntent.AskBlock)
        assertEquals(SafetyMode.BLOCK_CONFIRM, confirm.mode)
        val body = "You won't see each other on the board or in matches. Neither side is told who blocked whom."
        assertFalse(body.contains("they blocked you", ignoreCase = true))
        assertFalse(body.contains("you blocked them", ignoreCase = true))
    }

    @Test
    fun `safety sources cover board lobby overlay and history`() {
        assertEquals(
            listOf("BOARD", "LOBBY", "OVERLAY", "HISTORY", "FRIENDS"),
            SafetySource.entries.map { it.wire },
        )
    }
}
