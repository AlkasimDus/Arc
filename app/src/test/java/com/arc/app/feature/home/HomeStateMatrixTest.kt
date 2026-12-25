package com.arc.app.feature.home

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import com.arc.app.feature.home.domain.HomeUiState
import com.arc.app.feature.home.domain.model.HomeFeed
import com.arc.app.feature.home.domain.model.HomeProfile
import com.arc.app.feature.home.domain.model.HomeRecentActivity
import com.arc.app.feature.home.domain.model.HomeUserSummary
import com.arc.app.feature.home.domain.toHomeUiState
import com.arc.app.feature.home.ui.HomeCallbacks
import com.arc.app.feature.home.ui.HomePreviewSeed
import com.arc.app.feature.home.ui.HomeScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * ARC-53 §2 — HomeScreen state matrix at 412dp: loading, populated, error+retry,
 * offline-cached (stale) with retry banner, and empty-section degradation.
 *
 * Documented parity deltas asserted here as current behaviour (reported, not failures):
 *  - Loading renders the ArcEmptyState placeholder; `SkeletonHome` exists with its own
 *    component contract test but is not wired into HomeContent yet.
 *  - An empty `live` list keeps the "Live Now" header with an empty rail (never crashes).
 *  - A signed-out session has no in-feature placeholder: HomeViewModel drives
 *    NotAuthenticated -> Loading + cache eviction (covered in HomeFeedIntegrationTest).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeStateMatrixTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `loading state renders the loading placeholder without skeleton`() {
        compose.setContent { HomeScreen(state = HomeUiState.Loading) }
        compose.waitForIdle()

        compose.onNodeWithText("Loading your home feed").assertExists()
        // SkeletonHome is not wired into HomeContent yet (ARC-53 reported delta).
        assertEquals(
            "skeleton must not render for Loading state",
            0,
            compose.onAllNodesWithTag("home_skeleton").fetchSemanticsNodes().size,
        )
    }

    @Test
    fun `populated state shows handle unread badge and no offline banner`() {
        compose.setContent { HomeScreen(state = HomePreviewSeed.populated()) }
        compose.waitForIdle()

        compose.onNodeWithText("Good evening, Alex 👋").assertExists()
        compose.onNodeWithText("3").assertExists()
        compose.onNodeWithTag("home_featured_card").assertExists()
        // Fresh feed: no offline retry banner.
        assertEquals(
            "no offline banner on a fresh feed",
            0,
            compose.onAllNodesWithTag("home_offline_retry").fetchSemanticsNodes().size,
        )
    }

    @Test
    fun `error state shows message and retry action that fires`() {
        var retries = 0
        compose.setContent {
            HomeScreen(
                state = HomeUiState.Error(
                    message = "You're offline. Showing your last saved feed.",
                    retry = { retries++ },
                ),
                callbacks = HomeCallbacks(),
            )
        }
        compose.waitForIdle()

        compose.onNodeWithText("Couldn't load your home feed").assertExists()
        compose.onNodeWithText("You're offline. Showing your last saved feed.").assertExists()
        compose.onNodeWithTag("home_error_retry").assertExists()
        compose.onAllNodesWithContentDescription("Retry loading home feed")[0]
            .performSemanticsAction(SemanticsActions.OnClick)
        assertEquals("state.retry must fire exactly once", 1, retries)
    }

    @Test
    fun `offline cached feed renders populated stale with retry banner`() {
        var retries = 0
        compose.setContent {
            HomeScreen(
                state = HomePreviewSeed.populated(isStale = true),
                callbacks = HomeCallbacks(onRetry = { retries++ }),
            )
        }
        compose.waitForIdle()

        // Stale banner: message + retry affordance, feed still fully rendered.
        compose.onNodeWithText("You're offline. Showing your last saved feed.").assertExists()
        compose.onNodeWithTag("home_offline_retry").assertExists()
        compose.onAllNodesWithContentDescription("Retry loading home feed")[0]
            .performSemanticsAction(SemanticsActions.OnClick)
        assertEquals("banner onRetry must fire exactly once", 1, retries)

        compose.onNodeWithText("Good evening, Alex 👋").assertExists()
        compose.onNodeWithTag("home_featured_card").assertExists()
        compose.onNodeWithTag("home_live_rail").assertExists()
        // isStale flag itself is asserted at the domain level in HomeFeedIntegrationTest.
        assertTrue(HomePreviewSeed.populated(isStale = true).isStale)
        assertFalse(HomePreviewSeed.populated().isStale)
    }

    @Test
    fun `empty featured removes the section and falls back to the static hero`() {
        // Real derivation path: a feed with no featured tournaments produces the
        // static "find a match" hero through toHomeUiState (not a hand-built state).
        val feed = HomeFeed(
            summary = HomeUserSummary(
                profile = HomeProfile(userId = "u1", displayName = "Alex", username = "alex"),
                unreadChat = 3,
            ),
            featured = emptyList(),
        )
        compose.setContent { HomeScreen(state = feed.toHomeUiState()) }
        compose.waitForIdle()

        assertEquals(
            "featured card absent",
            0,
            compose.onAllNodesWithTag("home_featured_card").fetchSemanticsNodes().size,
        )
        assertEquals(
            "featured header absent",
            0,
            compose.onAllNodesWithText("Featured Tournaments").fetchSemanticsNodes().size,
        )
        // Static hero fallback keeps the page alive.
        compose.onNodeWithText("Find your next match").assertExists()
        compose.onNodeWithText("Browse friendlies →").assertExists()
        compose.onNodeWithTag("home_live_rail").assertExists()
    }

    @Test
    fun `empty live list keeps an empty rail without crashing`() {
        compose.setContent { HomeScreen(state = HomePreviewSeed.populated().copy(live = emptyList())) }
        compose.waitForIdle()

        compose.onNodeWithTag("home_live_rail").assertExists()
        assertEquals(
            "no ranger card in an empty rail",
            0,
            compose.onAllNodesWithContentDescription("Rangers vs United, 1 - 0, Live . 32'")
                .fetchSemanticsNodes().size,
        )
        assertEquals(
            "no ranger label in an empty rail",
            0,
            compose.onAllNodesWithText("Rangers vs United").fetchSemanticsNodes().size,
        )
        // Header stays (documented delta vs "hide empty section" wording).
        compose.onNodeWithText("Live Now").assertExists()
    }

    @Test
    fun `empty recent activity hides the section entirely`() {
        compose.setContent {
            HomeScreen(state = HomePreviewSeed.populated(recentActivity = HomeRecentActivity()))
        }
        compose.waitForIdle()

        assertEquals(
            "recent activity header absent",
            0,
            compose.onAllNodesWithText("Recent Activity").fetchSemanticsNodes().size,
        )
        compose.onNodeWithTag("home_featured_card").assertExists()
        compose.onNodeWithTag("home_action_friendlies").assertExists()
    }
}
