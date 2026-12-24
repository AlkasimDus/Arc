package com.arc.app.feature.friendmatch.ui.lobby

import com.arc.app.feature.friendmatch.ui.common.FriendMatchFailure
import com.arc.app.feature.friendmatch.ui.common.GameAttemptStatusUi
import com.arc.app.feature.friendmatch.ui.common.GameAttemptUi
import com.arc.app.feature.friendmatch.ui.common.JoinMethodUi
import com.arc.app.feature.friendmatch.ui.common.MatchSessionUi
import com.arc.app.feature.friendmatch.ui.common.NotCountedLabel
import com.arc.app.feature.friendmatch.ui.common.ParticipantRoleUi
import com.arc.app.feature.friendmatch.ui.common.PrivateGameCodeUi
import com.arc.app.feature.friendmatch.ui.common.SessionStatusUi
import com.arc.app.feature.friendmatch.ui.common.isValidGameCode
import com.arc.app.feature.friendmatch.ui.common.isValidRoomPassword

/** ARC-27 — Match Lobby state and pure decision helpers. */

/** Display-only hints taken from the frozen timeouts (§6); server owns expiry. */
const val ReadyCheckDisplaySeconds = 300L
const val CodeExchangeDisplaySeconds = 900L
const val ResultSubmitDisplaySeconds = 900L
const val ResultConfirmDisplaySeconds = 300L
const val NextGameOptInDisplaySeconds = 300L

/** Contract §8: reveal auto-hides after 30 seconds and on background/hide. */
const val CodeRevealAutoHideMillis = 30_000L

/** Preset quick chat; deliberately cannot carry code, password, or token strings. */
val PresetQuickChat: List<String> = listOf(
    "Ready when you are",
    "Joining the room now",
    "Give me a moment",
    "Code received, thanks",
    "Good game",
    "Ready for the next game?",
)

data class LobbyUiState(
    val session: MatchSessionUi? = null,
    val attempt: GameAttemptUi? = null,
    val currentUserId: String? = null,
    val isLoading: Boolean = true,
    val reconnecting: Boolean = false,
    val failure: FriendMatchFailure? = null,
    /** Memory-only secret from an explicit reveal call — never persisted. */
    val revealedCode: PrivateGameCodeUi? = null,
    val revealedAtMillis: Long? = null,
    val isBackgrounded: Boolean = false,
    val joinMethod: JoinMethodUi = JoinMethodUi.MANUAL,
    val codeEntry: String = "",
    val passwordEntry: String = "",
    val codeInputError: String? = null,
    val disputeReason: String = "",
    val quickChat: List<String> = emptyList(),
    val pendingAction: String? = null,
    val confirmLeave: Boolean = false,
    val confirmClose: Boolean = false,
    val confirmRemove: Boolean = false,
    val overlayPromptShown: Boolean = false,
    val announcement: String? = null,
)

sealed interface LobbyIntent {
    data class OpenSession(val sessionId: String) : LobbyIntent
    data object Load : LobbyIntent
    data object Refresh : LobbyIntent
    data object Reconnect : LobbyIntent
    data class Snapshot(val session: MatchSessionUi, val attempt: GameAttemptUi?) : LobbyIntent
    data class Failed(val failure: FriendMatchFailure) : LobbyIntent
    data class SetReady(val ready: Boolean, val idempotencyKey: String) : LobbyIntent
    data class SetJoinMethod(val method: JoinMethodUi, val idempotencyKey: String) : LobbyIntent
    data class SetCodeEntry(val code: String) : LobbyIntent
    data class SetPasswordEntry(val password: String) : LobbyIntent
    data class SetHostCode(val code: String, val password: String?, val idempotencyKey: String) : LobbyIntent
    data object CodeInputInvalid : LobbyIntent
    data class RevealCode(val revealAttemptId: String) : LobbyIntent
    data class CodeRevealed(val code: PrivateGameCodeUi, val nowMillis: Long) : LobbyIntent
    data object AutoHideCode : LobbyIntent
    data object Backgrounded : LobbyIntent
    data object Foregrounded : LobbyIntent
    data object CopyCode : LobbyIntent
    data class MarkInRoom(val idempotencyKey: String) : LobbyIntent
    data class StartGame(val idempotencyKey: String) : LobbyIntent
    data class SendReminder(val idempotencyKey: String) : LobbyIntent
    data class RequestRemoveParticipant(val idempotencyKey: String) : LobbyIntent
    data class RemoveParticipant(val userId: String, val idempotencyKey: String) : LobbyIntent
    data class Leave(val idempotencyKey: String) : LobbyIntent
    data class Close(val idempotencyKey: String) : LobbyIntent
    data class SubmitResult(val hostScore: Int, val joinerScore: Int, val idempotencyKey: String) : LobbyIntent
    data class ConfirmResult(val idempotencyKey: String) : LobbyIntent
    data class DisputeResult(val reason: String, val idempotencyKey: String) : LobbyIntent
    data class StartNextGame(val idempotencyKey: String) : LobbyIntent
    data class QuickChatSelected(val message: String) : LobbyIntent
    data class SetDisputeReason(val reason: String) : LobbyIntent
    data object AskLeave : LobbyIntent
    data object AskClose : LobbyIntent
    data object AskRemove : LobbyIntent
    data object DismissConfirm : LobbyIntent
    data object ActionFinished : LobbyIntent
}

/** The 30-second visibility window for a revealed code, cleared on background/hide. */
fun visibleRevealedCode(state: LobbyUiState, nowMillis: Long): PrivateGameCodeUi? {
    val code = state.revealedCode ?: return null
    val revealedAt = state.revealedAtMillis ?: return null
    if (state.isBackgrounded) return null
    if (nowMillis - revealedAt >= CodeRevealAutoHideMillis) return null
    val session = state.session ?: return null
    if (session.status != SessionStatusUi.CODE_EXCHANGE && session.status != SessionStatusUi.IN_GAME) return null
    if (code.sessionId != session.sessionId || code.gameNo != session.currentGameNo) return null
    return code
}

/** Fully masked until an explicit reveal; no partial code leak. */
fun maskGameCode(): String = "•••• ••••"

fun validateHostCode(code: String, password: String?): String? = when {
    !isValidGameCode(code) -> "Enter exactly 8 digits, keeping leading zeroes."
    !isValidRoomPassword(password) -> "Password must be 1–64 printable characters."
    else -> null
}

fun lobbyRole(state: LobbyUiState): ParticipantRoleUi? = state.session?.roleFor(state.currentUserId)

fun canSetCode(state: LobbyUiState): Boolean =
    lobbyRole(state) == ParticipantRoleUi.HOST && state.session?.status == SessionStatusUi.CODE_EXCHANGE

fun canRevealCode(state: LobbyUiState): Boolean =
    lobbyRole(state) == ParticipantRoleUi.JOINER &&
        (state.session?.status == SessionStatusUi.CODE_EXCHANGE || state.session?.status == SessionStatusUi.IN_GAME)

fun canSubmitResult(state: LobbyUiState): Boolean {
    val session = state.session ?: return false
    val role = lobbyRole(state) ?: return false
    val attempt = state.attempt
    return session.status == SessionStatusUi.IN_GAME &&
        (attempt == null || attempt.status == GameAttemptStatusUi.IN_PROGRESS || attempt.status == GameAttemptStatusUi.READY)
}

fun canConfirmOrDispute(state: LobbyUiState): Boolean {
    val session = state.session ?: return false
    val userId = state.currentUserId ?: return false
    val attempt = state.attempt ?: return false
    return session.status == SessionStatusUi.RESULT_PENDING &&
        attempt.status == GameAttemptStatusUi.RESULT_PENDING &&
        attempt.submittedBy != null &&
        attempt.submittedBy != userId &&
        lobbyRole(state) != null
}

fun canStartGame(state: LobbyUiState): Boolean {
    val session = state.session ?: return false
    return lobbyRole(state) == ParticipantRoleUi.HOST &&
        session.status == SessionStatusUi.CODE_EXCHANGE &&
        session.hostReady && session.joinerReady
}

/** Only before any code reveal or game start (§4). */
fun canRemoveParticipant(state: LobbyUiState): Boolean {
    val session = state.session ?: return false
    val codeRevealed = state.revealedCode != null || state.session?.joinMethod == JoinMethodUi.OVERLAY
    return lobbyRole(state) == ParticipantRoleUi.HOST &&
        session.status == SessionStatusUi.READY_CHECK &&
        !codeRevealed
}

fun statusDisplayLabel(status: SessionStatusUi): String = when (status) {
    SessionStatusUi.READY_CHECK -> "Ready check"
    SessionStatusUi.CODE_EXCHANGE -> "Code exchange"
    SessionStatusUi.IN_GAME -> "In game"
    SessionStatusUi.RESULT_PENDING -> "Result needs confirmation"
    SessionStatusUi.DISPUTED -> "Result disputed — $NotCountedLabel"
    SessionStatusUi.NEXT_GAME_READY -> "Next game ready"
    SessionStatusUi.COMPLETED -> "Series complete"
    SessionStatusUi.CANCELED -> "Match canceled"
    SessionStatusUi.EXPIRED -> "Match expired"
}

fun attemptDisplayLabel(attempt: GameAttemptUi?): String = when (attempt?.status) {
    null -> "Waiting for game"
    GameAttemptStatusUi.READY -> "Ready"
    GameAttemptStatusUi.IN_PROGRESS -> "In progress"
    GameAttemptStatusUi.RESULT_PENDING -> "Proposed result · $NotCountedLabel"
    GameAttemptStatusUi.DISPUTED -> "Disputed · $NotCountedLabel"
    GameAttemptStatusUi.CONFIRMED -> "Confirmed"
    GameAttemptStatusUi.VOID -> "Void · $NotCountedLabel"
}

fun resultFeedback(state: LobbyUiState): String? {
    val attempt = state.attempt ?: return null
    return when (attempt.status) {
        GameAttemptStatusUi.RESULT_PENDING -> "Score ${attempt.hostScore ?: "?"}–${attempt.joinerScore ?: "?"} proposed. $NotCountedLabel until the opponent confirms."
        GameAttemptStatusUi.DISPUTED -> "Result disputed. $NotCountedLabel; waiting for moderator resolution."
        GameAttemptStatusUi.VOID -> "Attempt timed out or voided. $NotCountedLabel; retry the same game."
        GameAttemptStatusUi.CONFIRMED -> "Result confirmed: ${attempt.hostScore}–${attempt.joinerScore}."
        else -> null
    }
}

fun displayDeadlineSeconds(status: SessionStatusUi): Long? = when (status) {
    SessionStatusUi.READY_CHECK -> ReadyCheckDisplaySeconds
    SessionStatusUi.CODE_EXCHANGE -> CodeExchangeDisplaySeconds
    SessionStatusUi.IN_GAME -> ResultSubmitDisplaySeconds
    SessionStatusUi.RESULT_PENDING -> ResultConfirmDisplaySeconds
    SessionStatusUi.NEXT_GAME_READY -> NextGameOptInDisplaySeconds
    else -> null
}

fun reduceLobby(state: LobbyUiState, intent: LobbyIntent): LobbyUiState = when (intent) {
    is LobbyIntent.OpenSession -> state.copy(isLoading = true, failure = null, revealedCode = null, revealedAtMillis = null)
    LobbyIntent.Load, LobbyIntent.Refresh -> state.copy(isLoading = true, failure = null)
    LobbyIntent.Reconnect -> state.copy(reconnecting = true, failure = null, announcement = "Reconnecting…")
    is LobbyIntent.Snapshot -> state.copy(
        session = intent.session,
        attempt = intent.attempt,
        isLoading = false,
        reconnecting = false,
        failure = null,
        // A new logical game or state clears any previously revealed secret.
        revealedCode = if (state.revealedCode?.gameNo == intent.session.currentGameNo &&
            state.revealedCode?.sessionId == intent.session.sessionId
        ) state.revealedCode else null,
        revealedAtMillis = null,
    )
    is LobbyIntent.Failed -> state.copy(
        isLoading = false,
        reconnecting = false,
        failure = intent.failure,
        pendingAction = null,
        announcement = "Match action failed",
    )
    is LobbyIntent.SetReady -> state.copy(pendingAction = "ready")
    is LobbyIntent.SetJoinMethod -> state.copy(
        joinMethod = intent.method,
        pendingAction = "join_method",
        announcement = "Join method set to ${intent.method.wire}",
    )
    is LobbyIntent.SetCodeEntry -> state.copy(
        codeEntry = intent.code.filter { it in '0'..'9' }.take(8),
        codeInputError = null,
    )
    is LobbyIntent.SetPasswordEntry -> state.copy(
        passwordEntry = intent.password,
        codeInputError = null,
    )
    is LobbyIntent.SetHostCode -> {
        val error = validateHostCode(intent.code, intent.password)
        if (error != null) {
            state.copy(codeInputError = error, announcement = error)
        } else {
            state.copy(
                codeInputError = null,
                codeEntry = "",
                passwordEntry = "",
                pendingAction = "set_code",
                announcement = "Code submitted",
            )
        }
    }
    LobbyIntent.CodeInputInvalid -> state.copy(
        codeInputError = "Enter exactly 8 digits, keeping leading zeroes.",
        announcement = "Invalid room code",
    )
    is LobbyIntent.RevealCode -> state.copy(pendingAction = "reveal_code")
    is LobbyIntent.CodeRevealed -> state.copy(
        revealedCode = intent.code,
        revealedAtMillis = intent.nowMillis,
        isBackgrounded = false,
        pendingAction = null,
        announcement = "Code revealed. It hides automatically after 30 seconds.",
    )
    LobbyIntent.AutoHideCode, LobbyIntent.Backgrounded -> state.copy(
        revealedCode = null,
        revealedAtMillis = null,
        isBackgrounded = true,
    )
    LobbyIntent.Foregrounded -> state.copy(
        revealedCode = null,
        revealedAtMillis = null,
        isBackgrounded = false,
    )
    LobbyIntent.CopyCode -> state.copy(announcement = "Code copied")
    is LobbyIntent.MarkInRoom -> state.copy(pendingAction = "mark_in_room")
    is LobbyIntent.StartGame -> state.copy(pendingAction = "start_game")
    is LobbyIntent.SendReminder -> state.copy(pendingAction = "reminder")
    is LobbyIntent.RequestRemoveParticipant -> state.copy(pendingAction = "remove", confirmRemove = true)
    is LobbyIntent.RemoveParticipant -> state.copy(pendingAction = "remove", confirmRemove = false)
    is LobbyIntent.Leave -> state.copy(pendingAction = "leave", confirmLeave = false, revealedCode = null, revealedAtMillis = null)
    is LobbyIntent.Close -> state.copy(pendingAction = "close", confirmClose = false, revealedCode = null, revealedAtMillis = null)
    is LobbyIntent.SubmitResult -> state.copy(
        pendingAction = "submit_result",
        announcement = "Proposed result submitted. Waiting for confirmation.",
    )
    is LobbyIntent.ConfirmResult -> state.copy(pendingAction = "confirm_result", announcement = "Result confirmed")
    is LobbyIntent.DisputeResult -> state.copy(
        pendingAction = "dispute_result",
        disputeReason = "",
        announcement = "Result disputed",
    )
    is LobbyIntent.StartNextGame -> state.copy(pendingAction = "next_game")
    is LobbyIntent.QuickChatSelected -> state.copy(
        quickChat = (state.quickChat + intent.message).takeLast(12),
        announcement = "Quick chat: ${intent.message}",
    )
    is LobbyIntent.SetDisputeReason -> state.copy(disputeReason = intent.reason.take(500))
    LobbyIntent.AskLeave -> state.copy(confirmLeave = true)
    LobbyIntent.AskClose -> state.copy(confirmClose = true)
    LobbyIntent.AskRemove -> state.copy(confirmRemove = true)
    LobbyIntent.DismissConfirm -> state.copy(confirmLeave = false, confirmClose = false, confirmRemove = false)
    LobbyIntent.ActionFinished -> state.copy(pendingAction = null)
}
