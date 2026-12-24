package com.arc.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.arc.app.ui.theme.ArcColors
import com.arc.app.ui.theme.ArcShape
import com.arc.app.ui.theme.ArcSpacing
import com.arc.app.ui.theme.ArcType

/** 124dp win-rate ring with an Electric Orange arc (ui.md §4). */
@Composable
fun StatRing(
    percent: Float,
    centerLabel: String,
    modifier: Modifier = Modifier,
) {
    val clamped = (percent.coerceIn(0f, 1f) * 100).toInt()
    Box(
        modifier = modifier
            .size(124.dp)
            .testTag("stats_ring")
            .semantics { contentDescription = "Win rate $clamped percent" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(124.dp)) {
            val stroke = 10.dp.toPx()
            val inset = stroke / 2
            drawArc(
                color = ArcColors.Surface3,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
                style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = StrokeCap.Round),
            )
            drawArc(
                color = ArcColors.OrangeFill,
                startAngle = -90f,
                sweepAngle = 360f * (clamped / 100f),
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
                style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = StrokeCap.Round),
            )
        }
        Text(
            text = centerLabel,
            style = ArcType.DisplayLg,
            color = ArcColors.Text,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** Stat card for records, streaks and goals. */
@Composable
fun StatCard(
    title: String,
    headline: String,
    detail: String? = null,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = ArcShape.Card,
        colors = CardDefaults.cardColors(containerColor = ArcColors.Surface1),
        border = androidx.compose.foundation.BorderStroke(1.dp, ArcColors.Line),
    ) {
        Column(modifier = Modifier.padding(ArcSpacing.CardPadding)) {
            Text(title, style = ArcType.Overline)
            Spacer(Modifier.height(4.dp))
            Text(headline, style = ArcType.DisplayMd, maxLines = 2)
            if (detail != null) {
                Spacer(Modifier.height(4.dp))
                Text(detail, style = ArcType.BodySm)
            }
        }
    }
}

/** 26dp W/L/D result pill (ui.md §4). */
@Composable
fun ResultPill(
    result: Char,
    modifier: Modifier = Modifier,
) {
    val (tint, color) = when (result.uppercaseChar()) {
        'W' -> ArcColors.OrangeTint to ArcColors.Orange
        'L' -> ArcColors.RedTint to ArcColors.Red
        else -> ArcColors.YellowTint to ArcColors.Yellow
    }
    val outcomeLabel = when (result.uppercaseChar()) {
        'W' -> "Win"
        'L' -> "Loss"
        else -> "Draw"
    }
    Box(
        modifier = modifier
            .size(26.dp)
            .testTag("result_pill")
            .background(tint, ArcShape.Tag)
            .semantics { contentDescription = "$outcomeLabel status" },
        contentAlignment = Alignment.Center,
    ) {
        Text(result.uppercaseChar().toString(), style = ArcType.Label, color = color, maxLines = 1)
    }
}

/** Compact horizontal win-rate bar used by Stats by-format rows. */
@Composable
fun WinRateBar(
    percent: Float,
    label: String,
    record: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(label, style = ArcType.Label, maxLines = 1, modifier = Modifier.width(90.dp))
        TtlProgress(progress = percent)
        Text(record, style = ArcType.BodySm, maxLines = 1, softWrap = false, modifier = Modifier.weight(1f))
    }
}
