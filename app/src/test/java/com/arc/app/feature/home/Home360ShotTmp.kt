package com.arc.app.feature.home

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.arc.app.feature.home.ui.HomePreviewSeed
import com.arc.app.feature.home.ui.HomeScreen
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Home360ShotTmp {
    @get:Rule val compose = createComposeRule()
    @Test fun capture() {
        compose.setContent {
            Box(Modifier.windowInsetsPadding(WindowInsets(top = 48.dp, bottom = 28.dp))) {
                HomeScreen(state = HomePreviewSeed.populated())
            }
        }
        compose.waitForIdle()
        val dir = System.getProperty("home.screenshotDir")
        if (!dir.isNullOrBlank()) {
            val out = File(File(dir).apply { mkdirs() }, "home_360x640.jpg")
            val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
            FileOutputStream(out).use { assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 12, it)) }
            println("DIAGSHOT360 ${out.length()}")
        }
    }
}
