package com.arc.app.feature.friendmatch.overlay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.arc.app.R
import com.arc.app.feature.friendmatch.ui.common.ParticipantRoleUi

/** A result counts and the series goes on. The server wants both players to opt into the next game. */
@Composable
internal fun ColumnScope.OverlayBetweenGames(
    state: OverlayUiState,
    secondsLeft: Long?,
    callbacks: OverlayWidgetCallbacks,
) {
    val match = state.match
    PanelContent(
        footer = {
            if (!match.isReady) {
                OverlayButton(
                    stringResource(R.string.fm_overlay_next_game, match.gameNo + 1),
                    onClick = { callbacks.onAction(OverlayAction.NEXT_GAME) },
                    modifier = Modifier.testTag("overlay_next_game"),
                    glyph = OverlayGlyph.PLAY,
                    enabled = state.local.canAct,
                    isPending = state.local.pendingAction == OverlayAction.NEXT_GAME,
                )
            }
        },
    ) {
        OverlayHeading(
            when (match.seriesOutcome) {
                OverlayOutcome.WIN ->
                    stringResource(R.string.fm_overlay_you_lead, match.ownWins, match.opponentWins)
                OverlayOutcome.LOSS ->
                    stringResource(R.string.fm_overlay_they_lead, match.opponentName, match.opponentWins, match.ownWins)
                OverlayOutcome.DRAW ->
                    stringResource(R.string.fm_overlay_level, match.ownWins, match.opponentWins)
            },
        )
        SeriesPips(match)
        ScoreCard(match, stringResource(R.string.fm_overlay_game_confirmed, match.gameNo), OverlayTone.VIOLET)
        if (match.isReady) {
            OverlayWaiting(stringResource(R.string.fm_overlay_waiting_for, match.opponentName), secondsLeft)
        } else {
            OverlayNote(
                if (state.role == ParticipantRoleUi.HOST) {
                    stringResource(R.string.fm_overlay_next_host)
                } else {
                    stringResource(R.string.fm_overlay_next_joiner, match.opponentName)
                },
            )
            OverlayCountdown(secondsLeft)
        }
        OverlayNoticeRow(state)
    }
}

/**
 * One pip per game of the series. The score line above already says the same in words, so a screen
 * reader skips them.
 */
@Composable
private fun SeriesPips(match: OverlayMatchUi) {
    Row(
        modifier = Modifier.fillMaxWidth().clearAndSetSemantics { },
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        for (game in 1..match.maxGames) {
            val outcome = match.games[game]?.outcome
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .background(outcome?.color?.copy(alpha = 0.14f) ?: Color.Transparent, CircleShape)
                    .border(
                        width = if (game == match.gameNo + 1) 2.dp else 1.dp,
                        color = when {
                            outcome != null -> outcome.color
                            // Played before the overlay was opened: it happened, but not how.
                            game <= match.gameNo -> OverlayColors.Text2
                            game == match.gameNo + 1 -> OverlayColors.Violet
                            else -> OverlayColors.LineStrong
                        },
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (outcome != null) Text(outcome.letter(), style = OverlayType.Micro, color = outcome.color)
            }
        }
    }
}

internal val OverlayOutcome.color: Color
    get() = when (this) {
        OverlayOutcome.WIN -> OverlayColors.Orange
        OverlayOutcome.DRAW -> OverlayColors.Yellow
        OverlayOutcome.LOSS -> OverlayColors.Red
    }

@Composable
internal fun OverlayOutcome.letter(): String = stringResource(
    when (this) {
        OverlayOutcome.WIN -> R.string.fm_overlay_win_letter
        OverlayOutcome.DRAW -> R.string.fm_overlay_draw_letter
        OverlayOutcome.LOSS -> R.string.fm_overlay_loss_letter
    },
)
