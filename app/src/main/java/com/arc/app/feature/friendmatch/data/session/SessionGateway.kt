package com.arc.app.feature.friendmatch.data.session

import com.arc.app.feature.friendmatch.domain.session.RevealedCode
import com.arc.app.feature.friendmatch.domain.session.SessionAction
import com.arc.app.feature.friendmatch.domain.session.SessionFailure
import com.arc.app.feature.friendmatch.domain.session.SessionResult
import com.arc.app.feature.friendmatch.domain.session.SessionSnapshot
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.postgrest.postgrest
import io.ktor.http.fromHttpToGmtDate
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.IOException

/** Session RPCs (contract §4). Clients never write a table directly. */
interface SessionGateway {
    fun currentUserId(): String?

    suspend fun fetch(sessionId: String): SessionResult<SessionSnapshot>

    /** Success carries null when the response does not include a complete snapshot. */
    suspend fun submit(
        sessionId: String,
        action: SessionAction,
        idempotencyKey: String,
    ): SessionResult<SessionSnapshot?>

    suspend fun revealCode(
        sessionId: String,
        gameNo: Int,
        revealAttemptId: String,
    ): SessionResult<RevealedCode>
}

class SupabaseSessionGateway(
    private val supabase: SupabaseClient,
    private val clock: ServerClock,
) : SessionGateway {

    override fun currentUserId(): String? = supabase.auth.currentUserOrNull()?.id

    override suspend fun fetch(sessionId: String): SessionResult<SessionSnapshot> {
        val parameters = buildJsonObject { put("p_session_id", sessionId) }
        val result = call("fm_get_session", parameters, ::decodeSnapshotOrNull)
        return when (result) {
            is SessionResult.Failure -> result
            is SessionResult.Success ->
                result.value?.let { SessionResult.Success(it) } ?: SessionResult.Failure(SessionFailure.Unknown)
        }
    }

    override suspend fun submit(
        sessionId: String,
        action: SessionAction,
        idempotencyKey: String,
    ): SessionResult<SessionSnapshot?> =
        call(action.rpcName(), action.rpcParameters(sessionId, idempotencyKey), ::decodeSnapshotOrNull)

    override suspend fun revealCode(
        sessionId: String,
        gameNo: Int,
        revealAttemptId: String,
    ): SessionResult<RevealedCode> {
        val parameters = buildJsonObject {
            put("p_session_id", sessionId)
            put("p_game_no", gameNo)
            put("p_reveal_attempt_id", revealAttemptId)
        }
        return call("fm_get_game_code", parameters, ::decodeRevealedCode)
    }

    /** Exceptions are mapped, never logged: a decoder error message can quote the response body. */
    private suspend fun <T> call(
        function: String,
        parameters: JsonObject,
        decodeData: (JsonObject) -> T,
    ): SessionResult<T> = try {
        val response = supabase.postgrest.rpc(function = function, parameters = parameters)
        response.headers["Date"]
            ?.let { header -> runCatching { header.fromHttpToGmtDate().timestamp }.getOrNull() }
            ?.let(clock::observeServerDate)
        decodeEnvelope(response.data, decodeData)
    } catch (e: CancellationException) {
        throw e
    } catch (e: RestException) {
        SessionResult.Failure(
            when (e.statusCode) {
                HTTP_UNAUTHORIZED -> SessionFailure.Unauthorized
                in HTTP_SERVER_ERRORS -> SessionFailure.Network
                else -> SessionFailure.Unknown
            },
        )
    } catch (_: IOException) {
        SessionResult.Failure(SessionFailure.Network)
    } catch (_: Exception) {
        SessionResult.Failure(SessionFailure.Unknown)
    }

    private companion object {
        const val HTTP_UNAUTHORIZED = 401
        val HTTP_SERVER_ERRORS = 500..599
    }
}
