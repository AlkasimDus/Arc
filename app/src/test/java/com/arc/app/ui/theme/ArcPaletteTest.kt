package com.arc.app.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** ARC-44 / ARC-46 — locks the dark brand and first-run light palette tokens. */
class ArcPaletteTest {
    @Before
    fun useLightTokensByDefault() {
        ArcColors.applyDarkTheme(false)
    }

    @After
    fun restoreLightTokens() {
        ArcColors.applyDarkTheme(false)
    }

    @Test
    fun `light tokens use the approved canvas surfaces text and orange variants`() {
        assertEquals(Color(0xFFF3F5F9), ArcColors.Bg)
        assertEquals(Color.White, ArcColors.Surface1)
        assertEquals(Color(0xFFE9EDF5), ArcColors.Surface2)
        assertEquals(Color(0xFFE2E8F0), ArcColors.Surface3)
        assertEquals(Color(0xFFCBD5E1), ArcColors.Line)
        assertEquals(Color(0xFF091326), ArcColors.Text)
        assertEquals(Color(0xFF475569), ArcColors.Text2)
        assertEquals(Color(0xFF64748B), ArcColors.Text3)
        assertEquals(Color(0xFFFF6B00), ArcColors.OrangeFill)
        assertEquals(Color(0xFFD95800), ArcColors.Orange)
        assertEquals(Color(0xFFD95800), ArcColors.OrangeText)
        assertEquals(Color.White, ArcColors.OrangeInk)
        assertEquals(Color(0xFF39D98A), ArcColors.Green)
        assertEquals(Color(0xFFFF5D6C), ArcColors.Red)
        assertEquals(Color(0xFFFFD60A), ArcColors.Yellow)
        assertEquals(Color(0xFF49D6FF), ArcColors.Cyan)
        assertEquals(Color(0xFFA493FF), ArcColors.Violet)
        assertEquals(ArcColors.OrangeFill.copy(alpha = 0.12f), ArcColors.FilterSelectedFill)
    }

    @Test
    fun `dark tokens retain the stadium night palette and navy button ink`() {
        ArcColors.applyDarkTheme(true)
        assertEquals(Color(0xFF060D1C), ArcColors.Bg)
        assertEquals(Color(0xFF0C1830), ArcColors.Surface1)
        assertEquals(Color(0xFF132342), ArcColors.Surface2)
        assertEquals(Color(0xFF1B3057), ArcColors.Surface3)
        assertEquals(Color.White, ArcColors.Text)
        assertEquals(Color(0xFFB8C4D9), ArcColors.Text2)
        assertEquals(Color(0xFF7A8BA8), ArcColors.Text3)
        assertEquals(Color(0xFFFF6B00), ArcColors.Orange)
        assertEquals(Color(0xFF060D1C), ArcColors.OrangeInk)
    }

    @Test
    fun `material dark scheme remains the stadium night palette`() {
        assertEquals(Color(0xFFFF6B00), ArcDarkScheme.primary)
        assertEquals(Color(0xFF060D1C), ArcDarkScheme.onPrimary)
        assertEquals(Color(0xFF060D1C), ArcDarkScheme.background)
        assertEquals(Color(0xFF0C1830), ArcDarkScheme.surface)
        assertEquals(Color(0xFF132342), ArcDarkScheme.surfaceVariant)
        assertEquals(Color(0xFF1B3057), ArcDarkScheme.primaryContainer)
        assertEquals(Color.White, ArcDarkScheme.onSurface)
        assertEquals(Color(0xFFB8C4D9), ArcDarkScheme.onSurfaceVariant)
        assertEquals(Color(0xFFFF5D6C), ArcDarkScheme.error)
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
