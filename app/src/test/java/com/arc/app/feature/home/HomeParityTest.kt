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
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.DpRect
import com.arc.app.core.designsystem.ArcOrange
import com.arc.app.core.designsystem.ArcWhite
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
 * ARC-53 parity suite — HOMEPAGE-SPEC v1 / ARC-50 approved render,
 * re-baselined by ARC-62 to DEC-004v2 (ARC-59), by ARC-64 to DEC-005
 * (the orange 88x88 "All" tile is RETIRED for v1.2.4+; the chips row starts
 * with the Tournaments pill and the default filter state is NONE), and by
 * **ARC-85 to DEC-008** (owner red-box directive: the hero card is CROPPED so it
 * ends ~16dp below the lower of the "Register Now" CTA and the figure's waist —
 * the dead navy tail is gone, the art is anchored to the card's bottom edge — and the
 * vertical rhythm tightens to item 12dp / section 16dp). Structure, exact copy, vertical
 * order and every horizontal metric stay ZERO TOLERANCE; only the vertical budget moves.
 *
 * DEC-008 vertical pins (this window is `412 x 915` with Robolectric 0dp safeDrawing
 * insets, so `availableHeight = 915dp`, `s = 1.0`): hero card `265dp` — the copy bound
 * `229 (frozen script->CTA block) + 20 top + 16 bottom`, a 55dp crop of the retired 320dp
 * band — with the CTA ending exactly `16dp` above the card's bottom edge; hero -> dots row
 * `32dp` (was 36dp); section gaps `16dp` (was 24dp); and the Featured card bottom lands at
 * ~`806dp`, INSIDE the `835dp` fold viewport instead of 70dp past it, so the primary fold is
 * zero-swipe at this size.
 *
 * Renders the stateless [HomeScreen] with the ARC-49 seed at 412dp and asserts
 * the approved structure, copy and top→bottom order section by section. Text,
 * structure and order are zero-tolerance and unchanged; horizontal metrics
 * stay fixed (§3.2). Vertical geometry is no longer asserted against the
 * ARC-53 fixed heights (hero 300, featured 152, gaps 24/12, quick tile 72)
 * and the DEC-004v2 320dp hero band / 24dp section gap:
 * those are superseded by the DEC-004v2 formulas (§2/§3.1) evaluated by
 * [Dec004v2] from the *measured* available height at ±2dp. In Robolectric
 * the safeDrawing insets are 0dp, so at this 412x915 window the measured
 * available height is 915dp (s = 1.0, hero = the DEC-008 265dp copy bound); DEC §6
 * as amended by DEC-008 tabulates the on-device world (839dp available,
 * s ≈ 0.999, hero target 238.7dp / realized 265dp) and
 * [HomeResponsiveContractTest] pins that table. Featured/rail heights are
 * wrap-grown (`heightIn` + intrinsic content, §3.1), so they are asserted
 * as floors (>= scaled target - 2dp) plus no-clip, never as exact heights.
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

    /**
     * DEC-004v2 scaled metrics for the measured window (ARC-62). The root
     * bounds are the available size in Robolectric (safeDrawing insets are
     * 0dp here), never a hardcoded device dimension.
     */
    private fun scaledForMeasuredViewport(): Dec004v2.Scaled {
        val root = compose.onRoot().getUnclippedBoundsInRoot().px()
        return Dec004v2.scale(availableHeightDp = root.height, widthDp = root.width)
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
        val scaled = scaledForMeasuredViewport()

        val hero = rect("home_hero_carousel")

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

    /**
     * DEC-008 (ARC-85) — the owner red-box crop. Pre-DEC-008 the card filled its whole
     * `320dp` band while its frozen copy block (script / title / dash / tagline / prize /
     * CTA = `229dp`, proven by CI: capping the card at 229dp starved the CTA to exactly 14dp)
     * was `91dp` shorter, so a wide empty navy band was painted under the player's waist.
     * The card must now END ~16dp below the lower of the CTA bottom and the figure's
     * waist, with the art anchored to the bottom edge.
     */
    @Test
    fun `DEC-008 crops the hero card to 16dp below its copy block`() {
        renderPopulated()
        val scaled = scaledForMeasuredViewport()

        val hero = rect("home_hero_carousel")
        val cta = rect("home_hero_cta")

        // Height pin: the cropped, copy-bound card — not the retired 320dp band.
        assertNear(scaled.heroRealizedDp, hero.height, "hero card height (DEC-008)")
        assertTrue(
            "hero overshoots the DEC-008 ${Dec004v2.HERO_MAX_DP}dp cap: ${hero.height}dp",
            hero.height <= Dec004v2.HERO_MAX_DP + TOLERANCE_DP,
        )
        assertTrue(
            "hero tail not cropped: ${hero.height}dp exceeds the DEC-008 copy bound " +
                "(320 - ${Dec004v2.HERO_CROP_DP} = ${Dec004v2.HERO_COPY_BOUND_DP}dp)",
            hero.height <= Dec004v2.HERO_COPY_BOUND_DP + TOLERANCE_DP,
        )
        // The crop must actually bite: the card may no longer sit in the old 300..320 band.
        assertTrue("hero band not cropped: ${hero.height}dp", hero.height <= 300f)

        // Red box: the dead tail is gone — the card bottom sits 16 * s dp below the CTA, and the
        // CTA itself keeps its frozen 48dp (a cap below the copy bound would starve it).
        assertNear(Dec004v2.TOUCH_TARGET_MIN_DP, rect("home_hero_cta").height, "hero CTA keeps its 48dp target under the crop")
        val tail = hero.bottom - cta.bottom
        assertNear(scaled.heroTailDp, tail, "hero card ends 16dp below the CTA (DEC-008 red box)")
        assertTrue("hero must never end above its own CTA (D2): tail=$tail", tail >= 0f)

        // Everything the owner listed stays INSIDE the cropped card.
        val inside = { label: String ->
            textBoxes(label).filter { it.top >= hero.top && it.bottom <= hero.bottom }
        }
        listOf("Arc", "Summer Cup 2026", "Play . Compete . Enjoy", "Prize Pool: \$5,000", "Register Now →")
            .forEach { label ->
                assertTrue("hero \"$label\" no longer fits the cropped card", inside(label).isNotEmpty())
            }
        assertTrue(
            "pager dots must stay directly under the cropped card",
            cdBoxes("Hero slide 1: Summer Cup 2026").first().top >= hero.bottom,
        )
    }

    @Test
    fun `DEC-008 tightens the vertical rhythm with no dead space above the pinned bar`() {
        renderPopulated()
        val scaled = scaledForMeasuredViewport()
        val gap = scaled.sectionGapDp
        val itemGap = scaled.itemGapVerticalDp

        // Section gaps: 16 * s (was 24 * s). Every assert is measured between two adjacent
        // rendered nodes, so it stays honest whatever the text line boxes resolve to.
        assertNear(gap, rect("home_hero_carousel").top - rect("home_search").bottom, "padding above the hero (DEC-008)")
        assertNear(
            gap,
            rect("home_categories").top - (rect("home_hero_carousel").bottom + Dec004v2.HERO_DOTS_ROW_DP),
            "dots -> chips (DEC-008)",
        )

        // Hero -> dots is the dots row's own padding, not a section gap: tightened 4 -> 2dp.
        val dots = cdBoxes("Hero slide 1: Summer Cup 2026").first()
        assertNear(2f, dots.top - rect("home_hero_carousel").bottom, "hero -> dots gap (DEC-008)")
        assertNear(Dec004v2.HERO_DOTS_DP, dots.height, "pager dot keeps its 48x28 box")

        // Chips -> Featured header is one section gap; header -> card stays one item gap.
        val seeAllFeatured = cdBoxes("See All").first()
        assertNear(gap, seeAllFeatured.top - rect("home_categories").bottom, "chips -> Featured (DEC-008)")
        assertNear(itemGap, rect("home_featured_card").top - seeAllFeatured.bottom, "Featured header -> card")

        // Fold: after the crop the primary fold lands ABOVE the pinned bar, so the hero + dots +
        // chips + Featured header + Featured card are all visible with no big gap.
        val foldViewportBottom = rect("home_tab_home").top
        // Cross-check against the DEC-008 per-size pin (HomeResponsiveMatrixTest asserts the
        // same budget at this exact size; a drift in either direction fails here too).
        Dec004v2.pinnedFor(412f, 915f)?.let { pin ->
            assertNear(
                pin.overflowDp,
                rect("home_featured_card").bottom - foldViewportBottom,
                "DEC-008 primary fold budget at 412x915",
            )
        }
        assertTrue(
            "DEC-008 fold must fit above the pinned bar: featured bottom=" +
                rect("home_featured_card").bottom + " bar top=" + foldViewportBottom,
            rect("home_featured_card").bottom <= foldViewportBottom + TOLERANCE_DP,
        )
        // DEC-008 must not starve any primary control. Named here (the shared accessibility suite
        // reports only the measured number), because a hero band capped below its copy block
        // silently squeezes the Column's last child: CI saw a 48dp CTA rendered at 44dp.
        mapOf(
            "home_hero_cta" to "hero CTA",
            "home_search" to "search field",
            "home_featured_card" to "featured card",
            "home_action_friendlies" to "quick action friendlies",
            "home_action_tournaments" to "quick action tournaments",
            "home_action_chat" to "quick action chat",
            "home_action_me" to "quick action me",
        ).forEach { (tag, label) ->
            assertTrue(
                "$label keeps its 48dp floor after the DEC-008 rhythm change: ${rect(tag).height}dp",
                rect(tag).height >= Dec004v2.TOUCH_TARGET_MIN_DP - 0.5f,
            )
        }

        // No dead space between sections either: the Featured card -> Live Now header row is
        // exactly one (now 16 * s) gap, so the rest of the feed flows straight towards the
        // pinned bar instead of trailing blank. (Measured on the Live header's 48dp "See All"
        // box: the title text is vertically centred inside that row.)
        val liveSeeAll = cdBoxes("See All")[1]
        assertNear(
            gap,
            liveSeeAll.top - rect("home_featured_card").bottom,
            "Featured card -> Live Now row (DEC-008 rhythm)",
        )
    }

    // ── (5) category chips ──────────────────────────────────────────────────

    @Test
    fun `chip rail starts with Tournaments and carries no All tile`() {
        renderPopulated()

        // DEC-005 §1: the orange 88x88 "All" tile is retired -- tag, label and
        // content description must all be gone at every size.
        assertEquals(
            "retired All tile tag still in the tree",
            0,
            compose.onAllNodesWithTag(Dec004v2.RETIRED_ALL_TILE_TAG, useUnmergedTree = true)
                .fetchSemanticsNodes().size,
        )
        assertTrue("retired \"All categories\" node still in the tree", !cdExists(Dec004v2.RETIRED_ALL_TILE_CD))
        assertTrue("retired \"All\" chip label still in the tree", !exists(Dec004v2.RETIRED_ALL_TILE_LABEL))

        // DEC-005 §2/§3.2: the row STARTS with the Tournaments pill at the 16dp
        // gutter and the pill row height is the fixed 48dp touch floor.
        val first = cdBoxes("Tournaments category").first()
        assertNear(16f, first.left, "first chip left padding")
        assertNear(Dec004v2.CHIP_ROW_HEIGHT_DP, first.height, "first chip height (fixed 48dp)")
        compose.onAllNodesWithContentDescription("Tournaments category", useUnmergedTree = true)[0]
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))

        // DEC-005 §2 + §3: the five frozen pills in order, none selected by
        // default (filter state NONE -- equivalent to the retired All tile).
        Dec004v2.CHIP_LABELS.forEachIndexed { index, label ->
            compose.onNodeWithTag("home_categories").performScrollToIndex(index)
            compose.waitForIdle()
            compose.onAllNodesWithContentDescription("$label category", useUnmergedTree = true)[0]
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, false))
        }
    }

    // ── (6) Featured Tournaments ────────────────────────────────────────────

    @Test
    fun `featured section header and SEF card render the approved copy`() {
        renderPopulated()

        assertTrue(exists("Featured Tournaments"))
        assertTrue("See All action missing", cdExists("See All"))

        val scaled = scaledForMeasuredViewport()
        val card = rect("home_featured_card")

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
        val scaled = scaledForMeasuredViewport()

        assertTrue(exists("Quick Actions"))

        val labels = listOf(
            "home_action_friendlies" to "Friendlies",
            "home_action_tournaments" to "Tournaments",
            "home_action_chat" to "Chat",
            "home_action_me" to "Me",
        )
        labels.forEach { (tag, label) ->
            assertTrue("quick action tile $tag missing", cdExists(label))
            // DEC-004v2: max(72*s, 48) (§3.1) — was fixed 72dp @ARC-53.
            assertNear(scaled.quickTileDp, rect(tag).height, "$label tile height (DEC-004v2 scaled)")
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
        // Vertical row gap scales (12*s, §3.1); horizontal tile gap stays fixed 12dp (§3.2).
        assertNear(scaled.itemGapVerticalDp, chat.top - friendlies.bottom, "row gap (DEC-004v2 scaled)")
        assertNear(Dec004v2.HORIZONTAL_ITEM_GAP_DP, tournaments.left - friendlies.right, "tile gap (horizontal, fixed)")
        assertNear(friendlies.width, tournaments.width, "equal tile widths")
    }

    // ── (9) bottom bar ──────────────────────────────────────────────────────

    @Test
    fun `white bottom bar shows Home active with the underline and the Chat badge`() {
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

        // Section 9: the white bar is pinned to the window bottom (the feed scrolls
        // underneath it), so it is ordered last visually, not in the scroll flow.
        val bar = rect("home_tab_home")
        assertNear(915f, bar.bottom, "bottom bar pinned to the window bottom")
        assertNear(80f, bar.height, "bottom bar height")
    }

    // ── spacing tokens (±2dp) ───────────────────────────────────────────────

    @Test
    fun `section and item spacing match the frozen tokens`() {
        renderPopulated()
        val scaled = scaledForMeasuredViewport()

        // 16dp horizontal rhythm (fixed, §3.2).
        listOf("home_hero_carousel", "home_featured_card", "home_action_friendlies").forEach { tag ->
            assertNear(16f, rect(tag).left, "$tag left padding")
        }
        assertNear(16f, textBoxes("Good evening, Alex 👋").first().left, "greeting left padding")

        // Section gap is vertical: 24*s (DEC-004v2 §3.1, was fixed 24dp @ARC-53).
        val seeAllFeatured = cdBoxes("See All").first()
        assertNear(scaled.sectionGapDp, seeAllFeatured.top - rect("home_categories").bottom, "section gap before Featured (DEC-004v2 scaled)")

        // Item gap header -> card is vertical: 12*s (§3.1).
        assertNear(scaled.itemGapVerticalDp, rect("home_featured_card").top - seeAllFeatured.bottom, "item gap before featured card (DEC-004v2 scaled)")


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
        // Shared ArcTopBar / DEC-007 white surfaces.
        assertEquals("white top bar", ArcWhite.toArgb(), bitmap.getPixel(2, 2))
        // DEC-007: white bar fill, orange active icon/label/24x3 underline.
        assertEquals("white bottom bar", ArcWhite.toArgb(), bitmap.getPixel(206, 912))
        val homeTab = rect("home_tab_home")
        var orangePixels = 0
        for (y in homeTab.top.toInt().coerceAtLeast(0) until homeTab.bottom.toInt().coerceAtMost(bitmap.height)) {
            for (x in homeTab.left.toInt().coerceAtLeast(0) until homeTab.right.toInt().coerceAtMost(bitmap.width)) {
                if (bitmap.getPixel(x, y) == ArcOrange.toArgb()) orangePixels++
            }
        }
        assertTrue("expected orange active icon/label/underline, found $orangePixels orange pixels", orangePixels > 20)
        // DEC-005: the orange 88x88 All tile is gone; the first chip is the grey
        // Tournaments pill (Track fill) and nothing orange survives in the row.
        val firstChip = cdBoxes("Tournaments category").first()
        assertEquals("grey Tournaments pill", HomeColors.Track.toArgb(), pixelInside(bitmap, firstChip))
        var orangeInChipRow = 0
        for (y in rect("home_categories").top.toInt().coerceAtLeast(0) until
            rect("home_categories").bottom.toInt().coerceAtMost(bitmap.height)) {
            for (x in rect("home_categories").left.toInt().coerceAtLeast(0) until
                rect("home_categories").right.toInt().coerceAtMost(bitmap.width)) {
                if (bitmap.getPixel(x, y) == HomeColors.Orange.toArgb()) orangeInChipRow++
            }
        }
        assertEquals("retired orange All tile must not be painted (DEC-005)", 0, orangeInChipRow)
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

        // EX-2: owner-approved white-on-red Chat badge in the pinned bar. The badge is
        // always on screen, so the red fill is sampled straight off the captured frame.
        val chatTab = rect("home_tab_chat")
        var redPixels = 0
        for (y in chatTab.top.toInt().coerceAtLeast(0) until chatTab.bottom.toInt().coerceAtMost(bitmap.height)) {
            for (x in chatTab.left.toInt().coerceAtLeast(0) until chatTab.right.toInt().coerceAtMost(bitmap.width)) {
                if (bitmap.getPixel(x, y) == HomeColors.Red.toArgb()) redPixels++
            }
        }
        assertTrue(
            "expected the red Chat badge fill (EX-2) inside the bar, found $redPixels red pixels",
            redPixels > 20,
        )
    }

    /**
     * A flat-fill sample point inside a tagged box: horizontally centred and 4dp
     * down, which is clear of the 16-20dp rounded corners.
     */
    private fun pixelInside(bitmap: android.graphics.Bitmap, tag: String): Int =
        pixelInside(bitmap, rect(tag))

    /** Flat-fill sample inside an explicit box (centred, clear of rounded corners). */
    private fun pixelInside(bitmap: android.graphics.Bitmap, bounds: Rect): Int =
        bitmap.getPixel(bounds.center.x.toInt(), (bounds.top + 4f).toInt())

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
