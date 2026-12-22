package com.arc.app.core.designsystem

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
    fun `white on orange FAILS contrast - documents the design ban`() {
        // This asserts WHY white-on-orange is banned (docs/05 §2.6):
        // if this ever goes >= 4.5 the design rule should be revisited.
        val ratio = contrastRatio(ArcColors.WHITE, ArcColors.ORANGE_500)
        assertTrue("white-on-orange ratio was $ratio, expected < 4.5", ratio < 4.5)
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
