package com.arc.app.feature.tournaments.ui

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.arc.app.feature.tournaments.domain.TournamentResult
import com.arc.app.feature.tournaments.domain.TournamentStatus
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** Temporary visual-evidence capture for ARC-73 design alignment (removed before merge). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TournamentScreenshotCaptureTest {
    @get:Rule val compose = createComposeRule()
    private val now get() = System.currentTimeMillis()

    private fun capture(name: String, content: @Composable () -> Unit) {
        compose.setContent { content() }
        compose.onRoot().captureToImage().asAndroidBitmap().let { bitmap ->
            val cwd = File(System.getProperty("user.dir"))
            val candidates = listOfNotNull(
                File("arc-build-evidence/screenshots"),
                cwd.parentFile?.resolve("arc-build-evidence/screenshots"),
                File("/home/runner/work/Arc/Arc/arc-build-evidence/screenshots"),
                File("reports/tournaments-screenshots"),
                File("app/reports/tournaments-screenshots"),
                cwd.resolve("app/reports/tournaments-screenshots"),
                cwd.parentFile?.resolve("app/reports/tournaments-screenshots"),
            ).distinct()
            candidates.forEach { dir ->
                dir.mkdirs()
                val file = File(dir, "$name.png")
                FileOutputStream(file).use { out -> check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) }
                check(file.length() > 0)
            }
        }
    }

    @Test fun s1_412x915() = capture("s1_412x915") {
        S1Screen(S1State(result = TournamentResult.Success(Samples.tournaments())), {}, {}, {}, {}, {}, {}, {})
    }
    @Test @Config(qualifiers = "w360dp-h640dp-mdpi") fun s1_360x640() = capture("s1_360x640") {
        S1Screen(S1State(result = TournamentResult.Success(Samples.tournaments())), {}, {}, {}, {}, {}, {}, {})
    }
    @Test fun s2_412x915() = capture("s2_412x915") {
        S2Screen(S2State(TournamentResult.Success(Samples.tournament("t-single")), Samples.participants(16), now),
            now, {}, {}, {}, {}, {}, {}, {})
    }
    @Test fun s4_412x915() = capture("s4_412x915") {
        S4Screen(S4State(TournamentResult.Success(Samples.season()), S4Tab.STANDINGS, now = now), {}, {}, {}, {})
    }
    @Test @Config(qualifiers = "w360dp-h640dp-mdpi") fun s4_360x640() = capture("s4_360x640") {
        S4Screen(S4State(TournamentResult.Success(Samples.season()), S4Tab.STANDINGS, now = now), {}, {}, {}, {})
    }
}
