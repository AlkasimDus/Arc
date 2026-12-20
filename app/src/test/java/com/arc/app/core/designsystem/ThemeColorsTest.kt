package com.arc.app.core.designsystem

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Stage 9 regression guard for the on-device smoke finding (2026-12-16):
 * Material 3's baseline purple leaked into the bottom NavigationBar because
 * secondaryContainer / surfaceContainer were left at library defaults.
 * Brand (docs/05): orange / navy / white-grey only; navy-on-orange labels.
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
    fun lightSelectionPillIsBrandOrange() {
        assertEquals(Color(ArcColors.ORANGE_300), LightColors.secondaryContainer)
        assertEquals(Color(ArcColors.NAVY_900), LightColors.onSecondaryContainer)
        // Anti-purple: orange must dominate blue (M3 baseline #E8DEF8 has blue > red).
        assertTrue(
            "secondaryContainer must be orange-dominant, not baseline purple",
            LightColors.secondaryContainer.red > LightColors.secondaryContainer.blue,
        )
    }

    @Test
    fun lightNavBarSurfaceIsNeutralGrey() {
        assertEquals(Color(ArcColors.GREY_50), LightColors.surfaceContainer)
    }

    @Test
    fun darkSelectionPillIsNavyWithOrangeMark() {
        assertEquals(Color(ArcColors.NAVY_700), DarkColors.secondaryContainer)
        assertEquals(Color(ArcColors.ORANGE_300), DarkColors.onSecondaryContainer)
        assertEquals(Color(ArcColors.NAVY_800), DarkColors.surfaceContainer)
    }

    @Test
    fun navyLabelOnOrangePillMeetsWCAG_AA() {
        val ratio = contrast(LightColors.onSecondaryContainer, LightColors.secondaryContainer)
        assertTrue("navy on ORANGE_300 pill = %.2f:1, need >= 4.5:1".format(ratio), ratio >= 4.5)
    }

    @Test
    fun whiteOnOrangeStaysBanned() {
        // docs/05 §2.6 — documents the ban (2.7:1) so nobody "fixes" it by using white.
        val ratio = contrast(Color(ArcColors.WHITE), Color(ArcColors.ORANGE_500))
        assertTrue("white on ORANGE_500 must remain failing: %.2f:1".format(ratio), ratio < 4.5)
    }
}
