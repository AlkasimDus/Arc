package com.arc.app.feature.friendmatch.data.session

import com.arc.app.feature.friendmatch.domain.session.FriendMatchErrorCode
import com.arc.app.feature.friendmatch.domain.session.GameAttemptStatus
import com.arc.app.feature.friendmatch.domain.session.JoinMethod
import com.arc.app.feature.friendmatch.domain.session.SessionAction
import com.arc.app.feature.friendmatch.domain.session.SessionFailure
import com.arc.app.feature.friendmatch.domain.session.SessionResult
import com.arc.app.feature.friendmatch.domain.session.SessionStatus
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The payloads are the contract §3 examples, in the shape the ARC-19 RPCs emit them. */
class SessionWireTest {

    private val player = { id: String ->
        """{"user_id":"$id","display_name":"P $id","avatar_url":null,"region":null,"language":null}"""
    }
    private val sessionBody =
        """{"session_id":"$SESSION_ID","listing_id":null,"request_id":"r","host":${player("h")},""" +
            """"joiner":${player("j")},"platform":"EFOOTBALL_ANDROID","series_format":"BO3",""" +
            """"team_type":"DREAM_TEAM","rules":{"match_length_minutes":10,"extra_time":false,""" +
            """"penalties":false,"max_substitutions":5},"status":"READY_CHECK","host_ready":true,""" +
            """"joiner_ready":false,"host_next_ready":false,"joiner_next_ready":false,"join_method":null,""" +
            """"current_game_no":1,"max_games":3,"wins_needed":2,"host_series_wins":0,"joiner_series_wins":0,""" +
            """"series_result":null,"expires_at":"2026-12-19T12:05:00Z","created_at":"2026-12-19T12:00:00Z",""" +
            """"updated_at":"2026-12-19T12:00:00.123456+00:00"}"""
    private val attemptBody =
        """{"session_id":"$SESSION_ID","game_no":1,"attempt_no":2,"status":"RESULT_PENDING","host_score":2,""" +
            """"joiner_score":1,"submitted_by":"h","confirmed_at":null,"voided_at":null}"""

    private fun decode(data: String) =
        (decodeEnvelope("""{"ok":true,"data":$data}""", ::decodeSnapshotOrNull) as SessionResult.Success).value

    @Test
    fun `session and attempt decode under either attempt key`() {
        listOf("current_attempt", "attempt").forEach { key ->
            val snapshot = decode("""{"session":$sessionBody,"$key":$attemptBody}""")!!
            assertEquals(SessionStatus.READY_CHECK, snapshot.session.status)
            assertTrue(snapshot.session.hostReady)
            assertEquals(1_797_681_900_000L, snapshot.session.expiresAtMs)
            assertEquals(GameAttemptStatus.RESULT_PENDING, snapshot.attempt?.status)
            assertEquals(2, snapshot.attempt?.attemptNo)
        }
        assertNull(decode("""{"session":$sessionBody,"current_attempt":null}""")!!.attempt)
    }

    @Test
    fun `receipts and partial answers ask for a refetch`() {
        assertNull(decode("""{"changed":true}"""))
        assertNull(decode("""{"session":$sessionBody}"""))
    }

    @Test
    fun `timestamps keep microseconds and accept every zone spelling`() {
        val expected = 1_797_681_600_123_456L
        assertEquals(expected, parseTimestampMicros("2026-12-19T12:00:00.123456Z"))
        assertEquals(expected, parseTimestampMicros("2026-12-19T12:00:00.123456+00:00"))
        assertEquals(expected, parseTimestampMicros("2026-12-19T13:00:00.123456+01:00"))
        assertNull(parseTimestampMicros("yesterday"))
    }

    @Test
    fun `contract errors keep their code and anything else is unknown`() {
        fun failure(code: String) = (
            decodeEnvelope(
                """{"ok":false,"error":{"code":"$code","message":"m","retryable":true,"retry_after_seconds":60}}""",
                ::decodeSnapshotOrNull,
            ) as SessionResult.Failure
            ).failure
        assertEquals(SessionFailure.Rejected(FriendMatchErrorCode.RATE_LIMITED, "m", 60), failure("RATE_LIMITED"))
        assertEquals(SessionFailure.Unknown, failure("MADE_UP"))
    }

    @Test
    fun `a revealed code keeps its leading zero and the server lifetime`() {
        val result = decodeEnvelope(
            """{"ok":true,"data":{"session_id":"$SESSION_ID","game_no":1,"code":"01234567","password":null,""" +
                """"revealed_at":"2026-12-19T12:01:00Z","expires_at":"2026-12-19T12:01:20Z"}}""",
            ::decodeRevealedCode,
        )
        val code = (result as SessionResult.Success).value
        assertEquals("01234567", code.code)
        assertEquals(20_000L, code.visibleForMs)
        assertFalse(code.toString().contains("01234567"))
    }

    @Test
    fun `every action sends its frozen rpc name and the full argument list`() {
        val calls = listOf(
            SessionAction.SetReady(true) to ("fm_set_ready" to setOf("p_ready")),
            SessionAction.SetJoinMethod(JoinMethod.MANUAL) to ("fm_set_join_method" to setOf("p_join_method")),
            SessionAction.SetGameCode(1, "01234567", null) to
                ("fm_set_game_code" to setOf("p_game_no", "p_code", "p_password")),
            SessionAction.MarkInRoom to ("fm_mark_in_room" to emptySet()),
            SessionAction.StartGame(1) to ("fm_start_game" to setOf("p_game_no")),
            SessionAction.SendInGameReminder to ("fm_send_in_game_reminder" to emptySet()),
            SessionAction.SubmitResult(1, 2, 1) to
                ("fm_submit_result" to setOf("p_game_no", "p_host_score", "p_joiner_score")),
            SessionAction.ConfirmResult(1) to ("fm_confirm_result" to setOf("p_game_no")),
            SessionAction.DisputeResult(1, "why") to ("fm_dispute_result" to setOf("p_game_no", "p_reason")),
            SessionAction.StartNextGame to ("fm_start_next_game" to emptySet()),
            SessionAction.RemoveParticipant("j") to ("fm_remove_participant" to setOf("p_user_id")),
            SessionAction.Leave to ("fm_leave_session" to emptySet()),
            SessionAction.Close to ("fm_close_session" to emptySet()),
        )
        calls.forEach { (action, expected) ->
            val parameters = action.rpcParameters(SESSION_ID, "key")
            assertEquals(expected.first, action.rpcName())
            assertEquals(expected.second + setOf("p_session_id", "p_idempotency_key"), parameters.keys)
        }
        // PostgREST needs the argument present even when it is null; there are no defaults (§4).
        val setCode = SessionAction.SetGameCode(1, "01234567", null).rpcParameters(SESSION_ID, "key")
        assertEquals(JsonNull, setCode["p_password"])
        assertEquals(JsonPrimitive("01234567"), setCode["p_code"])
    }
}
