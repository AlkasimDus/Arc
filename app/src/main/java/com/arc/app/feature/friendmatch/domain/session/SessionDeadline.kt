package com.arc.app.feature.friendmatch.domain.session

/** The five server deadlines of contract §6, each with the lead time of its local reminder. */
enum class DeadlineKind(internal val reminderLeadMs: Long) {
    READY_CHECK(reminderLeadMs = 60_000L),

    /** 15-minute window: nudge five minutes in, while there is still time to share a code. */
    CODE_EXCHANGE(reminderLeadMs = 10 * 60_000L),

    /** Inactivity: no result submitted, so the server voids the attempt at the deadline. */
    IN_GAME_RESULT(reminderLeadMs = 5 * 60_000L),
    RESULT_CONFIRMATION(reminderLeadMs = 60_000L),
    NEXT_GAME_OPT_IN(reminderLeadMs = 60_000L),
}

/**
 * A server deadline as a client display hint. The reminder leads are UI choices, not contract
 * values, and nothing here decides expiry or an outcome — the server does (contract §1/§6).
 */
data class SessionDeadline(
    val kind: DeadlineKind,
    val expiresAtMs: Long,
) {
    val reminderAtMs: Long get() = expiresAtMs - kind.reminderLeadMs
}

/**
 * The deadline running in this state, or null when none is. `DISPUTED` never times out even though
 * the server row still carries the previous stage's `expires_at`, and neither do terminal states.
 */
fun MatchSession.deadline(): SessionDeadline? {
    val kind = when (status) {
        SessionStatus.READY_CHECK -> DeadlineKind.READY_CHECK
        SessionStatus.CODE_EXCHANGE -> DeadlineKind.CODE_EXCHANGE
        SessionStatus.IN_GAME -> DeadlineKind.IN_GAME_RESULT
        SessionStatus.RESULT_PENDING -> DeadlineKind.RESULT_CONFIRMATION
        SessionStatus.NEXT_GAME_READY -> DeadlineKind.NEXT_GAME_OPT_IN
        SessionStatus.DISPUTED,
        SessionStatus.COMPLETED,
        SessionStatus.CANCELED,
        SessionStatus.EXPIRED,
        -> return null
    }
    return SessionDeadline(kind, expiresAtMs ?: return null)
}
