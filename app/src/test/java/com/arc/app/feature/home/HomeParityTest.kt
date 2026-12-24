package com.arc.app.feature.home

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToIndex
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

/**
 * ARC-53 §1 — Compose parity at 412x915 against the approved HOMEPAGE-SPEC v1 render
 * (ARC-50 target PNG): structure, exact text inventory, and top-to-bottom order with
 * zero tolerance; spacing within +/-2dp (px == dp at the mdpi test qualifier).
 *
 * Owner-approved contrast exceptions, logged as accepted — NOT failures:
 *  - EX-1: white-on-orange hero CTA ("Register Now ->").
 *  - EX-2: white-on-red LIVE pills and the red Chat unread badge.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeParityTest {

    @get:Rule
    val compose = createComposeRule()

    private fun textCount(text: String) =
        compose.onAllNodesWithText(text).fetchSemanticsNodes().size

    private fun cdCount(cd: String) =
        compose.onAllNodesWithContentDescription(cd).fetchSemanticsNodes().size

    private fun boundsOf(node: SemanticsNodeInteraction) =
        node.fetchSemanticsNode().boundsInRoot

    @Test
    fun `top to bottom section order is exact`() {
        compose.setContent { HomeScreen(state = HomePreviewSeed.populated()) }
        compose.waitForIdle()

        val order = listOf(
            "top bar logo" to compose.onNodeWithContentDescription("Arc logo"),
            "greeting" to compose.onNodeWithText("Good evening, Alex 👋"),
            "search field" to compose.onNodeWithTag("home_search"),
            "hero carousel" to compose.onNodeWithTag("home_hero_carousel"),
            "category chips" to compose.onNodeWithTag("home_categories"),
            "featured header" to compose.onNodeWithText("Featured Tournaments"),
            "featured card" to compose.onNodeWithTag("home_featured_card"),
            "live header" to compose.onNodeWithText("Live Now"),
            "live rail" to compose.onNodeWithTag("home_live_rail"),
            "quick actions header" to compose.onNodeWithText("Quick Actions"),
            "quick action tile" to compose.onNodeWithTag("home_action_friendlies"),
            // The bottom bar is a fixed overlay (pinned at 915-80dp), not part of
            // the scroll flow — its geometry is asserted in the spacing test.
        )
        val tops = order.map { (label, node) -> label to boundsOf(node).top }
        for (i in 1 until tops.size) {
            assertTrue(
                "${tops[i].first} must render below ${tops[i - 1].first} " +
                    "(zero-tolerance order; got ${tops[i].second} <= ${tops[i - 1].second})",
                tops[i].second > tops[i - 1].second,
            )
        }
    }

    @Test
    fun `spec strings render with exact text and counts`() {
        compose.setContent { HomeScreen(state = HomePreviewSeed.populated()) }
        compose.waitForIdle()

        // Top bar + greeting + search (ARC-49 HOMEPAGE-SPEC v1).
        assertEquals(1, textCount("Good evening, Alex 👋"))
        assertEquals(1, textCount("Your ultimate eFootball companion"))
        assertEquals(1, textCount("Search tournaments, teams, players,..."))
        // Brand "Arc" exactly twice: top bar wordmark + hero script.
        assertEquals(2, textCount("Arc"))

        // Hero copy — periods, dollar amount and CTA arrow are zero-tolerance.
        assertEquals(1, textCount("Summer Cup 2026"))
        assertEquals(1, textCount("Play . Compete . Enjoy"))
        assertEquals(1, textCount("Prize Pool: $5,000"))
        assertEquals(1, textCount("Register Now →"))

        // Category chips: All tile + the three pills composed in the initial viewport.
        // Teams/Rankings/Favorites sit past the 412dp edge and are asserted in
        // `category chips order All tile then five pills in spec order`.
        assertEquals(1, textCount("All"))
        assertEquals(3, textCount("Tournaments")) // pill + quick tile + bottom tab
        assertEquals(3, textCount("Friendlies"))  // pill + quick tile + bottom tab

        // Featured section: header, See All, SEF card fields.
        assertEquals(1, textCount("Featured Tournaments"))
        assertEquals(2, textCount("See All →")) // featured + live headers, none elsewhere
        assertEquals(1, textCount("SEF eFootball Championship 2026"))
        assertEquals(1, textCount("Dec 20 - 31, 2026"))
        assertEquals(1, textCount("128 Teams"))
        assertEquals(1, textCount("Registration Open ."))
        assertEquals(1, textCount("$5,000 Prize Pool"))

        // Live section header + LIVE badge on header and the two composed cards.
        // The third card lives past the rail viewport; §rail test scrolls it in.
        assertEquals(1, textCount("Live Now"))
        assertEquals(3, textCount("LIVE"))

        // Quick actions: labels are shared with chips/tabs — exact counts pin them down.
        assertEquals(1, textCount("Quick Actions"))
        assertEquals(2, textCount("Chat")) // quick tile + bottom tab (tab cd is "Chat, 3 unread")
        assertEquals(2, textCount("Me"))
        assertEquals(1, textCount("Home")) // bottom tab only

        // Chat unread badge renders exactly one "3".
        assertEquals(1, textCount("3"))
        assertEquals(1, cdCount("Chat, 3 unread"))
        assertEquals(1, cdCount("Notifications, 3 unread"))
    }

    @Test
    fun `section spacing matches spec within 2dp and bar geometry is fixed`() {
        compose.setContent { HomeScreen(state = HomePreviewSeed.populated()) }
        compose.waitForIdle()

        val greeting = boundsOf(compose.onNodeWithText("Good evening, Alex 👋"))
        val subtitle = boundsOf(compose.onNodeWithText("Your ultimate eFootball companion"))
        val search = boundsOf(compose.onNodeWithTag("home_search"))
        val hero = boundsOf(compose.onNodeWithTag("home_hero_carousel"))
        val chips = boundsOf(compose.onNodeWithTag("home_categories"))
        val featuredSeeAll = compose
            .onAllNodesWithContentDescription("See All")
            .fetchSemanticsNodes()
            .minBy { it.boundsInRoot.top }
            .boundsInRoot
        val featuredCard = boundsOf(compose.onNodeWithTag("home_featured_card"))
        val liveSeeAll = compose
            .onAllNodesWithContentDescription("See All")
            .fetchSemanticsNodes()
            .maxBy { it.boundsInRoot.top }
            .boundsInRoot
        val liveRail = boundsOf(compose.onNodeWithTag("home_live_rail"))
        val quickHeader = boundsOf(compose.onNodeWithText("Quick Actions"))
        val homeTab = boundsOf(compose.onNodeWithTag("home_tab_home"))

        // Content gutter: 16dp horizontal everywhere.
        assertEquals(16f, greeting.left, 2f)
        assertEquals(16f, subtitle.left, 2f)
        assertEquals(16f, search.left, 2f)

        // SectionGap 24dp between every stacked block (zero-tolerance order, +/-2dp).
        assertEquals(24f, search.top - subtitle.bottom, 2f)
        assertEquals(24f, hero.top - search.bottom, 2f)
        assertEquals(24f, chips.top - hero.bottom, 2f)
        assertEquals(24f, featuredSeeAll.top - chips.bottom, 2f)
        assertEquals(24f, featuredCard.top - featuredSeeAll.bottom, 2f)
        assertEquals(24f, liveSeeAll.top - featuredCard.bottom, 2f)
        assertEquals(24f, liveRail.top - liveSeeAll.bottom, 2f)
        assertEquals(24f, quickHeader.top - liveRail.bottom, 2f)

        // Fixed bottom bar: Home tab is 80dp tall and pinned to the viewport bottom.
        assertEquals(80f, homeTab.height, 2f)
        assertEquals(915f - 80f, homeTab.top, 2f)
    }

    @Test
    fun `hero dots cta and script match spec with slide one selected`() {
        compose.setContent { HomeScreen(state = HomePreviewSeed.populated()) }
        compose.waitForIdle()

        // Dot labels share the hero title: "Hero slide N: <hero title>".
        assertEquals(1, cdCount("Hero slide 1: Summer Cup 2026"))
        compose.onNodeWithContentDescription("Hero slide 1: Summer Cup 2026").assertIsSelected()
        assertEquals(1, cdCount("Hero slide 2: Summer Cup 2026"))
        compose.onNodeWithContentDescription("Hero slide 2: Summer Cup 2026").assertIsNotSelected()
        assertEquals(1, cdCount("Hero slide 3: Summer Cup 2026"))
        compose.onNodeWithContentDescription("Hero slide 3: Summer Cup 2026").assertIsNotSelected()

        // EX-1 (accepted): white-on-orange CTA renders with its full TalkBack label.
        assertEquals(1, cdCount("Register Now for Summer Cup 2026"))
        compose.onNodeWithTag("home_hero_cta").assertExists()
        compose.onNodeWithText("Register Now →").assertExists()
    }

    @Test
    fun `category chips order All tile then five pills in spec order`() {
        compose.setContent { HomeScreen(state = HomePreviewSeed.populated()) }
        compose.waitForIdle()

        // Visible prefix: All tile first, then Tournaments, then Friendlies (left to right).
        // Bounds come from tags/cds — plain text nodes are ambiguous across pills, tiles and tabs.
        val all = boundsOf(compose.onNodeWithTag("home_category_all"))
        val tournaments = boundsOf(compose.onNodeWithContentDescription("Tournaments category"))
        val friendlies = boundsOf(compose.onNodeWithContentDescription("Friendlies category"))
        assertTrue("All tile must lead the row", all.left < tournaments.left)
        assertTrue("Tournaments pill must precede Friendlies", tournaments.left < friendlies.left)
        assertEquals(1, cdCount("All categories"))
        assertEquals(1, cdCount("Tournaments category"))
        assertEquals(1, cdCount("Friendlies category"))

        // Scroll each remaining pill to the row start and pin index -> label.
        val row = compose.onNodeWithTag("home_categories")
        row.performScrollToIndex(3)
        compose.onNodeWithText("Teams").assertExists()
        row.performScrollToIndex(4)
        compose.onNodeWithText("Rankings").assertExists()
        row.performScrollToIndex(5)
        compose.onNodeWithText("Favorites").assertExists()
    }

    @Test
    fun `live rail carries three matches and overflows the viewport`() {
        compose.setContent { HomeScreen(state = HomePreviewSeed.populated()) }
        compose.waitForIdle()

        val card1 = boundsOf(
            compose.onNodeWithContentDescription("Rangers vs United, 1 - 0, Live . 32'"),
        )
        val card2 = boundsOf(
            compose.onNodeWithContentDescription("Ninja vs Shroud, 2 - 1, Live . 68'"),
        )
        assertTrue("card 1 must precede card 2", card1.left < card2.left)
        assertTrue("rail content must exceed the 412dp viewport (no wrap)", card2.right > 412f)
        assertEquals(1, textCount("Rangers vs United"))
        assertEquals(1, textCount("1 - 0"))
        assertEquals(1, textCount("Live . 32'"))
        assertEquals(1, textCount("Ninja vs Shroud"))
        assertEquals(1, textCount("2 - 1"))

        // Third card is offscreen at rest — scroll it in (clips at the edge per spec).
        compose.onNodeWithTag("home_live_rail").performScrollToIndex(2)
        compose.onNodeWithContentDescription("TenZ vs s1mple, 0 - 0, Live . 12'").assertExists()
        assertEquals(1, textCount("TenZ vs s1mple"))
        assertEquals(1, textCount("0 - 0"))
        assertEquals(1, textCount("Live . 12'"))
        // All three LIVE tags now composed: header pill + three isLive cards (EX-2 accepted).
        assertEquals(4, textCount("LIVE"))
    }

    @Test
    fun `bottom bar renders five tabs home active with chat badge`() {
        compose.setContent { HomeScreen(state = HomePreviewSeed.populated()) }
        compose.waitForIdle()

        compose.onNodeWithTag("home_tab_home").assertIsSelected()
        compose.onNodeWithTag("home_tab_tournaments").assertIsNotSelected()
        compose.onNodeWithTag("home_tab_friendlies").assertIsNotSelected()
        compose.onNodeWithTag("home_tab_chat").assertIsNotSelected()
        compose.onNodeWithTag("home_tab_profile").assertIsNotSelected()

        // Tab order left to right: Home, Tournaments, Friendlies, Chat, Me.
        val tabs = listOf("home", "tournaments", "friendlies", "chat", "profile")
            .map { compose.onNodeWithTag("home_tab_$it") }
        val lefts = tabs.map { boundsOf(it).left }
        for (i in 1 until lefts.size) {
            assertTrue("tab $i must sit right of tab ${i - 1}", lefts[i] > lefts[i - 1])
        }

        // EX-2 (accepted): white-on-red badge renders inside the Chat tab.
        val badge = boundsOf(compose.onNodeWithText("3"))
        val chatTab = boundsOf(compose.onNodeWithTag("home_tab_chat"))
        assertTrue(badge.left >= chatTab.left && badge.right <= chatTab.right)
        assertTrue(badge.top >= chatTab.top && badge.bottom <= chatTab.bottom)
    }

    @Test
    fun `parity screenshot writes 412x915 png to app reports home-screenshots`() {
        compose.setContent { HomeScreen(state = HomePreviewSeed.populated()) }
        compose.waitForIdle()

        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        assertEquals("render width must be exactly 412px at mdpi", 412, bitmap.width)
        assertEquals("render height must be exactly 915px at mdpi", 915, bitmap.height)

        val out = resolveScreenshotFile()
        assertTrue(
            "PNG must land at app/reports/home-screenshots/home_412dp.png (got ${out.path})",
            out.path.endsWith("app/reports/home-screenshots/home_412dp.png"),
        )
        out.parentFile?.mkdirs()
        FileOutputStream(out).use { stream ->
            assertTrue("PNG compression failed", bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream))
        }
        assertTrue("written PNG must be non-empty", out.isFile && out.length() > 0)
    }

    /**
     * `app/build.gradle.kts` always sets `home.screenshotDir` to
     * `<app>/build/reports/home-screenshots`; walking up three parents lands on the
     * `app/` module dir so the deliverable path is `<app>/reports/home-screenshots/...`.
     * The user.dir fallback keeps the assertion honest if the property is ever removed.
     */
    private fun resolveScreenshotFile(): File {
        val fromProperty = System.getProperty("home.screenshotDir")
        if (!fromProperty.isNullOrBlank()) {
            val appDir = File(fromProperty).parentFile?.parentFile?.parentFile
            if (appDir != null) {
                return File(appDir, "reports/home-screenshots/home_412dp.png")
            }
        }
        var dir: File? = File(System.getProperty("user.dir"))
        while (dir != null) {
            if (File(dir, "app").isDirectory) {
                return File(dir, "app/reports/home-screenshots/home_412dp.png")
            }
            dir = dir.parentFile
        }
        return File("app/reports/home-screenshots/home_412dp.png")
    }
}
