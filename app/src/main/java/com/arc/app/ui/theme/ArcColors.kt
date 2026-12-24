package com.arc.app.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Arc brand palette — "Stadium Night", dark-first (docs/design/ui.md §2.1, v0.4).
 *
 * Electric Orange is the single primary action color; Deep Navy is the canvas;
 * Cool Grey scales typography. Feature UI and shared components consume these
 * tokens exclusively — never hard-code hex literals in screens.
 */
object ArcColors {
    // Brand canvas and surfaces
    val Bg = Color(0xFF060D1C)
    val Surface1 = Color(0xFF0C1830)
    val Surface2 = Color(0xFF132342)
    val Surface3 = Color(0xFF1B3057)
    val Line = Color(0xFF1B3057)
    val LineStrong = Color(0xFF7A8BA8)

    // Typography
    val Text = Color(0xFFFFFFFF)
    val Text2 = Color(0xFFB8C4D9)
    val Text3 = Color(0xFF7A8BA8)

    // Primary action
    val Orange = Color(0xFFFF6B00)
    /** Deep Navy ink on orange fills (≈6.8:1; white on orange is banned — ui.md §8). */
    val OrangeInk = Color(0xFF060D1C)
    /** Contrast-safe orange used as text/icon on light surfaces (ui.md §2.2). */
    val OrangeText = Color(0xFFB45309)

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
    val OrangeTint = Orange.copy(alpha = 0.12f)
    val OrangeBorder = Orange.copy(alpha = 0.45f)
    val CyanTint = Cyan.copy(alpha = 0.12f)
    val VioletTint = Violet.copy(alpha = 0.12f)
    val GreenTint = Green.copy(alpha = 0.12f)
    val RedTint = Red.copy(alpha = 0.12f)
    val YellowTint = Yellow.copy(alpha = 0.12f)
    val NeutralTint = Surface2
    val OrangeGlow = Orange.copy(alpha = 0.25f)
    /** Selected filter chip fill, matching ui.md's 10–14% orange tint. */
    val FilterSelectedFill = OrangeTint
    val SeriesSelectedTint = Orange.copy(alpha = 0.08f)
    val TopHighlight = Color(0x0BFFFFFF)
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
