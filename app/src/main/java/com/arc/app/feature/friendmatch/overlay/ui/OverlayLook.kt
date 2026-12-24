package com.arc.app.feature.friendmatch.overlay.ui

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import com.arc.app.R
import com.arc.app.feature.friendmatch.ui.common.ParticipantRoleUi
import com.arc.app.feature.friendmatch.ui.common.SessionStatusUi

enum class OverlayTone { NEUTRAL, ORANGE, YELLOW, CYAN, VIOLET, RED }

internal val OverlayTone.color: Color
    get() = when (this) {
        OverlayTone.NEUTRAL -> OverlayColors.Text2
        OverlayTone.ORANGE -> OverlayColors.Orange
        OverlayTone.YELLOW -> OverlayColors.Yellow
        OverlayTone.CYAN -> OverlayColors.Cyan
        OverlayTone.VIOLET -> OverlayColors.Violet
        OverlayTone.RED -> OverlayColors.Red
    }

/** What the bubble says with a glyph, a halo and a label, so that never only the color says it. */
data class OverlayLook(
    val glyph: OverlayGlyph,
    val tone: OverlayTone,
    /** Takes the opponent's name as its only argument, if it takes one. */
    @param:StringRes val label: Int,
    val isLive: Boolean = false,
    /** The confirmation window is short, so its countdown also shows on the bubble. */
    val showsCountdown: Boolean = false,
)

/**
 * The state matrix of ui.md §6 in terms of the server's statuses.
 *
 * The session DTO does not tell the joiner whether the code is out. Until a reveal says otherwise
 * the bubble therefore invites them to look, rather than claiming to wait.
 */
fun overlayLook(state: OverlayUiState): OverlayLook {
    val isHost = state.role == ParticipantRoleUi.HOST
    val match = state.match
    val local = state.local
    if (state.server_status == null || (local.isReconnecting && !state.server_status.isOver)) {
        return OverlayLook(OverlayGlyph.CLOCK, OverlayTone.NEUTRAL, R.string.fm_overlay_reconnecting)
    }
    return when (state.server_status) {
        SessionStatusUi.READY_CHECK -> if (match.isReady) {
            OverlayLook(OverlayGlyph.CLOCK, OverlayTone.NEUTRAL, R.string.fm_overlay_waiting_for)
        } else {
            OverlayLook(OverlayGlyph.PLAY, OverlayTone.ORANGE, R.string.fm_overlay_status_your_turn)
        }
        SessionStatusUi.CODE_EXCHANGE -> when {
            isHost && local.isCodeShared ->
                OverlayLook(OverlayGlyph.KEY, OverlayTone.ORANGE, R.string.fm_overlay_code_shared)
            isHost -> OverlayLook(OverlayGlyph.EDIT, OverlayTone.YELLOW, R.string.fm_overlay_status_enter_code)
            local.isInRoom ->
                OverlayLook(OverlayGlyph.CLOCK, OverlayTone.NEUTRAL, R.string.fm_overlay_waiting_start)
            local.notice == OverlayNotice.CODE_NOT_SHARED ->
                OverlayLook(OverlayGlyph.CLOCK, OverlayTone.NEUTRAL, R.string.fm_overlay_waiting_code)
            else -> OverlayLook(OverlayGlyph.KEY, OverlayTone.ORANGE, R.string.fm_overlay_status_get_code)
        }
        SessionStatusUi.IN_GAME ->
            OverlayLook(OverlayGlyph.BALL, OverlayTone.CYAN, R.string.fm_overlay_status_live, isLive = true)
        SessionStatusUi.RESULT_PENDING -> OverlayLook(
            glyph = if (match.isOwnReport) OverlayGlyph.CLOCK else OverlayGlyph.FLAG,
            tone = OverlayTone.YELLOW,
            label = if (match.isOwnReport) R.string.fm_overlay_waiting_confirm else R.string.fm_overlay_status_confirm,
            showsCountdown = true,
        )
        SessionStatusUi.DISPUTED ->
            OverlayLook(OverlayGlyph.FLAG, OverlayTone.RED, R.string.fm_overlay_disputed_title)
        SessionStatusUi.NEXT_GAME_READY -> when {
            match.isReady -> OverlayLook(OverlayGlyph.CLOCK, OverlayTone.VIOLET, R.string.fm_overlay_waiting_for)
            isHost -> OverlayLook(OverlayGlyph.EDIT, OverlayTone.VIOLET, R.string.fm_overlay_status_between)
            else -> OverlayLook(OverlayGlyph.FLAG, OverlayTone.VIOLET, R.string.fm_overlay_status_between)
        }
        SessionStatusUi.COMPLETED ->
            OverlayLook(OverlayGlyph.TROPHY, OverlayTone.ORANGE, R.string.fm_overlay_status_complete)
        SessionStatusUi.CANCELED ->
            OverlayLook(OverlayGlyph.CLOSE, OverlayTone.NEUTRAL, R.string.fm_overlay_closed_title)
        SessionStatusUi.EXPIRED ->
            OverlayLook(OverlayGlyph.CLOSE, OverlayTone.NEUTRAL, R.string.fm_overlay_expired_title)
    }
}

private val SessionStatusUi.isOver: Boolean
    get() = this == SessionStatusUi.COMPLETED || this == SessionStatusUi.CANCELED || this == SessionStatusUi.EXPIRED

/** Series result from this player's side; a series can end level when games were drawn. */
internal val OverlayMatchUi.seriesOutcome: OverlayOutcome get() = OverlayScore(ownWins, opponentWins).outcome
