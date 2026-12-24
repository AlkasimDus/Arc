package com.arc.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/** Shape scale from docs/design/ui.md §2.5. */
object ArcShape {
    val Tag = RoundedCornerShape(8.dp)
    val Chip = RoundedCornerShape(10.dp)
    val ButtonSmall = RoundedCornerShape(11.dp)
    val Input = RoundedCornerShape(14.dp)
    val Button = RoundedCornerShape(16.dp)
    val Card = RoundedCornerShape(20.dp)
    val ButtonLarge = RoundedCornerShape(20.dp)
    val Sheet = RoundedCornerShape(26.dp)
    val Pill = RoundedCornerShape(50)
}

val ArcBrandShapes = Shapes(
    extraSmall = ArcShape.Tag,
    small = ArcShape.Chip,
    medium = ArcShape.Card,
    large = ArcShape.Sheet,
    extraLarge = ArcShape.Sheet,
)
