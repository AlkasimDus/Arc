package com.arc.app.feature.friendmatch.overlay.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** ui.md §2.7: rounded 1.8 dp strokes on a 24-unit grid. */
enum class OverlayGlyph(private val path: String) {
    CLOCK("M12 3 a9 9 0 1 0 0 18 a9 9 0 1 0 0 -18 z M12 7 v5 l3 2"),
    KEY("M8 11 a4 4 0 1 0 0 8 a4 4 0 1 0 0 -8 z M11 12 L20 3 M16 7 l3 3"),
    EDIT("M4 20 l1 -4 L16 5 l3 3 L8 19 z M14 7 l3 3"),
    FLAG("M6 21 V4 h11 l-3 4 l3 4 H6"),
    PLAY("M8 5 l11 7 l-11 7 z"),
    BALL(
        "M12 3 a9 9 0 1 0 0 18 a9 9 0 1 0 0 -18 z M12 8 l4 3 l-1.5 4.5 h-5 L8 11 z " +
            "M12 3 v5 M20.5 9 L16 11 M17.5 19 l-3 -3.5 M6.5 19 l3 -3.5 M3.5 9 L8 11",
    ),
    TROPHY(
        "M8 4 h8 v6 a4 4 0 0 1 -8 0 z M8 6 H4 v1 a4 4 0 0 0 4 4 M16 6 h4 v1 a4 4 0 0 1 -4 4 " +
            "M12 14 v5 M8 20 h8",
    ),
    CLOSE("M6 6 L18 18 M18 6 L6 18"),
    CHECK("M5 12.5 l4.5 4.5 L19 7.5"),
    ALERT("M12 4 L21 19 H3 z M12 10 v4 M12 16.5 v0.1"),
    SHIELD("M12 3 l7 3 v5 c0 5 -3 8 -7 10 c-4 -2 -7 -5 -7 -10 V6 z"),
    COPY("M9 9 h10 v11 H9 z M6 15 H5 V4 h10 v2"),
    CHEVRON_DOWN("M6 9 l6 6 l6 -6"),
    MORE("M5 12 h0.1 M12 12 h0.1 M19 12 h0.1"),
    MINUS("M6 12 h12"),
    PLUS("M6 12 h12 M12 6 v12"),
    ;

    val vector: ImageVector by lazy {
        ImageVector.Builder(
            name = "Overlay.$name",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).addPath(
            pathData = addPathNodes(path),
            stroke = SolidColor(Color.White),
            strokeLineWidth = if (this == MORE) 2.6f else 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ).build()
    }
}

/** Decorative: the text next to it, or the control around it, says what it means. */
@Composable
internal fun OverlayIcon(glyph: OverlayGlyph, tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Icon(imageVector = glyph.vector, contentDescription = null, tint = tint, modifier = modifier.size(size))
}

/** The arc of the launcher icon: a white half ring that ends in Arc's orange. */
@Composable
internal fun ArcMark(size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val stroke = this.size.width * 0.17f
        val diameter = this.size.width - stroke
        // Only the upper half of the circle is drawn; this centers what is visible.
        val topLeft = Offset(stroke / 2, (this.size.height - diameter / 2 + stroke / 2) / 2)
        fun arc(color: Color, startAngle: Float, sweepAngle: Float) = drawArc(
            color = color,
            startAngle = startAngle,
            sweepAngle = sweepAngle,
            useCenter = false,
            topLeft = topLeft,
            size = Size(diameter, diameter),
            style = Stroke(width = stroke),
        )
        arc(OverlayColors.Text, startAngle = 180f, sweepAngle = 124f)
        arc(OverlayColors.Orange, startAngle = 316f, sweepAngle = 44f)
    }
}
