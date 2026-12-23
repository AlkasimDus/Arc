package com.arc.app.feature.friendmatch.domain.session

import com.arc.app.feature.friendmatch.data.session.HOST_ID
import com.arc.app.feature.friendmatch.data.session.JOINER_ID
import com.arc.app.feature.friendmatch.data.session.SESSION_ID
import com.arc.app.feature.friendmatch.data.session.session
import com.arc.app.feature.friendmatch.data.session.snapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SessionDomainTest {

    @Test
    fun `only the five timed states have a deadline`() {
        val kinds = SessionStatus.entries.associateWith { session(status = it, expiresAtMs = 5L).deadline()?.kind }
        assertEquals(
            mapOf(
                SessionStatus.READY_CHECK to DeadlineKind.READY_CHECK,
                SessionStatus.CODE_EXCHANGE to DeadlineKind.CODE_EXCHANGE,
                SessionStatus.IN_GAME to DeadlineKind.IN_GAME_RESULT,
                SessionStatus.RESULT_PENDING to DeadlineKind.RESULT_CONFIRMATION,
                SessionStatus.NEXT_GAME_READY to DeadlineKind.NEXT_GAME_OPT_IN,
            ),
            kinds.filterValues { it != null },
        )
    }

    @Test
    fun `backoff stays within its step and never exceeds the cap`() {
        val backoff = ReconnectBackoff(random = Random(7))
        repeat(200) { attempt ->
            val step = if (attempt >= 5) 30_000L else 1_000L shl attempt
            assertTrue(backoff.delayMs(attempt) in step / 2..step)
        }
    }

    @Test
    fun `a patch only touches the caller's own flags`() {
        val state = SharedSessionState(
            sessionId = SESSION_ID,
            selfId = JOINER_ID,
            server = snapshot(session()),
            pending = mapOf("k" to SessionPatch(ready = true, nextReady = true)),
        )
        val shown = state.snapshot!!.session
        assertTrue(shown.joinerReady && shown.joinerNextReady)
        assertFalse(shown.hostReady || shown.hostNextReady)
        assertEquals(SessionStatus.READY_CHECK, shown.status)
        assertFalse(state.server!!.session.joinerReady)
    }

    @Test
    fun `a stranger has no role and no patch applies`() {
        val state = SharedSessionState(SESSION_ID, "stranger", snapshot(session()), pending = mapOf("k" to SessionPatch(ready = true)))
        assertNull(state.role)
        assertEquals(state.server, state.snapshot)
        assertEquals(ParticipantRole.HOST, session().roleOf(HOST_ID))
    }

    @Test
    fun `a late response never resurrects a finished session`() {
        val finished = SharedSessionState(SESSION_ID, HOST_ID)
            .withServer(snapshot(session(status = SessionStatus.EXPIRED, updatedAt = 5)))
        val after = finished.withServer(snapshot(session(status = SessionStatus.READY_CHECK, updatedAt = 9)))
        assertEquals(SessionStatus.EXPIRED, after.server?.session?.status)
        assertTrue(after.isFinished)
        assertFalse(after.isActive)
    }
}
