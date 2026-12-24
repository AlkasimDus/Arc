package com.arc.app.feature.friendmatch.overlay.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.arc.app.feature.friendmatch.ui.common.ProvideFriendMatchAccessibility

/**
 * Arc's navy and orange, ui.md §2.1 (dark). The names follow ui.md §10, so that these can point at
 * the shared tokens once the in-app theme has them (ARC-44).
 *
 * [Text3] fails 4.5:1 on [Surface3] and on orange tints: use [Text2] there. Orange fills always
 * take [OrangeInk], never white.
 */
internal object OverlayColors {
    val Bg = Color(0xFF060D1C)
    val Surface1 = Color(0xFF0C1830)
    val Surface2 = Color(0xFF132342)
    val Surface3 = Color(0xFF1B3057)
    val Line = Color(0xFF1B3057)
    val LineStrong = Color(0xFF7A8BA8)

    /** [Surface1] at 95 %: `rgba(12, 24, 48, .95)`. */
    val Glass = Color(0xF20C1830)

    /** The light edge that lifts the panel off the game behind it. */
    val GlassEdge = Color(0x24FFFFFF)

    val Text = Color(0xFFFFFFFF)
    val Text2 = Color(0xFFB8C4D9)
    val Text3 = Color(0xFF7A8BA8)

    val Orange = Color(0xFFFF6B00)
    val OrangeInk = Color(0xFF060D1C)
    val Cyan = Color(0xFF49D6FF)
    val Yellow = Color(0xFFFFD60A)
    val Green = Color(0xFF39D98A)
    val Red = Color(0xFFFF5D6C)
    val Violet = Color(0xFFA493FF)
}

/** ui.md §2.4, in its fallback family: Sora and Inter are not in the app. */
internal object OverlayType {
    val Title = style(20.sp, 26.sp, FontWeight.Bold)
    val TitleSm = style(17.sp, 24.sp, FontWeight.Bold)
    val Body = style(15.sp, 22.sp, FontWeight.Normal)
    val BodySm = style(13.sp, 18.sp, FontWeight.Normal)
    val Label = style(13.sp, 18.sp, FontWeight.SemiBold)
    val Overline = style(11.sp, 16.sp, FontWeight.Bold).copy(letterSpacing = 0.12.em)
    val Micro = style(10.5.sp, 14.sp, FontWeight.SemiBold)
    val Code = style(34.sp, 38.sp, FontWeight.ExtraBold).copy(letterSpacing = 0.08.em)
    val Score = style(32.sp, 36.sp, FontWeight.ExtraBold)

    /** Tabular figures everywhere: a countdown must not make its row wobble. */
    private fun style(size: TextUnit, line: TextUnit, weight: FontWeight) = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = size,
        lineHeight = line,
        fontWeight = weight,
        fontFeatureSettings = "tnum",
    )
}

internal object OverlayShapes {
    val Panel = RoundedCornerShape(26.dp)
    val Card = RoundedCornerShape(20.dp)
    val Button = RoundedCornerShape(16.dp)
    val Tile = RoundedCornerShape(10.dp)
    val Pill = RoundedCornerShape(percent = 50)
}

private val OverlayColorScheme = darkColorScheme(
    primary = OverlayColors.Orange,
    onPrimary = OverlayColors.OrangeInk,
    background = OverlayColors.Bg,
    onBackground = OverlayColors.Text,
    surface = OverlayColors.Surface1,
    onSurface = OverlayColors.Text,
    surfaceVariant = OverlayColors.Surface2,
    onSurfaceVariant = OverlayColors.Text2,
    outline = OverlayColors.LineStrong,
    outlineVariant = OverlayColors.Line,
    error = OverlayColors.Red,
    onError = OverlayColors.OrangeInk,
)

private val OverlayTypography = Typography(
    titleLarge = OverlayType.Title,
    titleMedium = OverlayType.TitleSm,
    bodyLarge = OverlayType.Body,
    bodyMedium = OverlayType.BodySm,
    labelLarge = OverlayType.Label,
    labelSmall = OverlayType.Micro,
)

/**
 * Wraps everything inside the overlay window, which has no activity theme of its own. Always dark,
 * whatever the phone is set to: the panel floats over a game, not over an app.
 */
@Composable
fun OverlayTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = OverlayColorScheme, typography = OverlayTypography) {
        ProvideFriendMatchAccessibility {
            CompositionLocalProvider(
                LocalContentColor provides OverlayColors.Text,
                LocalTextStyle provides OverlayType.Body,
                content = content,
            )
        }
    }
}
