package com.arc.app.ui.theme

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color

/**
 * Arc brand tokens shared by the app's Compose surfaces.
 *
 * Dark remains available for users who choose it. Light is the first-install
 * default and uses the specified deeper orange accent separately from orange
 * action fills. Tokens are snapshot-backed so existing feature components
 * recompose immediately when the app appearance changes.
 */
object ArcColors {
    private val darkMode = mutableStateOf(false)
    private val isDark: Boolean get() = darkMode.value

    internal fun applyDarkTheme(enabled: Boolean) {
        darkMode.value = enabled
    }

    private val DarkBg = Color(0xFF060D1C)
    private val DarkSurface1 = Color(0xFF0C1830)
    private val DarkSurface2 = Color(0xFF132342)
    private val DarkSurface3 = Color(0xFF1B3057)
    private val DarkLineStrong = Color(0xFF7A8BA8)
    private val DarkText2 = Color(0xFFB8C4D9)
    private val DarkText3 = Color(0xFF7A8BA8)

    private val LightBg = Color(0xFFF3F5F9)
    private val LightSurface1 = Color(0xFFFFFFFF)
    private val LightSurface2 = Color(0xFFE9EDF5)
    private val LightSurface3 = Color(0xFFE2E8F0)
    private val LightLine = Color(0xFFCBD5E1)
    private val LightText = Color(0xFF091326)
    private val LightText2 = Color(0xFF475569)
    private val LightText3 = Color(0xFF64748B)

    // Brand canvas and surfaces
    val BrandNavy = Color(0xFF060D1C)
    val Bg: Color get() = if (isDark) DarkBg else LightBg
    val Surface1: Color get() = if (isDark) DarkSurface1 else LightSurface1
    val Surface2: Color get() = if (isDark) DarkSurface2 else LightSurface2
    val Surface3: Color get() = if (isDark) DarkSurface3 else LightSurface3
    val Line: Color get() = if (isDark) DarkSurface3 else LightLine
    val LineStrong: Color get() = if (isDark) DarkLineStrong else LightLine

    // Typography
    val Text: Color get() = if (isDark) Color.White else LightText
    val Text2: Color get() = if (isDark) DarkText2 else LightText2
    val Text3: Color get() = if (isDark) DarkText3 else LightText3

    // Primary action
    /** Electric Orange used for primary action fills and decorative accents. */
    val OrangeFill = Color(0xFFFF6B00)
    /** Text/icons on light surfaces use a deeper orange for contrast. */
    val OrangeText = Color(0xFFD95800)
    /** Orange text/icon token adapts while action fills remain Electric Orange. */
    val Orange: Color get() = if (isDark) OrangeFill else OrangeText
    /** Navy ink on dark-mode orange; crisp white on light-mode orange actions. */
    val OrangeInk: Color get() = if (isDark) DarkBg else Color.White

    // Semantic status colors
    val Green = Color(0xFF39D98A)
    val Red = Color(0xFFFF5D6C)
    /** Signal color for attention, pending confirmation, warnings, and draws. */
    val Yellow = Color(0xFFFFD60A)
    val Cyan = Color(0xFF49D6FF)
    val Violet = Color(0xFFA493FF)

    // Semantic aliases (ui.md §2.3)
    val Success get() = Green
    val Error get() = Red
    val Warning get() = Yellow
    val Info get() = Cyan

    // Tints for chips, badges and tonal buttons (ui.md §2.1: 10–14% fill, 30–45% border)
    val OrangeTint = OrangeFill.copy(alpha = 0.12f)
    val OrangeBorder = OrangeFill.copy(alpha = 0.45f)
    val CyanTint = Cyan.copy(alpha = 0.12f)
    val VioletTint = Violet.copy(alpha = 0.12f)
    val GreenTint = Green.copy(alpha = 0.12f)
    val RedTint = Red.copy(alpha = 0.12f)
    val YellowTint = Yellow.copy(alpha = 0.12f)
    val NeutralTint: Color get() = Surface2
    val OrangeGlow = OrangeFill.copy(alpha = 0.25f)
    /** Selected filter chip fill, matching ui.md's 10–14% orange tint. */
    val FilterSelectedFill = OrangeTint
    val SeriesSelectedTint = OrangeFill.copy(alpha = 0.08f)
    val TopHighlight: Color get() = if (isDark) Color(0x0BFFFFFF) else Color(0x0A091326)
}

/** Semantic tone mapping shared by pills, chips and banners. */
enum class ArcTone {
    ORANGE, CYAN, YELLOW, GREEN, RED, VIOLET, NEUTRAL;

    val color: Color
        get() = when (this) {
            ORANGE -> ArcColors.Orange
            CYAN -> ArcColors.Cyan
            YELLOW -> ArcColors.Yellow
            GREEN -> ArcColors.Green
            RED -> ArcColors.Red
            VIOLET -> ArcColors.Violet
            NEUTRAL -> ArcColors.Text3
        }

    val tint: Color
        get() = when (this) {
            ORANGE -> ArcColors.OrangeTint
            CYAN -> ArcColors.CyanTint
            YELLOW -> ArcColors.YellowTint
            GREEN -> ArcColors.GreenTint
            RED -> ArcColors.RedTint
            VIOLET -> ArcColors.VioletTint
            NEUTRAL -> ArcColors.NeutralTint
        }
}
