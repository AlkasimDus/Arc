package com.arc.app.feature.friendmatch.domain.session

/** Contract §2 — server-owned session state. Terminal states have no way out (§6). */
enum class SessionStatus(val isTerminal: Boolean = false) {
    READY_CHECK,
    CODE_EXCHANGE,
    IN_GAME,
    RESULT_PENDING,
    DISPUTED,
    NEXT_GAME_READY,
    COMPLETED(isTerminal = true),
    CANCELED(isTerminal = true),
    EXPIRED(isTerminal = true),
}

enum class GameAttemptStatus { READY, IN_PROGRESS, RESULT_PENDING, DISPUTED, CONFIRMED, VOID }

enum class SeriesFormat { SINGLE, BO3, BO5 }

enum class TeamType { DREAM_TEAM, AUTHENTIC_TEAM }

enum class ParticipantRole { HOST, JOINER }

enum class JoinMethod { OVERLAY, MANUAL }

/** Contract §5 — the complete application error-code set. */
enum class FriendMatchErrorCode {
    ROOM_FULL,
    ROOM_EXPIRED,
    PLATFORM_MISMATCH,
    BLOCKED,
    ALREADY_IN_SESSION,
    REQUEST_TAKEN,
    INVALID_CODE,
    NOT_PARTICIPANT,
    CODE_NOT_SHARED,
    INVALID_STATE,
    INVALID_GAME,
    RATE_LIMITED,
}

data class SessionPlayer(
    val userId: String,
    val displayName: String,
    val avatarUrl: String?,
)

data class MatchRules(
    val matchLengthMinutes: Int,
    val extraTime: Boolean,
    val penalties: Boolean,
    val maxSubstitutions: Int,
)

/** Contract §3 `MatchSession`. Secret-free by construction: there is no code field to leak. */
data class MatchSession(
    val sessionId: String,
    val host: SessionPlayer,
    val joiner: SessionPlayer,
    val seriesFormat: SeriesFormat,
    val teamType: TeamType,
    val rules: MatchRules,
    val status: SessionStatus,
    val hostReady: Boolean,
    val joinerReady: Boolean,
    val hostNextReady: Boolean,
    val joinerNextReady: Boolean,
    val joinMethod: JoinMethod?,
    val currentGameNo: Int,
    val maxGames: Int,
    val winsNeeded: Int,
    val hostSeriesWins: Int,
    val joinerSeriesWins: Int,
    val expiresAtMs: Long?,
    /** Identifies this server write. Compare for equality only — see [SharedSessionState]. */
    val updatedAtMicros: Long,
) {
    fun roleOf(userId: String?): ParticipantRole? = when (userId) {
        null -> null
        host.userId -> ParticipantRole.HOST
        joiner.userId -> ParticipantRole.JOINER
        else -> null
    }
}

/** Contract §3 `GameAttempt`. */
data class GameAttempt(
    val gameNo: Int,
    val attemptNo: Int,
    val status: GameAttemptStatus,
    val hostScore: Int?,
    val joinerScore: Int?,
    val submittedBy: String?,
)

/** The `{session, current_attempt}` pair every session RPC reports. */
data class SessionSnapshot(
    val session: MatchSession,
    val attempt: GameAttempt?,
)
