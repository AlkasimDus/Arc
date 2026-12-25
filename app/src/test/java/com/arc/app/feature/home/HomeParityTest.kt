package com.arc.app.feature.home

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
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
 * zero tolerance; spacing within +/-2dp.
 *
 * Geometry asserts are density-aware: the notification bell is exactly 48dp tall, so
 * `bell.height / 48` yields the runtime density and all expected pixel values are
 * derived from it (px == dp only at mdpi).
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

    private fun assertTextCount(expected: Int, text: String) =
        assertEquals("text count for <$text>", expected, textCount(text))

    private fun assertCdCount(expected: Int, cd: String) =
        assertEquals("content-description count for <$cd>", expected, cdCount(cd))

    private fun boundsOf(node: SemanticsNodeInteraction) =
        node.fetchSemanticsNode().boundsInRoot

    /** Runtime density derived from the top bar bell (fixed at 48dp in HomeTopBar). */
    private fun density(): Float =
        boundsOf(compose.onNodeWithTag("home_notifications")).height / 48f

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
            // The bottom bar is a fixed overlay (pinned at viewport bottom), not part
            // of the scroll flow — its geometry is asserted in the spacing test.
        )
        val tops = order.map { (label, node) -> label to boundsOf(node).top }
        for (i in 1 until tops.size) {
            assertTrue(
                "${tops[i].first} must render below ${tops[i - 1].first} " +
                    "(zero-tolerance order; full chain=$tops)",
                tops[i].second > tops[i - 1].second,
            )
        }
    }

    @Test
    fun `spec strings render with exact text and counts`() {
        compose.setContent { HomeScreen(state = HomePreviewSeed.populated()) }
        compose.waitForIdle()

        // Top bar + greeting + search (ARC-49 HOMEPAGE-SPEC v1).
        assertTextCount(1, "Good evening, Alex 👋")
        assertTextCount(1, "Your ultimate eFootball companion")
        assertTextCount(1, "Search tournaments, teams, players,...")
        // Brand "Arc" exactly twice: top bar wordmark + hero script.
        assertTextCount(2, "Arc")

        // Hero copy — periods, dollar amount and CTA arrow are zero-tolerance.
        assertTextCount(1, "Summer Cup 2026")
        assertTextCount(1, "Play . Compete . Enjoy")
        assertTextCount(1, "Prize Pool: $5,000")
        assertTextCount(1, "Register Now →")

        // Category chips: All tile + the three pills composed in the initial viewport.
        // Teams/Rankings/Favorites sit past the 412dp edge and are asserted in
        // `category chips order All tile then five pills in spec order`.
        assertTextCount(1, "All")
        assertTextCount(3, "Tournaments") // pill + quick tile + bottom tab
        assertTextCount(3, "Friendlies")  // pill + quick tile + bottom tab

        // Featured section: header, See All, SEF card fields.
        assertTextCount(1, "Featured Tournaments")
        assertTextCount(2, "See All →") // featured + live headers, none elsewhere
        assertTextCount(1, "SEF eFootball Championship 2026")
        assertTextCount(1, "Dec 20 - 31, 2026")
        assertTextCount(1, "128 Teams")
        assertTextCount(1, "Registration Open .")
        assertTextCount(1, "$5,000 Prize Pool")

        // Live section header + LIVE badge on header and the two composed cards.
        // The third card lives past the rail viewport; the rail test scrolls it in.
        assertTextCount(1, "Live Now")
        assertTextCount(3, "LIVE")

        // Quick actions: labels are shared with chips/tabs — exact counts pin them down.
        assertTextCount(1, "Quick Actions")
        assertTextCount(2, "Chat") // quick tile + bottom tab (tab cd is "Chat, 3 unread")
        assertTextCount(2, "Me")
        assertTextCount(1, "Home") // bottom tab only

        // Chat unread badge renders exactly one "3".
        assertTextCount(1, "3")
        assertCdCount(1, "Chat, 3 unread")
        assertCdCount(1, "Notifications, 3 unread")
    }

    @Test
    fun `section spacing matches spec within 2dp and bar geometry is fixed`() {
        compose.setContent { HomeScreen(state = HomePreviewSeed.populated()) }
        compose.waitForIdle()

        val d = density() // px per dp
        val tol = 2f * d

        val greeting = boundsOf(compose.onNodeWithText("Good evening, Alex 👋"))
        val subtitle = boundsOf(compose.onNodeWithText("Your ultimate eFootball companion"))
        val search = boundsOf(compose.onNodeWithTag("home_search"))
        val hero = boundsOf(compose.onNodeWithTag("home_hero_carousel"))
        val chips = boundsOf(compose.onNodeWithTag("home_categories"))
        val seeAlls = compose
            .onAllNodesWithContentDescription("See All")
            .fetchSemanticsNodes()
            .sortedBy { it.boundsInRoot.top }
        val featuredSeeAll = seeAlls.first().boundsInRoot
        val featuredCard = boundsOf(compose.onNodeWithTag("home_featured_card"))
        val liveSeeAll = seeAlls.last().boundsInRoot
        val liveRail = boundsOf(compose.onNodeWithTag("home_live_rail"))
        val quickHeader = boundsOf(compose.onNodeWithText("Quick Actions"))
        val homeTab = boundsOf(compose.onNodeWithTag("home_tab_home"))

        // Content gutter: 16dp horizontal everywhere.
        assertEquals("greeting.left (density=$d)", 16f * d, greeting.left, tol)
        assertEquals("subtitle.left (density=$d)", 16f * d, subtitle.left, tol)
        assertEquals("search.left (density=$d)", 16f * d, search.left, tol)

        // SectionGap 24dp between every stacked block (zero-tolerance order, +/-2dp).
        assertEquals("search.top - subtitle.bottom", 24f * d, search.top - subtitle.bottom, tol)
        assertEquals("hero.top - search.bottom", 24f * d, hero.top - search.bottom, tol)
        assertEquals("chips.top - hero.bottom", 24f * d, chips.top - hero.bottom, tol)
        assertEquals("featuredSeeAll.top - chips.bottom", 24f * d, featuredSeeAll.top - chips.bottom, tol)
        assertEquals("featuredCard.top - featuredSeeAll.bottom", 24f * d, featuredCard.top - featuredSeeAll.bottom, tol)
        assertEquals("liveSeeAll.top - featuredCard.bottom", 24f * d, liveSeeAll.top - featuredCard.bottom, tol)
        assertEquals("liveRail.top - liveSeeAll.bottom", 24f * d, liveRail.top - liveSeeAll.bottom, tol)
        assertEquals("quickHeader.top - liveRail.bottom", 24f * d, quickHeader.top - liveRail.bottom, tol)

        // Fixed bottom bar: Home tab is 80dp tall and pinned to the viewport bottom.
        assertEquals("home tab height", 80f * d, homeTab.height, tol)
        assertEquals("home tab top", (915f - 80f) * d, homeTab.top, tol)
    }

    @Test
    fun `hero dots cta and script match spec with slide one selected`() {
        compose.setContent { HomeScreen(state = HomePreviewSeed.populated()) }
        compose.waitForIdle()

        // Dot labels share the hero title: "Hero slide N: <hero title>".
        assertCdCount(1, "Hero slide 1: Summer Cup 2026")
        compose.onNodeWithContentDescription("Hero slide 1: Summer Cup 2026").assertIsSelected()
        assertCdCount(1, "Hero slide 2: Summer Cup 2026")
        compose.onNodeWithContentDescription("Hero slide 2: Summer Cup 2026").assertIsNotSelected()
        assertCdCount(1, "Hero slide 3: Summer Cup 2026")
        compose.onNodeWithContentDescription("Hero slide 3: Summer Cup 2026").assertIsNotSelected()

        // EX-1 (accepted): white-on-orange CTA renders with its full TalkBack label.
        assertCdCount(1, "Register Now for Summer Cup 2026")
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
        assertTrue(
            "All tile must lead the row (all=$all tournaments=$tournaments)",
            all.left < tournaments.left,
        )
        assertTrue(
            "Tournaments pill must precede Friendlies (tournaments=$tournaments friendlies=$friendlies)",
            tournaments.left < friendlies.left,
        )
        assertCdCount(1, "All categories")
        assertCdCount(1, "Tournaments category")
        assertCdCount(1, "Friendlies category")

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

        val d = density()
        val card1 = boundsOf(
            compose.onNodeWithContentDescription("Rangers vs United, 1 - 0, Live . 32'"),
        )
        val card2 = boundsOf(
            compose.onNodeWithContentDescription("Ninja vs Shroud, 2 - 1, Live . 68'"),
        )
        assertTrue(
            "card 1 must precede card 2 (card1=$card1 card2=$card2)",
            card1.left < card2.left,
        )
        assertTrue(
            "rail content must exceed the viewport (card1=$card1 card2=$card2)",
            card2.right > 412f * d,
        )
        assertTextCount(1, "Rangers vs United")
        assertTextCount(1, "1 - 0")
        assertTextCount(1, "Live . 32'")
        assertTextCount(1, "Ninja vs Shroud")
        assertTextCount(1, "2 - 1")

        // Third card is offscreen at rest — scroll it in (clips at the edge per spec).
        compose.onNodeWithTag("home_live_rail").performScrollToIndex(2)
        compose.onNodeWithContentDescription("TenZ vs s1mple, 0 - 0, Live . 12'").assertExists()
        assertTextCount(1, "TenZ vs s1mple")
        assertTextCount(1, "0 - 0")
        assertTextCount(1, "Live . 12'")
        // All three LIVE tags now composed: header pill + three isLive cards (EX-2 accepted).
        assertTextCount(4, "LIVE")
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
            assertTrue(
                "tab $i must sit right of tab ${i - 1} (lefts=$lefts)",
                lefts[i] > lefts[i - 1],
            )
        }

        // EX-2 (accepted): white-on-red badge renders inside the Chat tab.
        val badge = boundsOf(compose.onNodeWithText("3"))
        val chatTab = boundsOf(compose.onNodeWithTag("home_tab_chat"))
        assertTrue(
            "badge must sit inside the chat tab (badge=$badge chatTab=$chatTab)",
            badge.left >= chatTab.left && badge.right <= chatTab.right,
        )
        assertTrue(
            "badge must sit inside the chat tab (badge=$badge chatTab=$chatTab)",
            badge.top >= chatTab.top && badge.bottom <= chatTab.bottom,
        )
    }

    @Test
    fun `parity screenshot writes 412x915 png to app reports home-screenshots`() {
        compose.setContent { HomeScreen(state = HomePreviewSeed.populated()) }
        compose.waitForIdle()

        val d = density()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val expectedW = Math.round(412f * d)
        val expectedH = Math.round(915f * d)
        assertEquals("capture width at density=$d", expectedW, bitmap.width)
        assertEquals("capture height at density=$d", expectedH, bitmap.height)

        // Deliverable PNG is exactly 412x915 — scale only when density != mdpi.
        val png = if (bitmap.width == 412 && bitmap.height == 915) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, 412, 915, true)
        }

        val out = resolveScreenshotFile()
        assertTrue(
            "PNG must land at app/reports/home-screenshots/home_412dp.png (got ${out.path})",
            out.path.endsWith("app/reports/home-screenshots/home_412dp.png"),
        )
        out.parentFile?.mkdirs()
        FileOutputStream(out).use { stream ->
            assertTrue(
                "PNG compression failed",
                png.compress(Bitmap.CompressFormat.PNG, 100, stream),
            )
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
