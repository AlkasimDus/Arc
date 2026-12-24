package com.arc.app.core.designsystem

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * ARC-44 — locks legacy `ArcColors` aliases to the official Arc v0.4 brand
 * palette in `docs/design/ui.md` §2.1 and `com.arc.app.ui.theme.ArcColors`.
 * Pure JVM constants only.
 */
class ArcTokensTest {

    @Test
    fun `orange brand tokens match ui dot md`() {
        assertEquals(0xFFFF6B00, ArcColors.ORANGE_500)
        assertEquals(0xFFFF6B00, ArcColors.ORANGE_600)
        assertEquals(0xFFFF8A3D, ArcColors.ORANGE_300)
        assertEquals(0xFFB45309, ArcColors.ORANGE_700)
    }

    @Test
    fun `navy brand tokens match ui dot md`() {
        assertEquals(0xFF060D1C, ArcColors.NAVY_950)
        assertEquals(0xFF060D1C, ArcColors.NAVY_900)
        assertEquals(0xFF0C1830, ArcColors.NAVY_800)
        assertEquals(0xFF132342, ArcColors.NAVY_700)
        assertEquals(0xFF1B3057, ArcColors.NAVY_600)
    }

    @Test
    fun `neutral tokens match ui dot md`() {
        assertEquals(0xFFFFFFFF, ArcColors.WHITE)
        assertEquals(0xFFF5F7FA, ArcColors.GREY_50)
        assertEquals(0xFFEDF1F7, ArcColors.GREY_100)
        assertEquals(0xFFD9E0EA, ArcColors.GREY_200)
        assertEquals(0xFFB8C4D9, ArcColors.GREY_400)
        assertEquals(0xFF7A8BA8, ArcColors.GREY_600)
        assertEquals(0xFF060D1C, ArcColors.GREY_900)
        assertEquals(0xFFFFFFFF, ArcColors.TEXT_ON_DARK)
    }

    @Test
    fun `semantic status tokens match ui dot md`() {
        assertEquals(0xFF39D98A, ArcColors.SUCCESS)
        assertEquals(0xFFFF5D6C, ArcColors.ERROR)
        assertEquals(0xFFFFD60A, ArcColors.WARNING)
        assertEquals(0xFF49D6FF, ArcColors.INFO)
        assertEquals(0xFFA493FF, ArcColors.VIOLET)
    }
}
