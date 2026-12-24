package com.arc.app.feature.friendmatch.overlay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.arc.app.R
import com.arc.app.feature.friendmatch.ui.common.FmMinTouchTarget
import com.arc.app.feature.friendmatch.ui.common.fmPoliteAnnouncement

/** The game runs in eFootball; all there is to do here is to come back with the score. */
@Composable
internal fun ColumnScope.OverlayPlaying(state: OverlayUiState, secondsLeft: Long?, callbacks: OverlayWidgetCallbacks) =
    PanelContent(
        footer = {
            OverlayButton(
                stringResource(R.string.fm_overlay_record_result),
                onClick = { callbacks.onEdit(OverlayEdit.ResultEntry(isOpen = true)) },
                modifier = Modifier.testTag("overlay_record_result"),
                glyph = OverlayGlyph.FLAG,
                enabled = state.local.canAct,
            )
        },
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            OverlayStatusRow(
                OverlayGlyph.BALL,
                OverlayColors.Cyan,
                stringResource(R.string.fm_overlay_status_live),
                Modifier.weight(1f),
            )
            OverlayCountdown(secondsLeft)
        }
        OverlayNote(stringResource(R.string.fm_overlay_playing_body))
        OverlayNoticeRow(state)
    }

@Composable
internal fun ColumnScope.OverlayResultEntry(state: OverlayUiState, callbacks: OverlayWidgetCallbacks) {
    val draft = state.local.draft
    val name = state.match.opponentName
    fun edit(score: OverlayScore) = callbacks.onEdit(OverlayEdit.Draft(score))
    PanelContent(
        footer = {
            OverlayButton(
                stringResource(R.string.fm_overlay_report_result),
                onClick = { callbacks.onAction(OverlayAction.SUBMIT_RESULT) },
                modifier = Modifier.testTag("overlay_report_result"),
                glyph = OverlayGlyph.FLAG,
                enabled = state.local.canAct,
                isPending = state.local.pendingAction == OverlayAction.SUBMIT_RESULT,
            )
            OverlayLink(
                stringResource(R.string.fm_overlay_back),
                onClick = { callbacks.onEdit(OverlayEdit.ResultEntry(isOpen = false)) },
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        },
    ) {
        OverlayHeading(stringResource(R.string.fm_overlay_result_title, state.match.gameNo))
        PairLayout(
            first = { modifier ->
                ScoreStepper(
                    stringResource(R.string.fm_overlay_you), draft.own, "own", modifier,
                ) { edit(draft.copy(own = it)) }
            },
            second = { modifier ->
                ScoreStepper(name, draft.opponent, "opponent", modifier) { edit(draft.copy(opponent = it)) }
            },
        )
        OutcomePicker(draft.outcome, name) { edit(draft.withOutcome(it)) }
        OverlayNoticeRow(state)
        OverlayNote(stringResource(R.string.fm_overlay_result_note, name), OverlayGlyph.SHIELD)
    }
}

@Composable
private fun ScoreStepper(
    player: String,
    goals: Int,
    tag: String,
    modifier: Modifier = Modifier,
    onChange: (Int) -> Unit,
) {
    val spoken = pluralStringResource(R.plurals.fm_overlay_goals, goals, player, goals)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(OverlayColors.Surface2, OverlayShapes.Card)
            .border(1.dp, OverlayColors.Line, OverlayShapes.Card)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            player,
            style = OverlayType.Label,
            color = OverlayColors.Text2,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OverlayIconButton(
                OverlayGlyph.MINUS,
                stringResource(R.string.fm_overlay_goal_less, player),
                onClick = { onChange(goals - 1) },
                modifier = Modifier.testTag("overlay_minus_$tag"),
                enabled = goals > 0,
                background = OverlayColors.Surface3,
            )
            Text(
                goals.toString(),
                style = OverlayType.Score,
                maxLines = 1,
                modifier = Modifier.fmPoliteAnnouncement().semantics { contentDescription = spoken },
            )
            OverlayIconButton(
                OverlayGlyph.PLUS,
                stringResource(R.string.fm_overlay_goal_more, player),
                onClick = { onChange(goals + 1) },
                modifier = Modifier.testTag("overlay_plus_$tag"),
                enabled = goals < MAX_SCORE,
                background = OverlayColors.Surface3,
            )
        }
    }
}

/** Always shows who the steppers say has won, and changes them when tapped. */
@Composable
private fun OutcomePicker(selected: OverlayOutcome, opponent: String, onPick: (OverlayOutcome) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(OverlayColors.Surface2, OverlayShapes.Button)
            .padding(4.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (outcome in listOf(OverlayOutcome.WIN, OverlayOutcome.DRAW, OverlayOutcome.LOSS)) {
            val isSelected = outcome == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(OverlayShapes.Button)
                    .selectable(isSelected, role = Role.RadioButton, onClick = { onPick(outcome) })
                    .background(if (isSelected) OverlayColors.Surface3 else Color.Transparent)
                    .border(1.dp, if (isSelected) OverlayColors.LineStrong else Color.Transparent, OverlayShapes.Button)
                    .heightIn(min = FmMinTouchTarget)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = when (outcome) {
                        OverlayOutcome.WIN -> stringResource(R.string.fm_overlay_pick_won)
                        OverlayOutcome.DRAW -> stringResource(R.string.fm_overlay_pick_draw)
                        OverlayOutcome.LOSS -> stringResource(R.string.fm_overlay_pick_lost, opponent)
                    },
                    style = OverlayType.Label,
                    color = if (isSelected) OverlayColors.Text else OverlayColors.Text2,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
