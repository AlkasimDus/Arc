package com.arc.app.feature.friendmatch.ui.lobby

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.arc.app.feature.friendmatch.ui.common.FmTopBar
import com.arc.app.ui.components.ArcButton
import com.arc.app.ui.components.ArcButtonVariant
import com.arc.app.ui.components.ResultPill
import com.arc.app.ui.components.StatusPill
import com.arc.app.ui.theme.ArcColors
import com.arc.app.ui.theme.ArcShape
import com.arc.app.ui.theme.ArcSpacing
import com.arc.app.ui.theme.ArcTone
import com.arc.app.ui.theme.ArcType

/** Server-derived series summary (no on-device stat recalculation). */
data class SeriesCompleteGameUi(
    val gameNo: Int,
    val result: Char,
    val score: String,
    val counted: Boolean = true,
)

data class SeriesCompleteUiState(
    val seriesWon: Boolean? = null,
    val mySeriesWins: Int = 0,
    val opponentSeriesWins: Int = 0,
    val opponentName: String = "",
    val formatLabel: String = "",
    val teamTypeLabel: String = "",
    val games: List<SeriesCompleteGameUi> = emptyList(),
    val statsDelta: String? = null,
)

/** ui.md §5.7 — in-app Series Complete screen. */
@Composable
fun SeriesCompleteContent(
    state: SeriesCompleteUiState,
    onBackToPlay: () -> Unit,
    onAddFriend: (() -> Unit)? = null,
    onReport: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArcColors.Bg),
    ) {
        FmTopBar(title = "Series complete", onBack = onBackToPlay)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = ArcSpacing.ScreenPadding, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(ArcSpacing.Lg),
        ) {
            // Orange radial glow header with trophy tile.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ArcColors.OrangeTint, ArcShape.Sheet)
                    .padding(ArcSpacing.Xxl),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .background(ArcColors.OrangeFill, ArcShape.Card),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "★",
                            style = ArcType.DisplayLg,
                            color = ArcColors.OrangeInk,
                            modifier = Modifier.semantics { contentDescription = "Series result trophy" },
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = when (state.seriesWon) {
                            true -> "SERIES WON"
                            false -> "SERIES LOST"
                            null -> "SERIES DRAWN"
                        },
                        style = ArcType.Overline,
                        color = ArcColors.Orange,
                    )
                    Text(
                        text = when (state.seriesWon) {
                            true -> "You win ${state.mySeriesWins}–${state.opponentSeriesWins}"
                            false -> "${state.opponentName.ifBlank { "Opponent" }} wins ${state.opponentSeriesWins}–${state.mySeriesWins}"
                            null -> "Series drawn ${state.mySeriesWins}–${state.opponentSeriesWins}"
                        },
                        style = ArcType.DisplayXl,
                    )
                    val sub = listOfNotNull(
                        state.formatLabel.ifBlank { null },
                        state.opponentName.ifBlank { null }?.let { "vs $it" },
                        state.teamTypeLabel.ifBlank { null },
                    ).joinToString(" · ")
                    if (sub.isNotBlank()) {
                        Text(sub, style = ArcType.BodySm, color = ArcColors.Text2)
                    }
                }
            }

            if (state.games.isNotEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = ArcShape.Card,
                    colors = CardDefaults.cardColors(containerColor = ArcColors.Surface1),
                    border = BorderStroke(1.dp, ArcColors.Line),
                ) {
                    Column(modifier = Modifier.padding(ArcSpacing.CardPadding)) {
                        Text("GAMES", style = ArcType.Overline)
                        Spacer(Modifier.height(8.dp))
                        state.games.forEach { game ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                ResultPill(result = game.result)
                                Text("Game ${game.gameNo}", style = ArcType.Label, modifier = Modifier.weight(1f))
                                Text(
                                    text = if (game.counted) "Confirmed" else "Not counted — void",
                                    style = ArcType.BodySm,
                                    color = if (game.counted) ArcColors.Text2 else ArcColors.Text3,
                                )
                                Text(game.score, style = ArcType.TitleSm, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }

            state.statsDelta?.let { delta ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = ArcShape.Card,
                    colors = CardDefaults.cardColors(containerColor = ArcColors.Surface1),
                    border = BorderStroke(1.dp, ArcColors.Line),
                ) {
                    Column(modifier = Modifier.padding(ArcSpacing.CardPadding)) {
                        Text("STATS DELTA", style = ArcType.Overline)
                        Text(delta, style = ArcType.Body, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }

            ArcButton(
                text = "Back to Play",
                onClick = onBackToPlay,
                modifier = Modifier.fillMaxWidth(),
                variant = ArcButtonVariant.PRIMARY,
                minHeight = ArcSpacing.ButtonXl,
            )
            if (onAddFriend != null && state.opponentName.isNotBlank()) {
                ArcButton(
                    text = "Add ${state.opponentName} as friend",
                    onClick = onAddFriend,
                    modifier = Modifier.fillMaxWidth(),
                    variant = ArcButtonVariant.SECONDARY,
                    a11yLabel = "Add ${state.opponentName} as friend",
                )
            }
            if (onReport != null) {
                StatusPill(label = "Saved to both players' stats", tone = ArcTone.NEUTRAL)
                ArcButton(
                    text = "Report",
                    onClick = onReport,
                    modifier = Modifier.fillMaxWidth(),
                    variant = ArcButtonVariant.GHOST,
                )
            } else {
                Text(
                    "Saved to both players' stats.",
                    style = ArcType.Micro,
                    color = ArcColors.Text3,
                )
            }
            Spacer(Modifier.height(ArcSpacing.Lg))
        }
    }
}
