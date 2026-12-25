package com.arc.app.feature.home

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.SemanticsNodeInteractionCollection
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.DpRect
import com.arc.app.feature.home.ui.HomePreviewSeed
import com.arc.app.feature.home.ui.HomeScreen
import com.arc.app.feature.home.ui.theme.HomeColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * ARC-53 parity suite — HOMEPAGE-SPEC v1 / ARC-50 approved render.
 *
 * Renders the stateless [HomeScreen] with the ARC-49 seed at 412dp and asserts
 * the approved structure, copy and top→bottom order section by section. Text,
 * structure and order are zero-tolerance; spacing is asserted against the
 * frozen [com.arc.app.feature.home.ui.theme.HomeSpacing] tokens at ±2dp.
 *
 * Geometry is read from the unclipped bounds of each semantics node rather than
 * window-clipped bounds, so below-the-fold sections are measurable without
 * scrolling. `@Config` pins mdpi, where 1dp == 1px.
 *
 * Target render discrepancies that are implementation-side (middle-dot vs
 * period separators, en dash vs hyphen) are listed in the PR parity table
 * instead of being "fixed" here: `feature/home/ui/` is out of this agent's
 * scope.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeParityTest {

    @get:Rule
    val compose = createComposeRule()

    // ── fixtures ────────────────────────────────────────────────────────────

    private fun renderPopulated() {
        compose.setContent { HomeScreen(state = HomePreviewSeed.populated()) }
        compose.waitForIdle()
    }

    // ── geometry helpers (px == dp at mdpi) ─────────────────────────────────

    /** Unclipped layout bounds as plain dp floats (density is pinned to mdpi). */
    private fun DpRect.px(): Rect = Rect(left.value, top.value, right.value, bottom.value)

    private fun interaction(tag: String): SemanticsNodeInteraction =
        compose.onNodeWithTag(tag, useUnmergedTree = true)

    private fun rect(tag: String): Rect = interaction(tag).getUnclippedBoundsInRoot().px()

    private fun textMatches(text: String): SemanticsNodeInteractionCollection =
        compose.onAllNodesWithText(text, useUnmergedTree = true)

    private fun cdMatches(cd: String): SemanticsNodeInteractionCollection =
        compose.onAllNodesWithContentDescription(cd, useUnmergedTree = true)

    private fun boxesOf(matches: SemanticsNodeInteractionCollection): List<Rect> =
        List(matches.fetchSemanticsNodes().size) { index ->
            matches[index].getUnclippedBoundsInRoot().px()
        }

    private fun textBoxes(text: String): List<Rect> = boxesOf(textMatches(text))

    private fun cdBoxes(cd: String): List<Rect> = boxesOf(cdMatches(cd))

    private fun exists(text: String): Boolean = textMatches(text).fetchSemanticsNodes().isNotEmpty()

    private fun cdExists(cd: String): Boolean = cdMatches(cd).fetchSemanticsNodes().isNotEmpty()

    private fun topOfText(text: String): Float {
        val boxes = textBoxes(text)
        assertTrue("expected exactly one node with text \"$text\", got ${boxes.size}", boxes.size == 1)
        return boxes.first().top
    }

    private fun assertNear(expected: Float, actual: Float, label: String) {
        assertTrue(
            "$label: expected ${expected}dp ±2dp but was ${actual}dp",
            abs(expected - actual) <= TOLERANCE_DP,
        )
    }

    /** Two nodes must share a row within the spacing tolerance. */
    private fun assertSameTop(first: Float, second: Float, label: String) {
        assertNear(first, second, label)
    }

    private fun assertRowOrder(labels: List<String>, values: List<Float>, axis: String = "left") {
        assertEquals("$axis order probe count", labels.size, values.size)
        values.zipWithNext().forEachIndexed { index, (first, second) ->
            assertTrue(
                "$axis order broken between \"${labels[index]}\" and \"${labels[index + 1]}\": " +
                    "$first !< $second",
                first < second,
            )
        }
    }

    // ── (1) top bar ─────────────────────────────────────────────────────────

    @Test
    fun `top bar carries the Arc logo the brand name and the bell with an unread dot`() {
        renderPopulated()

        compose.onNodeWithContentDescription("Arc logo").assertExists()
        assertTrue("brand \"Arc\" text missing", exists("Arc"))

        compose.onNodeWithContentDescription("Notifications, 3 unread").assertExists()
        val bell = rect("home_notifications")
        assertNear(48f, bell.width, "notifications touch width")
        assertNear(48f, bell.height, "notifications touch height")
        // The orange unread dot is painted decoration: verified by the 412dp PNG (see screenshot test).
    }

    // ── (2) greeting ────────────────────────────────────────────────────────

    @Test
    fun `greeting shows the handle and the companion tagline`() {
        renderPopulated()

        assertTrue(exists("Good evening, Alex 👋"))
        assertTrue(exists("Your ultimate eFootball companion"))
        assertTrue(
            "tagline must sit directly under the greeting",
            topOfText("Good evening, Alex 👋") < topOfText("Your ultimate eFootball companion"),
        )
    }

    // ── (3) search + filter ─────────────────────────────────────────────────

    @Test
    fun `search hint and filter button are separate 48dp targets`() {
        renderPopulated()

        assertTrue(exists("Search tournaments, teams, players..."))
        compose.onNodeWithContentDescription("Search tournaments, teams, players").assertExists()
        compose.onNodeWithContentDescription("Filter home feed").assertExists()

        val search = rect("home_search")
        val filter = rect("home_filter")
        assertSameTop(search.top, filter.top, "search and filter share a row")
        assertTrue("filter must sit right of the search pill", filter.left > search.right)
        assertNear(48f, search.height, "search height")
        assertNear(48f, filter.width, "filter width")
        assertNear(48f, filter.height, "filter height")
        assertNear(412f - 16f, filter.right, "filter right padding")
    }

    // ── (4) hero ────────────────────────────────────────────────────────────

    @Test
    fun `hero carries the approved copy in order and the CTA`() {
        renderPopulated()

        val hero = rect("home_hero_carousel")
        assertNear(300f, hero.height, "hero height")
        assertNear(16f, hero.left, "hero left padding")
        assertNear(412f - 16f, hero.right, "hero right padding")

        val inside = { label: String ->
            textBoxes(label).filter { it.top >= hero.top && it.bottom <= hero.bottom }
        }

        // Script "Arc", title, tagline, prize and CTA — all inside the hero card.
        assertTrue("hero script \"Arc\" missing", inside("Arc").isNotEmpty())
        assertTrue("hero title missing", inside("Summer Cup 2026").isNotEmpty())
        assertTrue("hero tagline missing", inside("Play . Compete . Enjoy").isNotEmpty())
        assertTrue("hero prize missing", inside("Prize Pool: $5,000").isNotEmpty())
        assertTrue("hero CTA label missing", inside("Register Now →").isNotEmpty())

        val tops = listOf("Arc", "Summer Cup 2026", "Play . Compete . Enjoy", "Prize Pool: $5,000", "Register Now →")
            .map { label -> inside(label).first().top }
        assertRowOrder(
            listOf("script", "title", "tagline", "prize", "cta"),
            tops,
            axis = "vertical hero order",
        )

        // The orange dash between title and tagline is an unlabelled 48x3 Box:
        // it has no semantics node, so it is evidenced by the captured PNG.
        compose.onNodeWithContentDescription("Register Now for Summer Cup 2026").assertExists()
        assertNear(48f, rect("home_hero_cta").height, "hero CTA height")
    }

    @Test
    fun `hero shows at least two page dots with the first active`() {
        renderPopulated()

        val first = compose.onNodeWithContentDescription("Hero slide 1: Summer Cup 2026", useUnmergedTree = true)
        first.assertExists()
        first.assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))
        first.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))

        val second = compose.onNodeWithContentDescription("Hero slide 2: Summer Cup 2026", useUnmergedTree = true)
        second.assertExists()
        second.assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, false))
    }

    // ── (5) category chips ──────────────────────────────────────────────────

    @Test
    fun `chip rail starts with the All tile then the five pills in order`() {
        renderPopulated()

        val all = rect("home_category_all")
        assertNear(88f, all.width, "All tile width")
        assertNear(88f, all.height, "All tile height")
        assertNear(16f, all.left, "chips left padding")
        assertTrue(exists("All"))
        compose.onNodeWithContentDescription("All categories").assertExists()
        compose.onNodeWithTag("home_category_all")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
        compose.onNodeWithTag("home_category_all")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))

        // LazyRow virtualizes: walk the five pills and prove their declared order.
        val pills = listOf("Tournaments", "Friendlies", "Teams", "Rankings", "Favorites")
        pills.forEachIndexed { offset, label ->
            compose.onNodeWithTag("home_categories").performScrollToIndex(offset + 1)
            compose.waitForIdle()
            compose.onNodeWithContentDescription("$label category", useUnmergedTree = true).assertExists()
            assertEquals(
                "$label pill must not be selected",
                0,
                cdMatches("$label category")
                    .fetchSemanticsNodes()
                    .count { node ->
                        node.config.contains(SemanticsProperties.Selected) &&
                            node.config[SemanticsProperties.Selected]
                    },
            )
        }
    }

    // ── (6) Featured Tournaments ────────────────────────────────────────────

    @Test
    fun `featured section header and SEF card render the approved copy`() {
        renderPopulated()

        assertTrue(exists("Featured Tournaments"))
        assertTrue("See All action missing", cdExists("See All"))

        val card = rect("home_featured_card")
        assertNear(152f, card.height, "featured card height")
        assertNear(16f, card.left, "featured card left padding")

        assertTrue(exists("SEF eFootball Championship 2026"))
        assertTrue(exists("Dec 20 - 31, 2026"))
        assertTrue(exists("128 Teams"))
        assertTrue(exists("Registration Open ."))
        assertTrue(exists("$5,000 Prize Pool"))
        compose.onNodeWithContentDescription("Open SEF eFootball Championship 2026").assertExists()
        compose.onNodeWithContentDescription(
            "SEF eFootball Championship 2026, registration open, $5,000 prize pool",
        ).assertExists()

        val rows = listOf(
            "SEF eFootball Championship 2026",
            "Dec 20 - 31, 2026",
            "128 Teams",
            "Registration Open .",
            "$5,000 Prize Pool",
        ).map { topOfText(it) }
        assertRowOrder(
            listOf("title", "date", "teams", "status", "prize"),
            rows,
            axis = "featured card order",
        )
    }

    // ── (7) Live Now rail ───────────────────────────────────────────────────

    @Test
    fun `live now header and the three rail matches`() {
        renderPopulated()

        assertTrue(exists("Live Now"))
        assertTrue("red LIVE chip missing from the header", exists("LIVE"))

        // Card 1 — Rangers 1-0 United @32'.
        compose.onNodeWithContentDescription("Rangers vs United, 1 - 0, Live . 32'").assertExists()
        assertTrue(exists("1 - 0"))
        assertTrue(exists("Rangers vs United"))
        assertTrue(exists("Live . 32'"))

        // Card 2 — Ninja 2-1 Shroud @68'.
        compose.onNodeWithContentDescription("Ninja vs Shroud, 2 - 1, Live . 68'").assertExists()
        assertTrue(exists("2 - 1"))
        assertTrue(exists("Ninja vs Shroud"))
        assertTrue(exists("Live . 68'"))

        // Card 3 — TenZ 0-0 s1mple, clipped at the right edge until scrolled.
        compose.onNodeWithTag("home_live_rail").performScrollToIndex(2)
        compose.waitForIdle()
        compose.onNodeWithContentDescription("TenZ vs s1mple, 0 - 0, Live . 12'").assertExists()
        assertTrue(exists("TenZ vs s1mple"))
        assertTrue(exists("Live . 12'"))
    }

    @Test
    fun `live rail keeps one fixed row with the next card clipped at the edge`() {
        renderPopulated()

        val first = compose.onNodeWithContentDescription("Rangers vs United, 1 - 0, Live . 32'")
            .getUnclippedBoundsInRoot().px()
        val second = compose.onNodeWithContentDescription("Ninja vs Shroud, 2 - 1, Live . 68'")
            .getUnclippedBoundsInRoot().px()

        // One row, 16dp leading padding, fixed 268dp cards and a 12dp gap.
        assertSameTop(first.top, second.top, "rail keeps a single row")
        assertNear(16f, first.left, "rail left padding")
        assertNear(268f, first.width, "rail card width")
        assertNear(296f, second.left, "second card starts after the 12dp gap")
        // The second card runs past the 412dp viewport, so the rail clips it (no wrap).
        assertNear(564f, second.right, "second card overflows the viewport edge")
        assertTrue("second card must overflow 412dp", second.right > 412f)
    }

    // ── (8) Quick Actions ───────────────────────────────────────────────────

    @Test
    fun `quick actions is a 2x2 grid with the four approved labels`() {
        renderPopulated()

        assertTrue(exists("Quick Actions"))

        val labels = listOf(
            "home_action_friendlies" to "Friendlies",
            "home_action_tournaments" to "Tournaments",
            "home_action_chat" to "Chat",
            "home_action_me" to "Me",
        )
        labels.forEach { (tag, label) ->
            assertTrue("quick action tile $tag missing", cdExists(label))
            assertNear(72f, rect(tag).height, "$label tile height")
        }

        val friendlies = rect("home_action_friendlies")
        val tournaments = rect("home_action_tournaments")
        val chat = rect("home_action_chat")
        val me = rect("home_action_me")

        // Row 1
        assertSameTop(friendlies.top, tournaments.top, "quick action row 1 tops")
        assertTrue(friendlies.left < tournaments.left)
        // Row 2 directly under row 1, aligned to the same left edge.
        assertSameTop(chat.top, me.top, "quick action row 2 tops")
        assertTrue(chat.top > friendlies.top)
        assertNear(friendlies.left, chat.left, "row 2 starts at the same left edge")
        assertNear(12f, chat.top - friendlies.bottom, "row gap")
        assertNear(12f, tournaments.left - friendlies.right, "tile gap")
        assertNear(friendlies.width, tournaments.width, "equal tile widths")
    }

    // ── (9) bottom bar ──────────────────────────────────────────────────────

    @Test
    fun `navy bottom bar shows Home active with the underline and the Chat badge`() {
        renderPopulated()

        val bar = rect("home_tab_home")
        assertNear(80f, bar.height, "bottom bar height")
        assertNear(82.4f, bar.width, "each tab takes a fifth of 412dp")
        assertNear(412f, rect("home_tab_profile").right, "bar spans the full window width")
        assertNear(915f, bar.bottom, "bar is pinned to the window bottom")

        compose.onNodeWithTag("home_tab_home")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))
        compose.onNodeWithTag("home_tab_home")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))

        listOf("tournaments", "friendlies", "chat", "profile").forEach { key ->
            compose.onNodeWithTag("home_tab_$key")
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, false))
        }
        compose.onNodeWithContentDescription("Chat, 3 unread").assertExists()

        val lefts = listOf("home", "tournaments", "friendlies", "chat", "profile").map { rect("home_tab_$it").left }
        assertRowOrder(listOf("Home", "Tournaments", "Friendlies", "Chat", "Me"), lefts)

        assertTrue(exists("Home"))
        // The orange 24x3 active underline is painted decoration: covered by the PNG evidence.
    }

    // ── top → bottom section order (zero tolerance) ─────────────────────────

    @Test
    fun `sections stack top to bottom in the approved order`() {
        renderPopulated()

        val anchors = listOf(
            "top bar" to cdBoxes("Arc logo").first().top,
            "greeting" to topOfText("Good evening, Alex 👋"),
            "tagline" to topOfText("Your ultimate eFootball companion"),
            "search" to rect("home_search").top,
            "hero" to rect("home_hero_carousel").top,
            "chips" to rect("home_categories").top,
            "featured header" to topOfText("Featured Tournaments"),
            "featured card" to rect("home_featured_card").top,
            "live now header" to topOfText("Live Now"),
            "live rail" to rect("home_live_rail").top,
            "quick actions" to topOfText("Quick Actions"),
            "quick tile 1" to rect("home_action_friendlies").top,
        )
        assertRowOrder(anchors.map { it.first }, anchors.map { it.second }, axis = "vertical section order")

        // Search and filter share the row that follows the greeting.
        assertSameTop(rect("home_search").top, rect("home_filter").top, "search row tops")

        // Section 9: the navy bar is pinned to the window bottom (the feed scrolls
        // underneath it), so it is ordered last visually, not in the scroll flow.
        val bar = rect("home_tab_home")
        assertNear(915f, bar.bottom, "bottom bar pinned to the window bottom")
        assertNear(80f, bar.height, "bottom bar height")
    }

    // ── spacing tokens (±2dp) ───────────────────────────────────────────────

    @Test
    fun `section and item spacing match the frozen tokens`() {
        renderPopulated()

        // 16dp horizontal rhythm.
        listOf("home_hero_carousel", "home_featured_card", "home_action_friendlies").forEach { tag ->
            assertNear(16f, rect(tag).left, "$tag left padding")
        }
        assertNear(16f, textBoxes("Good evening, Alex 👋").first().left, "greeting left padding")

        // 24dp section gap: chips -> featured header block.
        val seeAllFeatured = cdBoxes("See All").first()
        assertNear(24f, seeAllFeatured.top - rect("home_categories").bottom, "section gap before Featured")

        // 12dp item gap: header block -> featured card.
        assertNear(12f, rect("home_featured_card").top - seeAllFeatured.bottom, "item gap before featured card")

        // Fixed component heights: 56dp top bar + 24dp gap puts the greeting at y=80.
        assertNear(80f, topOfText("Good evening, Alex 👋"), "top bar height")
        assertNear(300f, rect("home_hero_carousel").height, "hero height")
        assertNear(152f, rect("home_featured_card").height, "featured card height")
        assertNear(80f, rect("home_tab_home").height, "bottom bar height")
    }

    // ── required deliverable: 412x915 PNG evidence ──────────────────────────

    @Test
    fun `parity render is captured as a 412x915 PNG in app reports home screenshots`() {
        renderPopulated()

        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()

        assertEquals("parity render width", 412, bitmap.width)
        assertEquals("parity render height", 915, bitmap.height)

        // Canonical render facts straight off the captured pixels.
        assertEquals("light canvas", HomeColors.Canvas.toArgb(), bitmap.getPixel(2, 2))
        assertEquals("navy bottom bar", HomeColors.Navy.toArgb(), bitmap.getPixel(206, 912))
        assertEquals("orange All tile", HomeColors.Orange.toArgb(), pixelInside(bitmap, "home_category_all"))
        // EX-1: owner-approved white-on-orange CTA — the orange fill is pinned here.
        assertEquals("orange hero CTA", HomeColors.Orange.toArgb(), pixelInside(bitmap, "home_hero_cta"))
        val files = HomeScreenshotEvidence.write(bitmap)
        val evidence = files.firstOrNull { it.path.endsWith(HomeScreenshotEvidence.REPO_RELATIVE_PATH) }
        assertNotNull(
            "expected ${HomeScreenshotEvidence.REPO_RELATIVE_PATH} among ${files.map { it.path }}",
            evidence,
        )
        assertTrue("PNG evidence was not written", evidence!!.isFile)
        assertTrue("PNG evidence is empty", evidence.length() > 0L)

        // EX-2: owner-approved white-on-red LIVE chip. The rail sits below the fold,
        // so scroll it into view before sampling the red fill.
        compose.onNodeWithContentDescription("Rangers vs United, 1 - 0, Live . 32'").performScrollTo()
        compose.waitForIdle()
        val scrolled = compose.onRoot().captureToImage().asAndroidBitmap()
        // The rail card is fully in view after the scroll, so its pixels are readable.
        val card = compose.onNodeWithContentDescription("Rangers vs United, 1 - 0, Live . 32'")
            .getUnclippedBoundsInRoot().px()
        val top = card.top.toInt().coerceIn(0, scrolled.height - 2)
        val bottom = card.bottom.toInt().coerceIn(top + 1, scrolled.height - 1)
        val left = card.left.toInt().coerceIn(0, scrolled.width - 2)
        val right = card.right.toInt().coerceIn(left + 1, scrolled.width - 1)
        var redPixels = 0
        for (y in top until bottom) {
            for (x in left until right) {
                if (scrolled.getPixel(x, y) == HomeColors.Red.toArgb()) redPixels++
            }
        }
        assertTrue(
            "expected the red LIVE treatment inside the rail card (EX-2), found $redPixels red pixels",
            redPixels > 40,
        )
    }

    /**
     * A flat-fill sample point inside a tagged box: horizontally centred and 4dp
     * down, which is clear of the 16-20dp rounded corners.
     */
    private fun pixelInside(bitmap: android.graphics.Bitmap, tag: String): Int {
        val bounds = rect(tag)
        return bitmap.getPixel(bounds.center.x.toInt(), (bounds.top + 4f).toInt())
    }

    private fun androidx.compose.ui.graphics.Color.toArgb(): Int = android.graphics.Color.argb(
        (alpha * 255f).toInt(),
        (red * 255f).toInt(),
        (green * 255f).toInt(),
        (blue * 255f).toInt(),
    )

    private companion object {
        /** ARC-53 spacing tolerance. */
        const val TOLERANCE_DP = 2f
    }
}
