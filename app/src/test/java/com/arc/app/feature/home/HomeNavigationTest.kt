package com.arc.app.feature.home

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import com.arc.app.feature.home.domain.model.HomeRoute
import com.arc.app.feature.home.ui.HomeCallbacks
import com.arc.app.feature.home.ui.HomePreviewSeed
import com.arc.app.feature.home.ui.HomeScreen
import com.arc.app.feature.home.ui.shellRoute
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ARC-53 navigation triggers: every actionable element on the approved
 * homepage must emit the correct domain [HomeRoute] (or the hero-action seam),
 * and the domain routes must still map onto the shell's route strings.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-mdpi")
class HomeNavigationTest {

    @get:Rule
    val compose = createComposeRule()

    private fun clickTag(tag: String) {
        compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun clickCd(cd: String, index: Int = 0) {
        compose.onAllNodesWithContentDescription(cd)[index]
            .performSemanticsAction(SemanticsActions.OnClick)
    }

    @Test
    fun `each quick action emits its domain route`() {
        val routes = mutableListOf<HomeRoute>()
        compose.setContent { HomeScreen(callbacks = HomeCallbacks(onRoute = { routes += it })) }

        clickTag("home_action_friendlies")
        clickTag("home_action_tournaments")
        clickTag("home_action_chat")
        clickTag("home_action_me")

        assertEquals(
            listOf(HomeRoute.Friendlies, HomeRoute.Tournaments, HomeRoute.Chat, HomeRoute.Me),
            routes,
        )
    }

    @Test
    fun `each bottom tab emits its domain route`() {
        val routes = mutableListOf<HomeRoute>()
        compose.setContent { HomeScreen(callbacks = HomeCallbacks(onRoute = { routes += it })) }

        clickTag("home_tab_tournaments")
        clickTag("home_tab_friendlies")
        clickTag("home_tab_chat")
        clickTag("home_tab_profile")
        // Home is already the active tab: it has no navigation target.
        clickTag("home_tab_home")

        assertEquals(
            listOf(HomeRoute.Tournaments, HomeRoute.Friendlies, HomeRoute.Chat, HomeRoute.Me),
            routes,
        )
    }

    @Test
    fun `See All on featured and live sections emit their domain routes`() {
        val routes = mutableListOf<HomeRoute>()
        compose.setContent { HomeScreen(callbacks = HomeCallbacks(onRoute = { routes += it })) }

        // Index 0 = Featured Tournaments header, index 1 = Live Now header.
        clickCd("See All", index = 0)
        clickCd("See All", index = 1)

        assertEquals(listOf(HomeRoute.Tournaments, HomeRoute.Friendlies), routes)
    }

    @Test
    fun `hero CTA featured card and live card emit their targets`() {
        val routes = mutableListOf<HomeRoute>()
        var heroActions = 0
        compose.setContent {
            HomeScreen(callbacks = HomeCallbacks(onRoute = { routes += it }, onHeroAction = { heroActions++ }))
        }

        clickTag("home_hero_cta")
        clickTag("home_featured_card")
        clickCd("Rangers vs United, 1 - 0, Live . 32'")

        assertEquals(1, heroActions)
        assertEquals(
            listOf(
                HomeRoute.Featured("sef-championship-2026"),
                HomeRoute.Live("rangers-united"),
            ),
            routes,
        )
    }

    @Test
    fun `onNavigate alone receives the shell route strings`() {
        val navigations = mutableListOf<String>()
        compose.setContent { HomeScreen(callbacks = HomeCallbacks(onNavigate = { navigations += it })) }

        clickTag("home_tab_tournaments")
        clickTag("home_tab_chat")
        clickTag("home_featured_card")
        clickCd("Rangers vs United, 1 - 0, Live . 32'")

        assertEquals(listOf("tournaments", "chat", "tournaments", "friendlies"), navigations)
    }

    @Test
    fun `domain routes map onto the five tab shell routes`() {
        assertEquals("tournaments", HomeRoute.Tournaments.shellRoute())
        assertEquals("friendlies", HomeRoute.Friendlies.shellRoute())
        assertEquals("chat", HomeRoute.Chat.shellRoute())
        assertEquals("profile", HomeRoute.Me.shellRoute())
        assertEquals("tournaments", HomeRoute.Featured("sef-championship-2026").shellRoute())
        assertEquals("friendlies", HomeRoute.Live("rangers-united").shellRoute())
        assertEquals("custom", HomeRoute.QuickAction("custom").shellRoute())
    }

    @Test
    fun `notifications filter hero and category actions fire their seams`() {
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
        // DEC-005: chips start with Tournaments; there is no "All" tile to click.
        clickCd("Tournaments category")

        assertEquals(listOf("notifications", "filter", "hero", "category:Tournaments"), fired)
    }

    @Test
    fun `search input reports query changes`() {
        val queries = mutableListOf<String>()
        compose.setContent {
            HomeScreen(callbacks = HomeCallbacks(onSearchQueryChange = { queries += it }))
        }

        // BasicTextField exposes SetText; typing must reach the host callback.
        compose.onNodeWithContentDescription("Search tournaments, teams, players")
            .performSemanticsAction(SemanticsActions.SetText) { setText ->
            setText(AnnotatedString("cup"))
        }
        compose.waitForIdle()

        assertEquals("cup", queries.lastOrNull())
    }

    @Test
    fun `populated preview seed still drives the same routes`() {
        val routes = mutableListOf<HomeRoute>()
        compose.setContent {
            HomeScreen(state = HomePreviewSeed.populated(), callbacks = HomeCallbacks(onRoute = { routes += it }))
        }

        clickTag("home_action_me")

        assertEquals(listOf(HomeRoute.Me), routes)
    }
}
