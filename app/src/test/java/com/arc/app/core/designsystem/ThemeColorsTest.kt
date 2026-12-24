package com.arc.app.core.designsystem

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ARC-44 / docs/design/ui.md §2 — regression guard for the Stage 9 smoke finding:
 * Material 3's baseline purple must not leak into bottom navigation or pills.
 * Brand dark ("Stadium Night") is the default; navy ink on Electric Orange.
 */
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
        val hi = maxOf(la, lb)
        val lo = minOf(la, lb)
        return (hi + 0.05) / (lo + 0.05)
    }

    @Test
    fun darkSelectionPillIsBrandOrangeWithNavyInk() {
        assertEquals(Color(0xFFFF6B00), DarkColors.primary)
        assertEquals(Color(0xFF060D1C), DarkColors.onPrimary)
        assertTrue(
            "primary must be orange-dominant, not baseline purple",
            DarkColors.primary.red > DarkColors.primary.blue,
        )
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
    fun lightSchemeUsesContrastSafeOrangeTextVariant() {
        assertEquals(Color(0xFFB45309), LightColors.onSecondaryContainer)
        assertEquals(Color(0xFFB45309), LightColors.onPrimaryContainer)
        assertEquals(Color(0xFFEDF1F7), LightColors.secondaryContainer)
        assertEquals(Color(0xFFF5F7FA), LightColors.surfaceContainer)
    }

    @Test
    fun navyLabelOnOrangeMeetsWCAG_AA() {
        val ratio = contrast(DarkColors.onPrimary, DarkColors.primary)
        assertTrue("navy on Electric Orange = %.2f:1, need >= 4.5:1".format(ratio), ratio >= 4.5)
    }

    @Test
    fun whiteOnOrangeStaysBanned() {
        // ui.md §8 — documents the ban (~2.86:1) so nobody "fixes" it by using white.
        val ratio = contrast(Color(0xFFFFFFFF), Color(0xFFFF6B00))
        assertTrue("white on Electric Orange must remain failing: %.2f:1".format(ratio), ratio < 4.5)
    }
}
