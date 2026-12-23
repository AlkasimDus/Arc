package com.arc.app.feature.friendmatch.overlay.ui

import com.arc.app.feature.friendmatch.overlay.onboarding.OverlayRemoteConfigSnapshot
import com.arc.app.feature.friendmatch.overlay.onboarding.isOverlayEffectivelyEnabled
import com.arc.app.feature.friendmatch.ui.common.FriendMatchErrorCode
import com.arc.app.feature.friendmatch.ui.common.OverlayPanelUi
import com.arc.app.feature.friendmatch.ui.common.OverlaySurfaceUi
import com.arc.app.feature.friendmatch.ui.common.ParticipantRoleUi
import com.arc.app.feature.friendmatch.ui.common.PrivateGameCodeUi
import com.arc.app.feature.friendmatch.ui.common.SessionStatusUi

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
    val edge: OverlayEdge = OverlayEdge.END,
    val last_interaction_millis: Long = 0L,
    val end_session_confirmation: Boolean = false,
    val series_wins_host: Int = 0,
    val series_wins_joiner: Int = 0,
    val current_game_no: Int = 1,
    val max_games: Int = 1,
    val proposed_host_score: Int? = null,
    val proposed_joiner_score: Int? = null,
)

enum class OverlayEdge { START, END }

/** Volatile secret holder; cleared on hide/background/end and 30-second timeout. */
data class OverlaySecretMemory(
    val code: PrivateGameCodeUi? = null,
    val revealed_at_millis: Long? = null,
    val host_code_entry: String = "",
    val host_password_entry: String = "",
)

/** Contract §8: 30-second reveal auto-hide and inactivity auto-collapse. */
const val OverlayRevealAutoHideMillis = 30_000L
const val OverlayAutoCollapseMillis = 45_000L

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
    NEXT_GAME,
    END_SESSION,
    RETRY,
}

/** Server status + local role → expanded panel from the frozen `OverlayPanel` enum. */
fun panelFor(
    status: SessionStatusUi?,
    role: ParticipantRoleUi?,
    isCodeRevealed: Boolean,
): OverlayPanelUi? = when (status) {
    null -> null
    SessionStatusUi.READY_CHECK -> OverlayPanelUi.WAITING
    SessionStatusUi.CODE_EXCHANGE -> when {
        isCodeRevealed -> OverlayPanelUi.CODE_CARD
        role == ParticipantRoleUi.HOST -> OverlayPanelUi.CODE_ENTRY
        else -> OverlayPanelUi.CODE_CARD
    }
    SessionStatusUi.IN_GAME -> if (role == ParticipantRoleUi.HOST) OverlayPanelUi.PLAYING else OverlayPanelUi.IN_ROOM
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
    if (!state.is_code_revealed || state.surface == OverlaySurfaceUi.HIDDEN) return false
    val at = secrets.revealed_at_millis ?: return false
    return nowMillis - at < OverlayRevealAutoHideMillis
}

/** Auto-collapse after inactivity (minimize only; never ends the session). */
fun autoCollapse(state: OverlayUiState, nowMillis: Long): OverlayUiState =
    if (state.surface == OverlaySurfaceUi.PANEL &&
        nowMillis - state.last_interaction_millis >= OverlayAutoCollapseMillis
    ) {
        state.copy(surface = OverlaySurfaceUi.BUBBLE, panel = null)
    } else {
        state
    }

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
            touched.copy(
                surface = OverlaySurfaceUi.BUBBLE,
                panel = null,
                error_code = null,
            ) to secrets
        }
        OverlayAction.STOP_SERVICE,
        OverlayAction.HIDE_IN_ARC -> state.copy(
            surface = OverlaySurfaceUi.HIDDEN,
            panel = null,
            is_code_revealed = false,
            end_session_confirmation = false,
        ) to OverlaySecretMemory()
        OverlayAction.EXPAND -> if (state.surface == OverlaySurfaceUi.HIDDEN) state to OverlaySecretMemory() else touched.copy(
            surface = OverlaySurfaceUi.PANEL,
            panel = panelFor(state.server_status, state.role, state.is_code_revealed),
        ) to secrets
        OverlayAction.COLLAPSE -> touched.copy(
            surface = OverlaySurfaceUi.BUBBLE,
            panel = null,
            end_session_confirmation = false,
        ) to secrets
        OverlayAction.REVEAL_CODE -> {
            onServerAction(OverlayAction.REVEAL_CODE)
            touched.copy(is_code_revealed = true) to secrets.copy(revealed_at_millis = nowMillis)
        }
        OverlayAction.COPY_CODE -> touched to secrets // Copy is performed by the UI host on explicit tap only.
        OverlayAction.SET_CODE -> {
            onServerAction(OverlayAction.SET_CODE)
            touched to secrets
        }
        OverlayAction.MARK_IN_ROOM,
        OverlayAction.START_GAME,
        OverlayAction.SUBMIT_RESULT,
        OverlayAction.CONFIRM_RESULT,
        OverlayAction.DISPUTE_RESULT,
        OverlayAction.NEXT_GAME -> {
            onServerAction(action)
            touched to secrets
        }
        OverlayAction.END_SESSION -> if (!state.end_session_confirmation) {
            touched.copy(end_session_confirmation = true) to secrets
        } else {
            onServerAction(OverlayAction.END_SESSION)
            state.copy(
                surface = OverlaySurfaceUi.HIDDEN,
                panel = null,
                is_code_revealed = false,
                end_session_confirmation = false,
            ) to OverlaySecretMemory()
        }
        OverlayAction.RETRY -> {
            onServerAction(OverlayAction.RETRY)
            touched.copy(error_code = null) to secrets
        }
    }
}
