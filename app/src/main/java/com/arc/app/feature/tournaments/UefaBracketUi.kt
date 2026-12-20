package com.arc.app.feature.tournaments

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arc.app.R
import com.arc.app.core.designsystem.ArcColors

/**
 * SCR-11 shared UEFA-style bracket presentation — structure mirrors the
 * UEFA.com bracket view (round columns, two-row match pills, seed numbers,
 * three-letter crest codes, orthogonal connector wires) rendered exclusively
 * in the official Arc palette: orange, navy blue, white/grey.
 *
 * Used by both the tournament bracket screen and the Arc Champion League
 * knockout tab so the knockout language stays identical across the app.
 */

enum class UefaSideKind { SEATED, ADVANCE, PENDING }

data class UefaSide(
    /** Seated only — the id reported back on a winner pick. */
    val participantId: String?,
    val name: String,
    val seed: Int,
    val isYou: Boolean,
    val isWinner: Boolean,
    val kind: UefaSideKind,
)

data class UefaMatchCard(
    val id: String,
    val sideA: UefaSide,
    val sideB: UefaSide,
    /** Organizer-only: the match is seated, unplayed and reportable. */
    val isReportable: Boolean,
    val isYourNext: Boolean,
)

data class UefaBracketColumn(
    val title: String,
    val matches: List<UefaMatchCard>,
)

// Layout metrics — fixed so connector wires line up across columns.
private val CardWidth =204.dp
private val CardHeight =79.dp
private val RowHeight =26.dp
private val StripHeight =18.dp
private val ColumnGap =10.dp
private val BaseCell = CardHeight + ColumnGap
private val WireWidth =26.dp

private val CanvasNavy = Color(ArcColors.NAVY_900)
private val CardNavy = Color(ArcColors.NAVY_800)
private val LineNavy = Color(ArcColors.NAVY_600)
private val AccentOrange = Color(ArcColors.ORANGE_500)
private val AccentOrangeSoft = Color(ArcColors.ORANGE_300)
private val TextBright = Color(ArcColors.TEXT_ON_DARK)
private val TextMuted = Color(ArcColors.GREY_400)

@Composable
fun UefaSideRow(side: UefaSide) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(RowHeight)
            .padding(horizontal =6.dp),
    ) {
        if (side.isWinner) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(14.dp)
                    .background(AccentOrange, RoundedCornerShape(2.dp)),
            )
            Spacer(modifier = Modifier.width(4.dp))
        }
        Text(
            text = side.seed.toString(),
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            textAlign = TextAlign.End,
            modifier = Modifier.width(16.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        when (side.kind) {
            UefaSideKind.SEATED -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(18.dp)
                        .background(LineNavy, CircleShape),
                ) {
                    Text(
                        text = side.name.take(3).uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextBright,
                        maxLines =1,
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = side.name,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (side.isWinner) FontWeight.Bold else FontWeight.Normal,
                    color = when {
                        side.isYou -> AccentOrangeSoft
                        side.isWinner -> TextBright
                        else -> TextBright.copy(alpha =.55f)
                    },
                    maxLines =1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            UefaSideKind.ADVANCE -> {
                Text(
                    text = stringResource(R.string.bracket_advance),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    modifier = Modifier.weight(1f),
                )
            }
            UefaSideKind.PENDING -> {
                Text(
                    text = stringResource(R.string.bracket_tbd),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * One match pill: two stacked side rows plus the fixed bottom strip —
 * "Report result" (organizer, orange), "YOUR NEXT MATCH" (your next, orange),
 * or empty. Fixed height keeps the connector grid aligned.
 */
@Composable
fun UefaMatchCardView(
    card: UefaMatchCard,
    onReport: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .width(CardWidth)
            .height(CardHeight)
            .background(CardNavy, RoundedCornerShape(6.dp))
            .border(
                width = if (card.isYourNext) 2.dp else 1.dp,
                color = if (card.isYourNext) AccentOrange else LineNavy,
                shape = RoundedCornerShape(6.dp),
            )
            .clip(RoundedCornerShape(6.dp))
            .padding(vertical =4.dp),
    ) {
        UefaSideRow(card.sideA)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(LineNavy),
        )
        UefaSideRow(card.sideB)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(StripHeight)
                .then(
                    if (card.isReportable) {
                        Modifier.clickable { onReport(card.id) }
                    } else {
                        Modifier
                    },
                ),
        ) {
            when {
                card.isReportable -> Text(
                    text = stringResource(R.string.detail_report),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = AccentOrange,
                )
                card.isYourNext -> Text(
                    text = stringResource(R.string.bracket_your_next),
                    style = MaterialTheme.typography.labelSmall,
                    color = AccentOrangeSoft,
                    letterSpacing =.5.sp,
                )
            }
        }
    }
}

/**
 * Horizontal ladder: one column per round, orthogonal connector wires drawn
 * behind the cards. Round r match i sits at cell(r)·(i+½) so it is exactly
 * the midpoint of its two feeders in round r+1 — the UEFA bracket grid.
 */
@Composable
fun UefaBracketCanvas(
    columns: List<UefaBracketColumn>,
    onReport: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier) {
        columns.forEachIndexed { round, column ->
            val cell = BaseCell * (1 shl round).toFloat()
            val totalHeight = cell * column.matches.size
            val isLast = round == columns.lastIndex
            Column {
                Column(
                    modifier = Modifier.padding(bottom =6.dp),
                ) {
                    Text(
                        text = column.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color(ArcColors.WHITE),
                        maxLines =1,
                    )
                    Box(
                        modifier = Modifier
                            .width(28.dp)
                            .height(3.dp)
                            .background(AccentOrange, RoundedCornerShape(2.dp)),
                    )
                }
                Box(
                    modifier = Modifier
                        .width(CardWidth + if (isLast)0.dp else WireWidth)
                        .height(totalHeight),
                ) {
                    if (!isLast) {
                        Canvas(modifier = Modifier.matchParentSize()) {
                            val cardPx = CardWidth.toPx()
                            val wirePx = WireWidth.toPx()
                            val midX = cardPx + wirePx /2f
                            val endX = cardPx + wirePx
                            val nextCell = BaseCell * (1 shl (round +1)).toFloat()
                            val stroke =2f
                            column.matches.forEachIndexed { index, _ ->
                                val y = (cell *(index +.5f)).toPx()
                                val parentY =(nextCell *(index /2 +.5f)).toPx()
                                drawLine(
                                    color = TextBright.copy(alpha =.35f),
                                    start = Offset(cardPx, y),
                                    end = Offset(midX, y),
                                    strokeWidth = stroke,
                                )
                                drawLine(
                                    color = TextBright.copy(alpha =.35f),
                                    start = Offset(midX, y),
                                    end = Offset(midX, parentY),
                                    strokeWidth = stroke,
                                )
                                drawLine(
                                    color = TextBright.copy(alpha =.35f),
                                    start = Offset(midX, parentY),
                                    end = Offset(endX, parentY),
                                    strokeWidth = stroke,
                                )
                            }
                        }
                    }
                    column.matches.forEachIndexed { index, match ->
                        val centerY = cell *(index +.5f)
                        Box(
                            modifier = Modifier
                                .offset(y = centerY - CardHeight /2f)
                                .width(CardWidth)
                                .height(CardHeight),
                        ) {
                            UefaMatchCardView(card = match, onReport = onReport)
                        }
                    }
                }
            }
        }
    }
}

/** Champion banner shown above the ladder when the bracket is finished. */
@Composable
fun UefaChampionBanner(name: String) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .background(CardNavy, RoundedCornerShape(8.dp))
            .border(1.dp, AccentOrange, RoundedCornerShape(8.dp))
            .padding(vertical =10.dp),
    ) {
        Text(
            text = stringResource(R.string.bracket_champion),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = AccentOrange,
            letterSpacing =2.sp,
        )
        Text(
            text = name,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = Color(ArcColors.WHITE),
        )
    }
}

/**
 * Organizer result dialog — pick the winner of one seated match
 * (FR-TO-04). Rows are the two seated players; tapping reports.
 */
@Composable
fun UefaReportDialog(
    card: UefaMatchCard,
    onPick: (winnerId: String) -> Unit,
    onDismiss: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("report_dialog"),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = stringResource(R.string.detail_report),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(R.string.bracket_pick_winner),
                style = MaterialTheme.typography.bodyMedium,
                color = Color(ArcColors.GREY_600),
                modifier = Modifier.padding(top =4.dp, bottom =12.dp),
            )
            listOf(card.sideA, card.sideB).forEach { side ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(ArcColors.GREY_50))
                        .clickable { side.participantId?.let(onPick) }
                        .padding(horizontal =12.dp, vertical =10.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(24.dp)
                            .background(LineNavy, CircleShape),
                    ) {
                        Text(
                            text = side.name.take(3).uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(ArcColors.WHITE),
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = side.name,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.detail_cancel))
                }
            }
        }
    }
}
