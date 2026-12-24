package com.arc.app.feature.friendmatch.overlay.ui

import com.arc.app.feature.friendmatch.data.session.HOST_ID
import com.arc.app.feature.friendmatch.data.session.JOINER_ID
import com.arc.app.feature.friendmatch.data.session.RepositoryHarness
import com.arc.app.feature.friendmatch.data.session.SESSION_ID
import com.arc.app.feature.friendmatch.data.session.session
import com.arc.app.feature.friendmatch.domain.session.FriendMatchErrorCode
import com.arc.app.feature.friendmatch.domain.session.GameAttempt
import com.arc.app.feature.friendmatch.domain.session.GameAttemptStatus
import com.arc.app.feature.friendmatch.domain.session.MatchSession
import com.arc.app.feature.friendmatch.domain.session.SessionAction
import com.arc.app.feature.friendmatch.domain.session.SessionFailure
import com.arc.app.feature.friendmatch.domain.session.SessionResult
import com.arc.app.feature.friendmatch.domain.session.SessionSnapshot
import com.arc.app.feature.friendmatch.domain.session.SessionStatus
import com.arc.app.feature.friendmatch.service.GameLaunchResult
import com.arc.app.feature.friendmatch.service.OverlayControls
import com.arc.app.feature.friendmatch.ui.common.OverlayPanelUi
import com.arc.app.feature.friendmatch.ui.common.OverlaySurfaceUi
import com.arc.app.feature.friendmatch.ui.common.ParticipantRoleUi
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** ARC-45 — taps, server answers and secrets of one overlay window, against the real repository. */
@OptIn(ExperimentalCoroutinesApi::class)
class OverlayWidgetControllerTest {

    private class FakeControls : OverlayControls {
        val expansions = mutableListOf<Boolean>()
        var hides = 0
        var isTyping = false
        var launch = GameLaunchResult.LAUNCHED

        override fun startDrag() = Unit
        override fun setExpanded(expanded: Boolean) { expansions += expanded }
        override fun setTextInputActive(active: Boolean) { isTyping = active }
        override fun launchGame() = launch
        override fun openArc() = Unit
        override fun hide() { hides++ }
    }

    private class Overlay(private val test: TestScope, start: MatchSession, userId: String) {
        val session = RepositoryHarness(test).apply {
            identity.value = userId
            gateway.userId = userId
            gateway.server = start
        }
        val vault = session.vault
        val controls = FakeControls()
        val progress = OverlayProgress()
        val actions = mutableListOf<SessionAction>()
        var attempt: (MatchSession) -> GameAttempt = { GameAttempt(it.currentGameNo, 1, GameAttemptStatus.READY, null, null, null) }

        /** What the server does with an action, or the code it refuses it with. */
        var answer: (SessionAction) -> SessionFailure? = { null }

        var controller = window()
        val state get() = controller.state

        init {
            session.gateway.onFetch = { SessionResult.Success(now()) }
            session.gateway.onSubmit = { action ->
                actions += action
                answer(action)?.let { SessionResult.Failure(it) } ?: SessionResult.Success(now())
            }
            test.backgroundScope.launch { session.repository.observe(SESSION_ID).collect { controller.onSession(it) } }
            test.runCurrent()
        }

        private fun now() = session.gateway.server.let { SessionSnapshot(it, attempt(it)) }

        fun window() = OverlayWidgetController(
            session.repository, session.vault, controls, progress, test.backgroundScope,
        ) { test.testScheduler.currentTime }

        fun tap(vararg taps: OverlayAction) = taps.forEach {
            controller.onAction(it)
            test.runCurrent()
        }

        fun edit(edit: OverlayEdit) = controller.onEdit(edit)

        fun server(change: MatchSession.() -> MatchSession) {
            val old = session.gateway.server
            session.gateway.server = old.change().copy(updatedAtMicros = old.updatedAtMicros + 1)
            session.realtime.emit(session.gateway.server.updatedAtMicros)
            test.runCurrent()
        }

        fun seconds(count: Int) = repeat(count) {
            test.advanceTimeBy(1_000)
            test.runCurrent()
            controller.onTick()
        }
    }

    private fun TestScope.overlay(
        status: SessionStatus = SessionStatus.CODE_EXCHANGE,
        asHost: Boolean = false,
    ) = Overlay(this, session(status = status), if (asHost) HOST_ID else JOINER_ID)

    private fun rejected(code: FriendMatchErrorCode, retryAfter: Int? = null) =
        SessionFailure.Rejected(code, "no", retryAfter)

    // ── What the player sees ─────────────────────────────────────────────────

    @Test
    fun `scores and names are told from this player's side`() = runTest {
        val change: MatchSession.() -> MatchSession = { copy(hostSeriesWins = 1, joinerSeriesWins = 0) }
        val host = overlay(asHost = true).apply { server(change) }
        assertEquals(ParticipantRoleUi.HOST, host.state.role)
        assertEquals(listOf("Bello", 1, 0), host.state.match.run { listOf(opponentName, ownWins, opponentWins) })
        val joiner = overlay().apply { server(change) }
        assertEquals(ParticipantRoleUi.JOINER, joiner.state.role)
        assertEquals(listOf("Amina", 0, 1), joiner.state.match.run { listOf(opponentName, ownWins, opponentWins) })
    }

    @Test
    fun `it starts as a bubble and the window moves with every fold`() = runTest {
        val overlay = overlay()
        assertEquals(OverlaySurfaceUi.BUBBLE, overlay.state.surface)
        overlay.tap(OverlayAction.EXPAND)
        assertEquals(OverlayPanelUi.CODE_CARD, overlay.state.panel)
        overlay.tap(OverlayAction.EXPAND, OverlayAction.COLLAPSE)
        assertEquals(listOf(true, false), overlay.controls.expansions)
        overlay.tap(OverlayAction.HIDE_IN_ARC)
        assertEquals(1, overlay.controls.hides)
        assertEquals("hiding is not ending", emptyList<SessionAction>(), overlay.actions)
    }

    @Test
    fun `an open panel follows the match and closes the drafts of the last stage`() = runTest {
        val overlay = overlay(SessionStatus.IN_GAME)
        overlay.tap(OverlayAction.EXPAND)
        overlay.edit(OverlayEdit.ResultEntry(isOpen = true))
        overlay.edit(OverlayEdit.Draft(OverlayScore(3, 2)))
        overlay.server { copy(hostSeriesWins = 1) }
        assertEquals("same stage", OverlayPanelUi.RESULT_ENTRY, overlay.state.panel)
        assertEquals(OverlayScore(3, 2), overlay.state.local.draft)
        overlay.server { copy(status = SessionStatus.RESULT_PENDING) }
        assertEquals(OverlayPanelUi.RESULT_PENDING, overlay.state.panel)
        assertEquals(OverlayScore(0, 0), overlay.state.local.draft)
    }

    @Test
    fun `games confirmed while the overlay ran are remembered, also in the next window`() = runTest {
        val overlay = overlay(SessionStatus.IN_GAME)
        overlay.attempt = { GameAttempt(it.currentGameNo, 1, GameAttemptStatus.CONFIRMED, hostScore = 1, joinerScore = 3, submittedBy = HOST_ID) }
        overlay.server { copy(status = SessionStatus.NEXT_GAME_READY, joinerSeriesWins = 1) }
        overlay.attempt = { GameAttempt(it.currentGameNo, 1, GameAttemptStatus.READY, null, null, null) }
        overlay.server { copy(status = SessionStatus.CODE_EXCHANGE, currentGameNo = 2) }
        assertEquals(mapOf(1 to OverlayScore(own = 3, opponent = 1)), overlay.state.match.games)
        overlay.controller = overlay.window().apply { onSession(overlay.session.repository.peek(SESSION_ID)) }
        assertEquals(mapOf(1 to OverlayScore(own = 3, opponent = 1)), overlay.state.match.games)
    }

    // ── Secrets ──────────────────────────────────────────────────────────────

    @Test
    fun `nothing reveals the code but a tap, and it never enters the state`() = runTest {
        val overlay = overlay()
        overlay.tap(OverlayAction.EXPAND)
        assertEquals(0, overlay.session.gateway.reveals)
        overlay.tap(OverlayAction.REVEAL_CODE)
        assertEquals("01234567", overlay.vault.revealed.value?.code)
        assertNull(overlay.controller.secrets.code)
        assertFalse("01234567" in overlay.state.toString())
        assertFalse("01234567" in overlay.controller.secrets.toString())
    }

    @Test
    fun `folding, hiding and the end of the window clear the code`() = runTest {
        val overlay = overlay()
        for (leave in listOf(OverlayAction.COLLAPSE, OverlayAction.HIDE_IN_ARC)) {
            overlay.controller = overlay.window().apply { onSession(overlay.session.repository.peek(SESSION_ID)) }
            overlay.tap(OverlayAction.EXPAND, OverlayAction.REVEAL_CODE)
            assertNotNull("$leave", overlay.vault.revealed.value)
            overlay.tap(leave)
            assertNull("$leave", overlay.vault.revealed.value)
        }
    }

    @Test
    fun `a revealed code holds the panel open for its 30 seconds, then both go`() = runTest {
        val overlay = overlay()
        overlay.tap(OverlayAction.EXPAND, OverlayAction.REVEAL_CODE)
        overlay.seconds(29)
        assertNotNull(overlay.vault.revealed.value)
        assertEquals(OverlaySurfaceUi.PANEL, overlay.state.surface)
        overlay.seconds(2)
        assertNull(overlay.vault.revealed.value)
        assertEquals(OverlaySurfaceUi.BUBBLE, overlay.state.surface)
    }

    @Test
    fun `what the host typed is dropped on every way out`() = runTest {
        val overlay = overlay(asHost = true)
        fun type() {
            overlay.tap(OverlayAction.EXPAND)
            overlay.edit(OverlayEdit.HostCode("0000"))
            overlay.edit(OverlayEdit.HostPassword("pass"))
            assertEquals("0000", overlay.controller.secrets.host_code_entry)
        }
        val ways = mapOf<String, () -> Unit>(
            "collapse" to { overlay.tap(OverlayAction.COLLAPSE) },
            "hide" to { overlay.tap(OverlayAction.HIDE_IN_ARC) },
            "window gone" to { overlay.controller.onWindowGone() },
            "next stage" to { overlay.server { copy(status = SessionStatus.IN_GAME) } },
        )
        ways.forEach { (name, leave) ->
            overlay.controller = overlay.window().apply { onSession(overlay.session.repository.peek(SESSION_ID)) }
            type()
            leave()
            assertEquals(name, OverlaySecretMemory(), overlay.controller.secrets)
        }
    }

    // ── Host ─────────────────────────────────────────────────────────────────

    @Test
    fun `the host shares a code and then starts the game`() = runTest {
        val overlay = overlay(asHost = true)
        overlay.tap(OverlayAction.EXPAND)
        assertEquals(OverlayPanelUi.CODE_ENTRY, overlay.state.panel)
        overlay.edit(OverlayEdit.HostCode("0042"))
        overlay.tap(OverlayAction.SET_CODE)
        assertEquals(OverlayNotice.INVALID_CODE, overlay.state.local.notice)
        assertEquals("nothing incomplete is sent", 0, overlay.actions.size)

        overlay.edit(OverlayEdit.PastedCode("0042 0042"))
        overlay.edit(OverlayEdit.HostPassword("pass"))
        overlay.tap(OverlayAction.SET_CODE)
        val sent = overlay.actions.single() as SessionAction.SetGameCode
        assertEquals(listOf(1, "00420042", "pass"), listOf(sent.gameNo, sent.code, sent.password))
        assertEquals(OverlayPanelUi.IN_ROOM, overlay.state.panel)
        assertEquals("sent, so no longer needed", OverlaySecretMemory(), overlay.controller.secrets)

        overlay.tap(OverlayAction.START_GAME)
        assertEquals(SessionAction.StartGame(1), overlay.actions.last())
    }

    @Test
    fun `a shared code is remembered for this attempt only`() = runTest {
        val overlay = overlay(asHost = true)
        overlay.tap(OverlayAction.EXPAND)
        overlay.edit(OverlayEdit.CodeShared(isShared = true))
        assertEquals(OverlayPanelUi.IN_ROOM, overlay.state.panel)
        overlay.attempt = { GameAttempt(it.currentGameNo, 2, GameAttemptStatus.READY, null, null, null) }
        overlay.server { this }
        assertEquals("the voided game needs a new room", OverlayPanelUi.CODE_ENTRY, overlay.state.panel)
    }

    @Test
    fun `the server's refusals to start say what is missing`() = runTest {
        val overlay = overlay(asHost = true)
        overlay.tap(OverlayAction.EXPAND)
        overlay.edit(OverlayEdit.CodeShared(isShared = true))
        overlay.answer = { rejected(FriendMatchErrorCode.INVALID_STATE) }
        overlay.tap(OverlayAction.START_GAME)
        assertEquals(OverlayNotice.OPPONENT_NOT_IN_ROOM, overlay.state.local.notice)
        assertEquals(OverlayPanelUi.IN_ROOM, overlay.state.panel)

        overlay.answer = { rejected(FriendMatchErrorCode.CODE_NOT_SHARED) }
        overlay.tap(OverlayAction.START_GAME)
        assertEquals(OverlayNotice.CODE_MISSING, overlay.state.local.notice)
        assertEquals("back to where it can be entered", OverlayPanelUi.CODE_ENTRY, overlay.state.panel)
    }

    // ── Joiner ───────────────────────────────────────────────────────────────

    @Test
    fun `a code that is not out yet is a wait, not an error`() = runTest {
        val overlay = overlay()
        overlay.session.gateway.onReveal = { SessionResult.Failure(rejected(FriendMatchErrorCode.CODE_NOT_SHARED)) }
        overlay.tap(OverlayAction.EXPAND, OverlayAction.REVEAL_CODE)
        assertEquals(OverlayNotice.CODE_NOT_SHARED, overlay.state.local.notice)
        overlay.tap(OverlayAction.COLLAPSE)
        assertEquals(OverlayGlyph.CLOCK, overlayLook(overlay.state).glyph)
    }

    @Test
    fun `too many reveals show how long to wait`() = runTest {
        val overlay = overlay()
        overlay.session.gateway.onReveal =
            { SessionResult.Failure(rejected(FriendMatchErrorCode.RATE_LIMITED, retryAfter = 40)) }
        overlay.tap(OverlayAction.EXPAND, OverlayAction.REVEAL_CODE)
        assertEquals(OverlayNotice.RATE_LIMITED, overlay.state.local.notice)
        assertEquals(40, overlay.state.local.retryAfterSeconds)
    }

    @Test
    fun `being in the room puts the code away`() = runTest {
        val overlay = overlay()
        overlay.tap(OverlayAction.EXPAND, OverlayAction.REVEAL_CODE, OverlayAction.MARK_IN_ROOM)
        assertEquals(listOf<SessionAction>(SessionAction.MarkInRoom), overlay.actions)
        assertEquals(OverlayPanelUi.IN_ROOM, overlay.state.panel)
        assertNull(overlay.vault.revealed.value)
    }

    // ── Results, next game, end ──────────────────────────────────────────────

    @Test
    fun `own goals go to the right side for both roles`() = runTest {
        for (asHost in listOf(true, false)) {
            val overlay = overlay(SessionStatus.IN_GAME, asHost)
            overlay.tap(OverlayAction.EXPAND)
            overlay.edit(OverlayEdit.ResultEntry(isOpen = true))
            overlay.edit(OverlayEdit.Draft(OverlayScore(own = 3, opponent = 2)))
            overlay.tap(OverlayAction.SUBMIT_RESULT)
            val (host, joiner) = if (asHost) 3 to 2 else 2 to 3
            assertEquals(SessionAction.SubmitResult(1, hostScore = host, joinerScore = joiner), overlay.actions.single())
        }
    }

    @Test
    fun `next game asks for whatever the server waits for`() = runTest {
        val between = overlay(SessionStatus.NEXT_GAME_READY).apply { tap(OverlayAction.EXPAND, OverlayAction.NEXT_GAME) }
        assertEquals(listOf<SessionAction>(SessionAction.StartNextGame), between.actions)
        val ready = overlay(SessionStatus.READY_CHECK).apply { tap(OverlayAction.EXPAND, OverlayAction.NEXT_GAME) }
        assertEquals(listOf<SessionAction>(SessionAction.SetReady(true)), ready.actions)
    }

    @Test
    fun `ending closes as host, leaves as joiner and comes back when it failed`() = runTest {
        for ((asHost, expected) in listOf(true to SessionAction.Close, false to SessionAction.Leave)) {
            val overlay = overlay(asHost = asHost)
            overlay.tap(OverlayAction.EXPAND, OverlayAction.END_SESSION)
            assertEquals("asks first", 0, overlay.actions.size)
            overlay.answer = { rejected(FriendMatchErrorCode.INVALID_STATE) }
            overlay.tap(OverlayAction.END_SESSION)
            assertEquals(OverlaySurfaceUi.PANEL, overlay.state.surface)
            assertEquals(OverlayNotice.MATCH_MOVED_ON, overlay.state.local.notice)
            assertEquals(0, overlay.controls.hides)

            overlay.answer = { null }
            overlay.tap(OverlayAction.END_SESSION, OverlayAction.END_SESSION)
            assertEquals(listOf<SessionAction>(expected, expected), overlay.actions)
            assertEquals(1, overlay.controls.hides)
        }
    }

    // ── Calls and connection ─────────────────────────────────────────────────

    @Test
    fun `a second tap does not send a second call`() = runTest {
        val overlay = overlay(SessionStatus.RESULT_PENDING)
        overlay.tap(OverlayAction.EXPAND)
        overlay.controller.onAction(OverlayAction.CONFIRM_RESULT)
        overlay.controller.onAction(OverlayAction.CONFIRM_RESULT)
        assertEquals(OverlayAction.CONFIRM_RESULT, overlay.state.local.pendingAction)
        assertFalse(overlay.state.local.canAct)
        runCurrent()
        assertEquals(1, overlay.actions.size)
        assertTrue(overlay.state.local.canAct)
    }

    @Test
    fun `typing and calls in flight keep the panel open, silence folds it`() = runTest {
        val overlay = overlay(asHost = true)
        overlay.tap(OverlayAction.EXPAND)
        overlay.controller.setTextInputActive(true)
        assertTrue(overlay.controls.isTyping)
        overlay.seconds(20)
        assertEquals(OverlaySurfaceUi.PANEL, overlay.state.surface)
        overlay.controller.setTextInputActive(false)
        overlay.controller.onInteraction()
        overlay.seconds(14)
        assertEquals(OverlaySurfaceUi.PANEL, overlay.state.surface)
        overlay.seconds(1)
        assertEquals(OverlaySurfaceUi.BUBBLE, overlay.state.surface)
    }

    @Test
    fun `a game that does not open says why`() = runTest {
        val overlay = overlay().apply { tap(OverlayAction.EXPAND) }
        val expected = mapOf(
            GameLaunchResult.NOT_INSTALLED to OverlayNotice.GAME_NOT_INSTALLED,
            GameLaunchResult.NOT_CONFIGURED to OverlayNotice.GAME_NOT_OPENED,
            GameLaunchResult.FAILED to OverlayNotice.GAME_NOT_OPENED,
            GameLaunchResult.LAUNCHED to null,
        )
        expected.forEach { (result, notice) ->
            overlay.controls.launch = result
            overlay.edit(OverlayEdit.Menu(isOpen = true))
            overlay.controller.openGame()
            assertEquals("$result", notice, overlay.state.local.notice)
            assertFalse(overlay.state.local.isMenuOpen)
        }
    }
}
