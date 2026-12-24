package com.arc.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val ColorLightBg = androidx.compose.ui.graphics.Color(0xFFF5F7FA)
private val ColorLightSurface = androidx.compose.ui.graphics.Color(0xFFFFFFFF)
private val ColorLightSurfaceVariant = androidx.compose.ui.graphics.Color(0xFFEDF1F7)
private val ColorLightOutline = androidx.compose.ui.graphics.Color(0xFFD9E0EA)
private val ColorLightOutlineStrong = androidx.compose.ui.graphics.Color(0xFFB9C4D6)

/**
 * Material 3 color schemes derived strictly from [ArcColors].
 * Dark ("Stadium Night") is the default; dynamic color is disabled so the
 * Electric Orange / Deep Navy brand trio can never be replaced by wallpaper
 * palettes.
 */
val ArcDarkScheme = darkColorScheme(
    primary = ArcColors.Orange,
    onPrimary = ArcColors.OrangeInk,
    primaryContainer = ArcColors.Surface3,
    onPrimaryContainer = ArcColors.Orange,
    secondary = ArcColors.Cyan,
    onSecondary = ArcColors.Bg,
    secondaryContainer = ArcColors.Surface2,
    onSecondaryContainer = ArcColors.Orange,
    tertiary = ArcColors.Violet,
    onTertiary = ArcColors.Bg,
    background = ArcColors.Bg,
    onBackground = ArcColors.Text,
    surface = ArcColors.Surface1,
    onSurface = ArcColors.Text,
    surfaceVariant = ArcColors.Surface2,
    onSurfaceVariant = ArcColors.Text2,
    surfaceContainer = ArcColors.Surface2,
    surfaceContainerHigh = ArcColors.Surface2,
    surfaceContainerHighest = ArcColors.Surface3,
    outline = ArcColors.Line,
    outlineVariant = ArcColors.LineStrong,
    error = ArcColors.Red,
    onError = ArcColors.Text,
)

/** Optional light scheme (ui.md §2.2) using contrast-safe `-text` variants. */
val ArcLightScheme = lightColorScheme(
    primary = ArcColors.Orange,
    onPrimary = ArcColors.OrangeInk,
    primaryContainer = ColorLightSurface,
    onPrimaryContainer = ArcColors.OrangeText,
    secondary = ArcColors.Bg,
    onSecondary = ArcColors.Text,
    secondaryContainer = ColorLightSurfaceVariant,
    onSecondaryContainer = ArcColors.OrangeText,
    background = ColorLightBg,
    onBackground = ArcColors.Bg,
    surface = ColorLightSurface,
    onSurface = ArcColors.Bg,
    surfaceVariant = ColorLightSurfaceVariant,
    onSurfaceVariant = Color(0xFF47536B),
    surfaceContainer = ColorLightBg,
    surfaceContainerHigh = ColorLightSurfaceVariant,
    surfaceContainerHighest = Color(0xFFE2E8F1),
    outline = ColorLightOutline,
    outlineVariant = ColorLightOutlineStrong,
    error = ArcColors.Red,
    onError = Color(0xFFC4263A),
)

@Composable
fun ArcTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) ArcDarkScheme else ArcLightScheme,
        typography = ArcBrandTypography,
        shapes = ArcBrandShapes,
        content = content,
    )
}
