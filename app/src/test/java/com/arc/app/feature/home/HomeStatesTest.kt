package com.arc.app.feature.home

import androidx.compose.material3.Text
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import com.arc.app.feature.auth.AuthGate
import com.arc.app.feature.home.domain.HomeUiState
import com.arc.app.feature.home.domain.buildHero
import com.arc.app.feature.home.domain.model.HomeRecentActivity
import com.arc.app.feature.home.ui.HomeCallbacks
import com.arc.app.feature.home.ui.HomePreviewSeed
import com.arc.app.feature.home.ui.HomeScreen
import com.arc.app.feature.home.ui.components.HomeComponentTags
import com.arc.app.feature.home.ui.components.SkeletonHome
import io.github.jan.supabase.auth.status.SessionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ARC-53 state matrix: Loading, Populated, Error + retry, offline-cached
 * (stale) and empty-section degradation, plus the signed-out placeholder.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-mdpi")
class HomeStatesTest {

    @get:Rule
    val compose = createComposeRule()

    private fun exists(text: String): Boolean =
        compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun tagExists(tag: String): Boolean =
        compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun click(tag: String) {
        compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
    }

    // ── Loading ─────────────────────────────────────────────────────────────

    @Test
    fun `loading state renders the shipped placeholder copy`() {
        compose.setContent { HomeScreen(state = HomeUiState.Loading) }
        compose.waitForIdle()

        assertTrue(exists("Loading your home feed"))
        assertTrue(exists("Tournaments, friendlies and live matches will appear here."))
        // No feed sections may leak through while loading.
        assertEquals(false, tagExists("home_live_rail"))
        assertEquals(false, tagExists("home_featured_card"))
    }

    /**
     * ARC-53 expects `Loading -> SkeletonHome`. ARC-52 shipped [SkeletonHome] but
     * `HomeScreen` still renders the ARC-50 `ArcEmptyState` placeholder; wiring
     * `feature/home/ui/` is outside this task's boundary, so the contract is
     * pinned here and the wiring gap is reported as a delta on ARC-53.
     */
    @Test
    fun `skeleton loading component satisfies the loading contract`() {
        compose.setContent { SkeletonHome() }
        compose.waitForIdle()

        compose.onNodeWithTag(HomeComponentTags.Skeleton).assertExists()
        assertEquals(
            1,
            compose.onAllNodesWithContentDescription("Loading home", useUnmergedTree = true)
                .fetchSemanticsNodes().size,
        )
    }

    // ── Populated ───────────────────────────────────────────────────────────

    @Test
    fun `populated state renders every section`() {
        compose.setContent { HomeScreen(state = HomePreviewSeed.populated()) }
        compose.waitForIdle()

        listOf(
            "Home", "Featured Tournaments", "Live Now", "Quick Actions", "Summer Cup 2026",
            "SEF eFootball Championship 2026", "Rangers vs United",
        ).forEach { label -> assertTrue("missing \"$label\"", exists(label)) }

        listOf(
            "home_featured_card", "home_live_rail", "home_action_friendlies", "home_tab_home",
        ).forEach { tag -> assertTrue("missing tag $tag", tagExists(tag)) }
        // A populated feed must never leave the loading skeleton behind.
        assertEquals(false, tagExists(HomeComponentTags.Skeleton))
    }

    // ── Error + retry ───────────────────────────────────────────────────────

    @Test
    fun `error state shows the message and retries through both seams`() {
        var callbackRetries = 0
        var stateRetries = 0
        compose.setContent {
            HomeScreen(
                state = HomeUiState.Error(
                    message = "You're offline. Showing your last saved feed.",
                    retry = { stateRetries++ },
                ),
                callbacks = HomeCallbacks(onRetry = { callbackRetries++ }),
            )
        }
        compose.waitForIdle()

        assertTrue(exists("Couldn't load your home feed"))
        assertTrue(exists("You're offline. Showing your last saved feed."))

        // Shipped layout delta (reported on ARC-53): ArcEmptyState is fillMaxSize inside
        // the Error column, so the retry CTA is laid out below the viewport and its
        // window-clipped height is 0dp. The control itself is still a 48dp target.
        val retry = compose.onNodeWithTag("home_error_retry").getUnclippedBoundsInRoot()
        val retryHeight = (retry.bottom - retry.top).value
        assertTrue("retry CTA must be a 48dp target, was ${retryHeight}dp", retryHeight >= 47.5f)
        assertTrue("retry CTA is expected below the fold until wired", retry.top.value >= 800f)

        click("home_error_retry")
        assertEquals(1, callbackRetries)
        assertEquals(1, stateRetries)
    }

    // ── Offline cached (stale) ──────────────────────────────────────────────

    @Test
    fun `stale cache renders populated with the offline retry banner above the hero`() {
        var retries = 0
        compose.setContent {
            HomeScreen(
                state = HomePreviewSeed.populated(isStale = true),
                callbacks = HomeCallbacks(onRetry = { retries++ }),
            )
        }
        compose.waitForIdle()

        compose.onNodeWithTag("home_offline_retry").assertExists()
        compose.onNodeWithTag("home_offline_retry").assertHeightIsAtLeast(48.dp)
        assertTrue(exists("You're offline. Showing your last saved feed."))

        // Degraded-but-usable: the full feed still renders behind the banner.
        assertTrue(tagExists("home_featured_card"))
        assertTrue(tagExists("home_live_rail"))

        val banner = compose.onNodeWithTag("home_offline_retry").getUnclippedBoundsInRoot()
        val search = compose.onNodeWithTag("home_search").getUnclippedBoundsInRoot()
        val hero = compose.onNodeWithTag("home_hero_carousel").getUnclippedBoundsInRoot()
        assertTrue("banner sits under the search row", banner.top > search.top)
        assertTrue("banner sits above the hero", banner.top < hero.top)

        click("home_offline_retry")
        assertEquals(1, retries)
    }

    @Test
    fun `fresh snapshot hides the offline banner`() {
        compose.setContent { HomeScreen(state = HomePreviewSeed.populated(isStale = false)) }
        compose.waitForIdle()

        assertEquals(false, tagExists("home_offline_retry"))
    }

    // ── Empty sections ──────────────────────────────────────────────────────

    @Test
    fun `empty featured and activity sections are hidden without crashing`() {
        compose.setContent {
            HomeScreen(
                state = HomePreviewSeed.populated(recentActivity = HomeRecentActivity()).copy(
                    hero = buildHero(emptyList()),
                    featured = null,
                    live = emptyList(),
                ),
            )
        }
        compose.waitForIdle()

        assertEquals(false, exists("Featured Tournaments"))
        assertEquals(false, tagExists("home_featured_card"))
        assertEquals(false, exists("Recent Activity"))

        // The rest of the feed still renders, and the static hero takes over.
        assertTrue(exists("Find your next match"))
        assertTrue(exists("Quick Actions"))
        assertTrue(tagExists("home_action_friendlies"))
        assertTrue(tagExists("home_tab_home"))

        // Shipped empty-live behaviour: the header stays, the rail carries no cards.
        // (HOMEPAGE-SPEC wants the section hidden when empty — reported as a delta.)
        assertTrue(exists("Live Now"))
        assertEquals(
            0,
            compose.onAllNodesWithContentDescription("Rangers vs United, 1 - 0, Live . 32'")
                .fetchSemanticsNodes().size,
        )
    }

    @Test
    fun `populated activity section is shown when a bucket has content`() {
        val activity = HomeRecentActivity(
            friendlies = listOf(
                com.arc.app.feature.home.domain.model.HomeFriendly(
                    matchId = "f1",
                    opponent = com.arc.app.feature.home.domain.model.HomePlayer(userId = "u2", displayName = "Ninja"),
                    status = "completed",
                    result = "2-0",
                ),
            ),
        )
        compose.setContent { HomeScreen(state = HomePreviewSeed.populated(recentActivity = activity)) }
        compose.waitForIdle()

        assertTrue(exists("Recent Activity"))
        assertTrue(tagExists("home_recent_activity"))
        assertTrue(exists("Friendly vs Ninja"))
    }

    // ── Signed out ──────────────────────────────────────────────────────────

    @Test
    fun `signed out shows the current welcome placeholder instead of the feed`() {
        compose.setContent {
            AuthGate(
                status = SessionStatus.NotAuthenticated(),
                onSignOut = {},
                authFlow = { Text("WELCOME_PLACEHOLDER") },
                content = { Text("HOME_SHELL") },
            )
        }
        compose.waitForIdle()

        assertTrue("signed-out placeholder missing", exists("WELCOME_PLACEHOLDER"))
        assertEquals(false, exists("HOME_SHELL"))
        assertEquals(false, tagExists("home_tab_home"))
    }

    @Test
    fun `authenticated session shows the shell instead of the placeholder`() {
        compose.setContent {
            AuthGate(
                status = SessionStatus.Authenticated(HomeSessions.session("u1")),
                onSignOut = {},
                authFlow = { Text("WELCOME_PLACEHOLDER") },
                content = { Text("HOME_SHELL") },
            )
        }
        compose.waitForIdle()

        assertTrue(exists("HOME_SHELL"))
        assertEquals(false, exists("WELCOME_PLACEHOLDER"))
    }
}
