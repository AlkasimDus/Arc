package com.arc.app.core.designsystem

import androidx.compose.ui.graphics.Color
import com.arc.app.ui.theme.ArcColors as UiArcColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** ARC-44 / ARC-46 — guards the fixed Dark scheme and approved Light scheme. */
class ThemeColorsTest {
    private fun luminance(c: Color): Double {
        fun channel(v: Float): Double {
            val s = v.toDouble()
            return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)
    }

    private fun contrast(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    @Test
    fun darkSelectionPillIsBrandOrangeWithNavyInk() {
        assertEquals(Color(0xFFFF6B00), DarkColors.primary)
        assertEquals(Color(0xFF060D1C), DarkColors.onPrimary)
        assertTrue(
            "primary must be orange-dominant, not baseline purple",
            DarkColors.primary.red > DarkColors.primary.blue,
        )
        assertTrue(contrast(DarkColors.onPrimary, DarkColors.primary) >= 4.5)
    }

    @Test
    fun darkNavBarSurfaceIsDeepNavyNotPurple() {
        assertEquals(Color(0xFF060D1C), DarkColors.background)
        assertEquals(Color(0xFF0C1830), DarkColors.surface)
        assertEquals(Color(0xFF132342), DarkColors.surfaceContainer)
        assertEquals(Color(0xFF132342), DarkColors.secondaryContainer)
        assertTrue(DarkColors.secondaryContainer.blue > DarkColors.secondaryContainer.red)
    }

    @Test
    fun lightSchemeUsesRequestedPaletteAndDeeperOrangeTextVariant() {
        assertEquals(Color(0xFFF3F5F9), LightColors.background)
        assertEquals(Color.White, LightColors.surface)
        assertEquals(Color(0xFFE9EDF5), LightColors.surfaceVariant)
        assertEquals(Color(0xFFCBD5E1), LightColors.outline)
        assertEquals(Color(0xFF091326), LightColors.onSurface)
        assertEquals(Color(0xFF475569), LightColors.onSurfaceVariant)
        assertEquals(Color(0xFFFF6B00), LightColors.primary)
        assertEquals(Color.White, LightColors.onPrimary)
        assertEquals(Color(0xFFD95800), LightColors.onPrimaryContainer)
        assertEquals(Color(0xFFD95800), UiArcColors.OrangeText)
        val orangeTextContrast = contrast(LightColors.onPrimaryContainer, LightColors.surface)
        val electricOrangeContrast = contrast(Color(0xFFFF6B00), LightColors.surface)
        assertTrue("accent text/icon should exceed 3:1", orangeTextContrast >= 3.0)
        assertTrue("text accent should be more legible than the action fill", orangeTextContrast > electricOrangeContrast)
    }
}
