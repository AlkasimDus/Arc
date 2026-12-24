package com.arc.app.feature.friendmatch.overlay.ui

import com.arc.app.feature.friendmatch.domain.session.MatchRules
import com.arc.app.feature.friendmatch.overlay.onboarding.OverlayRemoteConfigSnapshot
import com.arc.app.feature.friendmatch.overlay.onboarding.isOverlayEffectivelyEnabled
import com.arc.app.feature.friendmatch.ui.common.FriendMatchErrorCode
import com.arc.app.feature.friendmatch.ui.common.OverlayPanelUi
import com.arc.app.feature.friendmatch.ui.common.OverlaySurfaceUi
import com.arc.app.feature.friendmatch.ui.common.ParticipantRoleUi
import com.arc.app.feature.friendmatch.ui.common.PrivateGameCodeUi
import com.arc.app.feature.friendmatch.ui.common.SessionStatusUi
import com.arc.app.feature.friendmatch.ui.common.isValidRoomPassword

/**
 * ARC-32 — contract §8 overlay state/action contract.
 *
 * Field names match `OverlayUiState` in docs/contracts/friend-match.md exactly.
 * Overlay presentation is LOCAL state layered on server `server_status`; it
 * never becomes server authority and never acts without participant membership.
 *
 * Window-host note (ARC-33): the window that hosts [OverlayWidgetContent] must
 * apply the secure window flag and obscured-touch filtering on sensitive
 * surfaces, and treat screenshot protection as defense-in-depth, not a
 * guarantee. Secrets in [OverlaySecretMemory] are strictly in-memory: never
 * saved state, Room, DataStore, notifications, analytics, or logs.
 */
data class OverlayUiState(
    val surface: OverlaySurfaceUi = OverlaySurfaceUi.HIDDEN,
    val panel: OverlayPanelUi? = null,
    val session_id: String? = null,
    val server_status: SessionStatusUi? = null,
    val role: ParticipantRoleUi? = null,
    val is_code_revealed: Boolean = false,
    val expires_at: String? = null,
    val error_code: FriendMatchErrorCode? = null,
    // Local-only presentation state (not part of the wire contract).
    val last_interaction_millis: Long = 0L,
    val end_session_confirmation: Boolean = false,
    val match: OverlayMatchUi = OverlayMatchUi(),
    val local: OverlayLocalUi = OverlayLocalUi(),
)

/** The match as this player sees it. Secret-free. */
data class OverlayMatchUi(
    val opponentName: String = "",
    val ownWins: Int = 0,
    val opponentWins: Int = 0,
    val gameNo: Int = 1,
    val maxGames: Int = 1,
    /** Above 1 when an earlier attempt at this game was voided. */
    val attemptNo: Int = 1,
    val rules: MatchRules? = null,
    /** The score of the current game once someone reported it. */
    val score: OverlayScore? = null,
    val isOwnReport: Boolean = false,
    /** This player's own ready or next-game flag, whichever the current stage asks for. */
    val isReady: Boolean = false,
    /** Confirmed games seen while the overlay was running; the session DTO carries no list. */
    val games: Map<Int, OverlayScore> = emptyMap(),
)

data class OverlayScore(val own: Int, val opponent: Int)

/** What only this overlay knows: open views, drafts and calls in flight. Secret-free. */
data class OverlayLocalUi(
    val isMenuOpen: Boolean = false,
    val isResultEntryOpen: Boolean = false,
    val disputeConfirmation: Boolean = false,
    val draft: OverlayScore = OverlayScore(0, 0),
    /** The session DTO does not say whether a code is set, so the host's own success is remembered. */
    val isCodeShared: Boolean = false,
    /** Same for the joiner's in-room acknowledgement. */
    val isInRoom: Boolean = false,
    val pendingAction: OverlayAction? = null,
    val notice: OverlayNotice? = null,
    val retryAfterSeconds: Int? = null,
    val isReconnecting: Boolean = false,
    /** Reconnecting and the last request failed too, so an action could only fail. */
    val isOffline: Boolean = false,
) {
    val canAct: Boolean get() = pendingAction == null && !isOffline
}

/** Why the last action did not work, or what it is waiting for. Text lives in resources. */
enum class OverlayNotice {
    INVALID_CODE,
    RATE_LIMITED,
    CODE_NOT_SHARED,

    /** The same refusal for the host, who then has to enter one. */
    CODE_MISSING,
    OPPONENT_NOT_IN_ROOM,
    MATCH_MOVED_ON,
    NO_CONNECTION,
    FAILED,
    GAME_NOT_INSTALLED,
    GAME_NOT_OPENED,
}

/** Volatile secret holder; cleared on collapse/hide/background/end and 30-second timeout. */
data class OverlaySecretMemory(
    val code: PrivateGameCodeUi? = null,
    val revealed_at_millis: Long? = null,
    val host_code_entry: String = "",
    val host_password_entry: String = "",
) {
    /** The generated one would print the code. */
    override fun toString(): String = "OverlaySecretMemory([redacted])"
}

/** Contract §8: 30-second reveal auto-hide. The host's own digits are masked after the same time. */
const val OverlayRevealAutoHideMillis = 30_000L

/** ui.md §5.6: an idle panel folds back into the bubble. */
const val OverlayAutoCollapseMillis = 15_000L

const val GAME_CODE_LENGTH = 8
const val MAX_SCORE = 99

/** Exact 17 actions from contract §8. */
enum class OverlayAction {
    REQUEST_PERMISSION,
    START_SERVICE,
    STOP_SERVICE,
    EXPAND,
    COLLAPSE,
    HIDE_IN_ARC,
    REVEAL_CODE,
    COPY_CODE,
    SET_CODE,
    MARK_IN_ROOM,
    START_GAME,
    SUBMIT_RESULT,
    CONFIRM_RESULT,
    DISPUTE_RESULT,

    /** Whatever the server needs next for another game: the opt-in, then the ready check. */
    NEXT_GAME,
    END_SESSION,
    RETRY,
}

/** Changes inside the panel. None of them reaches the server, so none is a contract action. */
sealed interface OverlayEdit {
    data class Menu(val isOpen: Boolean) : OverlayEdit
    data object CancelConfirmation : OverlayEdit
    data class ResultEntry(val isOpen: Boolean) : OverlayEdit
    data class Draft(val score: OverlayScore) : OverlayEdit

    /** The host says a code is already out (from the listing), or wants to correct it. */
    data class CodeShared(val isShared: Boolean) : OverlayEdit

    // These carry secrets, so they are not data classes: a generated `toString` would print them.
    class HostCode(val text: String) : OverlayEdit
    class PastedCode(val text: String) : OverlayEdit
    class HostPassword(val text: String) : OverlayEdit
}

/** Server status, role and local progress → expanded panel from the frozen `OverlayPanel` enum. */
fun panelFor(state: OverlayUiState): OverlayPanelUi? = when (state.server_status) {
    null -> null
    SessionStatusUi.READY_CHECK -> OverlayPanelUi.WAITING
    SessionStatusUi.CODE_EXCHANGE -> when {
        state.role == ParticipantRoleUi.HOST ->
            if (state.local.isCodeShared) OverlayPanelUi.IN_ROOM else OverlayPanelUi.CODE_ENTRY
        state.local.isInRoom -> OverlayPanelUi.IN_ROOM
        else -> OverlayPanelUi.CODE_CARD
    }
    SessionStatusUi.IN_GAME ->
        if (state.local.isResultEntryOpen) OverlayPanelUi.RESULT_ENTRY else OverlayPanelUi.PLAYING
    SessionStatusUi.RESULT_PENDING -> OverlayPanelUi.RESULT_PENDING
    SessionStatusUi.DISPUTED -> OverlayPanelUi.DISPUTED
    SessionStatusUi.NEXT_GAME_READY -> OverlayPanelUi.NEXT_GAME
    SessionStatusUi.COMPLETED -> OverlayPanelUi.COMPLETE
    SessionStatusUi.CANCELED, SessionStatusUi.EXPIRED -> OverlayPanelUi.ERROR
}

fun isRevealVisible(
    state: OverlayUiState,
    secrets: OverlaySecretMemory,
    nowMillis: Long,
): Boolean {
    if (!state.is_code_revealed || state.surface != OverlaySurfaceUi.PANEL || secrets.code == null) return false
    return revealSecondsLeft(secrets.revealed_at_millis, nowMillis) > 0
}

/** Rounded up, so the countdown reads 30 at the start and the code leaves with the last second. */
fun revealSecondsLeft(revealedAtMillis: Long?, nowMillis: Long): Int {
    if (revealedAtMillis == null) return 0
    val left = OverlayRevealAutoHideMillis - (nowMillis - revealedAtMillis)
    return ((left + 999) / 1_000).coerceIn(0, OverlayRevealAutoHideMillis / 1_000).toInt()
}

/** The host sees the digits while working on them; left alone they turn into dots. */
fun isHostEntryVisible(state: OverlayUiState, nowMillis: Long): Boolean =
    nowMillis - state.last_interaction_millis < OverlayRevealAutoHideMillis

/** Auto-collapse after inactivity (minimize only; never ends the session). */
fun autoCollapse(state: OverlayUiState, nowMillis: Long): OverlayUiState =
    if (state.surface == OverlaySurfaceUi.PANEL &&
        nowMillis - state.last_interaction_millis >= OverlayAutoCollapseMillis
    ) {
        state.asBubble()
    } else {
        state
    }

private fun OverlayUiState.asBubble() = copy(
    surface = OverlaySurfaceUi.BUBBLE,
    panel = null,
    is_code_revealed = false,
    end_session_confirmation = false,
    local = local.copy(
        isMenuOpen = false,
        isResultEntryOpen = false,
        disputeConfirmation = false,
        // Not an error but the state of things: the bubble keeps waiting for the host.
        notice = local.notice.takeIf { it == OverlayNotice.CODE_NOT_SHARED },
    ),
)

/**
 * Pure reducer for contract §8 actions. Returns updated presentation state and
 * volatile secret memory; [onServerAction] receives actions that require an
 * authorized RPC (never triggered by push or remote events).
 */
fun reduceOverlay(
    state: OverlayUiState,
    secrets: OverlaySecretMemory,
    action: OverlayAction,
    config: OverlayRemoteConfigSnapshot,
    permissionGranted: Boolean,
    activeSession: Boolean,
    nowMillis: Long,
    onServerAction: (OverlayAction) -> Unit = {},
): Pair<OverlayUiState, OverlaySecretMemory> {
    val effective = isOverlayEffectivelyEnabled(config, permissionGranted, activeSession)
    val touched = state.copy(last_interaction_millis = nowMillis)
    return when (action) {
        OverlayAction.REQUEST_PERMISSION -> touched.copy(
            error_code = if (effective) null else touched.error_code,
        ) to secrets
        OverlayAction.START_SERVICE -> if (!effective || state.session_id == null) {
            state.copy(surface = OverlaySurfaceUi.HIDDEN, panel = null) to OverlaySecretMemory()
        } else {
            touched.asBubble().copy(error_code = null) to secrets
        }
        OverlayAction.STOP_SERVICE,
        OverlayAction.HIDE_IN_ARC -> state.asBubble().copy(surface = OverlaySurfaceUi.HIDDEN) to OverlaySecretMemory()
        OverlayAction.EXPAND -> if (state.surface == OverlaySurfaceUi.HIDDEN) {
            state to OverlaySecretMemory()
        } else {
            touched.copy(surface = OverlaySurfaceUi.PANEL, panel = panelFor(touched)) to secrets
        }
        // ui.md §6: the code is cleared on collapse, not only on hide.
        OverlayAction.COLLAPSE -> touched.asBubble() to OverlaySecretMemory()
        OverlayAction.COPY_CODE -> touched to secrets // Copy is performed by the UI host on explicit tap only.
        OverlayAction.DISPUTE_RESULT -> if (!state.local.disputeConfirmation) {
            // Only a moderator can undo a dispute, so one stray tap must not start one.
            touched.copy(local = state.local.copy(disputeConfirmation = true)) to secrets
        } else {
            onServerAction(OverlayAction.DISPUTE_RESULT)
            touched to secrets
        }
        // The code is on screen once it has arrived, not when it was asked for.
        OverlayAction.REVEAL_CODE,
        OverlayAction.SET_CODE,
        OverlayAction.MARK_IN_ROOM,
        OverlayAction.START_GAME,
        OverlayAction.SUBMIT_RESULT,
        OverlayAction.CONFIRM_RESULT,
        OverlayAction.NEXT_GAME -> {
            onServerAction(action)
            touched to secrets
        }
        OverlayAction.END_SESSION -> if (!state.end_session_confirmation) {
            touched.copy(
                end_session_confirmation = true,
                local = state.local.copy(isMenuOpen = false),
            ) to secrets
        } else {
            onServerAction(OverlayAction.END_SESSION)
            state.asBubble().copy(surface = OverlaySurfaceUi.HIDDEN) to OverlaySecretMemory()
        }
        OverlayAction.RETRY -> {
            onServerAction(OverlayAction.RETRY)
            touched.copy(error_code = null, local = state.local.copy(notice = null)) to secrets
        }
    }
}

/** Pure reducer for everything a tap changes without asking the server. */
fun reduceOverlayEdit(
    state: OverlayUiState,
    secrets: OverlaySecretMemory,
    edit: OverlayEdit,
    nowMillis: Long,
): Pair<OverlayUiState, OverlaySecretMemory> {
    val local = state.local
    fun with(next: OverlayLocalUi): OverlayUiState {
        val changed = state.copy(last_interaction_millis = nowMillis, local = next)
        return changed.copy(panel = if (changed.surface == OverlaySurfaceUi.PANEL) panelFor(changed) else null)
    }
    return when (edit) {
        is OverlayEdit.Menu -> with(local.copy(isMenuOpen = edit.isOpen)) to secrets
        OverlayEdit.CancelConfirmation ->
            with(local.copy(disputeConfirmation = false)).copy(end_session_confirmation = false) to secrets
        is OverlayEdit.ResultEntry -> with(local.copy(isResultEntryOpen = edit.isOpen, notice = null)) to secrets
        is OverlayEdit.Draft -> with(local.copy(draft = edit.score.inRange())) to secrets
        is OverlayEdit.CodeShared ->
            with(local.copy(isCodeShared = edit.isShared, notice = null)) to OverlaySecretMemory()
        is OverlayEdit.HostCode ->
            with(local.copy(notice = null)) to secrets.copy(host_code_entry = edit.text.gameCodeDigits())
        is OverlayEdit.PastedCode -> {
            val digits = edit.text.filter { it in '0'..'9' }
            // A clipboard with anything but one code in it is not worth guessing from.
            if (digits.length == GAME_CODE_LENGTH) {
                with(local.copy(notice = null)) to secrets.copy(host_code_entry = digits)
            } else {
                with(local.copy(notice = OverlayNotice.INVALID_CODE)) to secrets
            }
        }
        is OverlayEdit.HostPassword ->
            if (edit.text.isEmpty() || isValidRoomPassword(edit.text)) {
                with(local.copy(notice = null)) to secrets.copy(host_password_entry = edit.text)
            } else {
                // Longer than the server takes, so the field takes no more either.
                with(local) to secrets
            }
    }
}

/** ASCII digits only: the server rejects others, and leading zeros count (contract §3). */
private fun String.gameCodeDigits(): String = filter { it in '0'..'9' }.take(GAME_CODE_LENGTH)

private fun OverlayScore.inRange() =
    OverlayScore(own.coerceIn(0, MAX_SCORE), opponent.coerceIn(0, MAX_SCORE))

enum class OverlayOutcome { WIN, DRAW, LOSS }

val OverlayScore.outcome: OverlayOutcome
    get() = when {
        own > opponent -> OverlayOutcome.WIN
        own < opponent -> OverlayOutcome.LOSS
        else -> OverlayOutcome.DRAW
    }

/** Quick pick: the smallest change to the score that gives [outcome]; 0–0 becomes 1–0 or 0–1. */
fun OverlayScore.withOutcome(outcome: OverlayOutcome): OverlayScore = when {
    this.outcome == outcome -> this
    outcome == OverlayOutcome.DRAW -> maxOf(own, opponent).let { OverlayScore(it, it) }
    outcome == OverlayOutcome.WIN -> winnerAbove(opponent).let { (winner, loser) -> OverlayScore(winner, loser) }
    else -> winnerAbove(own).let { (winner, loser) -> OverlayScore(loser, winner) }
}

private fun winnerAbove(loser: Int): Pair<Int, Int> =
    if (loser < MAX_SCORE) loser + 1 to loser else MAX_SCORE to MAX_SCORE - 1
