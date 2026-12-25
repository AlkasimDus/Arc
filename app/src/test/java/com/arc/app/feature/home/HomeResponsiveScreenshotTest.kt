package com.arc.app.feature.home

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.ComposeTestRule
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

private fun captureHome(name: String, root: ComposeTestRule, quality: Int = 22) {
    val dir = System.getProperty("home.screenshotDir")
    if (!dir.isNullOrBlank()) {
        val screenshotDir = File(dir)
        screenshotDir.mkdirs()
        val screenshot = screenshotDir.resolve(name)
        val bitmap = root.onRoot().captureToImage().asAndroidBitmap()
        FileOutputStream(screenshot).use { output ->
            assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output))
        }
        println("DIAGSHOT $name ${screenshot.length()} ${bitmap.width}x${bitmap.height}")
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Home360x640Shot {
    @get:Rule val compose = createComposeRule()
    @Test fun capture() {
        compose.setContent {
            Box(Modifier.windowInsetsPadding(WindowInsets(top = 48.dp, bottom = 28.dp))) {
                HomeScreen(state = HomePreviewSeed.populated())
            }
        }
        compose.waitForIdle()
        captureHome("home_360x640.jpg", compose)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Home412x915Shot {
    @get:Rule val compose = createComposeRule()
    @Test fun capture() {
        compose.setContent {
            Box(Modifier.windowInsetsPadding(WindowInsets(top = 48.dp, bottom = 28.dp))) {
                HomeScreen(state = HomePreviewSeed.populated())
            }
        }
        compose.waitForIdle()
        captureHome("home_412x915.jpg", compose)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w800dp-h1280dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Home800x1280Shot {
    @get:Rule val compose = createComposeRule()
    @Test fun capture() {
        compose.setContent {
            Box(Modifier.windowInsetsPadding(WindowInsets(top = 48.dp, bottom = 28.dp))) {
                HomeScreen(state = HomePreviewSeed.populated())
            }
        }
        compose.waitForIdle()
        captureHome("home_800x1280.jpg", compose, quality = 10)
    }
}
