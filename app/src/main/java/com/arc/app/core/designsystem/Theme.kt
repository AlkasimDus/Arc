package com.arc.app.core.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Arc theme — LIGHT is the default (PO decision 2026-12-16, docs/05 §2.5),
 * full dark theme switchable later via Settings.
 *
 * Contrast rule (docs/05 §2.6): orange surfaces always take NAVY labels —
 * white on orange fails WCAG AA (2.7:1) and is banned.
 *
 * internal (was private): unit tests assert the scheme tokens — Material 3's
 * baseline purple leaked into the NavigationBar on device 2026-12-16 because
 * secondaryContainer/surfaceContainer were left at defaults. Guarded by
 * ThemeColorsTest.
 */
internal val LightColors = lightColorScheme(
    primary = Color(ArcColors.ORANGE_500),
    onPrimary = Color(ArcColors.NAVY_900),
    primaryContainer = Color(ArcColors.ORANGE_300),
    onPrimaryContainer = Color(ArcColors.NAVY_900),
    secondary = Color(ArcColors.NAVY_600),
    onSecondary = Color(ArcColors.WHITE),
    background = Color(ArcColors.WHITE),
    onBackground = Color(ArcColors.GREY_900),
    surface = Color(ArcColors.WHITE),
    onSurface = Color(ArcColors.GREY_900),
    surfaceVariant = Color(ArcColors.GREY_50),
    onSurfaceVariant = Color(ArcColors.GREY_600),
    outline = Color(ArcColors.GREY_200),
    // NavigationBar selection (docs/05 brand: orange/navy/white-grey only —
    // M3 defaults are baseline purple and were visible on device).
    secondaryContainer = Color(ArcColors.ORANGE_300),
    onSecondaryContainer = Color(ArcColors.NAVY_900),
    surfaceContainer = Color(ArcColors.GREY_50),
    error = Color(ArcColors.ERROR),
    onError = Color(ArcColors.WHITE),
    // Semantic success/warning have no Material3 slots — use ArcColors.SUCCESS/WARNING directly.
)

internal val DarkColors = darkColorScheme(
    primary = Color(ArcColors.ORANGE_500),
    onPrimary = Color(ArcColors.NAVY_900),
    primaryContainer = Color(ArcColors.ORANGE_600),
    onPrimaryContainer = Color(ArcColors.WHITE),
    secondary = Color(ArcColors.ORANGE_300),
    onSecondary = Color(ArcColors.NAVY_900),
    background = Color(ArcColors.NAVY_950),
    onBackground = Color(ArcColors.TEXT_ON_DARK),
    surface = Color(ArcColors.NAVY_800),
    onSurface = Color(ArcColors.TEXT_ON_DARK),
    surfaceVariant = Color(ArcColors.NAVY_700),
    onSurfaceVariant = Color(ArcColors.GREY_400),
    outline = Color(ArcColors.NAVY_600),
    // Nav selection parity with LightColors.
    secondaryContainer = Color(ArcColors.NAVY_700),
    onSecondaryContainer = Color(ArcColors.ORANGE_300),
    surfaceContainer = Color(ArcColors.NAVY_800),
    error = Color(ArcColors.ERROR),
    onError = Color(ArcColors.WHITE),
)

@Composable
fun ArcTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    // PO decision: light default for V1; system dark still honored (full dark theme
    // toggle ships with Settings — SCR-21). Revisit when Settings lands.
    val colors = if (darkTheme) DarkColors else LightColors
    MaterialTheme(
        colorScheme = colors,
        typography = ArcTypography,
        content = content,
    )
}
