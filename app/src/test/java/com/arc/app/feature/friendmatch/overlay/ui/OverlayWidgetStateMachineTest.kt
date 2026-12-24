package com.arc.app.feature.friendmatch.overlay.ui

import com.arc.app.R
import com.arc.app.feature.friendmatch.overlay.onboarding.OverlayRemoteConfigSnapshot
import com.arc.app.feature.friendmatch.ui.common.OverlayPanelUi
import com.arc.app.feature.friendmatch.ui.common.OverlaySurfaceUi
import com.arc.app.feature.friendmatch.ui.common.ParticipantRoleUi
import com.arc.app.feature.friendmatch.ui.common.PrivateGameCodeUi
import com.arc.app.feature.friendmatch.ui.common.SessionStatusUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** ARC-32, ARC-45 — contract §8 state machine, the state matrix of ui.md §6, memory-only secrets. */
class OverlayWidgetStateMachineTest {

    private val config = OverlayRemoteConfigSnapshot(overlayEnabled = true, killSwitch = false)
    private val active = OverlayUiState(
        session_id = "session-1",
        server_status = SessionStatusUi.CODE_EXCHANGE,
        role = ParticipantRoleUi.JOINER,
        match = OverlayMatchUi(opponentName = "Bello", gameNo = 1, maxGames = 3),
    )
    private val panel = active.copy(surface = OverlaySurfaceUi.PANEL, panel = OverlayPanelUi.CODE_CARD)
    private val secrets = OverlaySecretMemory(
        code = PrivateGameCodeUi(sessionId = "session-1", gameNo = 1, code = "01234567"),
        revealed_at_millis = 10_000L,
        host_code_entry = "7654",
        host_password_entry = "hunter2",
    )
    private val sent = mutableListOf<OverlayAction>()

    private fun OverlayUiState.after(
        action: OverlayAction,
        memory: OverlaySecretMemory = secrets,
        now: Long = 1_000L,
        config: OverlayRemoteConfigSnapshot = this@OverlayWidgetStateMachineTest.config,
        permission: Boolean = true,
        session: Boolean = true,
    ) = reduceOverlay(this, memory, action, config, permission, session, now) { sent += it }

    private fun OverlayUiState.edited(edit: OverlayEdit, memory: OverlaySecretMemory = OverlaySecretMemory()) =
        reduceOverlayEdit(this, memory, edit, nowMillis = 1_000L)

    @Test
    fun `all 17 contracted actions are represented`() {
        assertEquals(
            listOf(
                "REQUEST_PERMISSION", "START_SERVICE", "STOP_SERVICE", "EXPAND", "COLLAPSE",
                "HIDE_IN_ARC", "REVEAL_CODE", "COPY_CODE", "SET_CODE", "MARK_IN_ROOM",
                "START_GAME", "SUBMIT_RESULT", "CONFIRM_RESULT", "DISPUTE_RESULT",
                "NEXT_GAME", "END_SESSION", "RETRY",
            ),
            OverlayAction.entries.map { it.name },
        )
    }

    @Test
    fun `it does not start without config, permission and an active session`() {
        val start = OverlayAction.START_SERVICE
        assertEquals(OverlaySurfaceUi.BUBBLE, active.after(start).first.surface)
        val killed = config.copy(killSwitch = true)
        for (refused in listOf(
            active.after(start, permission = false),
            active.after(start, config = killed),
            active.after(start, session = false),
            active.copy(session_id = null).after(start),
        )) {
            assertEquals(OverlaySurfaceUi.HIDDEN, refused.first.surface)
            assertEquals(OverlaySecretMemory(), refused.second)
        }
    }

    @Test
    fun `the panel follows status, role and what this overlay has done`() {
        fun panelFor(status: SessionStatusUi?, role: ParticipantRoleUi, local: OverlayLocalUi = OverlayLocalUi()) =
            panelFor(OverlayUiState(server_status = status, role = role, local = local))
        val host = ParticipantRoleUi.HOST
        val joiner = ParticipantRoleUi.JOINER

        assertNull(panelFor(null, host))
        assertEquals(OverlayPanelUi.CODE_ENTRY, panelFor(SessionStatusUi.CODE_EXCHANGE, host))
        assertEquals(
            OverlayPanelUi.IN_ROOM,
            panelFor(SessionStatusUi.CODE_EXCHANGE, host, OverlayLocalUi(isCodeShared = true)),
        )
        assertEquals(OverlayPanelUi.CODE_CARD, panelFor(SessionStatusUi.CODE_EXCHANGE, joiner))
        assertEquals(
            OverlayPanelUi.IN_ROOM,
            panelFor(SessionStatusUi.CODE_EXCHANGE, joiner, OverlayLocalUi(isInRoom = true)),
        )
        assertEquals(
            OverlayPanelUi.RESULT_ENTRY,
            panelFor(SessionStatusUi.IN_GAME, joiner, OverlayLocalUi(isResultEntryOpen = true)),
        )
        for (role in ParticipantRoleUi.entries) {
            assertEquals(OverlayPanelUi.WAITING, panelFor(SessionStatusUi.READY_CHECK, role))
            assertEquals(OverlayPanelUi.PLAYING, panelFor(SessionStatusUi.IN_GAME, role))
            assertEquals(OverlayPanelUi.RESULT_PENDING, panelFor(SessionStatusUi.RESULT_PENDING, role))
            assertEquals(OverlayPanelUi.DISPUTED, panelFor(SessionStatusUi.DISPUTED, role))
            assertEquals(OverlayPanelUi.NEXT_GAME, panelFor(SessionStatusUi.NEXT_GAME_READY, role))
            assertEquals(OverlayPanelUi.COMPLETE, panelFor(SessionStatusUi.COMPLETED, role))
            assertEquals(OverlayPanelUi.ERROR, panelFor(SessionStatusUi.CANCELED, role))
            assertEquals(OverlayPanelUi.ERROR, panelFor(SessionStatusUi.EXPIRED, role))
        }
    }

    @Test
    fun `the bubble says with a glyph, a color and words what comes next`() {
        val host = active.copy(role = ParticipantRoleUi.HOST)
        fun OverlayUiState.at(status: SessionStatusUi) = copy(server_status = status)
        fun OverlayUiState.with(local: OverlayLocalUi) = copy(local = local)
        fun OverlayUiState.playing(change: OverlayMatchUi.() -> OverlayMatchUi) = copy(match = match.change())

        val expected = listOf(
            host to Triple(OverlayGlyph.EDIT, OverlayTone.YELLOW, R.string.fm_overlay_status_enter_code),
            host.with(OverlayLocalUi(isCodeShared = true)) to
                Triple(OverlayGlyph.KEY, OverlayTone.ORANGE, R.string.fm_overlay_code_shared),
            active to Triple(OverlayGlyph.KEY, OverlayTone.ORANGE, R.string.fm_overlay_status_get_code),
            active.with(OverlayLocalUi(notice = OverlayNotice.CODE_NOT_SHARED)) to
                Triple(OverlayGlyph.CLOCK, OverlayTone.NEUTRAL, R.string.fm_overlay_waiting_code),
            active.with(OverlayLocalUi(isInRoom = true)) to
                Triple(OverlayGlyph.CLOCK, OverlayTone.NEUTRAL, R.string.fm_overlay_waiting_start),
            active.at(SessionStatusUi.READY_CHECK) to
                Triple(OverlayGlyph.PLAY, OverlayTone.ORANGE, R.string.fm_overlay_status_your_turn),
            active.at(SessionStatusUi.READY_CHECK).playing { copy(isReady = true) } to
                Triple(OverlayGlyph.CLOCK, OverlayTone.NEUTRAL, R.string.fm_overlay_waiting_for),
            active.at(SessionStatusUi.IN_GAME) to
                Triple(OverlayGlyph.BALL, OverlayTone.CYAN, R.string.fm_overlay_status_live),
            active.at(SessionStatusUi.RESULT_PENDING) to
                Triple(OverlayGlyph.FLAG, OverlayTone.YELLOW, R.string.fm_overlay_status_confirm),
            active.at(SessionStatusUi.RESULT_PENDING).playing { copy(isOwnReport = true) } to
                Triple(OverlayGlyph.CLOCK, OverlayTone.YELLOW, R.string.fm_overlay_waiting_confirm),
            active.at(SessionStatusUi.DISPUTED) to
                Triple(OverlayGlyph.FLAG, OverlayTone.RED, R.string.fm_overlay_disputed_title),
            active.at(SessionStatusUi.NEXT_GAME_READY) to
                Triple(OverlayGlyph.FLAG, OverlayTone.VIOLET, R.string.fm_overlay_status_between),
            active.at(SessionStatusUi.COMPLETED) to
                Triple(OverlayGlyph.TROPHY, OverlayTone.ORANGE, R.string.fm_overlay_status_complete),
            active.at(SessionStatusUi.CANCELED) to
                Triple(OverlayGlyph.CLOSE, OverlayTone.NEUTRAL, R.string.fm_overlay_closed_title),
            active.at(SessionStatusUi.EXPIRED) to
                Triple(OverlayGlyph.CLOSE, OverlayTone.NEUTRAL, R.string.fm_overlay_expired_title),
            active.with(OverlayLocalUi(isReconnecting = true)) to
                Triple(OverlayGlyph.CLOCK, OverlayTone.NEUTRAL, R.string.fm_overlay_reconnecting),
            // A result that is in stays on screen, connection or not.
            active.at(SessionStatusUi.COMPLETED).with(OverlayLocalUi(isReconnecting = true)) to
                Triple(OverlayGlyph.TROPHY, OverlayTone.ORANGE, R.string.fm_overlay_status_complete),
        )
        expected.forEach { (state, look) ->
            assertEquals(look, overlayLook(state).let { Triple(it.glyph, it.tone, it.label) })
        }
        SessionStatusUi.entries.forEach { status ->
            val look = overlayLook(active.at(status))
            assertEquals("$status", status == SessionStatusUi.IN_GAME, look.isLive)
            assertEquals("$status", status == SessionStatusUi.RESULT_PENDING, look.showsCountdown)
        }
    }

    @Test
    fun `leaving the panel in any way drops every secret`() {
        for (action in listOf(OverlayAction.COLLAPSE, OverlayAction.HIDE_IN_ARC, OverlayAction.STOP_SERVICE)) {
            val (state, memory) = panel.copy(is_code_revealed = true).after(action)
            assertEquals("$action", OverlaySecretMemory(), memory)
            assertFalse("$action", state.is_code_revealed)
            assertNull("$action", state.panel)
            val surface = if (action == OverlayAction.COLLAPSE) OverlaySurfaceUi.BUBBLE else OverlaySurfaceUi.HIDDEN
            assertEquals("$action", surface, state.surface)
        }
        assertEquals("nothing of this ends the match", emptyList<OverlayAction>(), sent)
    }

    @Test
    fun `folding closes what was open but keeps waiting for the host's code`() {
        val open = OverlayLocalUi(isMenuOpen = true, isResultEntryOpen = true, disputeConfirmation = true)
        val (bubble, _) = panel
            .copy(end_session_confirmation = true, local = open.copy(notice = OverlayNotice.CODE_NOT_SHARED))
            .after(OverlayAction.COLLAPSE)
        assertFalse(bubble.end_session_confirmation)
        assertEquals(OverlayLocalUi(notice = OverlayNotice.CODE_NOT_SHARED), bubble.local)

        val (forgotten, _) = panel.copy(local = open.copy(notice = OverlayNotice.FAILED)).after(OverlayAction.COLLAPSE)
        assertNull(forgotten.local.notice)
    }

    @Test
    fun `asking for the code does not show it yet`() {
        val (state, _) = panel.after(OverlayAction.REVEAL_CODE, memory = OverlaySecretMemory())
        assertEquals(listOf(OverlayAction.REVEAL_CODE), sent)
        assertFalse(state.is_code_revealed)
    }

    @Test
    fun `a revealed code counts down and is gone after exactly 30 seconds`() {
        val revealed = panel.copy(is_code_revealed = true)
        assertTrue(isRevealVisible(revealed, secrets, 10_000L))
        assertTrue(isRevealVisible(revealed, secrets, 39_999L))
        assertFalse(isRevealVisible(revealed, secrets, 40_000L))
        assertEquals(listOf(30, 30, 29, 1, 0, 0), listOf(10_000L, 10_001L, 11_000L, 39_999L, 40_000L, 99_000L).map {
            revealSecondsLeft(secrets.revealed_at_millis, it)
        })

        assertFalse("folded", isRevealVisible(revealed.copy(surface = OverlaySurfaceUi.BUBBLE), secrets, 10_000L))
        assertFalse("not revealed", isRevealVisible(panel, secrets, 10_000L))
        assertFalse("no code", isRevealVisible(revealed, OverlaySecretMemory(), 10_000L))
    }

    @Test
    fun `the host's own digits turn into dots after 30 idle seconds`() {
        val host = panel.copy(role = ParticipantRoleUi.HOST, last_interaction_millis = 5_000L)
        assertTrue(isHostEntryVisible(host, 34_999L))
        assertFalse(isHostEntryVisible(host, 35_000L))
    }

    @Test
    fun `ending and disputing need a second tap`() {
        val (asked, kept) = panel.after(OverlayAction.END_SESSION)
        assertTrue(asked.end_session_confirmation)
        assertEquals(OverlaySurfaceUi.PANEL, asked.surface)
        assertEquals(secrets, kept)
        assertEquals(emptyList<OverlayAction>(), sent)
        val (ended, memory) = asked.after(OverlayAction.END_SESSION)
        assertEquals(OverlaySurfaceUi.HIDDEN, ended.surface)
        assertEquals(OverlaySecretMemory(), memory)
        assertEquals(listOf(OverlayAction.END_SESSION), sent)

        sent.clear()
        val (confirm, _) = panel.after(OverlayAction.DISPUTE_RESULT)
        assertTrue(confirm.local.disputeConfirmation)
        assertEquals(emptyList<OverlayAction>(), sent)
        confirm.after(OverlayAction.DISPUTE_RESULT)
        assertEquals(listOf(OverlayAction.DISPUTE_RESULT), sent)

        val (kept2, _) = asked.edited(OverlayEdit.CancelConfirmation)
        assertFalse(kept2.end_session_confirmation)
    }

    @Test
    fun `an idle panel folds after 15 seconds and never ends anything`() {
        val idle = panel.copy(last_interaction_millis = 1_000L)
        assertEquals(OverlaySurfaceUi.PANEL, autoCollapse(idle, 15_999L).surface)
        assertEquals(OverlaySurfaceUi.BUBBLE, autoCollapse(idle, 16_000L).surface)
        val bubble = idle.copy(surface = OverlaySurfaceUi.BUBBLE)
        assertEquals(bubble, autoCollapse(bubble, 99_000L))
    }

    @Test
    fun `the code field takes eight ASCII digits and keeps leading zeros`() {
        fun typed(text: String) = panel.edited(OverlayEdit.HostCode(text)).second.host_code_entry
        assertEquals("00420", typed("00420"))
        assertEquals("00001234", typed("0000 1234 99"))
        assertEquals("12", typed("1a٣2"))

        val (pasted, memory) = panel.edited(OverlayEdit.PastedCode("Room 0000-1234"))
        assertEquals("00001234", memory.host_code_entry)
        assertNull(pasted.local.notice)
    }

    @Test
    fun `a paste that is not one code changes nothing but says so`() {
        for (clip in listOf("", "1234", "0000 1234, 5678", "hello")) {
            val (state, memory) = panel.edited(OverlayEdit.PastedCode(clip), secrets)
            assertEquals(clip, OverlayNotice.INVALID_CODE, state.local.notice)
            assertEquals(clip, secrets, memory)
        }
    }

    @Test
    fun `the password field takes what the server takes`() {
        fun typed(text: String) = panel.edited(OverlayEdit.HostPassword(text), secrets).second.host_password_entry
        assertEquals("pass", typed("pass"))
        assertEquals("", typed(""))
        assertEquals("hunter2", typed("x".repeat(65)))
        assertEquals("hunter2", typed("a\nb"))
    }

    @Test
    fun `secrets never print themselves`() {
        val texts = listOf(
            secrets,
            OverlayEdit.HostCode("7654"),
            OverlayEdit.PastedCode("01234567"),
            OverlayEdit.HostPassword("hunter2"),
        ).map { it.toString() }
        for (secret in listOf("01234567", "7654", "hunter2")) {
            texts.forEach { assertFalse(it, secret in it.substringBefore('@')) }
        }
    }

    @Test
    fun `scores stay between 0 and 99`() {
        fun drafted(own: Int, opponent: Int) =
            panel.edited(OverlayEdit.Draft(OverlayScore(own, opponent))).first.local.draft
        assertEquals(OverlayScore(0, 99), drafted(-1, 100))
        assertEquals(OverlayScore(3, 2), drafted(3, 2))
    }

    @Test
    fun `quick pick and steppers always agree`() {
        val start = OverlayScore(0, 0)
        assertEquals(OverlayScore(1, 0), start.withOutcome(OverlayOutcome.WIN))
        assertEquals(OverlayScore(0, 1), start.withOutcome(OverlayOutcome.LOSS))
        assertEquals("a matching pick changes nothing", OverlayScore(5, 2), OverlayScore(5, 2).withOutcome(OverlayOutcome.WIN))
        assertEquals(OverlayScore(3, 3), OverlayScore(3, 1).withOutcome(OverlayOutcome.DRAW))
        for (own in listOf(0, 1, 7, 99)) {
            for (opponent in listOf(0, 1, 7, 99)) {
                for (outcome in OverlayOutcome.entries) {
                    val picked = OverlayScore(own, opponent).withOutcome(outcome)
                    assertEquals("$own–$opponent $outcome", outcome, picked.outcome)
                    assertTrue("$picked", picked.own in 0..MAX_SCORE && picked.opponent in 0..MAX_SCORE)
                }
            }
        }
    }

    @Test
    fun `previews use nothing but zeros as a code`() {
        OverlaySample.entries.forEach { sample ->
            val memory = sample.secrets
            val digits = listOfNotNull(memory.code?.code, memory.code?.password, memory.host_code_entry)
            assertTrue("$sample", digits.joinToString("").all { it == '0' } && memory.host_password_entry.isEmpty())
        }
    }
}
