package com.arc.app.core.designsystem

import androidx.compose.ui.graphics.Color
import com.arc.app.ui.theme.ArcLightScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Stage 5 contrast rules enforced as executable tests (docs/05-design-system.md §2.6,
 * compliance rule 4). Pure Kotlin math — no Android framework needed.
 */
class ContrastRuleTest {

    private fun srgbToLinear(channel: Int): Double {
        val c = channel / 255.0
        return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
    }

    private fun luminance(argb: Long): Double {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return 0.2126 * srgbToLinear(r.toInt()) +
            0.7152 * srgbToLinear(g.toInt()) +
            0.0722 * srgbToLinear(b.toInt())
    }

    private fun contrastRatio(a: Long, b: Long): Double {
        val la = luminance(a)
        val lb = luminance(b)
        val (lighter, darker) = if (la > lb) la to lb else lb to la
        return (lighter + 0.05) / (darker + 0.05)
    }

    @Test
    fun `navy label on orange button passes WCAG AA`() {
        val ratio = contrastRatio(ArcColors.NAVY_900, ArcColors.ORANGE_500)
        assertTrue("navy-on-orange ratio was $ratio, need >= 4.5", ratio >= 4.5)
    }

    @Test
    fun `light actions use white labels while links use higher contrast orange`() {
        assertEquals(Color.White, ArcLightScheme.onPrimary)
        assertEquals(Color(0xFFD95800), ArcLightScheme.onPrimaryContainer)
        val orangeTextRatio = contrastRatio(0xFFD95800, 0xFFFFFFFF)
        val electricOrangeRatio = contrastRatio(ArcColors.ORANGE_500, 0xFFFFFFFF)
        assertTrue("specified orange text should exceed 3:1", orangeTextRatio >= 3.0)
        assertTrue("specified orange text should improve on the brighter action fill", orangeTextRatio > electricOrangeRatio)
    }

    @Test
    fun `primary text on light background passes WCAG AA`() {
        val ratio = contrastRatio(ArcColors.GREY_900, ArcColors.WHITE)
        assertTrue("grey900-on-white ratio was $ratio, need >= 4.5", ratio >= 4.5)
    }

    @Test
    fun `text on dark surface passes WCAG AA`() {
        val ratio = contrastRatio(ArcColors.TEXT_ON_DARK, ArcColors.NAVY_900)
        assertTrue("text-on-navy ratio was $ratio, need >= 4.5", ratio >= 4.5)
    }
}
