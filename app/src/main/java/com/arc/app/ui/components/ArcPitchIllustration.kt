package com.arc.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.arc.app.ui.theme.ArcColors

/** Minimal Arc line-art pitch for empty states; no third-party football marks. */
@Composable
fun ArcPitchIllustration(
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(132.dp)
            .semantics { contentDescription = "Line-art football pitch" },
    ) {
        val stroke = 1.5.dp.toPx()
        val inset = 8.dp.toPx()
        val fieldWidth = size.width - inset * 2
        val fieldHeight = size.height - inset * 2
        val line = ArcColors.Text2.copy(alpha = 0.7f)

        drawRoundRect(
            color = line,
            topLeft = Offset(inset, inset),
            size = Size(fieldWidth, fieldHeight),
            cornerRadius = CornerRadius(12.dp.toPx()),
            style = Stroke(stroke),
        )
        drawLine(
            color = line,
            start = Offset(size.width / 2f, inset),
            end = Offset(size.width / 2f, size.height - inset),
            strokeWidth = stroke,
        )
        drawCircle(
            color = line,
            radius = fieldHeight * 0.2f,
            center = Offset(size.width / 2f, size.height / 2f),
            style = Stroke(stroke),
        )
        val boxWidth = fieldWidth * 0.16f
        val boxHeight = fieldHeight * 0.54f
        drawRect(
            color = line,
            topLeft = Offset(inset, (size.height - boxHeight) / 2f),
            size = Size(boxWidth, boxHeight),
            style = Stroke(stroke),
        )
        drawRect(
            color = line,
            topLeft = Offset(size.width - inset - boxWidth, (size.height - boxHeight) / 2f),
            size = Size(boxWidth, boxHeight),
            style = Stroke(stroke),
        )
        drawArc(
            color = ArcColors.OrangeFill.copy(alpha = 0.9f),
            startAngle = -65f,
            sweepAngle = 130f,
            useCenter = false,
            topLeft = Offset(size.width / 2f - 13.dp.toPx(), size.height / 2f - 13.dp.toPx()),
            size = Size(26.dp.toPx(), 26.dp.toPx()),
            style = Stroke(2.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}
