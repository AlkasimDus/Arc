package com.arc.app.core.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Frozen v1 buttons (design-system.md §2): radius 14dp, no shadow,
 * targets >= 48dp (default h52). Disabled = [ArcTrack] + muted ink.
 */
@Composable
fun ArcPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
    leadingIconContentDescription: String? = null,
    height: Dp = ArcButtonHeight,
) = ArcDsButton(ArcOrange, Color.White, null, text, onClick, modifier, enabled, leadingIcon, leadingIconContentDescription, height)

@Composable
fun ArcSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
    leadingIconContentDescription: String? = null,
    height: Dp = ArcButtonHeight,
) = ArcDsButton(
    ArcWhite, ArcInk, BorderStroke(ArcHairlineWidth, ArcHairline),
    text, onClick, modifier, enabled, leadingIcon, leadingIconContentDescription, height,
)

@Composable
fun ArcTintedButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
    leadingIconContentDescription: String? = null,
    height: Dp = ArcButtonHeight,
) = ArcDsButton(ArcPeach, ArcInk, null, text, onClick, modifier, enabled, leadingIcon, leadingIconContentDescription, height)

@Composable
private fun ArcDsButton(
    container: Color,
    content: Color,
    border: BorderStroke?,
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    leadingIcon: ImageVector?,
    leadingIconContentDescription: String?,
    height: Dp,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(height),
        shape = RoundedCornerShape(ArcRadiusButton),
        colors = ButtonDefaults.buttonColors(
            containerColor = container,
            contentColor = content,
            disabledContainerColor = ArcTrack,
            disabledContentColor = ArcInk3,
        ),
        border = border,
        elevation = ButtonDefaults.elevation(
            defaultElevation = ArcElevation,
            pressedElevation = ArcElevation,
            hoveredElevation = ArcElevation,
            focusedElevation = ArcElevation,
            disabledElevation = ArcElevation,
        ),
        contentPadding = PaddingValues(horizontal = 20.dp),
    ) {
        if (leadingIcon != null) {
            Icon(leadingIcon, leadingIconContentDescription, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = ArcType.Button, maxLines = 1)
    }
}
