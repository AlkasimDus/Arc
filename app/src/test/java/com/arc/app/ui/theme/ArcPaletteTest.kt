package com.arc.app.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** ARC-44 — locks the official Arc brand palette (docs/design/ui.md §2.1). */
class ArcPaletteTest {

    @Test
    fun `exact Arc brand hex tokens`() {
        assertEquals(Color(0xFFFF6B00), ArcColors.Orange)
        assertEquals(Color(0xFF060D1C), ArcColors.OrangeInk)
        assertEquals(Color(0xFFB45309), ArcColors.OrangeText)
        assertEquals(Color(0xFF060D1C), ArcColors.Bg)
        assertEquals(Color(0xFF0C1830), ArcColors.Surface1)
        assertEquals(Color(0xFF132342), ArcColors.Surface2)
        assertEquals(Color(0xFF1B3057), ArcColors.Surface3)
        assertEquals(Color(0xFFFFFFFF), ArcColors.Text)
        assertEquals(Color(0xFFB8C4D9), ArcColors.Text2)
        assertEquals(Color(0xFF7A8BA8), ArcColors.Text3)
        assertEquals(Color(0xFF39D98A), ArcColors.Green)
        assertEquals(Color(0xFFFF5D6C), ArcColors.Red)
        assertEquals(Color(0xFFFFD60A), ArcColors.Yellow)
        assertEquals(Color(0xFF49D6FF), ArcColors.Cyan)
        assertEquals(Color(0xFFA493FF), ArcColors.Violet)
        assertEquals(ArcColors.OrangeTint, ArcColors.FilterSelectedFill)
    }

    @Test
    fun `dark-first theme scheme derives every surface from brand tokens`() {
        assertEquals(ArcColors.Orange, ArcDarkScheme.primary)
        assertEquals(ArcColors.OrangeInk, ArcDarkScheme.onPrimary)
        assertEquals(ArcColors.Bg, ArcDarkScheme.background)
        assertEquals(ArcColors.Surface1, ArcDarkScheme.surface)
        assertEquals(ArcColors.Surface2, ArcDarkScheme.surfaceVariant)
        assertEquals(ArcColors.Surface2, ArcDarkScheme.secondaryContainer)
        assertEquals(ArcColors.Surface3, ArcDarkScheme.primaryContainer)
        assertEquals(ArcColors.Text, ArcDarkScheme.onSurface)
        assertEquals(ArcColors.Text2, ArcDarkScheme.onSurfaceVariant)
        assertEquals(ArcColors.Line, ArcDarkScheme.outline)
        assertEquals(ArcColors.Red, ArcDarkScheme.error)
    }

    @Test
    fun `shape and spacing tokens match ui spec`() {
        assertEquals(48f, ArcSpacing.MinTouchTarget.value)
        assertEquals(34f, ArcSpacing.ChipHeight.value)
        assertEquals(20f, ArcSpacing.ScreenPadding.value)
        assertTrue(ArcType.Code.fontSize.value == 32f)
        assertTrue(ArcType.Score.fontSize.value == 44f)
    }
}
