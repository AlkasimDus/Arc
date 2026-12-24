package com.arc.app.feature.friendmatch.service

import com.arc.app.core.config.FriendMatchFlags
import com.arc.app.feature.friendmatch.data.session.RepositoryHarness
import com.arc.app.feature.friendmatch.data.session.SESSION_ID
import com.arc.app.feature.friendmatch.data.session.never
import com.arc.app.feature.friendmatch.data.session.session
import com.arc.app.feature.friendmatch.domain.session.SessionStatus
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class FakeOverlayWindow : OverlayWindow {
    var accepts = true
    var shows = 0
    override var isShowing = false
        private set

    override fun show(): Boolean {
        shows++
        isShowing = accepts
        return accepts
    }

    override fun hide() {
        isShowing = false
    }
}

/** ARC-33 — when the overlay may be visible and when its service has to go. */
@OptIn(ExperimentalCoroutinesApi::class)
class OverlaySessionControllerTest {

    private class Host(test: TestScope) {
        val session = RepositoryHarness(test)
        val flags = MutableStateFlow(FriendMatchFlags(overlayEnabled = true, overlayKillSwitch = false))
        val permission = MutableStateFlow(true)
        val arcInForeground = MutableStateFlow(true)
        val window = FakeOverlayWindow()
        val controller = OverlaySessionController(
            sessionId = SESSION_ID,
            repository = session.repository,
            vault = session.vault,
            flags = flags,
            canDrawOverlays = permission,
            isArcInForeground = arcInForeground,
            window = window,
            sdkInt = 34,
        )
        val result: Deferred<OverlayStopReason> = test.backgroundScope.async { controller.run() }

        /** The player has left Arc for the game. */
        fun TestScope.inGame() {
            runCurrent()
            arcInForeground.value = false
            runCurrent()
        }
    }

    private fun TestScope.host(setup: Host.() -> Unit = {}) = Host(this).apply(setup)

    private fun TestScope.assertStopped(host: Host, reason: OverlayStopReason) {
        runCurrent()
        assertTrue("still running", host.result.isCompleted)
        assertEquals(reason, host.result.getCompleted())
        assertFalse(host.window.isShowing)
        assertNull(host.controller.state.value)
        assertNull(host.session.vault.revealed.value)
    }

    @Test
    fun `it shows over the game and hides inside Arc`() = runTest {
        val host = host()
        runCurrent()
        assertFalse("Arc is in front", host.window.isShowing)
        host.run { inGame() }
        assertTrue(host.window.isShowing)
        host.arcInForeground.value = true
        runCurrent()
        assertFalse(host.window.isShowing)
        assertTrue("hiding does not end the session", host.result.isActive)
        assertEquals(1, host.session.realtime.open)
    }

    @Test
    fun `nothing shows before the server confirmed the session`() = runTest {
        val host = host { session.gateway.onFetch = { never() } }
        host.run { inGame() }
        assertEquals(0, host.window.shows)
    }

    @Test
    fun `state updates do not add a second window`() = runTest {
        val host = host()
        host.run { inGame() }
        repeat(20) { step ->
            host.session.gateway.server = session(updatedAt = 2L + step, hostReady = step % 2 == 0)
            host.session.realtime.emit(updatedAt = 2L + step)
            runCurrent()
        }
        assertEquals(1, host.window.shows)
    }

    @Test
    fun `going back to Arc clears a revealed code`() = runTest {
        val host = host()
        host.run { inGame() }
        host.session.repository.revealCode(SESSION_ID)
        assertEquals("01234567", host.session.vault.revealed.value?.code)
        host.arcInForeground.value = true
        runCurrent()
        assertNull(host.session.vault.revealed.value)
    }

    private fun Host.end(status: SessionStatus = SessionStatus.COMPLETED) {
        session.gateway.server = session(status = status, updatedAt = 2)
        session.realtime.emit(updatedAt = 2)
    }

    @Test
    fun `the end of the match stays in front of the game for one minute`() = runTest {
        for (status in listOf(SessionStatus.COMPLETED, SessionStatus.CANCELED, SessionStatus.EXPIRED)) {
            val host = host()
            host.run { inGame() }
            host.session.repository.revealCode(SESSION_ID)
            host.end(status)
            runCurrent()
            assertTrue("$status", host.window.isShowing)
            assertEquals(status, host.controller.state.value?.server?.session?.status)
            assertNull("only the result is left to see", host.session.vault.revealed.value)
            advanceTimeBy(59_999)
            assertTrue("$status", host.result.isActive)
            advanceTimeBy(2)
            assertStopped(host, OverlayStopReason.SESSION_OVER)
        }
    }

    @Test
    fun `an ended match stops at once when nobody is looking at the overlay`() = runTest {
        val inArc = host()
        runCurrent()
        inArc.end()
        assertStopped(inArc, OverlayStopReason.SESSION_OVER)
        assertEquals("no window appears just to say it is over", 0, inArc.window.shows)

        val endedBefore = host { session.gateway.server = session(status = SessionStatus.COMPLETED) }
        endedBefore.run { inGame() }
        assertStopped(endedBefore, OverlayStopReason.SESSION_OVER)
        assertEquals(0, endedBefore.window.shows)

        val leftForArc = host()
        leftForArc.run { inGame() }
        leftForArc.end()
        runCurrent()
        leftForArc.arcInForeground.value = true
        assertStopped(leftForArc, OverlayStopReason.SESSION_OVER)
    }

    @Test
    fun `the kill switch and the permission also end the last minute`() = runTest {
        val killed = host()
        killed.run { inGame() }
        killed.end()
        runCurrent()
        killed.flags.value = killed.flags.value.copy(overlayKillSwitch = true)
        assertStopped(killed, OverlayStopReason.DISABLED_BY_CONFIG)

        val revoked = host()
        revoked.run { inGame() }
        revoked.end()
        runCurrent()
        revoked.permission.value = false
        assertStopped(revoked, OverlayStopReason.PERMISSION_REVOKED)
    }

    @Test
    fun `logout stops it`() = runTest {
        val host = host()
        host.run { inGame() }
        host.session.repository.revealCode(SESSION_ID)
        host.session.identity.value = null
        assertStopped(host, OverlayStopReason.SESSION_OVER)
        assertEquals(0, host.session.realtime.open)
    }

    @Test
    fun `revoking the permission stops it`() = runTest {
        val host = host()
        host.run { inGame() }
        host.session.repository.revealCode(SESSION_ID)
        host.permission.value = false
        assertStopped(host, OverlayStopReason.PERMISSION_REVOKED)
    }

    @Test
    fun `the kill switch takes a running overlay down`() = runTest {
        val host = host()
        host.run { inGame() }
        host.flags.value = host.flags.value.copy(overlayKillSwitch = true)
        assertStopped(host, OverlayStopReason.DISABLED_BY_CONFIG)
    }

    @Test
    fun `a refused window stops the service instead of leaving it invisible`() = runTest {
        val host = host { window.accepts = false }
        host.run { inGame() }
        assertStopped(host, OverlayStopReason.WINDOW_REFUSED)
        assertEquals("no retry loop", 1, host.window.shows)
    }

    @Test
    fun `twenty silent minutes stop it and a touch starts the wait again`() = runTest {
        val host = host()
        host.run { inGame() }
        advanceTimeBy(19 * 60_000L)
        host.controller.onUserInteraction()
        advanceTimeBy(19 * 60_000L)
        assertTrue(host.result.isActive)
        advanceTimeBy(60_001L)
        assertStopped(host, OverlayStopReason.IDLE)
    }

    @Test
    fun `cancelling cleans up like stopping`() = runTest {
        val host = host()
        host.run { inGame() }
        host.session.repository.revealCode(SESSION_ID)
        host.result.cancel()
        runCurrent()
        assertFalse(host.window.isShowing)
        assertNull(host.session.vault.revealed.value)
        advanceTimeBy(5_001)
        assertEquals(0, host.session.realtime.open)
    }

    @Test
    fun `the gate needs every condition of the contract`() {
        val on = FriendMatchFlags(overlayEnabled = true, overlayKillSwitch = false)
        fun gate(flags: FriendMatchFlags = on, permission: Boolean = true, active: Boolean = true, sdk: Int = 34) =
            overlayGate(flags, permission, active, sdk)
        assertEquals(OverlayGate.ALLOWED, gate())
        assertEquals(OverlayGate.DISABLED_BY_CONFIG, gate(FriendMatchFlags()))
        assertEquals(OverlayGate.DISABLED_BY_CONFIG, gate(on.copy(overlayKillSwitch = true)))
        assertEquals(OverlayGate.DISABLED_BY_CONFIG, gate(on.copy(overlayEnabled = false)))
        assertEquals(OverlayGate.PERMISSION_MISSING, gate(permission = false))
        assertEquals(OverlayGate.NO_ACTIVE_SESSION, gate(active = false))
        assertEquals(OverlayGate.UNSUPPORTED_OS, gate(sdk = 25))
    }
}
