package com.arc.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val ColorLightBg = Color(0xFFF3F5F9)
private val ColorLightSurface = Color(0xFFFFFFFF)
private val ColorLightSurfaceVariant = Color(0xFFE9EDF5)
private val ColorLightSurfaceSelected = Color(0xFFE2E8F0)
private val ColorLightOutline = Color(0xFFCBD5E1)
private val ColorLightText = Color(0xFF091326)
private val ColorLightTextSecondary = Color(0xFF475569)
private val ColorLightOrangeText = Color(0xFFD95800)
private val ColorArcOrange = Color(0xFFFF6B00)

/** Material 3 Stadium Night palette; dynamic color stays disabled. */
val ArcDarkScheme = darkColorScheme(
    primary = ColorArcOrange,
    onPrimary = Color(0xFF060D1C),
    primaryContainer = Color(0xFF1B3057),
    onPrimaryContainer = ColorArcOrange,
    secondary = Color(0xFF49D6FF),
    onSecondary = Color(0xFF060D1C),
    secondaryContainer = Color(0xFF132342),
    onSecondaryContainer = ColorArcOrange,
    tertiary = Color(0xFFA493FF),
    onTertiary = Color(0xFF060D1C),
    background = Color(0xFF060D1C),
    onBackground = Color.White,
    surface = Color(0xFF0C1830),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF132342),
    onSurfaceVariant = Color(0xFFB8C4D9),
    surfaceContainer = Color(0xFF132342),
    surfaceContainerHigh = Color(0xFF132342),
    surfaceContainerHighest = Color(0xFF1B3057),
    outline = Color(0xFF1B3057),
    outlineVariant = Color(0xFF7A8BA8),
    error = Color(0xFFFF5D6C),
    onError = Color.White,
)

/** Light-first palette with a separate orange text accent and white action labels. */
val ArcLightScheme = lightColorScheme(
    primary = ColorArcOrange,
    onPrimary = Color.White,
    primaryContainer = ColorLightSurface,
    onPrimaryContainer = ColorLightOrangeText,
    secondary = ColorLightSurfaceVariant,
    onSecondary = ColorLightText,
    secondaryContainer = ColorLightSurfaceVariant,
    onSecondaryContainer = ColorLightOrangeText,
    tertiary = Color(0xFF5B4BD6),
    onTertiary = Color.White,
    background = ColorLightBg,
    onBackground = ColorLightText,
    surface = ColorLightSurface,
    onSurface = ColorLightText,
    surfaceVariant = ColorLightSurfaceVariant,
    onSurfaceVariant = ColorLightTextSecondary,
    surfaceContainer = ColorLightBg,
    surfaceContainerHigh = ColorLightSurfaceVariant,
    surfaceContainerHighest = ColorLightSurfaceSelected,
    outline = ColorLightOutline,
    outlineVariant = ColorLightOutline,
    error = Color(0xFFC4263A),
    onError = Color.White,
)

@Composable
fun ArcTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit,
) {
    ArcColors.applyDarkTheme(darkTheme)
    MaterialTheme(
        colorScheme = if (darkTheme) ArcDarkScheme else ArcLightScheme,
        typography = ArcBrandTypography,
        shapes = ArcBrandShapes,
        content = content,
    )
}
