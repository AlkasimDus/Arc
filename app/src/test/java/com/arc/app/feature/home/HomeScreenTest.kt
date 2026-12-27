package com.arc.app.feature.home

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import com.arc.app.feature.home.domain.HomeUiState
import com.arc.app.feature.home.domain.model.HomeFriendly
import com.arc.app.feature.home.domain.model.HomeNotification
import com.arc.app.feature.home.domain.model.HomePlayer
import com.arc.app.feature.home.domain.model.HomeRecentActivity
import com.arc.app.feature.home.domain.model.HomeRoute
import com.arc.app.feature.home.ui.HomeCallbacks
import com.arc.app.feature.home.ui.HomePreviewSeed
import com.arc.app.feature.home.ui.HomeScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** HOMEPAGE-SPEC v1 / ARC-57 — stateless domain-contract HomeScreen composition. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private fun clickTag(tag: String) {
        compose.onAllNodesWithTag(tag)[0].performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun clickCd(cd: String) {
        compose.onAllNodesWithContentDescription(cd, useUnmergedTree = true)[0]
            .performSemanticsAction(SemanticsActions.OnClick)
    }

    @Test
    fun `populated state renders every section and captures 412dp screenshot`() {
        compose.setContent { HomeScreen(state = HomePreviewSeed.populated()) }
        compose.waitForIdle()

        assertTrue(compose.onAllNodesWithText("Arc").fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodesWithText("Good evening, Alex 👋").fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodesWithText("Your ultimate eFootball companion").fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodesWithText("Summer Cup 2026").fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodesWithText("Prize Pool: $5,000").fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodesWithText("Featured Tournaments").fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodesWithText("Live Now").fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodesWithText("Quick Actions").fetchSemanticsNodes().isNotEmpty())
        compose.onNodeWithTag("home_featured_card").assertExists()
        compose.onNodeWithTag("home_live_rail").assertExists()
        compose.onNodeWithTag("home_tab_home").assertExists()
        compose.onNodeWithContentDescription("Chat, 3 unread").assertExists()

        val dir = System.getProperty("home.screenshotDir")
        if (!dir.isNullOrBlank()) {
            val screenshotDir = File(dir)
            screenshotDir.mkdirs()
            val screenshot = screenshotDir.resolve("home_412dp.jpg")
            val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
            FileOutputStream(screenshot).use { output ->
                assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 35, output))
            }
            assertTrue(screenshot.isFile && screenshot.length() > 0L)
        }
    }

    @Test
    fun `stale snapshot shows offline retry banner`() {
        var retries = 0
        compose.setContent {
            HomeScreen(
                state = HomePreviewSeed.populated(isStale = true),
                callbacks = HomeCallbacks(onRetry = { retries++ }),
            )
        }
        compose.onNodeWithTag("home_offline_retry").assertExists()
        clickTag("home_offline_retry")
        assertEquals(1, retries)
    }

    @Test
    fun `recent activity hides when empty`() {
        compose.setContent { HomeScreen(state = HomePreviewSeed.populated()) }
        assertTrue(compose.onAllNodesWithText("Recent Activity").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `recent activity renders when populated`() {
        val activity = HomeRecentActivity(
            notifications = listOf(HomeNotification(id = "n1", type = "result", title = "Match result", body = "You won 2-1")),
            friendlies = listOf(
                HomeFriendly(
                    matchId = "f1",
                    opponent = HomePlayer(userId = "u1", displayName = "Ninja"),
                    status = "completed",
                    result = "2-0",
                ),
            ),
        )
        compose.setContent { HomeScreen(state = HomePreviewSeed.populated(recentActivity = activity)) }
        assertTrue(compose.onAllNodesWithText("Recent Activity").fetchSemanticsNodes().isNotEmpty())
        compose.onNodeWithTag("home_recent_activity").assertExists()
        assertTrue(compose.onAllNodesWithText("Match result").fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun `loading state renders safely`() {
        compose.setContent { HomeScreen(state = HomeUiState.Loading) }
        assertTrue(compose.onAllNodesWithText("Loading your home feed").fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun `error state renders and retries once through callbacks`() {
        var callbackRetries = 0
        var stateRetries = 0
        compose.setContent {
            HomeScreen(
                state = HomeUiState.Error(message = "You're offline.", retry = { stateRetries++ }),
                callbacks = HomeCallbacks(onRetry = { callbackRetries++ }),
            )
        }
        assertTrue(compose.onAllNodesWithText("You're offline.").fetchSemanticsNodes().isNotEmpty())
        compose.onNodeWithTag("home_error_retry").assertHeightIsAtLeast(48.dp)
        clickTag("home_error_retry")
        assertEquals(1, callbackRetries)
        assertEquals(0, stateRetries)
    }

    @Test
    fun `bottom tabs and quick actions emit domain HomeRoute`() {
        val routes = mutableListOf<HomeRoute>()
        compose.setContent {
            HomeScreen(callbacks = HomeCallbacks(onRoute = { routes += it }))
        }
        clickTag("home_tab_tournaments")
        clickTag("home_tab_friendlies")
        clickTag("home_tab_chat")
        clickTag("home_tab_profile")
        clickTag("home_action_friendlies")
        clickTag("home_action_tournaments")
        clickTag("home_action_chat")
        clickTag("home_action_me")
        assertEquals(
            listOf(
                HomeRoute.Tournaments,
                HomeRoute.Friendlies,
                HomeRoute.Chat,
                HomeRoute.Me,
                HomeRoute.Friendlies,
                HomeRoute.Tournaments,
                HomeRoute.Chat,
                HomeRoute.Me,
            ),
            routes,
        )
    }

    @Test
    fun `top bar search filter hero and category actions fire`() {
        val fired = mutableListOf<String>()
        compose.setContent {
            HomeScreen(
                callbacks = HomeCallbacks(
                    onNotifications = { fired += "notifications" },
                    onFilter = { fired += "filter" },
                    onHeroAction = { fired += "hero" },
                    onCategory = { fired += "category:$it" },
                ),
            )
        }
        clickTag("home_notifications")
        clickTag("home_filter")
        clickTag("home_hero_cta")
        // DEC-005: the row starts with the Tournaments pill; no All tile exists.
        clickCd("Tournaments category")
        assertEquals(listOf("notifications", "filter", "hero", "category:Tournaments"), fired)
    }

    @Test
    fun `greeting accepts time of day and defaults to evening`() {
        compose.setContent { HomeScreen(timeOfDay = "morning") }
        assertTrue(compose.onAllNodesWithText("Good morning, Alex 👋").fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun `talkback labels describe roles and live scores`() {
        compose.setContent { HomeScreen() }
        compose.onNodeWithContentDescription("Arc logo").assertExists()
        compose.onNodeWithContentDescription("Notifications, 3 unread").assertExists()
        compose.onNodeWithContentDescription("Filter home feed").assertExists()
        // DEC-005: Tournaments leads the chips row; the All tile is retired.
        compose.onNodeWithContentDescription("Tournaments category").assertExists()
        assertTrue(
            "retired \"All categories\" node still exists",
            compose.onAllNodesWithContentDescription("All categories", useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty(),
        )
        compose.onNodeWithContentDescription("Rangers vs United, 1 - 0, Live . 32'").assertExists()
        compose.onNodeWithContentDescription("Open SEF eFootball Championship 2026").assertExists()
    }
}
