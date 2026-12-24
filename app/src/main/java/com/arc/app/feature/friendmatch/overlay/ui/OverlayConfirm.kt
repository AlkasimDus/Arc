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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.arc.app.R

/** A score is on the table. Whoever did not report it decides. */
@Composable
internal fun ColumnScope.OverlayConfirm(state: OverlayUiState, secondsLeft: Long?, callbacks: OverlayWidgetCallbacks) {
    val match = state.match
    when {
        match.isOwnReport -> PanelContent {
            ScoreCard(match, stringResource(R.string.fm_overlay_you_reported), OverlayTone.YELLOW)
            OverlayWaiting(stringResource(R.string.fm_overlay_waiting_confirm, match.opponentName), secondsLeft)
            OverlayNoticeRow(state)
        }
        state.local.disputeConfirmation -> DisputeConfirmation(state, callbacks)
        else -> PanelContent(
            footer = {
                OverlayButton(
                    stringResource(R.string.fm_overlay_confirm_result),
                    onClick = { callbacks.onAction(OverlayAction.CONFIRM_RESULT) },
                    modifier = Modifier.testTag("overlay_confirm_result"),
                    glyph = OverlayGlyph.CHECK,
                    enabled = state.local.canAct,
                    isPending = state.local.pendingAction == OverlayAction.CONFIRM_RESULT,
                )
                OverlayLink(
                    stringResource(R.string.fm_overlay_dispute),
                    onClick = { callbacks.onAction(OverlayAction.DISPUTE_RESULT) },
                    modifier = Modifier.testTag("overlay_dispute").align(Alignment.CenterHorizontally),
                    enabled = state.local.canAct,
                    color = OverlayColors.Red,
                )
            },
        ) {
            ScoreCard(
                match,
                stringResource(R.string.fm_overlay_they_reported, match.opponentName),
                OverlayTone.YELLOW,
            )
            OverlayCountdown(secondsLeft)
            OverlayNoticeRow(state)
            OverlayNote(stringResource(R.string.fm_overlay_only_confirmed_count))
        }
    }
}

/** A dispute cannot be taken back, so it asks once more and says what will happen. */
@Composable
private fun ColumnScope.DisputeConfirmation(state: OverlayUiState, callbacks: OverlayWidgetCallbacks) = PanelContent(
    footer = {
        PairLayout(
            first = { modifier ->
                OverlayButton(
                    stringResource(R.string.fm_overlay_back),
                    onClick = { callbacks.onEdit(OverlayEdit.CancelConfirmation) },
                    modifier = modifier,
                    style = OverlayButtonStyle.TONAL,
                )
            },
            second = { modifier ->
                OverlayButton(
                    stringResource(R.string.fm_overlay_dispute),
                    onClick = { callbacks.onAction(OverlayAction.DISPUTE_RESULT) },
                    modifier = modifier.testTag("overlay_dispute_confirm"),
                    style = OverlayButtonStyle.DANGER,
                    enabled = state.local.canAct,
                    isPending = state.local.pendingAction == OverlayAction.DISPUTE_RESULT,
                )
            },
        )
    },
) {
    OverlayHeading(stringResource(R.string.fm_overlay_dispute_title))
    OverlayNote(stringResource(R.string.fm_overlay_dispute_body))
}

@Composable
internal fun ColumnScope.OverlayDisputed(callbacks: OverlayWidgetCallbacks) = PanelContent(
    footer = {
        OverlayButton(
            stringResource(R.string.fm_overlay_open_arc), callbacks::onBackToArc, style = OverlayButtonStyle.TONAL,
        )
        OverlayLink(
            stringResource(R.string.fm_overlay_end_session),
            onClick = { callbacks.onAction(OverlayAction.END_SESSION) },
            modifier = Modifier.align(Alignment.CenterHorizontally),
            color = OverlayColors.Red,
        )
    },
) {
    OverlayStatusRow(OverlayGlyph.FLAG, OverlayColors.Red, stringResource(R.string.fm_overlay_disputed_title))
    OverlayNote(stringResource(R.string.fm_overlay_disputed_body))
}

/** Both names and both numbers, own side first, so that nobody confirms the wrong way round. */
@Composable
internal fun ScoreCard(match: OverlayMatchUi, title: String, tone: OverlayTone) {
    val score = match.score ?: return
    val spoken = stringResource(
        R.string.fm_overlay_score_line, score.own, score.opponent, match.opponentName,
    )
    OverlayCard(tone = tone) {
        Text(title, style = OverlayType.Label, color = OverlayColors.Text2)
        Row(
            modifier = Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = spoken },
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ScoreSide(stringResource(R.string.fm_overlay_you), score.own, Modifier.weight(1f))
            Text("–", style = OverlayType.Score, color = OverlayColors.Text2)
            ScoreSide(match.opponentName, score.opponent, Modifier.weight(1f))
        }
    }
}

@Composable
private fun ScoreSide(player: String, goals: Int, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(goals.toString(), style = OverlayType.Score)
        Text(
            player,
            style = OverlayType.BodySm,
            color = OverlayColors.Text2,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
