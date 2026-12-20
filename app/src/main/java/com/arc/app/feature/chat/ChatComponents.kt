package com.arc.app.feature.chat

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.arc.app.core.designsystem.ArcColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text

/**
 * Double-check delivery/read glyph (docs/05 "Bubble group"): sent =
 * single tick, delivered = double tick (`grey-600`), read = double tick
 * (`orange-500`). Caller supplies the TalkBack label so the glyph is never
 * the sole signifier (docs/04 §5).
 */
@Composable
fun StatusTicks(
    glyph: StatusGlyph,
    tint: Color,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    if (glyph == StatusGlyph.NONE) return
    val description = contentDescription
    Canvas(
        modifier = modifier.then(
            if (description != null) {
                Modifier.semantics { this.contentDescription = description }
            } else {
                Modifier
            },
        ),
    ) {
        val stroke = Stroke(
            width = size.height * 0.2f,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
        fun check(shift: Float) {
            val path = Path().apply {
                val x = size.width * shift
                moveTo(x + size.width * 0.12f, size.height * 0.55f)
                lineTo(x + size.width * 0.38f, size.height * 0.78f)
                lineTo(x + size.width * 0.86f, size.height * 0.26f)
            }
            drawPath(path, color = tint, style = stroke)
        }
        if (glyph == StatusGlyph.SENT) {
            check(0f)
        } else {
            check(-0.18f)
            check(0.18f)
        }
    }
}

/** Navy-700 circle with initials (docs/05 Avatar — list size). */
@Composable
fun ChatAvatar(
    initials: String,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(ArcColors.NAVY_700)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initials,
            style = MaterialTheme.typography.labelLarge,
            color = Color(ArcColors.WHITE),
        )
    }
}

/**
 * Voice waveform (docs/05 "Voice message bubble"): bars scaled from peaks
 * 0..1 — played `orange-500`, unplayed `grey-400`, playhead dot on top of
 * the progress position.
 */
@Composable
fun VoiceWaveform(
    peaks: List<Float>,
    progress: Float,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        if (peaks.isEmpty()) return@Canvas
        val barWidth = 2.dp.toPx()
        val gap = 2.dp.toPx()
        val count = peaks.size
        val step = barWidth + gap
        val maxBar = size.height
        val minBar = 6.dp.toPx()
        val clampedProgress = progress.coerceIn(0f, 1f)
        peaks.forEachIndexed { index, peak ->
            val x = index * step + barWidth / 2f
            if (x > size.width) return@forEachIndexed
            val barHeight = (minBar + (maxBar - minBar) * peak.coerceIn(0f, 1f))
            val played = index.toFloat() / count <= clampedProgress
            drawLine(
                color = if (played) Color(ArcColors.ORANGE_500) else Color(ArcColors.GREY_400),
                start = Offset(x, (maxBar - barHeight) / 2f),
                end = Offset(x, (maxBar + barHeight) / 2f),
                strokeWidth = barWidth,
                cap = StrokeCap.Round,
            )
        }
        val headX = (size.width * clampedProgress).coerceAtMost(size.width - 4.dp.toPx())
        drawCircle(
            color = Color(ArcColors.ORANGE_500),
            radius = 4.dp.toPx(),
            center = Offset(headX, size.height / 2f),
        )
    }
}

/**
 * Custom mic glyph (docs/05 §7 — material-icons-core has no Mic; extended
 * set was removed 2026-12-16). Capsule + holder arc + stem + base on a
 * 24-unit grid, drawn to fill [modifier].
 */
@Composable
fun ChatMicIcon(
    modifier: Modifier = Modifier,
    tint: Color,
) {
    Canvas(modifier = modifier) {
        val u = size.minDimension / 24f
        drawRoundRect(
            color = tint,
            topLeft = Offset(8f * u, 2f * u),
            size = androidx.compose.ui.geometry.Size(8f * u, 12f * u),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f * u, 4f * u),
        )
        drawArc(
            color = tint,
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(6f * u, 7f * u),
            size = androidx.compose.ui.geometry.Size(12f * u, 12f * u),
            style = Stroke(width = 2f * u, cap = StrokeCap.Round),
        )
        drawLine(
            color = tint,
            start = Offset(12f * u, 19f * u),
            end = Offset(12f * u, 22f * u),
            strokeWidth = 2f * u,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = tint,
            start = Offset(9f * u, 22f * u),
            end = Offset(15f * u, 22f * u),
            strokeWidth = 2f * u,
            cap = StrokeCap.Round,
        )
    }
}

/** Custom pause glyph (two bars) — same icon constraints as [ChatMicIcon]. */
@Composable
fun ChatPauseIcon(
    modifier: Modifier = Modifier,
    tint: Color,
    contentDescription: String? = null,
) {
    val description = contentDescription
    Canvas(
        modifier = modifier.then(
            if (description != null) {
                Modifier.semantics { this.contentDescription = description }
            } else {
                Modifier
            },
        ),
    ) {
        val u = size.minDimension / 24f
        drawRoundRect(
            color = tint,
            topLeft = Offset(6f * u, 4f * u),
            size = androidx.compose.ui.geometry.Size(4f * u, 16f * u),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(1f * u, 1f * u),
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(14f * u, 4f * u),
            size = androidx.compose.ui.geometry.Size(4f * u, 16f * u),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(1f * u, 1f * u),
        )
    }
}
