package com.arc.app.feature.home

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollToIndex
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
import org.robolectric.annotation.GraphicsMode

/**
 * ARC-53 §4 — every interactive surface emits the correct navigation signal:
 * quick actions, bottom tabs, both See All links, the featured card, each live
 * card, the hero CTA (a callback, not a route), bell and filter. The shell
 * route contract ([shellRoute]) is pinned as a unit test.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeNavTriggersTest {

    @get:Rule
    val compose = createComposeRule()

    private var lastRoute: HomeRoute? = null
    private var lastShellRoute: String? = null
    private var heroActions = 0
    private var notifications = 0
    private var filters = 0

    private fun render() {
        lastRoute = null
        lastShellRoute = null
        heroActions = 0
        notifications = 0
        filters = 0
        compose.setContent {
            HomeScreen(
                state = HomePreviewSeed.populated(),
                callbacks = HomeCallbacks(
                    onRoute = { route ->
                        lastRoute = route
                        lastShellRoute = route.shellRoute()
                    },
                    onHeroAction = { heroActions++ },
                    onNotifications = { notifications++ },
                    onFilter = { filters++ },
                ),
            )
        }
        compose.waitForIdle()
    }

    /** Semantics-action click: works for nodes below the fold (no touch coordinates). */
    private fun clickTag(tag: String) {
        compose.onAllNodesWithTag(tag)[0].performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun clickCd(cd: String) {
        compose.onAllNodesWithContentDescription(cd)[0].performSemanticsAction(SemanticsActions.OnClick)
    }

    @Test
    fun `quick action tiles emit their domain routes`() {
        render()

        clickTag("home_action_friendlies")
        assertEquals("route after friendlies quick action", HomeRoute.Friendlies, lastRoute)
        assertEquals("shell after friendlies quick action", "friendlies", lastShellRoute)

        clickTag("home_action_tournaments")
        assertEquals("route after tournaments quick action", HomeRoute.Tournaments, lastRoute)
        assertEquals("shell after tournaments quick action", "tournaments", lastShellRoute)

        clickTag("home_action_chat")
        assertEquals("route after chat quick action", HomeRoute.Chat, lastRoute)
        assertEquals("shell after chat quick action", "chat", lastShellRoute)

        clickTag("home_action_me")
        assertEquals("route after me quick action", HomeRoute.Me, lastRoute)
        assertEquals("shell after me quick action", "profile", lastShellRoute)
    }

    @Test
    fun `bottom tabs emit shell routes and home emits none`() {
        render()

        clickTag("home_tab_tournaments")
        assertEquals(HomeRoute.Tournaments, lastRoute)

        clickTag("home_tab_friendlies")
        assertEquals(HomeRoute.Friendlies, lastRoute)

        clickTag("home_tab_chat")
        assertEquals(HomeRoute.Chat, lastRoute)

        clickTag("home_tab_profile")
        assertEquals(HomeRoute.Me, lastRoute)

        // The already-selected Home tab must not navigate anywhere.
        lastRoute = null
        clickTag("home_tab_home")
        assertEquals(null, lastRoute)
    }

    @Test
    fun `see all emits tournaments for featured and friendlies for live`() {
        render()

        val seeAll = compose.onAllNodesWithContentDescription("See All")
        assertEquals(2, seeAll.fetchSemanticsNodes().size)

        seeAll[0].performSemanticsAction(SemanticsActions.OnClick) // featured header, above the rail
        assertEquals("route after tournaments quick action", HomeRoute.Tournaments, lastRoute)
        assertEquals("shell after tournaments quick action", "tournaments", lastShellRoute)

        seeAll[1].performSemanticsAction(SemanticsActions.OnClick) // live header
        assertEquals("route after friendlies quick action", HomeRoute.Friendlies, lastRoute)
        assertEquals("shell after friendlies quick action", "friendlies", lastShellRoute)
    }

    @Test
    fun `featured card emits featured route with its id`() {
        render()

        clickTag("home_featured_card")
        assertEquals("featured card route", HomeRoute.Featured("sef-championship-2026"), lastRoute)
        assertEquals("tournaments", lastShellRoute)
    }

    @Test
    fun `each live card emits its live route id`() {
        render()

        clickCd("Rangers vs United, 1 - 0, Live . 32'")
        assertEquals("rangers card route", HomeRoute.Live("rangers-united"), lastRoute)
        assertEquals("friendlies", lastShellRoute)

        clickCd("Ninja vs Shroud, 2 - 1, Live . 68'")
        assertEquals("ninja card route", HomeRoute.Live("ninja-shroud"), lastRoute)

        // Third card sits past the viewport — scroll the rail first.
        compose.onNodeWithTag("home_live_rail").performScrollToIndex(2)
        clickCd("TenZ vs s1mple, 0 - 0, Live . 12'")
        assertEquals("tenz card route", HomeRoute.Live("tenz-s1mple"), lastRoute)
        assertEquals("friendlies", lastShellRoute)
    }

    @Test
    fun `hero cta emits the hero action callback instead of a route`() {
        render()

        // The CTA carries no route — it fires onHeroAction; its label lives on the
        // node's TalkBack description (asserted here to pin the exact CTA).
        clickTag("home_hero_cta")
        assertEquals("hero action fires once", 1, heroActions)
        assertEquals(null, lastRoute)
        compose.onNodeWithContentDescription("Register Now for Summer Cup 2026").assertExists()
    }

    @Test
    fun `bell and filter emit their callbacks`() {
        render()

        clickTag("home_notifications")
        assertEquals(1, notifications)
        assertEquals(null, lastRoute)

        clickTag("home_filter")
        assertEquals(1, filters)
        assertEquals(null, lastRoute)
    }

    @Test
    fun `shell route contract maps every home route`() {
        assertEquals("tournaments", HomeRoute.Tournaments.shellRoute())
        assertEquals("friendlies", HomeRoute.Friendlies.shellRoute())
        assertEquals("chat", HomeRoute.Chat.shellRoute())
        assertEquals("profile", HomeRoute.Me.shellRoute())
        assertEquals("tournaments", HomeRoute.Featured("any-id").shellRoute())
        assertEquals("friendlies", HomeRoute.Live("any-id").shellRoute())
        assertEquals("chat", HomeRoute.QuickAction("chat").shellRoute())
        assertEquals("me", HomeRoute.QuickAction("me").shellRoute())
    }
}
