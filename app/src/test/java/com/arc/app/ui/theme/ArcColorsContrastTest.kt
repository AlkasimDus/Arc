package com.arc.app.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Snapshot-backed design token checks. */
class ArcColorsContrastTest {
    @Test
    fun `light and dark material schemes use the approved palette`() {
        assertEquals(Color(0xFFF3F5F9), ArcLightScheme.background)
        assertEquals(Color.White, ArcLightScheme.surface)
        assertEquals(Color(0xFFE9EDF5), ArcLightScheme.surfaceVariant)
        assertEquals(Color(0xFFCBD5E1), ArcLightScheme.outline)
        assertEquals(Color(0xFF091326), ArcLightScheme.onBackground)
        assertEquals(Color(0xFF475569), ArcLightScheme.onSurfaceVariant)
        assertEquals(Color(0xFFFF6B00), ArcColors.OrangeFill)
        assertEquals(Color(0xFFD95800), ArcColors.OrangeText)
        assertEquals(Color.White, ArcLightScheme.onPrimary)
        assertEquals(Color(0xFF0C1830), ArcDarkScheme.surface)
        val orangeTextContrast = contrastRatio(Color(0xFFD95800), Color.White)
        val orangeFillContrast = contrastRatio(Color(0xFFFF6B00), Color.White)
        assertTrue(orangeTextContrast >= 3.0)
        assertTrue(orangeTextContrast > orangeFillContrast)
        assertTrue(orangeFillContrast < 4.5)
    }

    private fun contrastRatio(foreground: Color, background: Color): Double {
        val lighter = maxOf(relativeLuminance(foreground), relativeLuminance(background))
        val darker = minOf(relativeLuminance(foreground), relativeLuminance(background))
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun relativeLuminance(color: Color): Double {
        fun linear(channel: Float): Double {
            val value = channel.toDouble()
            return if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * linear(color.red) + 0.7152 * linear(color.green) + 0.0722 * linear(color.blue)
    }

    private fun Double.pow(power: Double): Double = Math.pow(this, power)
}
