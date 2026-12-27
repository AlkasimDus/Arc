package com.arc.app.feature.home.components

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import com.arc.app.feature.home.ui.HomeScreen
import com.arc.app.feature.home.ui.components.HomeComponentTags
import com.arc.app.feature.home.ui.components.SkeletonHome
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** [SkeletonHome]: a single "Loading home" TalkBack node and a clean swap to the populated feed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-mdpi")
class SkeletonHomeTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `skeleton collapses to a single Loading home announcement`() {
        compose.setContent { SkeletonHome() }
        compose.waitForIdle()

        assertEquals(
            1,
            compose.onAllNodes(hasContentDescription("Loading home")).fetchSemanticsNodes().size,
        )
        compose.onNodeWithTag(HomeComponentTags.Skeleton).assertExists()
        // The hero block's tag lives inside the cleared subtree: invisible to tests, invisible to TalkBack.
        compose.onNodeWithTag(HomeComponentTags.SkeletonHero).assertDoesNotExist()
    }

    @Test
    fun `loading skeleton swaps to the populated feed`() {
        val loading = mutableStateOf(true)
        compose.setContent {
            if (loading.value) {
                SkeletonHome()
            } else {
                HomeScreen()
            }
        }
        compose.waitForIdle()

        compose.onNodeWithContentDescription("Loading home").assertExists()
        compose.onNodeWithTag("home_live_rail").assertDoesNotExist()

        compose.runOnUiThread { loading.value = false }
        compose.waitForIdle()

        compose.onNodeWithContentDescription("Loading home").assertDoesNotExist()
        compose.onNodeWithTag("home_live_rail").assertExists()
    }
}
