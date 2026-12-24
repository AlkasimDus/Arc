package com.arc.app.feature.friendmatch.domain.session

enum class SessionConnection { CONNECTING, LIVE, RECONNECTING, CLOSED }

/** A reveal, held only by the code vault. Not a data class, so logging one cannot print the code. */
class RevealedCode(
    val gameNo: Int,
    val code: String,
    val password: String?,
    /** Server-granted lifetime of this reveal. */
    val visibleForMs: Long,
) {
    override fun toString(): String = "RevealedCode(gameNo=$gameNo, code=[redacted])"
}

/**
 * What the app and the overlay both render. It holds no secret.
 *
 * [server] is the last authoritative snapshot and [snapshot] is that plus the caller's in-flight
 * patches, so a rolled-back or superseded guess disappears without any undo step.
 *
 * Snapshots are not ordered by `updated_at`. Postgres `now()` is the transaction *start* time, so
 * when both players act at once the later commit can carry the earlier timestamp. The repository
 * runs one session RPC at a time instead, which makes arrival order the true order.
 */
data class SharedSessionState(
    val sessionId: String,
    val selfId: String?,
    val server: SessionSnapshot? = null,
    val connection: SessionConnection = SessionConnection.CONNECTING,
    val dueReminder: DeadlineKind? = null,
    val failure: SessionFailure? = null,
    /** Membership was refused; the shared subscription is gone and will not come back by itself. */
    val accessLost: Boolean = false,
    internal val pending: Map<String, SessionPatch> = emptyMap(),
) {
    val role: ParticipantRole? get() = server?.session?.roleOf(selfId)
    val deadline: SessionDeadline? get() = server?.session?.deadline()

    /** True once nothing more can happen to this session. */
    val isFinished: Boolean get() = accessLost || server?.session?.status?.isTerminal == true

    /** A live session the overlay may be shown for (contract §8). */
    val isActive: Boolean get() = server != null && !isFinished

    val snapshot: SessionSnapshot?
        get() {
            val base = server ?: return null
            val role = role ?: return base
            if (base.session.status.isTerminal || pending.isEmpty()) return base
            return base.copy(
                session = pending.values.fold(base.session) { session, patch -> session.with(patch, role) },
            )
        }

    internal fun withServer(incoming: SessionSnapshot): SharedSessionState = when {
        incoming.session.sessionId != sessionId -> this
        // Terminal states are absorbing (§6): a late response never resurrects a session.
        server?.session?.status?.isTerminal == true && !incoming.session.status.isTerminal -> this
        else -> copy(server = incoming, failure = null)
    }
}
