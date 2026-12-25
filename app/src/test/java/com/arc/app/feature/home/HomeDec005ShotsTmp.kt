package com.arc.app.feature.home

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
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

@Composable
private fun ShootBody() {
    Box(Modifier.windowInsetsPadding(WindowInsets(top = 48.dp, bottom = 28.dp))) {
        HomeScreen(state = HomePreviewSeed.populated())
    }
}

private fun <R : androidx.activity.ComponentActivity> shoot(rule: AndroidComposeTestRule<R>, name: String, quality: Int) {
    rule.setContent { ShootBody() }
    rule.waitForIdle()
    val dir = System.getProperty("home.screenshotDir") ?: return
    val out = File(File(dir).apply { mkdirs() }, name)
    val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
    FileOutputStream(out).use { assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, quality, it)) }
    println("DIAGDEC005SHOT $name ${out.length()}")
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeDec005_360 {
    @get:Rule val compose = createComposeRule()
    @Test fun capture() = shoot(compose, "dec005_360x640.jpg", 12)
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeDec005_412 {
    @get:Rule val compose = createComposeRule()
    @Test fun capture() = shoot(compose, "dec005_412x915.jpg", 22)
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w800dp-h1280dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeDec005_800 {
    @get:Rule val compose = createComposeRule()
    @Test fun capture() = shoot(compose, "dec005_800x1280.jpg", 10)
}
