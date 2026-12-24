package com.arc.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.arc.app.ui.theme.ArcColors
import com.arc.app.ui.theme.ArcShape
import com.arc.app.ui.theme.ArcSpacing
import com.arc.app.ui.theme.ArcType

/** Game pip state (ui.md §4): won=orange, lost=red, draw=yellow, current=ring. */
enum class ArcPipState { WON, LOST, DRAW, CURRENT, PENDING }

@Composable
fun SeriesScoreboard(
    overline: String,
    gameLabel: String,
    pips: List<ArcPipState>,
    leftName: String,
    leftScore: Int,
    rightName: String,
    rightScore: Int,
    legend: String,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth().testTag("series_scoreboard"),
        shape = ArcShape.Card,
        colors = CardDefaults.cardColors(containerColor = ArcColors.Surface1),
        border = androidx.compose.foundation.BorderStroke(1.dp, ArcColors.Line),
    ) {
        Column(modifier = Modifier.padding(ArcSpacing.CardPadding)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(overline, style = ArcType.Overline, maxLines = 1, softWrap = false)
                Text(gameLabel, style = ArcType.Overline, maxLines = 1, softWrap = false)
            }
            Spacer(Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = legend },
            ) {
                pips.forEach { state -> GamePip(state) }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(leftName, style = ArcType.TitleSm, maxLines = 1, modifier = Modifier.weight(1f))
                Text(
                    text = "$leftScore : $rightScore",
                    style = ArcType.Score,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.semantics(mergeDescendants = true) {
                        contentDescription = "Series score $leftScore to $rightScore"
                    },
                )
                Text(
                    rightName,
                    style = ArcType.TitleSm,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun GamePip(state: ArcPipState) {
    Box(
        modifier = Modifier
            .size(11.dp)
            .semantics { contentDescription = state.name.lowercase() },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(11.dp)) {
            when (state) {
                ArcPipState.PENDING -> drawCircle(ArcColors.Surface3)
                ArcPipState.CURRENT -> {
                    drawCircle(ArcColors.Surface3)
                    drawCircle(ArcColors.Orange, radius = 5.dp.toPx(), alpha = 0.45f)
                }
                ArcPipState.WON -> drawCircle(ArcColors.OrangeFill)
                ArcPipState.LOST -> drawCircle(ArcColors.Red)
                ArcPipState.DRAW -> drawCircle(ArcColors.Yellow)
            }
        }
    }
}
