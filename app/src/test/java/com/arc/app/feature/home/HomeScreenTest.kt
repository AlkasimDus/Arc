package com.arc.app.feature.home

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import com.arc.app.feature.home.ui.HomeCallbacks
import com.arc.app.feature.home.ui.HomeRoutes
import com.arc.app.feature.home.ui.HomeScreen
import com.arc.app.feature.home.ui.HomeUiState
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

/** HOMEPAGE-SPEC v1 — stateless HomeScreen composition, callbacks, a11y and 412dp render. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private fun clickTag(tag: String) {
        compose.onAllNodesWithTag(tag)[0].performSemanticsAction(SemanticsActions.OnClick)
    }

    @Test
    fun `populated state renders every section and captures 412dp screenshot`() {
        compose.setContent { HomeScreen(state = HomeUiState.Populated(handle = "Alex")) }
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
            val screenshot = screenshotDir.resolve("home_412dp.png")
            val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
            FileOutputStream(screenshot).use { output ->
                assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
            }
            assertTrue(screenshot.isFile && screenshot.length() > 0L)
        }
    }

    @Test
    fun `signed-out state keeps welcome placeholder`() {
        compose.setContent { HomeScreen(state = HomeUiState.SignedOut) }
        assertTrue(compose.onAllNodesWithText("Welcome to Arc").fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodesWithText("Good evening, Alex 👋").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `bottom tabs and quick actions route through callbacks`() {
        val routes = mutableListOf<String>()
        val actions = mutableListOf<String>()
        compose.setContent {
            HomeScreen(
                callbacks = HomeCallbacks(
                    onNavigate = { routes += it },
                    onJoinTournament = { actions += "join" },
                    onCreateFriendly = { actions += "friendly" },
                    onMyStats = { actions += "stats" },
                    onInviteFriend = { actions += "invite" },
                ),
            )
        }
        clickTag("home_tab_tournaments")
        clickTag("home_tab_friendlies")
        clickTag("home_tab_chat")
        clickTag("home_tab_profile")
        clickTag("home_action_join")
        clickTag("home_action_friendly")
        clickTag("home_action_stats")
        clickTag("home_action_invite")
        assertEquals(
            listOf(HomeRoutes.TOURNAMENTS, HomeRoutes.FRIENDLIES, HomeRoutes.CHAT, HomeRoutes.PROFILE),
            routes,
        )
        assertEquals(listOf("join", "friendly", "stats", "invite"), actions)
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
        clickTag("home_category_all")
        assertEquals(listOf("notifications", "filter", "hero", "category:All"), fired)
    }

    @Test
    fun `talkback labels describe roles and live scores`() {
        compose.setContent { HomeScreen() }
        compose.onNodeWithContentDescription("Arc logo").assertExists()
        compose.onNodeWithContentDescription("Notifications, 3 unread").assertExists()
        compose.onNodeWithContentDescription("Filter home feed").assertExists()
        compose.onNodeWithContentDescription("All categories").assertExists()
        compose.onNodeWithContentDescription("Tournaments category").assertExists()
        compose.onNodeWithContentDescription("Rangers FC vs United FC, 1 - 0, Live . 32'").assertExists()
        compose.onNodeWithContentDescription("Open SEF eFootball Championship 2026").assertExists()
    }
}
