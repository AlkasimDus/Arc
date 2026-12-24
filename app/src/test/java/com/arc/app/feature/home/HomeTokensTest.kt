package com.arc.app.feature.home

import androidx.compose.ui.graphics.Color
import com.arc.app.feature.home.ui.theme.HomeColors
import com.arc.app.feature.home.ui.theme.HomeType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure JVM guard for the frozen HOMEPAGE-SPEC v1 Arc Light-default palette. */
class HomeTokensTest {

    private fun argb(c: Color): String = c.value.toString(16).padStart(8, '0').uppercase().take(8)

    @Test
    fun `frozen light palette hex tokens`() {
        assertEquals("FFF3F5F9", argb(HomeColors.Canvas))
        assertEquals("FFFFFFFF", argb(HomeColors.Card))
        assertEquals("FFE9EDF5", argb(HomeColors.Track))
        assertEquals("FFCBD5E1", argb(HomeColors.Line))
        assertEquals("FF091326", argb(HomeColors.Ink))
        assertEquals("FF475569", argb(HomeColors.Secondary))
        assertEquals("FF7A8BA8", argb(HomeColors.Muted))
        assertEquals("FFFF6B00", argb(HomeColors.Orange))
        assertEquals("FFD95800", argb(HomeColors.OrangeText))
        assertEquals("FF091326", argb(HomeColors.Navy))
    }

    @Test
    fun `status and quick tile tokens`() {
        assertEquals("FF22C55E", argb(HomeColors.Green))
        assertEquals("FFEF4444", argb(HomeColors.Red))
        assertEquals("FFF59E0B", argb(HomeColors.Amber))
        assertEquals("FF38BDF8", argb(HomeColors.Cyan))
        assertEquals("FF8B5CF6", argb(HomeColors.Violet))
        assertEquals("FFFBE8D8", argb(HomeColors.PeachBg))
        assertEquals("FFFF6B00", argb(HomeColors.PeachSolid))
        assertEquals("FFDBEAFB", argb(HomeColors.BlueBg))
        assertEquals("FF2F80ED", argb(HomeColors.BlueSolid))
        assertEquals("FFE6E1F7", argb(HomeColors.LavenderBg))
        assertEquals("FF7C5CF0", argb(HomeColors.LavenderSolid))
        assertEquals("FFD7F2E9", argb(HomeColors.MintBg))
        assertEquals("FF14B8A6", argb(HomeColors.MintSolid))
        assertEquals("FFDCFCE7", argb(HomeColors.BadgeBg))
        assertEquals("FF15803D", argb(HomeColors.BadgeText))
        assertEquals("FF22C55E", argb(HomeColors.BadgeDot))
        assertEquals("FFC9D3E0", argb(HomeColors.BarInactive))
    }

    @Test
    fun `scores and prize use tabular numerals`() {
        assertTrue(HomeType.Score.fontFeatureSettings.orEmpty().contains("tnum"))
        assertTrue(HomeType.ScoreSmall.fontFeatureSettings.orEmpty().contains("tnum"))
        assertTrue(HomeType.Prize.fontFeatureSettings.orEmpty().contains("tnum"))
        assertTrue(HomeType.HeroPrize.fontFeatureSettings.orEmpty().contains("tnum"))
    }
}
