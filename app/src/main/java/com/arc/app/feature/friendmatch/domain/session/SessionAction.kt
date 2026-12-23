package com.arc.app.feature.friendmatch.domain.session

/** Every session mutation either surface can make, one per contract §4 RPC. */
sealed interface SessionAction {
    data class SetReady(val ready: Boolean) : SessionAction
    data class SetJoinMethod(val method: JoinMethod) : SessionAction

    /** Carries a secret, so it is not a data class: a generated `toString` would print the code. */
    class SetGameCode(val gameNo: Int, val code: String, val password: String?) : SessionAction {
        override fun toString(): String = "SetGameCode(gameNo=$gameNo, code=[redacted])"
    }

    data object MarkInRoom : SessionAction
    data class StartGame(val gameNo: Int) : SessionAction
    data object SendInGameReminder : SessionAction
    data class SubmitResult(val gameNo: Int, val hostScore: Int, val joinerScore: Int) : SessionAction
    data class ConfirmResult(val gameNo: Int) : SessionAction
    data class DisputeResult(val gameNo: Int, val reason: String) : SessionAction
    data object StartNextGame : SessionAction
    data class RemoveParticipant(val userId: String) : SessionAction
    data object Leave : SessionAction
    data object Close : SessionAction
}

/** What a failed session call means to the caller. */
sealed interface SessionFailure {
    /** The server answered with a contract §5 code; [message] is safe to display. */
    data class Rejected(
        val code: FriendMatchErrorCode,
        val message: String,
        val retryAfterSeconds: Int?,
    ) : SessionFailure

    data object Network : SessionFailure
    data object Unauthorized : SessionFailure

    /** No shared session is open for this id, so there is nothing to act on. */
    data object NotOpen : SessionFailure
    data object Unknown : SessionFailure
}

sealed interface SessionResult<out T> {
    data class Success<T>(val value: T) : SessionResult<T>
    data class Failure(val failure: SessionFailure) : SessionResult<Nothing>
}

/**
 * The caller's own flags, shown while the RPC is in flight. Status, scores and the opponent's flags
 * are never guessed: only the server moves a session (contract §1).
 */
data class SessionPatch(
    val ready: Boolean? = null,
    val nextReady: Boolean? = null,
    val joinMethod: JoinMethod? = null,
)

internal fun SessionAction.optimisticPatch(): SessionPatch? = when (this) {
    is SessionAction.SetReady -> SessionPatch(ready = ready)
    is SessionAction.SetJoinMethod -> SessionPatch(joinMethod = method)
    SessionAction.StartNextGame -> SessionPatch(nextReady = true)
    else -> null
}

internal fun MatchSession.with(patch: SessionPatch, role: ParticipantRole): MatchSession {
    val isHost = role == ParticipantRole.HOST
    return copy(
        hostReady = if (isHost) patch.ready ?: hostReady else hostReady,
        joinerReady = if (isHost) joinerReady else patch.ready ?: joinerReady,
        hostNextReady = if (isHost) patch.nextReady ?: hostNextReady else hostNextReady,
        joinerNextReady = if (isHost) joinerNextReady else patch.nextReady ?: joinerNextReady,
        joinMethod = patch.joinMethod ?: joinMethod,
    )
}
