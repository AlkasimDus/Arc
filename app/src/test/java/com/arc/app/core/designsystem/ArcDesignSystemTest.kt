package com.arc.app.core.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * ARC-78 design-asserted suite (design-system.md §1–§2): token VALUES,
 * type families/scales, structure, and ONE composite-canvas screenshot
 * asserted by frozen-palette pixel counts. PNG -> app/reports/ +
 * arc-build-evidence/ (uploaded by the phase6 head gate).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ArcDesignSystemTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun tokensAreFrozenV1() {
        val colors = listOf(
            ArcCanvas to 0xFFF3F5F9, ArcCard to 0xFFFFFFFF, ArcWhite to 0xFFFFFFFF,
            ArcHairline to 0xFFE9EDF5, ArcTrack to 0xFFE9EDF5, ArcInk to 0xFF091326,
            ArcInk2 to 0xFF475569, ArcInk3 to 0xFF7A8BA8, ArcOrange to 0xFFFF6B00,
            ArcPeach to 0xFFFBE8D8, ArcBadgeRed to 0xFFEF4444,
        )
        colors.forEach { (actual, argb) -> assertEquals(Color(argb), actual) }
        assertEquals(1.dp, ArcHairlineWidth)
        assertEquals(16.dp, ArcRadiusCard)
        assertEquals(14.dp, ArcRadiusButton)
        assertEquals(0.dp, ArcElevation)
        assertEquals(56.dp, ArcTopBarHeight)
        assertEquals(80.dp, ArcBottomNavHeight)
        assertEquals(48.dp, ArcSearchFieldHeight)
        assertEquals(52.dp, ArcButtonHeight)
        assertEquals(48.dp, ArcMinTouchTarget)
    }

    @Test
    fun typeScaleUsesBundledSoraInterOnly() {
        // Titles/scores: Sora. Body/labels: Inter. SansSerif fallback banned.
        assertSame(ArcSoraFamily, ArcType.DisplayXl.fontFamily)
        assertSame(ArcSoraFamily, ArcType.Title.fontFamily)
        assertSame(ArcSoraFamily, ArcType.TitleSm.fontFamily)
        assertSame(ArcSoraFamily, ArcType.Score.fontFamily)
        assertSame(ArcInterFamily, ArcType.Body.fontFamily)
        assertSame(ArcInterFamily, ArcType.BodySm.fontFamily)
        assertSame(ArcInterFamily, ArcType.Label.fontFamily)
        assertSame(ArcInterFamily, ArcType.TabLabel.fontFamily)

        assertEquals(24.sp, ArcType.Title.fontSize)
        assertEquals(17.sp, ArcType.TitleSm.fontSize)
        assertEquals(14.sp, ArcType.Body.fontSize)
        assertEquals(13.sp, ArcType.BodySm.fontSize)
        assertEquals(12.sp, ArcType.Label.fontSize)
        assertEquals(11.sp, ArcType.TabLabel.fontSize)
        assertEquals(40.sp, ArcType.DisplayXl.fontSize)
        assertTrue(
            "Score must be tabular",
            ArcType.Score.fontFeatureSettings?.contains("tnum") == true,
        )
    }

    @Test
    fun compositeCanvasRendersDesignAssertedScreenshot() {
        compose.setContent { ArcComponentsCanvas() }
        compose.waitForIdle()

        // Structure: every ARC-78 export present with frozen copy.
        compose.onNodeWithText("Join match").assertExists()
        compose.onNodeWithText("Cancel").assertExists()
        compose.onNodeWithText("View bracket").assertExists()
        compose.onNodeWithText("OVERVIEW").assertExists()
        compose.onNodeWithText("3").assertExists() // Chat unread badge count
        compose.onNodeWithContentDescription("Chat, 3 unread").assertExists()
        // "Home" appears exactly twice: segmented option + nav label (parity).
        compose.onAllNodesWithText("Home", useUnmergedTree = true)
            .assertCountEquals(2)

        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()

        // Persist evidence first so the artifact exists even if a pixel
        // assertion below trips during iteration.
        writeScreenshotEvidence(bitmap)

        // mdpi: 1dp == 1px at the pinned 412x915 window.
        assertEquals(412, bitmap.width)
        assertEquals(915, bitmap.height)

        // Frozen palette by exact-color pixel counts (flat fills render
        // exact under NATIVE graphics; thresholds leave glyph/edge margin).
        val counts = HashMap<Int, Int>()
        for (y in 0 until bitmap.height) {
            for (x in 0 until bitmap.width) {
                val px = bitmap.getPixel(x, y)
                counts[px] = (counts[px] ?: 0) + 1
            }
        }
        fun px(argb: Long) = counts[argb.toInt()] ?: 0
        assertTrue("white=${px(0xFFFFFFFF)}", px(0xFFFFFFFF) > 10_000) // topbar/nav/secondary
        assertTrue("canvas=${px(0xFFF3F5F9)}", px(0xFFF3F5F9) > 5_000)
        assertTrue("orange=${px(0xFFFF6B00)}", px(0xFFFF6B00) > 3_000) // primary/underline/segment
        assertTrue("peach=${px(0xFFFBE8D8)}", px(0xFFFBE8D8) > 1_000) // tinted button
        assertTrue("badgeRed=${px(0xFFEF4444)}", px(0xFFEF4444) > 30) // chat badge
        assertTrue("track=${px(0xFFE9EDF5)}", px(0xFFE9EDF5) > 2_000) // hairline/search
    }

    private fun writeScreenshotEvidence(bitmap: android.graphics.Bitmap) {
        val root = repoRoot()
        val targets = listOf(
            File(root, "app/reports/designsystem-screenshots/arc-design-system-canvas-412dp.png"),
            File(root, "arc-build-evidence/designsystem/arc-design-system-canvas-412dp.png"),
        )
        var written = 0
        for (file in targets) {
            runCatching {
                file.parentFile.mkdirs()
                FileOutputStream(file).use { out ->
                    check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out))
                }
                written++
            }
        }
        if (written == 0) {
            fail("could not write screenshot evidence under ${root.absolutePath}")
        }
    }

    /** Walks up from the test JVM's working dir to the checkout root. */
    private fun repoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").canonicalFile
        while (dir != null && !(File(dir, ".git").exists() && File(dir, "app").isDirectory)) {
            dir = dir.parentFile
        }
        return dir ?: File(System.getProperty("user.dir") ?: ".")
    }
}
