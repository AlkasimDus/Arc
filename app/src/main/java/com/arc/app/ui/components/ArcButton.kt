package com.arc.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.arc.app.ui.theme.ArcColors
import com.arc.app.ui.theme.ArcShape
import com.arc.app.ui.theme.ArcSpacing

/** Button variants from docs/design/ui.md §4 — one orange primary CTA per state. */
enum class ArcButtonVariant {
    PRIMARY,
    SECONDARY,
    TONAL_ORANGE,
    GHOST,
    DANGER,
}

/**
 * Brand button with ≥ 48dp touch target and single-line label by default.
 * `softWrap = false` keeps chip/label text from wrapping vertically on narrow screens.
 */
@Composable
fun ArcButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: ArcButtonVariant = ArcButtonVariant.PRIMARY,
    enabled: Boolean = true,
    a11yLabel: String? = null,
    maxLines: Int = 1,
    softWrap: Boolean = false,
    minHeight: androidx.compose.ui.unit.Dp = ArcSpacing.ButtonMd,
) {
    val baseModifier = modifier
        .heightIn(min = maxOf(ArcSpacing.MinTouchTarget, minHeight))
        .then(if (a11yLabel != null) Modifier.semantics { contentDescription = a11yLabel } else Modifier)
    val label: @Composable RowScope.() -> Unit = {
        Text(text = text, maxLines = maxLines, softWrap = softWrap)
    }
    when (variant) {
        ArcButtonVariant.PRIMARY -> Button(
            onClick = onClick,
            enabled = enabled,
            modifier = baseModifier,
            shape = ArcShape.Button,
            colors = ButtonDefaults.buttonColors(
                containerColor = ArcColors.OrangeFill,
                contentColor = ArcColors.OrangeInk,
                disabledContainerColor = ArcColors.Surface3,
                disabledContentColor = ArcColors.Text3,
            ),
            content = label,
        )
        ArcButtonVariant.SECONDARY -> OutlinedButton(
            onClick = onClick,
            enabled = enabled,
            modifier = baseModifier,
            shape = ArcShape.Button,
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = ArcColors.Text,
                disabledContentColor = ArcColors.Text3,
            ),
            border = BorderStroke(1.dp, ArcColors.LineStrong),
            content = label,
        )
        ArcButtonVariant.TONAL_ORANGE -> Button(
            onClick = onClick,
            enabled = enabled,
            modifier = baseModifier,
            shape = ArcShape.Chip,
            colors = ButtonDefaults.buttonColors(
                containerColor = ArcColors.OrangeTint,
                contentColor = ArcColors.Orange,
                disabledContainerColor = ArcColors.Surface2,
                disabledContentColor = ArcColors.Text3,
            ),
            border = BorderStroke(1.dp, ArcColors.OrangeBorder),
            content = label,
        )
        ArcButtonVariant.GHOST -> TextButton(
            onClick = onClick,
            enabled = enabled,
            modifier = baseModifier,
            colors = ButtonDefaults.textButtonColors(contentColor = ArcColors.Text2),
            content = label,
        )
        ArcButtonVariant.DANGER -> Button(
            onClick = onClick,
            enabled = enabled,
            modifier = baseModifier,
            shape = ArcShape.Button,
            colors = ButtonDefaults.buttonColors(
                containerColor = ArcColors.RedTint,
                contentColor = ArcColors.Red,
                disabledContainerColor = ArcColors.Surface2,
                disabledContentColor = ArcColors.Text3,
            ),
            content = label,
        )
    }
}
