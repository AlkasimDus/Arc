package com.arc.app.feature.friendmatch.data.session

import com.arc.app.feature.friendmatch.domain.session.DeadlineKind
import com.arc.app.feature.friendmatch.domain.session.FriendMatchErrorCode
import com.arc.app.feature.friendmatch.domain.session.RevealedCode
import com.arc.app.feature.friendmatch.domain.session.SessionAction
import com.arc.app.feature.friendmatch.domain.session.SessionConnection
import com.arc.app.feature.friendmatch.domain.session.SessionFailure
import com.arc.app.feature.friendmatch.domain.session.SessionResult
import com.arc.app.feature.friendmatch.domain.session.SessionStatus
import com.arc.app.feature.friendmatch.domain.session.SharedSessionState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** ARC-40 — sharing, reconciliation, reconnect, timers and disposal, in virtual time. */
@OptIn(ExperimentalCoroutinesApi::class)
class SharedSessionRepositoryTest {

    private fun RepositoryHarness.now(): SharedSessionState = repository.peek(SESSION_ID)!!

    private fun TestScope.watch(harness: RepositoryHarness, id: String = SESSION_ID) =
        backgroundScope.launch { harness.repository.observe(id).collect {} }

    // ── Sharing ──────────────────────────────────────────────────────────────

    @Test
    fun `app and overlay share one subscription`() = runTest {
        val h = RepositoryHarness(this)
        val app = watch(h)
        val overlay = watch(h)
        runCurrent()
        assertEquals(1, h.realtime.open)
        assertEquals(SessionConnection.LIVE, h.now().connection)

        app.cancel()
        advanceTimeBy(60_000)
        assertEquals("the overlay still holds it", 1, h.realtime.open)

        overlay.cancel()
        advanceTimeBy(5_001)
        assertEquals(0, h.realtime.open)
        assertNull(h.repository.peek(SESSION_ID))
        assertEquals(1, h.realtime.attempts)
    }

    @Test
    fun `a handover inside the linger window keeps the same subscription`() = runTest {
        val h = RepositoryHarness(this)
        val app = watch(h)
        runCurrent()
        app.cancel()
        advanceTimeBy(4_000)
        watch(h)
        advanceTimeBy(60_000)
        assertEquals(1, h.realtime.attempts)
        assertEquals(1, h.realtime.open)
    }

    @Test
    fun `fifty open-close cycles leave nothing behind`() = runTest {
        val h = RepositoryHarness(this)
        repeat(50) {
            val watcher = watch(h)
            runCurrent()
            assertEquals(1, h.realtime.open)
            watcher.cancel()
            advanceTimeBy(5_001)
            assertEquals(0, h.realtime.open)
        }
        assertEquals("never two channels at once", 1, h.realtime.maxOpen)
        val fetches = h.gateway.fetches
        advanceTimeBy(600_000)
        assertEquals("no orphaned timer is still fetching", fetches, h.gateway.fetches)
    }

    @Test
    fun `another session replaces the open one and completes its observers`() = runTest {
        val h = RepositoryHarness(this)
        val old = watch(h)
        runCurrent()
        h.gateway.server = session(id = "other")
        watch(h, "other")
        runCurrent()
        assertTrue(old.isCompleted)
        assertNull(h.repository.peek(SESSION_ID))
        assertEquals(1, h.realtime.open)
        assertEquals(1, h.realtime.maxOpen)
    }

    // ── Logout, terminal state, lost access ──────────────────────────────────

    @Test
    fun `logout drops the subscription, the state and the code`() = runTest {
        val h = RepositoryHarness(this)
        val watcher = watch(h)
        runCurrent()
        h.repository.revealCode(SESSION_ID)
        assertEquals("01234567", h.vault.revealed.value?.code)

        h.identity.value = null
        runCurrent()
        assertTrue(watcher.isCompleted)
        assertEquals(0, h.realtime.open)
        assertNull(h.repository.peek(SESSION_ID))
        assertNull(h.vault.revealed.value)
    }

    @Test
    fun `restoring the login at startup does not drop a session that is already open`() = runTest {
        val h = RepositoryHarness(this)
        h.identity.value = null
        val watcher = watch(h)
        h.identity.value = HOST_ID
        runCurrent()
        assertTrue(watcher.isActive)
        assertEquals(1, h.realtime.open)
    }

    @Test
    fun `a terminal state closes the listener and timers but keeps the last snapshot`() = runTest {
        val h = RepositoryHarness(this)
        watch(h)
        runCurrent()
        h.gateway.server = session(status = SessionStatus.COMPLETED, updatedAt = 2)
        h.realtime.emit(updatedAt = 2)
        runCurrent()
        assertEquals(0, h.realtime.open)
        assertEquals(SessionStatus.COMPLETED, h.now().server?.session?.status)
        assertEquals(SessionConnection.CLOSED, h.now().connection)
        val fetches = h.gateway.fetches
        advanceTimeBy(600_000)
        assertEquals(fetches, h.gateway.fetches)
        assertEquals(1, h.realtime.attempts)
    }

    @Test
    fun `losing membership drops the snapshot and stops`() = runTest {
        val h = RepositoryHarness(this)
        watch(h)
        runCurrent()
        h.gateway.onFetch = { rejected(FriendMatchErrorCode.NOT_PARTICIPANT) }
        h.repository.refresh(SESSION_ID)
        runCurrent()
        assertTrue(h.now().accessLost)
        assertNull(h.now().snapshot)
        assertEquals(0, h.realtime.open)
    }

    // ── Reconciliation ───────────────────────────────────────────────────────

    @Test
    fun `a commit with an older timestamp still wins, because it arrived later`() = runTest {
        // now() is the transaction start time: both players tap Ready, the one who waited on the
        // row lock commits last but carries the earlier timestamp.
        val h = RepositoryHarness(this)
        watch(h)
        h.gateway.server = session(updatedAt = 200, joinerReady = true)
        runCurrent()
        h.gateway.server = session(updatedAt = 100, joinerReady = true, hostReady = true, status = SessionStatus.CODE_EXCHANGE)
        h.realtime.emit(updatedAt = 100)
        runCurrent()
        assertEquals(SessionStatus.CODE_EXCHANGE, h.now().server?.session?.status)
    }

    @Test
    fun `duplicate events do not refetch and a burst refetches once`() = runTest {
        val h = RepositoryHarness(this)
        watch(h)
        runCurrent()
        val baseline = h.gateway.fetches
        repeat(5) { h.realtime.emit(updatedAt = 1) }
        runCurrent()
        assertEquals(baseline, h.gateway.fetches)

        h.gateway.server = session(updatedAt = 4)
        h.gateway.onFetch = { delay(100); SessionResult.Success(snapshot(h.gateway.server)) }
        listOf(2L, 3L, 4L).forEach { h.realtime.emit(updatedAt = it) }
        advanceTimeBy(1_000)
        // The first event starts a fetch and the rest join the next one.
        assertTrue("fetched ${h.gateway.fetches - baseline}", h.gateway.fetches - baseline <= 2)
        assertEquals(4L, h.now().server?.session?.updatedAtMicros)
    }

    @Test
    fun `the resync poll catches a change that realtime never delivered`() = runTest {
        val h = RepositoryHarness(this)
        val polling = SharedSessionRepository(
            h.gateway, h.realtime, h.vault, h.clock, backgroundScope, h.identity, h.recovery, exactBackoff,
        )
        backgroundScope.launch { polling.observe(SESSION_ID).collect {} }
        runCurrent()
        h.gateway.server = session(updatedAt = 2, joinerReady = true)
        advanceTimeBy(29_000)
        assertFalse(polling.peek(SESSION_ID)!!.server!!.session.joinerReady)
        advanceTimeBy(1_001)
        assertTrue(polling.peek(SESSION_ID)!!.server!!.session.joinerReady)
    }

    @Test
    fun `an optimistic flag shows at once and rolls back when refused`() = runTest {
        val h = RepositoryHarness(this)
        watch(h)
        runCurrent()
        val answer = CompletableDeferred<Unit>()
        h.gateway.onSubmit = { answer.await(); rejected(FriendMatchErrorCode.INVALID_STATE) }
        val call = async { h.repository.perform(SESSION_ID, SessionAction.SetReady(true)) }
        runCurrent()
        assertTrue(h.now().snapshot!!.session.hostReady)
        assertFalse("the authoritative copy is untouched", h.now().server!!.session.hostReady)
        assertFalse("the opponent is never guessed", h.now().snapshot!!.session.joinerReady)

        val before = h.gateway.fetches
        answer.complete(Unit)
        val failure = (call.await() as SessionResult.Failure).failure as SessionFailure.Rejected
        assertEquals(FriendMatchErrorCode.INVALID_STATE, failure.code)
        runCurrent()
        assertFalse(h.now().snapshot!!.session.hostReady)
        assertEquals("a refusal refetches the real state", before + 1, h.gateway.fetches)
    }

    @Test
    fun `a lost response is retried with the same key and its stale replay is not shown`() = runTest {
        val h = RepositoryHarness(this)
        watch(h)
        runCurrent()
        val states = mutableListOf<SessionStatus?>()
        backgroundScope.launch {
            h.repository.observe(SESSION_ID).collect { states += it.server?.session?.status }
        }
        var calls = 0
        h.gateway.onSubmit = {
            if (calls++ == 0) {
                // It landed, and the opponent moved the session on before the retry.
                h.gateway.server = session(updatedAt = 9, status = SessionStatus.IN_GAME)
                SessionResult.Failure(SessionFailure.Network)
            } else {
                SessionResult.Success(snapshot(session(updatedAt = 2, status = SessionStatus.CODE_EXCHANGE)))
            }
        }
        assertEquals(SessionResult.Success(Unit), h.repository.perform(SESSION_ID, SessionAction.SetReady(true)))
        runCurrent()
        assertEquals(2, h.gateway.submittedKeys.size)
        assertEquals(1, h.gateway.submittedKeys.toSet().size)
        assertEquals(SessionStatus.IN_GAME, h.now().server?.session?.status)
        assertFalse(SessionStatus.CODE_EXCHANGE in states)
    }

    @Test
    fun `cancelling the caller mid-call clears its guess and asks the server`() = runTest {
        val h = RepositoryHarness(this)
        watch(h)
        runCurrent()
        h.gateway.onSubmit = { never() }
        val before = h.gateway.fetches
        val call = launch { h.repository.perform(SESSION_ID, SessionAction.SetReady(true)) }
        runCurrent()
        call.cancel()
        runCurrent()
        assertFalse(h.now().snapshot!!.session.hostReady)
        assertEquals(before + 1, h.gateway.fetches)
    }

    // ── Reconnect ────────────────────────────────────────────────────────────

    @Test
    fun `reconnect waits grow exponentially up to the cap`() = runTest {
        val h = RepositoryHarness(this)
        h.realtime.refuse = true
        watch(h)
        val at = mutableListOf<Long>()
        var seen = 0
        while (at.size < 8) {
            runCurrent()
            if (h.realtime.attempts > seen) at += testScheduler.currentTime
            seen = h.realtime.attempts
            advanceTimeBy(500)
        }
        // Without jitter each wait is half its step.
        assertEquals(listOf(500L, 1_000L, 2_000L, 4_000L, 8_000L, 15_000L, 15_000L), at.zipWithNext { a, b -> b - a })
    }

    @Test
    fun `a drop reconnects and refetches what was missed`() = runTest {
        val h = RepositoryHarness(this)
        watch(h)
        runCurrent()
        h.realtime.drop()
        runCurrent()
        assertEquals(SessionConnection.RECONNECTING, h.now().connection)
        h.gateway.server = session(updatedAt = 2, joinerReady = true)
        advanceTimeBy(501)
        assertEquals(SessionConnection.LIVE, h.now().connection)
        assertTrue(h.now().server!!.session.joinerReady)
        assertEquals(1, h.realtime.open)
    }

    @Test
    fun `a connection that keeps flapping still backs off`() = runTest {
        val h = RepositoryHarness(this)
        watch(h)
        repeat(6) {
            runCurrent()
            h.realtime.drop()
            advanceTimeBy(500)
        }
        // One attempt per 500 ms would be 7; the growing wait has to keep it well below that.
        assertTrue("attempts=${h.realtime.attempts}", h.realtime.attempts <= 4)
    }

    @Test
    fun `returning to the foreground skips the wait`() = runTest {
        val h = RepositoryHarness(this)
        h.realtime.refuse = true
        watch(h)
        advanceTimeBy(20_000)
        h.realtime.refuse = false
        val attempts = h.realtime.attempts
        h.recovery.emit(Unit)
        runCurrent()
        assertEquals(attempts + 1, h.realtime.attempts)
        assertEquals(SessionConnection.LIVE, h.now().connection)
    }

    @Test
    fun `a failed first fetch keeps trying`() = runTest {
        val h = RepositoryHarness(this)
        var calls = 0
        h.gateway.onFetch = {
            if (calls++ < 3) SessionResult.Failure(SessionFailure.Network) else SessionResult.Success(snapshot(session()))
        }
        watch(h)
        runCurrent()
        assertEquals(SessionFailure.Network, h.now().failure)
        advanceTimeBy(10_000)
        assertNull(h.now().failure)
        assertEquals(SessionStatus.READY_CHECK, h.now().server?.session?.status)
    }

    // ── Timers ───────────────────────────────────────────────────────────────

    @Test
    fun `the reminder and deadline follow the server clock, not the device clock`() = runTest {
        val h = RepositoryHarness(this)
        // The device is an hour slow; the first response corrects it.
        h.clock.observeServerDate(3_600_000L)
        h.gateway.server = session(expiresAtMs = 3_600_000L + 300_000L)
        watch(h)
        advanceTimeBy(238_000)
        assertNull(h.now().dueReminder)
        advanceTimeBy(3_000)
        assertEquals(DeadlineKind.READY_CHECK, h.now().dueReminder)

        h.gateway.server = session(status = SessionStatus.EXPIRED, updatedAt = 2)
        advanceTimeBy(61_000)
        assertEquals(SessionStatus.EXPIRED, h.now().server?.session?.status)
        assertNull(h.now().dueReminder)
        assertEquals(0, h.realtime.open)
    }

    @Test
    fun `a new deadline cancels the reminder of the old one`() = runTest {
        val h = RepositoryHarness(this)
        h.gateway.server = session(expiresAtMs = 300_000L)
        watch(h)
        advanceTimeBy(200_000)
        h.gateway.server = session(status = SessionStatus.CODE_EXCHANGE, updatedAt = 2, expiresAtMs = 1_100_000L)
        h.realtime.emit(updatedAt = 2)
        runCurrent()
        val fetches = h.gateway.fetches
        advanceTimeBy(200_000)
        assertNull(h.now().dueReminder)
        assertEquals("the 300 s deadline no longer fires", fetches, h.gateway.fetches)
    }

    @Test
    fun `a disputed session runs no timer on its leftover deadline`() = runTest {
        val h = RepositoryHarness(this)
        h.gateway.server = session(status = SessionStatus.DISPUTED, expiresAtMs = 1_000L)
        watch(h)
        runCurrent()
        val fetches = h.gateway.fetches
        advanceTimeBy(600_000)
        assertEquals(fetches, h.gateway.fetches)
        assertNull(h.now().dueReminder)
    }

    // ── Code lifetime ────────────────────────────────────────────────────────

    @Test
    fun `a revealed code hides itself after thirty seconds`() = runTest {
        val h = RepositoryHarness(this)
        watch(h)
        runCurrent()
        h.repository.revealCode(SESSION_ID)
        advanceTimeBy(29_999)
        assertEquals("01234567", h.vault.revealed.value?.code)
        advanceTimeBy(2)
        assertNull(h.vault.revealed.value)
    }

    @Test
    fun `a code that arrives after the surface was hidden is never shown`() = runTest {
        val h = RepositoryHarness(this)
        watch(h)
        runCurrent()
        val answer = CompletableDeferred<Unit>()
        h.gateway.onReveal = { answer.await(); SessionResult.Success(RevealedCode(it, "01234567", null, 30_000L)) }
        val call = async { h.repository.revealCode(SESSION_ID) }
        runCurrent()
        h.vault.clear()
        answer.complete(Unit)
        call.await()
        assertNull(h.vault.revealed.value)
    }

    @Test
    fun `the next stage drops the code`() = runTest {
        val h = RepositoryHarness(this)
        h.gateway.server = session(status = SessionStatus.CODE_EXCHANGE)
        watch(h)
        runCurrent()
        h.repository.revealCode(SESSION_ID)
        h.gateway.server = session(status = SessionStatus.IN_GAME, updatedAt = 2)
        h.realtime.emit(updatedAt = 2)
        runCurrent()
        assertNull(h.vault.revealed.value)
    }

    @Test
    fun `no state or action prints a code`() = runTest {
        val h = RepositoryHarness(this)
        watch(h)
        runCurrent()
        val states = mutableListOf<SharedSessionState>()
        val collecting = backgroundScope.launch { h.repository.observe(SESSION_ID).toList(states) }
        h.repository.revealCode(SESSION_ID)
        val action = SessionAction.SetGameCode(1, "87654321", "hunter2")
        h.repository.perform(SESSION_ID, action)
        runCurrent()
        val printed = "$states $action ${h.vault.revealed.value}"
        listOf("01234567", "87654321", "hunter2").forEach { assertFalse(printed.contains(it)) }
        collecting.cancel()
    }

    private fun rejected(code: FriendMatchErrorCode) =
        SessionResult.Failure(SessionFailure.Rejected(code, "message", retryAfterSeconds = null))
}
