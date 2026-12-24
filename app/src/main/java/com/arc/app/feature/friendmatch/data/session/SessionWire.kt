package com.arc.app.feature.friendmatch.data.session

import com.arc.app.feature.friendmatch.domain.session.FriendMatchErrorCode
import com.arc.app.feature.friendmatch.domain.session.GameAttempt
import com.arc.app.feature.friendmatch.domain.session.GameAttemptStatus
import com.arc.app.feature.friendmatch.domain.session.JoinMethod
import com.arc.app.feature.friendmatch.domain.session.MatchRules
import com.arc.app.feature.friendmatch.domain.session.MatchSession
import com.arc.app.feature.friendmatch.domain.session.RevealedCode
import com.arc.app.feature.friendmatch.domain.session.SeriesFormat
import com.arc.app.feature.friendmatch.domain.session.SessionAction
import com.arc.app.feature.friendmatch.domain.session.SessionFailure
import com.arc.app.feature.friendmatch.domain.session.SessionPlayer
import com.arc.app.feature.friendmatch.domain.session.SessionResult
import com.arc.app.feature.friendmatch.domain.session.SessionSnapshot
import com.arc.app.feature.friendmatch.domain.session.SessionStatus
import com.arc.app.feature.friendmatch.domain.session.TeamType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.put
import kotlin.time.Instant

internal val sessionJson = Json { ignoreUnknownKeys = true }

@Serializable
internal data class EnvelopeWire(
    val ok: Boolean,
    val data: JsonElement? = null,
    val error: ErrorWire? = null,
)

@Serializable
internal data class ErrorWire(
    val code: String,
    val message: String = "",
    @SerialName("retry_after_seconds") val retryAfterSeconds: Int? = null,
)

@Serializable
internal data class PlayerWire(
    @SerialName("user_id") val userId: String,
    @SerialName("display_name") val displayName: String,
    @SerialName("avatar_url") val avatarUrl: String? = null,
)

@Serializable
internal data class RulesWire(
    @SerialName("match_length_minutes") val matchLengthMinutes: Int,
    @SerialName("extra_time") val extraTime: Boolean,
    val penalties: Boolean,
    @SerialName("max_substitutions") val maxSubstitutions: Int,
)

@Serializable
internal data class SessionWire(
    @SerialName("session_id") val sessionId: String,
    val host: PlayerWire,
    val joiner: PlayerWire,
    @SerialName("series_format") val seriesFormat: SeriesFormat,
    @SerialName("team_type") val teamType: TeamType,
    val rules: RulesWire,
    val status: SessionStatus,
    @SerialName("host_ready") val hostReady: Boolean,
    @SerialName("joiner_ready") val joinerReady: Boolean,
    @SerialName("host_next_ready") val hostNextReady: Boolean,
    @SerialName("joiner_next_ready") val joinerNextReady: Boolean,
    @SerialName("join_method") val joinMethod: JoinMethod? = null,
    @SerialName("current_game_no") val currentGameNo: Int,
    @SerialName("max_games") val maxGames: Int,
    @SerialName("wins_needed") val winsNeeded: Int,
    @SerialName("host_series_wins") val hostSeriesWins: Int,
    @SerialName("joiner_series_wins") val joinerSeriesWins: Int,
    @SerialName("expires_at") val expiresAt: String? = null,
    @SerialName("updated_at") val updatedAt: String,
)

@Serializable
internal data class AttemptWire(
    @SerialName("game_no") val gameNo: Int,
    @SerialName("attempt_no") val attemptNo: Int,
    val status: GameAttemptStatus,
    @SerialName("host_score") val hostScore: Int? = null,
    @SerialName("joiner_score") val joinerScore: Int? = null,
    @SerialName("submitted_by") val submittedBy: String? = null,
)

@Serializable
private data class GameCodeWire(
    @SerialName("game_no") val gameNo: Int,
    val code: String,
    val password: String? = null,
    @SerialName("revealed_at") val revealedAt: String,
    @SerialName("expires_at") val expiresAt: String,
) {
    /** The generated one would print the code. */
    override fun toString(): String = "GameCodeWire(gameNo=$gameNo, code=[redacted])"
}

/** RFC 3339 → epoch microseconds, keeping the full precision of a Postgres `timestamptz`. */
internal fun parseTimestampMicros(raw: String): Long? {
    val instant = Instant.parseOrNull(raw) ?: return null
    return instant.epochSeconds * 1_000_000L + instant.nanosecondsOfSecond / 1_000
}

private fun requireTimestampMicros(raw: String): Long =
    parseTimestampMicros(raw) ?: throw SerializationException("Malformed server timestamp")

private fun PlayerWire.toDomain() = SessionPlayer(userId, displayName, avatarUrl)

internal fun SessionWire.toDomain() = MatchSession(
    sessionId = sessionId,
    host = host.toDomain(),
    joiner = joiner.toDomain(),
    seriesFormat = seriesFormat,
    teamType = teamType,
    rules = MatchRules(
        matchLengthMinutes = rules.matchLengthMinutes,
        extraTime = rules.extraTime,
        penalties = rules.penalties,
        maxSubstitutions = rules.maxSubstitutions,
    ),
    status = status,
    hostReady = hostReady,
    joinerReady = joinerReady,
    hostNextReady = hostNextReady,
    joinerNextReady = joinerNextReady,
    joinMethod = joinMethod,
    currentGameNo = currentGameNo,
    maxGames = maxGames,
    winsNeeded = winsNeeded,
    hostSeriesWins = hostSeriesWins,
    joinerSeriesWins = joinerSeriesWins,
    expiresAtMs = expiresAt?.let { requireTimestampMicros(it) / 1_000L },
    updatedAtMicros = requireTimestampMicros(updatedAt),
)

internal fun AttemptWire.toDomain() = GameAttempt(gameNo, attemptNo, status, hostScore, joinerScore, submittedBy)

/** Unwraps the contract §1 envelope. An error code outside §5 is a contract breach → `Unknown`. */
internal fun <T> decodeEnvelope(body: String, decodeData: (JsonObject) -> T): SessionResult<T> {
    val envelope = sessionJson.decodeFromString<EnvelopeWire>(body)
    if (envelope.ok) {
        val data = envelope.data as? JsonObject ?: throw SerializationException("Envelope without data")
        return SessionResult.Success(decodeData(data))
    }
    val error = envelope.error
    val code = FriendMatchErrorCode.entries.firstOrNull { it.name == error?.code }
        ?: return SessionResult.Failure(SessionFailure.Unknown)
    return SessionResult.Failure(
        SessionFailure.Rejected(code, error?.message.orEmpty(), error?.retryAfterSeconds),
    )
}

/**
 * Null when the response does not carry the whole `{session, attempt}` pair: `{"changed":true}`
 * receipts, and `fm_set_game_code`, which returns the session alone. The caller then refetches
 * rather than showing a session next to a guessed attempt.
 */
internal fun decodeSnapshotOrNull(data: JsonObject): SessionSnapshot? {
    val session = data["session"] ?: return null
    val attemptKey = listOf("current_attempt", "attempt").firstOrNull { it in data } ?: return null
    return SessionSnapshot(
        session = sessionJson.decodeFromJsonElement<SessionWire>(session).toDomain(),
        attempt = sessionJson.decodeFromJsonElement<AttemptWire?>(data.getValue(attemptKey))?.toDomain(),
    )
}

internal fun decodeRevealedCode(data: JsonObject): RevealedCode {
    val wire = sessionJson.decodeFromJsonElement<GameCodeWire>(data)
    // Both stamps are the server's, so the difference is immune to device clock skew.
    val lifetimeMicros = requireTimestampMicros(wire.expiresAt) - requireTimestampMicros(wire.revealedAt)
    return RevealedCode(wire.gameNo, wire.code, wire.password, visibleForMs = lifetimeMicros / 1_000L)
}

/** Contract §4 function name and arguments, without the session id and key every mutation takes. */
internal fun SessionAction.rpcName(): String = when (this) {
    is SessionAction.SetReady -> "fm_set_ready"
    is SessionAction.SetJoinMethod -> "fm_set_join_method"
    is SessionAction.SetGameCode -> "fm_set_game_code"
    SessionAction.MarkInRoom -> "fm_mark_in_room"
    is SessionAction.StartGame -> "fm_start_game"
    SessionAction.SendInGameReminder -> "fm_send_in_game_reminder"
    is SessionAction.SubmitResult -> "fm_submit_result"
    is SessionAction.ConfirmResult -> "fm_confirm_result"
    is SessionAction.DisputeResult -> "fm_dispute_result"
    SessionAction.StartNextGame -> "fm_start_next_game"
    is SessionAction.RemoveParticipant -> "fm_remove_participant"
    SessionAction.Leave -> "fm_leave_session"
    SessionAction.Close -> "fm_close_session"
}

internal fun SessionAction.rpcParameters(sessionId: String, idempotencyKey: String): JsonObject =
    buildJsonObject {
        put("p_session_id", sessionId)
        putArguments(this@rpcParameters)
        put("p_idempotency_key", idempotencyKey)
    }

private fun JsonObjectBuilder.putArguments(action: SessionAction) {
    when (action) {
        is SessionAction.SetReady -> put("p_ready", action.ready)
        is SessionAction.SetJoinMethod -> put("p_join_method", action.method.name)
        is SessionAction.SetGameCode -> {
            put("p_game_no", action.gameNo)
            put("p_code", action.code)
            put("p_password", action.password)
        }
        is SessionAction.StartGame -> put("p_game_no", action.gameNo)
        is SessionAction.SubmitResult -> {
            put("p_game_no", action.gameNo)
            put("p_host_score", action.hostScore)
            put("p_joiner_score", action.joinerScore)
        }
        is SessionAction.ConfirmResult -> put("p_game_no", action.gameNo)
        is SessionAction.DisputeResult -> {
            put("p_game_no", action.gameNo)
            put("p_reason", action.reason)
        }
        is SessionAction.RemoveParticipant -> put("p_user_id", action.userId)
        SessionAction.MarkInRoom,
        SessionAction.SendInGameReminder,
        SessionAction.StartNextGame,
        SessionAction.Leave,
        SessionAction.Close,
        -> Unit
    }
}
