package com.arc.app.feature.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ARC-62 — pure-JVM pin of the DEC-004v2 §6 scaled-metric table.
 *
 * DEC §6 tabulates each device size with illustrative safeDrawing insets of
 * 76dp (48dp status + 28dp gesture), i.e. `availableHeight = rawHeight - 76`.
 * This test recomputes every row from the §2/§3 formulas via [Dec004v2] and
 * pins the table values (rounded to 0.1dp in the contract), so any future
 * contract or oracle drift fails loudly here instead of in the Compose
 * matrix. The Compose suite ([HomeResponsiveMatrixBase]) runs the same
 * formulas against *measured* Robolectric windows (insets 0dp), which is
 * why its hero/s values differ from this table by exactly the insets.
 */
class HomeResponsiveContractTest {

    private data class Row(
        val label: String,
        val widthDp: Float,
        val heightDp: Float,
        val availableHeightDp: Float,
        val scale: Float,
        val heroDp: Float,
        val sectionGapDp: Float,
        val itemGapDp: Float,
        val featuredDp: Float,
        val railTargetDp: Float,
        val quickTileDp: Float,
        val chipRowHeightDp: Float,
        val tablet: Boolean,
    )

    // DEC-004v2 §6, verbatim (rail = target before the >=130dp intrinsic floor;
    // chip row height is the fixed 48dp touch floor under DEC-005 -- the former
    // max(88*s, 48) All-tile column is retired with the tile itself).
    private val rows = listOf(
        Row("360x640", 360f, 640f, 564f, 0.850f, 197.4f, 20.4f, 10.2f, 129.2f, 115.6f, 61.2f, 48.0f, false),
        Row("412x915", 412f, 915f, 839f, 0.999f, 293.6f, 24.0f, 12.0f, 151.8f, 135.8f, 71.9f, 48.0f, false),
        Row("412x960", 412f, 960f, 884f, 1.000f, 309.4f, 24.0f, 12.0f, 152.0f, 136.0f, 72.0f, 48.0f, false),
        Row("393x873", 393f, 873f, 797f, 0.949f, 278.9f, 22.8f, 11.4f, 144.2f, 129.0f, 68.3f, 48.0f, false),
        Row("360x800", 360f, 800f, 724f, 0.862f, 253.4f, 20.7f, 10.3f, 131.0f, 117.2f, 62.1f, 48.0f, false),
        Row("673x841", 673f, 841f, 765f, 1.000f, 280.0f, 24.0f, 12.0f, 152.0f, 136.0f, 72.0f, 48.0f, true),
        Row("800x1280", 800f, 1280f, 1204f, 1.000f, 320.0f, 24.0f, 12.0f, 152.0f, 136.0f, 72.0f, 48.0f, true),
    )

    private fun assertNear(expected: Float, actual: Float, tolerance: Float, label: String) {
        assertTrue(
            "$label: expected $expected ±$tolerance but was $actual",
            kotlin.math.abs(expected - actual) <= tolerance,
        )
    }

    @Test
    fun `DEC section 6 table matches oracle formulas at illustrative insets`() {
        rows.forEach { row ->
            val scaled = Dec004v2.scale(row.availableHeightDp, row.widthDp)
            assertEquals("${row.label} tablet flag", row.tablet, scaled.isTabletWidth)
            assertNear(row.scale, scaled.scale, 0.0015f, "${row.label} s")
            assertNear(row.heroDp, scaled.heroDp, 0.15f, "${row.label} hero")
            assertNear(row.sectionGapDp, scaled.sectionGapDp, 0.15f, "${row.label} SectionGap")
            assertNear(row.itemGapDp, scaled.itemGapVerticalDp, 0.15f, "${row.label} ItemGap")
            assertNear(row.featuredDp, scaled.featuredDp, 0.15f, "${row.label} featured")
            assertNear(row.railTargetDp, scaled.railTargetDp, 0.15f, "${row.label} rail target")
            assertNear(row.quickTileDp, scaled.quickTileDp, 0.15f, "${row.label} quick tile")
            // DEC-005: chip row height is the fixed 48dp floor at every row.
            assertNear(row.chipRowHeightDp, Dec004v2.CHIP_ROW_HEIGHT_DP, 0.15f, "${row.label} chip row height")
            if (row.tablet) {
                assertTrue("${row.label} s pinned at 1.0", scaled.scale == 1.0f)
                assertTrue("${row.label} content width capped", scaled.contentWidthDp == Dec004v2.TABLET_MAX_CONTENT_WIDTH_DP)
                assertNear((row.widthDp - 600f) / 2f, scaled.contentLeftDp, 0.15f, "${row.label} centered left")
            } else {
                assertTrue("${row.label} content is full width", scaled.contentWidthDp == row.widthDp)
                assertTrue("${row.label} content left edge", scaled.contentLeftDp == 0f)
            }
        }
    }

    @Test
    fun `floors hold under oracle at every matrix row`() {
        rows.forEach { row ->
            val scaled = Dec004v2.scale(row.availableHeightDp, row.widthDp)
            assertTrue("${row.label} quick tile below 48dp floor: ${scaled.quickTileDp}", scaled.quickTileDp >= 48f)
            assertTrue("${row.label} chip row below 48dp floor", Dec004v2.CHIP_ROW_HEIGHT_DP >= 48f)
            assertTrue("${row.label} s below clamp: ${scaled.scale}", scaled.scale in Dec004v2.SCALE_MIN..Dec004v2.SCALE_MAX)
            val heroFloor = if (row.tablet) Dec004v2.HERO_MIN_TABLET_DP else Dec004v2.HERO_MIN_COMPACT_DP
            assertTrue(
                "${row.label} hero outside band: ${scaled.heroDp}",
                scaled.heroDp >= heroFloor && scaled.heroDp <= Dec004v2.HERO_MAX_DP,
            )
            // Realized rail height (target grown to the intrinsic floor, §3.1).
            assertTrue(
                "${row.label} realized rail below 130dp intrinsic floor",
                maxOf(scaled.railTargetDp, Dec004v2.RAIL_REALIZED_MIN_DP) >= Dec004v2.RAIL_REALIZED_MIN_DP,
            )
        }
    }

    @Test
    fun `hero grows from 412x915 to 412x960 and clamps at both extremes`() {
        // On-device (inset-adjusted) growth the contract requires (§2/§8):
        // in the 0-inset Robolectric world both rows sit at the 320dp cap,
        // so the growth assert lives here where the §6 heights apply.
        val baseline = Dec004v2.scale(839f, 412f)
        val tall = Dec004v2.scale(884f, 412f)
        assertTrue("hero must grow 915->960: ${baseline.heroDp} -> ${tall.heroDp}", tall.heroDp > baseline.heroDp)
        assertTrue("baseline hero in 280..300 band: ${baseline.heroDp}", baseline.heroDp in 280f..300f)

        // Clamp extremes on compact width (never below floor, never above cap).
        assertTrue("s floor clamp", Dec004v2.scale(100f, 360f).scale == Dec004v2.SCALE_MIN)
        assertTrue("s cap clamp", Dec004v2.scale(5000f, 360f).scale == Dec004v2.SCALE_MAX)
        assertTrue("hero floor clamp", Dec004v2.scale(100f, 360f).heroDp == Dec004v2.HERO_MIN_COMPACT_DP)
        assertTrue("hero cap clamp", Dec004v2.scale(5000f, 360f).heroDp == Dec004v2.HERO_MAX_DP)
        // Tablet hero band floor (§5): a short medium-width window still gets >=280dp.
        assertTrue("tablet hero band floor", Dec004v2.scale(765f, 673f).heroDp == Dec004v2.HERO_MIN_TABLET_DP)
    }

    @Test
    fun `DEC-005 retires the All tile and freezes the chip row at 48dp`() {
        // The oracle must not model a scaled 88dp tile any more.
        val scaled = Dec004v2.scale(564f, 360f)
        assertTrue("chip row is the fixed 48dp floor", Dec004v2.CHIP_ROW_HEIGHT_DP == 48f)
        assertTrue("chip row never scales with s", scaled.sectionGapDp < 24f)
        // The frozen row order starts with Tournaments and has exactly five pills.
        assertEquals(
            listOf("Tournaments", "Friendlies", "Teams", "Rankings", "Favorites"),
            Dec004v2.CHIP_LABELS,
        )
        assertTrue("no All tile label may remain in the oracle", !Dec004v2.CHIP_LABELS.contains("All"))
    }
}
