package com.arc.app.feature.tournaments

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import com.arc.app.core.designsystem.ArcOrange
import com.arc.app.feature.tournaments.ui.UDetailScreen
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Evidence render for the shipped "Arc Champions Cup" frame (docs/13).
 *
 * Captures the SCR-10 screen at 412x915 (mdpi, so 1dp == 1px) and writes
 * `app/reports/tournament-overview-screenshots/overview_412dp.png` — the same
 * evidence convention as [com.arc.app.feature.home.HomeParityTest], so the
 * reviewer can paste the committed PNG inline next to the design frame.
 *
 * The three probes are frame facts, not layout preferences: the hero band is
 * painted with the sampled hero navy, the brand orange appears in the pill /
 * corner wedge / kickoff blocks, and the capture is exactly one 412dp phone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TournamentOverviewScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun overviewIsCapturedAs412x915PngEvidence() {
        compose.setContent { UDetailScreen({}, {}) }
        compose.waitForIdle()

        // The frame's three regions are composed before the capture.
        compose.onNodeWithText("Arc Champions Cup").assertExists()
        compose.onNodeWithText("Standing").assertExists()
        compose.onNodeWithText("Upcoming Fixtures").assertExists()

        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        assertEquals("overview render width", 412, bitmap.width)
        assertEquals("overview render height", 915, bitmap.height)

        // Hero navy owns the top-left corner; the orange corner wedge is opposite.
        assertEquals("hero navy", HERO_NAVY, bitmap.getPixel(4, 4))
        assertTrue("no brand orange in the hero band", orangePixels(bitmap, 0, 0, 412, 162) > 200)
        assertTrue(
            "no brand orange in the Upcoming Fixtures kickoff blocks",
            orangePixels(bitmap, 0, 480, 412, 640) > 200,
        )

        val evidence = File(repoRoot(), REPO_RELATIVE_PATH)
        evidence.parentFile?.mkdirs()
        FileOutputStream(evidence).use { output ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, output)) {
                "failed to encode ${evidence.path}"
            }
        }
        assertTrue("PNG evidence was not written", evidence.isFile)
        assertTrue("PNG evidence is empty", evidence.length() > 0L)
    }

    private fun orangePixels(bitmap: Bitmap, left: Int, top: Int, right: Int, bottom: Int): Int {
        var count = 0
        for (y in top.coerceAtLeast(0) until bottom.coerceAtMost(bitmap.height)) {
            for (x in left.coerceAtLeast(0) until right.coerceAtMost(bitmap.width)) {
                if (bitmap.getPixel(x, y) == ArcOrange.toArgb()) count++
            }
        }
        return count
    }

    /** Repo root: cwd is the `app` module during JVM tests, so walk up to settings.gradle.kts. */
    private fun repoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            if (File(dir, "settings.gradle.kts").isFile) return dir
            dir = dir.parentFile
        }
        return File(System.getProperty("user.dir")).absoluteFile.parentFile
            ?: File(System.getProperty("user.dir")).absoluteFile
    }

    private companion object {
        const val REPO_RELATIVE_PATH = "app/reports/tournament-overview-screenshots/overview_412dp.png"
        const val PNG_QUALITY = 100
        val HERO_NAVY = Color(0xFF021A3E).toArgb()
    }
}
