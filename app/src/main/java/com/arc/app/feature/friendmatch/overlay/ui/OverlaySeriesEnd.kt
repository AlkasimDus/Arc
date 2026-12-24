package com.arc.app.feature.friendmatch.overlay.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.arc.app.R
import com.arc.app.feature.friendmatch.ui.common.SessionStatusUi
import com.arc.app.feature.friendmatch.ui.common.fmPoliteAnnouncement

/** The final word on the series. The service closes the overlay soon after, tapped or not. */
@Composable
internal fun ColumnScope.OverlaySeriesEnd(state: OverlayUiState, callbacks: OverlayWidgetCallbacks) {
    val match = state.match
    val outcome = match.seriesOutcome
    PanelContent(
        footer = {
            OverlayButton(
                stringResource(R.string.fm_overlay_back_to_arc),
                callbacks::onBackToArc,
                modifier = Modifier.testTag("overlay_back_to_arc"),
            )
            OverlayLink(
                stringResource(R.string.fm_overlay_done),
                onClick = { callbacks.onAction(OverlayAction.HIDE_IN_ARC) },
                modifier = Modifier.testTag("overlay_done").align(Alignment.CenterHorizontally),
            )
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().fmPoliteAnnouncement().semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            OverlayIcon(OverlayGlyph.TROPHY, tint = outcome.color, size = 32.dp)
            Text(
                stringResource(
                    when (outcome) {
                        OverlayOutcome.WIN -> R.string.fm_overlay_series_won
                        OverlayOutcome.DRAW -> R.string.fm_overlay_series_drawn
                        OverlayOutcome.LOSS -> R.string.fm_overlay_series_lost
                    },
                ),
                style = OverlayType.Overline,
                color = outcome.color,
            )
            Text(
                when (outcome) {
                    OverlayOutcome.WIN ->
                        stringResource(R.string.fm_overlay_you_win_series, match.ownWins, match.opponentWins)
                    OverlayOutcome.DRAW ->
                        stringResource(R.string.fm_overlay_series_level, match.ownWins, match.opponentWins)
                    OverlayOutcome.LOSS -> stringResource(
                        R.string.fm_overlay_they_win_series, match.opponentName, match.opponentWins, match.ownWins,
                    )
                },
                style = OverlayType.Title,
                textAlign = TextAlign.Center,
            )
        }
        GameList(match.games)
    }
}

/** Only what this overlay saw being confirmed. The full list is in Arc, which asks the server. */
@Composable
private fun GameList(games: Map<Int, OverlayScore>) {
    if (games.isEmpty()) return
    OverlayCard {
        for ((gameNo, score) in games.toSortedMap()) {
            Row(
                modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(score.outcome.letter(), style = OverlayType.Label, color = score.outcome.color)
                Text(
                    stringResource(R.string.fm_overlay_game_number, gameNo),
                    style = OverlayType.BodySm,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    stringResource(R.string.fm_overlay_score_short, score.own, score.opponent),
                    style = OverlayType.Label,
                )
            }
        }
    }
}

/** Canceled or expired. */
@Composable
internal fun ColumnScope.OverlayMatchClosed(state: OverlayUiState, callbacks: OverlayWidgetCallbacks) = PanelContent(
    footer = {
        OverlayButton(
            stringResource(R.string.fm_overlay_dismiss),
            onClick = { callbacks.onAction(OverlayAction.HIDE_IN_ARC) },
            modifier = Modifier.testTag("overlay_dismiss"),
            style = OverlayButtonStyle.TONAL,
        )
    },
) {
    OverlayHeading(
        stringResource(
            if (state.server_status == SessionStatusUi.EXPIRED) {
                R.string.fm_overlay_expired_title
            } else {
                R.string.fm_overlay_closed_title
            },
        ),
        Modifier.fmPoliteAnnouncement(),
    )
    OverlayNote(stringResource(R.string.fm_overlay_confirmed_still_count))
}
