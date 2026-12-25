package com.arc.app.feature.home

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToIndex
import com.arc.app.feature.home.domain.HomeUiState
import com.arc.app.feature.home.ui.HomePreviewSeed
import com.arc.app.feature.home.ui.HomeScreen
import com.arc.app.feature.home.ui.theme.HomeType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.compose.ui.semantics.Role

/**
 * ARC-53 §5 — accessibility at 412dp: >=48dp touch targets, TalkBack roles /
 * selected flags / content descriptions on chips, tabs, cards and buttons, and
 * tabular figures on scores and prize text.
 *
 * Owner-approved contrast exceptions, logged as accepted — NOT failures:
 *  - EX-1: white-on-orange hero CTA.
 *  - EX-2: white-on-red LIVE pills and the red Chat unread badge.
 *
 * Documented deltas asserted as current behaviour (reported): featured/live cards,
 * quick-action tiles and the filter button expose content descriptions but no
 * TalkBack [Role] yet.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeA11yTest {

    @get:Rule
    val compose = createComposeRule()

    private fun boundsOf(node: SemanticsNodeInteraction) = node.fetchSemanticsNode().boundsInRoot

    private fun roleOf(node: SemanticsNodeInteraction): Role? =
        runCatching { node.fetchSemanticsNode().config[SemanticsProperties.Role] }.getOrNull()

    private fun assertRole(node: SemanticsNodeInteraction, expected: Role) {
        assertEquals(
            "TalkBack role must be $expected",
            expected,
            roleOf(node),
        )
    }

    /** px per dp derived from the fixed 915dp test window height. */
    private fun density(): Float =
        compose.onRoot().fetchSemanticsNode().boundsInRoot.height / 915f

    @Test
    fun `interactive targets meet the 48dp minimum`() {
        compose.setContent { HomeScreen(state = HomePreviewSeed.populated()) }
        compose.waitForIdle()

        val d = density()
        val min = 48f * d

        // Top bar: notification bell and filter button are exact 48x48 targets.
        val bell = boundsOf(compose.onNodeWithTag("home_notifications"))
        assertEquals("bell width", 48f * d, bell.width, 1f)
        assertEquals("bell height", 48f * d, bell.height, 1f)
        val filter = boundsOf(compose.onNodeWithTag("home_filter"))
        assertEquals("filter width", 48f * d, filter.width, 1f)
        assertEquals("filter height", 48f * d, filter.height, 1f)

        // Search field, hero CTA and both See All links.
        assertTrue(
            "search >=48dp (was ${boundsOf(compose.onNodeWithTag("home_search")).height}px)",
            boundsOf(compose.onNodeWithTag("home_search")).height >= min,
        )
        assertTrue(
            "hero CTA >=48dp (was ${boundsOf(compose.onNodeWithTag("home_hero_cta")).height}px)",
            boundsOf(compose.onNodeWithTag("home_hero_cta")).height >= min,
        )
        val seeAll = compose.onAllNodesWithContentDescription("See All")
        assertEquals("two See All links", 2, seeAll.fetchSemanticsNodes().size)
        seeAll.fetchSemanticsNodes().forEach { node ->
            assertTrue(
                "See All must be >=48dp tall (was ${node.boundsInRoot.height}px)",
                node.boundsInRoot.height >= min,
            )
            assertTrue(
                "See All must be >=48dp wide (was ${node.boundsInRoot.width}px)",
                node.boundsInRoot.width >= min,
            )
        }

        // Category tile (exact 88x88) and pills (TouchTarget height).
        val allTile = boundsOf(compose.onNodeWithTag("home_category_all"))
        assertEquals("all tile width", 88f * d, allTile.width, 1f)
        assertEquals("all tile height", 88f * d, allTile.height, 1f)
        val pill = boundsOf(compose.onNodeWithContentDescription("Tournaments category"))
        assertTrue("pill >=48dp (was ${pill.height}px)", pill.height >= min)

        // Quick-action tile (72dp row) and bottom-bar tab.
        val quick = boundsOf(compose.onNodeWithTag("home_action_friendlies"))
        assertEquals("quick tile height", 72f * d, quick.height, 1f)
        assertTrue("quick tile width >=48dp (was ${quick.width}px)", quick.width >= min)
        val homeTab = boundsOf(compose.onNodeWithTag("home_tab_home"))
        assertTrue("home tab height >=48dp (was ${homeTab.height}px)", homeTab.height >= min)
        assertTrue("home tab width >=48dp (was ${homeTab.width}px)", homeTab.width >= min)
    }

    @Test
    fun `talkback roles selected flags and content descriptions`() {
        compose.setContent { HomeScreen(state = HomePreviewSeed.populated()) }
        compose.waitForIdle()

        // Buttons: bell, hero CTA (EX-1 accepted), See All, brand-adjacent controls.
        val bell = compose.onNodeWithTag("home_notifications")
        assertRole(bell, Role.Button)
        compose.onNodeWithContentDescription("Notifications, 3 unread").assertExists()
        assertRole(compose.onNodeWithTag("home_hero_cta"), Role.Button)
        compose.onNodeWithContentDescription("Register Now for Summer Cup 2026").assertExists()
        assertRole(compose.onAllNodesWithContentDescription("See All")[0], Role.Button)

        // Chips: role Tab + selection state.
        val allChip = compose.onNodeWithContentDescription("All categories")
        assertRole(allChip, Role.Tab)
        allChip.assertIsSelected()
        val tournamentsChip = compose.onNodeWithContentDescription("Tournaments category")
        assertRole(tournamentsChip, Role.Tab)
        tournamentsChip.assertIsNotSelected()

        // Hero dots: role Tab, first selected, rest not.
        val slide1 = compose.onNodeWithContentDescription("Hero slide 1: Summer Cup 2026")
        assertRole(slide1, Role.Tab)
        slide1.assertIsSelected()
        val slide2 = compose.onNodeWithContentDescription("Hero slide 2: Summer Cup 2026")
        assertRole(slide2, Role.Tab)
        slide2.assertIsNotSelected()

        // Bottom tabs: role Tab + selection + chat unread description.
        val homeTab = compose.onNodeWithTag("home_tab_home")
        assertRole(homeTab, Role.Tab)
        homeTab.assertIsSelected()
        val chatTab = compose.onNodeWithTag("home_tab_chat")
        assertRole(chatTab, Role.Tab)
        chatTab.assertIsNotSelected()
        compose.onNodeWithContentDescription("Chat, 3 unread").assertExists()
    }

    @Test
    fun `cards expose content descriptions with roles still pending`() {
        compose.setContent { HomeScreen(state = HomePreviewSeed.populated()) }
        compose.waitForIdle()

        // Featured card: full TalkBack label; Role is a reported parity delta.
        val featured = compose.onNodeWithTag("home_featured_card")
        compose.onNodeWithContentDescription(
            "SEF eFootball Championship 2026, registration open, $5,000 prize pool",
        ).assertExists()
        assertNull("delta: card Role not set yet (ARC-53 report)", roleOf(featured))

        // Each live card: "$label, $score, $status" description, no Role yet.
        compose.onNodeWithContentDescription("Rangers vs United, 1 - 0, Live . 32'").assertExists()
        assertNull(
            roleOf(compose.onNodeWithContentDescription("Rangers vs United, 1 - 0, Live . 32'")),
        )

        // Quick-action tiles: label description on the tag node (the bottom tab
        // shares the exact "Friendlies" description, so query via the tag), no Role yet.
        val quick = compose.onNodeWithTag("home_action_friendlies")
        assertEquals(
            listOf("Friendlies"),
            quick.fetchSemanticsNode().config[SemanticsProperties.ContentDescription],
        )
        assertNull("delta: quick tile Role not set yet (ARC-53 report)", roleOf(quick))

        // Filter button: label description, no Role yet.
        val filter = compose.onNodeWithTag("home_filter")
        compose.onNodeWithContentDescription("Filter home feed").assertExists()
        assertNull("delta: filter Role not set yet (ARC-53 report)", roleOf(filter))
    }

    @Test
    fun `scores and prize text use tabular figures`() {
        assertTrue(
            "Score style must set tnum",
            HomeType.Score.fontFeatureSettings.orEmpty().contains("tnum"),
        )
        assertTrue(
            "ScoreSmall style must set tnum",
            HomeType.ScoreSmall.fontFeatureSettings.orEmpty().contains("tnum"),
        )
        assertTrue(
            "Prize style must set tnum",
            HomeType.Prize.fontFeatureSettings.orEmpty().contains("tnum"),
        )
        assertTrue(
            "HeroPrize style must set tnum",
            HomeType.HeroPrize.fontFeatureSettings.orEmpty().contains("tnum"),
        )
    }

    @Test
    fun `error and offline retry are 48dp role buttons with accepted contrast exceptions`() {
        // Error state retry.
        compose.setContent {
            HomeScreen(
                state = HomeUiState.Error(message = "Something went wrong.", retry = {}),
            )
        }
        compose.waitForIdle()
        val errorRetry = compose.onNodeWithTag("home_error_retry")
        assertRole(errorRetry, Role.Button)
        assertTrue(
            "error retry >=48dp (was ${boundsOf(errorRetry).height}px)",
            boundsOf(errorRetry).height >= 48f * density(),
        )

        // Offline stale banner retry (fresh rule state via re-setContent is not
        // allowed, so the stale case runs in its own test below).
        compose.onNodeWithText("Couldn't load your home feed").assertExists()
    }

    @Test
    fun `offline retry banner is a 48dp role button and exceptions render`() {
        compose.setContent { HomeScreen(state = HomePreviewSeed.populated(isStale = true)) }
        compose.waitForIdle()

        val offlineRetry = compose.onNodeWithTag("home_offline_retry")
        assertRole(offlineRetry, Role.Button)
        assertTrue(
            "offline retry >=48dp (was ${boundsOf(offlineRetry).height}px)",
            boundsOf(offlineRetry).height >= 48f * density(),
        )
        compose.onNodeWithContentDescription("Retry loading home feed").assertExists()

        // EX-2 (accepted): white-on-red LIVE pill and Chat badge render on the feed.
        assertTrue(
            "LIVE pill must render (EX-2 accepted)",
            compose.onAllNodesWithText("LIVE").fetchSemanticsNodes().isNotEmpty(),
        )
        compose.onNodeWithText("3").assertExists()
        compose.onNodeWithContentDescription("Chat, 3 unread").assertExists()

        // Rail card tnum scores visible after scroll (Score style asserted above).
        compose.onNodeWithTag("home_live_rail").performScrollToIndex(2)
        compose.onNodeWithText("0 - 0").assertExists()
    }
}
