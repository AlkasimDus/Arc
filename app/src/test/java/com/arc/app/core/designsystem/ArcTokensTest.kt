package com.arc.app.core.designsystem

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Stage 9a — locks every design token to the docs/05-design-system.md §2 table,
 * the documented source of truth (Color.kt header). A hex changed in code without
 * updating docs (or vice versa) fails here. Pure JVM math/constants only.
 */
class ArcTokensTest {

    @Test
    fun `orange brand tokens match docs`() {
        assertEquals(0xFFFFB067, ArcColors.ORANGE_300) // #FFB067
        assertEquals(0xFFF97A0E, ArcColors.ORANGE_500) // #F97A0E
        assertEquals(0xFFE06A05, ArcColors.ORANGE_600) // #E06A05
        assertEquals(0xFFC25A04, ArcColors.ORANGE_700) // #C25A04
    }

    @Test
    fun `navy brand tokens match docs`() {
        assertEquals(0xFF070726, ArcColors.NAVY_950) // #070726
        assertEquals(0xFF0A0A38, ArcColors.NAVY_900) // #0A0A38
        assertEquals(0xFF0C1B4C, ArcColors.NAVY_800) // #0C1B4C
        assertEquals(0xFF102460, ArcColors.NAVY_700) // #102460
        assertEquals(0xFF1A3380, ArcColors.NAVY_600) // #1A3380
    }

    @Test
    fun `neutral tokens match docs`() {
        assertEquals(0xFFFFFFFF, ArcColors.WHITE) // #FFFFFF
        assertEquals(0xFFF5F6F8, ArcColors.GREY_50) // #F5F6F8
        assertEquals(0xFFEAECF0, ArcColors.GREY_100) // #EAECF0
        assertEquals(0xFFE4E7EC, ArcColors.GREY_200) // #E4E7EC
        assertEquals(0xFF98A2B3, ArcColors.GREY_400) // #98A2B3
        assertEquals(0xFF475467, ArcColors.GREY_600) // #475467
        assertEquals(0xFF101828, ArcColors.GREY_900) // #101828
        assertEquals(0xFFF2F4F7, ArcColors.TEXT_ON_DARK) // #F2F4F7 (docs §message bubble)
    }

    @Test
    fun `semantic status tokens match docs`() {
        assertEquals(0xFF12B76A, ArcColors.SUCCESS) // #12B76A
        assertEquals(0xFFF04438, ArcColors.ERROR) // #F04438
        assertEquals(0xFFF79009, ArcColors.WARNING) // #F79009
        assertEquals(0xFF2E90FA, ArcColors.INFO) // #2E90FA
    }
}
