package com.arc.app.feature.tournaments.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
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

/** Temporary visual-evidence capture for ARC-73 (removed before final PR). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TournamentScreenshotCaptureTest {
    @get:Rule val compose = createComposeRule()
    private val now get() = System.currentTimeMillis()

    private fun capture(name: String, widthDp: Int, heightDp: Int, content: @Composable () -> Unit) {
        compose.setContent { Box(Modifier.width(widthDp.dp).height(heightDp.dp)) { content() } }
        compose.onRoot().captureToImage().asAndroidBitmap().let { bitmap ->
            val cwd = File(System.getProperty("user.dir"))
            val candidates = listOfNotNull(
                File("arc-build-evidence/screenshots"),
                cwd.parentFile?.resolve("arc-build-evidence/screenshots"),
                File("/home/runner/work/Arc/Arc/arc-build-evidence/screenshots"),
                File("reports/tournaments-screenshots"),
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

    @Test fun s1List() = capture("s1_list", 360, 800) {
        S1Screen(S1State(result = TournamentResult.Success(Samples.tournaments())), {}, {}, {}, {}, {}, {}, {})
    }
    @Test fun s2League() = capture("s2_league", 360, 800) {
        S2Screen(S2State(TournamentResult.Success(Samples.tournament("t-league")), Samples.participants(12), now),
            now, {}, {}, {}, {}, {}, {}, {})
    }
    @Test fun s2SingleElim() = capture("s2_single_elim", 360, 800) {
        S2Screen(S2State(TournamentResult.Success(Samples.tournament("t-single")), Samples.participants(16), now),
            now, {}, {}, {}, {}, {}, {}, {})
    }
    @Test fun s3Bracket() = capture("s3_bracket", 360, 800) {
        S3Screen(S3State("t-started", "Sunday Elite Bracket", TournamentStatus.STARTED,
            TournamentResult.Success(Samples.bracket()), Samples.clubs().associateBy { it.id }, true,
            yourNextMatchId = "r0m0"), {}, {}, {}, {}, { _, _ -> }, {})
    }
    @Test fun s4Standings() = capture("s4_standings", 360, 800) {
        S4Screen(S4State(TournamentResult.Success(Samples.season()), S4Tab.STANDINGS, now = now), {}, {}, {}, {})
    }
    @Test fun s4Fixtures() = capture("s4_fixtures", 360, 800) {
        S4Screen(S4State(TournamentResult.Success(Samples.season()), S4Tab.FIXTURES, now = now), {}, {}, {}, {})
    }
    @Test fun s4Knockout() = capture("s4_knockout", 360, 800) {
        S4Screen(S4State(TournamentResult.Success(Samples.season()), S4Tab.KNOCKOUT, now = now), {}, {}, {}, {})
    }
    @Test fun s4Tablet() = capture("s4_tablet", 800, 1280) {
        S4Screen(S4State(TournamentResult.Success(Samples.season()), S4Tab.STANDINGS, now = now), {}, {}, {}, {})
    }
}
