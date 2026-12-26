package com.arc.app.feature.home.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.arc.app.feature.home.ui.theme.HomeColors
import com.arc.app.feature.home.ui.theme.HomeShape
import com.arc.app.feature.home.ui.theme.HomeSizeClass
import com.arc.app.feature.home.ui.theme.HomeSpacing
import com.arc.app.feature.home.ui.theme.HomeType
import com.arc.app.feature.home.ui.theme.LocalHomeMetrics

/**
 * Line-art pitch empty state: white card, ink pitch drawn with vector strokes, muted copy and
 * an orange [HomeRetryCta] (white label, >=48dp). Use when the feed is empty but healthy.
 *
 * Vertical spacing, padding and pitch height scale with [LocalHomeMetrics.vs]; horizontal
 * padding and the 48dp [HomeRetryCta] floor stay fixed. Centered and capped at 600dp on
 * [HomeSizeClass.Medium]/[HomeSizeClass.Expanded].
 */
@Composable
fun EmptyPitch(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = "No matches on the pitch",
    body: String = "Tournaments and friendlies you join will show up here.",
    ctaLabel: String = "Retry",
) {
    val metrics = LocalHomeMetrics.current
    val columnModifier = if (metrics.sizeClass != HomeSizeClass.Compact) {
        Modifier
            .widthIn(max = metrics.contentMaxWidth ?: 600.dp)
            .fillMaxWidth()
    } else {
        Modifier.fillMaxWidth()
    }
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = columnModifier
                .clip(HomeShape.Card)
                .background(HomeColors.Card)
                .padding(
                    horizontal = HomeSpacing.SectionGap,
                    vertical = metrics.vs(HomeSpacing.SectionGap),
                )
                .testTag(HomeComponentTags.EmptyPitch),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(metrics.vs(HomeSpacing.Horizontal)),
        ) {
            LineArtPitch(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(metrics.vs(160.dp)),
            )
            Text(
                text = title,
                style = HomeType.SectionTitle.copy(color = HomeColors.Muted),
                textAlign = TextAlign.Center,
            )
            Text(
                text = body,
                style = HomeType.Body.copy(color = HomeColors.Muted),
                textAlign = TextAlign.Center,
            )
            HomeRetryCta(
                label = ctaLabel,
                onClick = onRetry,
                testTag = HomeComponentTags.EmptyRetry,
            )
        }
    }
}

/** Top-down football pitch drawn purely from [HomeColors.Ink] strokes; decorative for TalkBack. */
@Composable
private fun LineArtPitch(modifier: Modifier = Modifier) {
    val ink = HomeColors.Ink
    Canvas(modifier = modifier) {
        val strokeWidth = 3.dp.toPx()
        val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round)
        val inset = strokeWidth / 2f + 4.dp.toPx()
        val left = inset
        val top = inset
        val right = size.width - inset
        val bottom = size.height - inset
        // Pitch outline
        drawRect(
            color = ink,
            topLeft = Offset(left, top),
            size = Size(right - left, bottom - top),
            style = stroke,
        )
        // Halfway line
        val centerX = size.width / 2f
        drawLine(
            color = ink,
            start = Offset(centerX, top),
            end = Offset(centerX, bottom),
            strokeWidth = strokeWidth,
        )
        // Centre circle and spot
        val centre = Offset(centerX, size.height / 2f)
        drawCircle(
            color = ink,
            radius = size.height * 0.2f,
            center = centre,
            style = stroke,
        )
        drawCircle(
            color = ink,
            radius = 2.5.dp.toPx(),
            center = centre,
        )
        // Penalty boxes and goal boxes at both ends
        val boxWidth = size.width * 0.15f
        val boxHeight = size.height * 0.55f
        val boxTop = (size.height - boxHeight) / 2f
        drawRect(
            color = ink,
            topLeft = Offset(left, boxTop),
            size = Size(boxWidth, boxHeight),
            style = stroke,
        )
        drawRect(
            color = ink,
            topLeft = Offset(right - boxWidth, boxTop),
            size = Size(boxWidth, boxHeight),
            style = stroke,
        )
        val goalWidth = boxWidth * 0.45f
        val goalHeight = boxHeight * 0.5f
        val goalTop = (size.height - goalHeight) / 2f
        drawRect(
            color = ink,
            topLeft = Offset(left, goalTop),
            size = Size(goalWidth, goalHeight),
            style = stroke,
        )
        drawRect(
            color = ink,
            topLeft = Offset(right - goalWidth, goalTop),
            size = Size(goalWidth, goalHeight),
            style = stroke,
        )
    }
}
