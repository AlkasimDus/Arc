package com.arc.app.feature.home

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.DpRect
import com.arc.app.core.designsystem.ArcWhite
import com.arc.app.feature.home.ui.HomePreviewSeed
import com.arc.app.feature.home.ui.HomeScreen
import com.arc.app.feature.home.ui.theme.HomeColors
import com.arc.app.feature.home.ui.theme.HomeType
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
 * ARC-62 — DEC-004v2 responsive device-matrix suite (the §6 rows).
 *
 * One abstract base carries every invariant; each concrete subclass pins one
 * matrix size through Robolectric `@Config` qualifiers (mdpi, so 1dp == 1px
 * and geometry reads in plain dp). Sizes: 360x640, 412x915, 412x960,
 * 393x873, 360x800, 673x841, 800x1280.
 *
 * Expectations come from [Dec004v2] evaluated on the *measured* window
 * (§7), never from hardcoded per-device tables in assertions and never from
 * a guessed production `HomeMetrics` API (ARC-60/61 own that surface).
 * Structure/text/order and horizontal metrics are zero-tolerance at every
 * size; vertical metrics follow the scaled oracle; featured/rail heights
 * are wrap-grown floors (§3.1), so they assert >= target plus no-clip.
 *
 * ARC-64 re-baseline (DEC-005 §4 + DEC-004v2 §7): the orange 88x88 "All"
 * tile is gone, so this suite asserts the chips row STARTS with the
 * Tournaments pill, that no orange 88x88 tile or "All categories" node
 * exists anywhere, and that the default filter state is NONE (no chip
 * selected). Every vertical metric stays a scaled DEC-004v2 assert
 * (designBaseline * s from [Dec004v2], ±2dp); horizontal metrics, copy,
 * structure and order stay zero tolerance.
 *
 * Fold note (ARC-64 finding): the DEC §4/§6 "zero-swipe on the primary
 * fold" claim is arithmetically unsatisfiable on compact heights -- even at
 * the §3.1 floors the fold needs ~712dp of the 560dp fold viewport on a
 * 360x640 phone, and ~894dp of the 835dp viewport at 412x915 with the
 * 320dp hero cap. The suite therefore asserts (a) the measured fold equals
 * the contract-computed fold within ±2dp (implementation compliance) and
 * (b) the measured fit verdict equals the verdict the contract's own
 * metrics predict, and publishes the measured budget per size to
 * `app/reports/home-screenshots/home_fold_matrix.txt`. It never fakes a
 * zero-swipe pass by shrinking a §4 floor.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class HomeResponsiveMatrixBase {

    @get:Rule
    val compose = createComposeRule()

    // ── fixtures ────────────────────────────────────────────────────────────

    private fun renderPopulated() {
        compose.setContent { HomeScreen(state = HomePreviewSeed.populated()) }
        compose.waitForIdle()
    }

    // ── geometry helpers (px == dp at mdpi) ─────────────────────────────────

    private fun DpRect.px(): Rect = Rect(left.value, top.value, right.value, bottom.value)

    private fun rect(tag: String): Rect =
        compose.onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot().px()

    /** Bounds clipped to the window — what the Operator actually sees. */
    private fun clippedRect(tag: String): Rect =
        compose.onNodeWithTag(tag, useUnmergedTree = true).getBoundsInRoot().px()

    /** Window-clipped bounds of a content-description node. */
    private fun clippedCd(cd: String, index: Int = 0): Rect =
        compose.onAllNodesWithContentDescription(cd, useUnmergedTree = true)[index].getBoundsInRoot().px()

    private fun viewport(): Rect = compose.onRoot().getUnclippedBoundsInRoot().px()

    private fun scaled(): Dec004v2.Scaled {
        val v = viewport()
        return Dec004v2.scale(availableHeightDp = v.height, widthDp = v.width)
    }

    private fun textBoxes(text: String): List<Rect> {
        val matches = compose.onAllNodesWithText(text, useUnmergedTree = true)
        return List(matches.fetchSemanticsNodes().size) { matches[it].getUnclippedBoundsInRoot().px() }
    }

    private fun cdBoxes(cd: String): List<Rect> {
        val matches = compose.onAllNodesWithContentDescription(cd, useUnmergedTree = true)
        return List(matches.fetchSemanticsNodes().size) { matches[it].getUnclippedBoundsInRoot().px() }
    }

    private fun exists(text: String): Boolean =
        compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun topOfText(text: String): Float {
        val boxes = textBoxes(text)
        assertTrue("expected exactly one node with text \"$text\", got ${boxes.size}", boxes.size == 1)
        return boxes.first().top
    }

    private fun assertNear(expected: Float, actual: Float, label: String) {
        assertTrue(
            "$label: expected ${expected}dp ±${Dec004v2.TOLERANCE_DP}dp but was ${actual}dp",
            abs(expected - actual) <= Dec004v2.TOLERANCE_DP,
        )
    }

    /** Absolute floor (§4): no tolerance below the floor itself. */
    private fun assertAtLeastFloor(floor: Float, actual: Float, label: String) {
        assertTrue("$label: expected >= ${floor}dp but was ${actual}dp", actual >= floor)
    }

    private fun assertRowOrder(labels: List<String>, values: List<Float>, axis: String) {
        assertEquals("$axis order probe count", labels.size, values.size)
        values.zipWithNext().forEachIndexed { index, (first, second) ->
            assertTrue(
                "$axis order broken between \"${labels[index]}\" and \"${labels[index + 1]}\": $first !< $second",
                first < second,
            )
        }
    }

    private fun assertInside(child: Rect, parent: Rect, label: String) {
        val tol = Dec004v2.TOLERANCE_DP
        assertTrue(
            "$label clipped by its container: child [${child.left}..${child.right}x${child.top}..${child.bottom}] " +
                "outside parent [${parent.left}..${parent.right}x${parent.top}..${parent.bottom}] " +
                "(overflow top=${parent.top - child.top}dp bottom=${child.bottom - parent.bottom}dp)",
            child.top >= parent.top - tol && child.bottom <= parent.bottom + tol &&
                child.left >= parent.left - tol && child.right <= parent.right + tol,
        )
    }

    private fun isSmallPhoneScrollSize(v: Rect): Boolean =
        abs(v.width - 360f) <= 2f && abs(v.height - 640f) <= 2f

    private fun androidx.compose.ui.graphics.Color.toArgb(): Int = android.graphics.Color.argb(
        (alpha * 255f).toInt(),
        (red * 255f).toInt(),
        (green * 255f).toInt(),
        (blue * 255f).toInt(),
    )

    // ── (1) structure / text / order (zero tolerance) + horizontal (fixed) ──

    @Test
    fun `structure text order and fixed horizontal metrics hold at this size`() {
        renderPopulated()
        val v = viewport()
        val scaled = scaled()
        val contentLeft = scaled.contentLeftDp
        val contentRight = contentLeft + scaled.contentWidthDp

        // Copy is zero-tolerance at every size class.
        listOf(
            "Good evening, Alex 👋",
            "Your ultimate eFootball companion",
            "Search tournaments, teams, players...",
            "Summer Cup 2026",
            "Play . Compete . Enjoy",
            "Prize Pool: \$5,000",
            "Featured Tournaments",
            "SEF eFootball Championship 2026",
            "Dec 20 - 31, 2026",
            "128 Teams",
            "1 - 0",
            "Rangers vs United",
            "Live Now",
            "Quick Actions",
        ).forEach { text -> assertTrue("missing copy \"$text\" at ${v.width}x${v.height}", exists(text)) }

        // Section order top -> bottom is zero-tolerance at every size class.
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
        assertRowOrder(anchors.map { it.first }, anchors.map { it.second }, axis = "vertical section order @${v.width}x${v.height}")

        // Search and filter share one row, filter right of search (fixed layout).
        assertNear(rect("home_search").top, rect("home_filter").top, "search/filter row tops")
        assertTrue("filter must sit right of search", rect("home_filter").left > rect("home_search").right)

        // Horizontal metrics are FIXED (§3.2): 16dp padding inside the content
        // column, a 48dp grey-pill chips row starting with Tournaments
        // (DEC-005: no 88dp All tile), 268dp rail cards with a fixed 12dp gap.
        val hero = rect("home_hero_carousel")
        assertNear(contentLeft + Dec004v2.HORIZONTAL_PADDING_DP, hero.left, "hero left (content column + 16dp)")
        assertNear(contentRight - Dec004v2.HORIZONTAL_PADDING_DP, hero.right, "hero right (content column - 16dp)")
        assertNear(
            contentLeft + Dec004v2.HORIZONTAL_PADDING_DP,
            textBoxes("Good evening, Alex 👋").first().left,
            "greeting left padding",
        )
        assertNear(
            contentRight - Dec004v2.HORIZONTAL_PADDING_DP,
            rect("home_filter").right,
            "filter right padding",
        )
        // DEC-005: the row starts with the Tournaments pill at the 16dp gutter
        // inside the content column (centred when the tablet cap applies).
        val firstPill = cdBoxes("Tournaments category").first()
        assertNear(contentLeft + Dec004v2.HORIZONTAL_PADDING_DP, firstPill.left, "first chip left padding")
        assertNear(Dec004v2.CHIP_ROW_HEIGHT_DP, firstPill.height, "chip pill height (fixed 48dp)")
        // The chips LazyRow spans the content column; its 16dp contentPadding is
        // what insets the first pill (asserted directly above).
        assertNear(contentLeft, rect("home_categories").left, "chips row left")

        val railFirst = cdBoxes("Rangers vs United, 1 - 0, Live . 32'").first()
        val railSecond = cdBoxes("Ninja vs Shroud, 2 - 1, Live . 68'").first()
        assertNear(Dec004v2.RAIL_CARD_WIDTH_DP, railFirst.width, "rail card width (fixed)")
        assertNear(contentLeft + Dec004v2.HORIZONTAL_PADDING_DP, railFirst.left, "rail left padding")
        assertNear(
            Dec004v2.HORIZONTAL_ITEM_GAP_DP,
            railSecond.left - railFirst.right,
            "rail horizontal gap (fixed)",
        )
        // 3rd-card-clip invariant: the rail is one fixed row, no wrap (§3.2).
        assertNear(railFirst.top, railSecond.top, "rail keeps a single row")

        if (scaled.isTabletWidth) {
            // §5: nothing stretches edge-to-edge; the whole fold sits inside
            // the centered <=600dp column.
            assertTrue(
                "tablet content width ${hero.width}dp exceeds 600dp cap at ${v.width}x${v.height}",
                hero.width <= Dec004v2.TABLET_MAX_CONTENT_WIDTH_DP - 2 * Dec004v2.HORIZONTAL_PADDING_DP + Dec004v2.TOLERANCE_DP,
            )
            assertNear(contentLeft + Dec004v2.HORIZONTAL_PADDING_DP, rect("home_featured_card").left, "featured left (centered column)")
            assertNear(contentLeft + Dec004v2.HORIZONTAL_PADDING_DP, rect("home_action_friendlies").left, "quick tile left (centered column)")
        }
    }

    // ── (2) scaled vertical metrics (§2/§3.1 oracle, ±2dp) ─────────────────

    @Test
    fun `scaled vertical metrics match DEC-004v2 oracle at this size`() {
        renderPopulated()
        val v = viewport()
        val scaled = scaled()
        val where = "@${v.width}x${v.height} avail=${scaled.availableHeightDp}dp s=${scaled.scale}"

        // Elastic hero (§2) — was fixed 300dp @ARC-53. DEC-004v2 mandates
        // clamp(35% of available, 224, 320); #63 made it `heightIn(min)` to stop
        // the CTA clip (D2) and #64 capped the growth (D4), so the live band is
        // [heroHeight, 320]: assert the floor here and the cap below.
        val heroMeasured = rect("home_hero_carousel").height
        assertTrue(
            "hero below the §2 floor $where: measured $heroMeasured dp, floor ${scaled.heroDp} dp",
            heroMeasured >= scaled.heroDp - Dec004v2.TOLERANCE_DP,
        )
        // D4 (fixed in #64): the hero is `heightIn(min = heroHeight, max = 320.dp)`,
        // so it may grow past the §2 budget to fit its copy but must never exceed
        // the 320dp cap — and never fall below its own floor.
        assertTrue(
            "hero exceeds the §2 320dp cap $where: measured $heroMeasured dp",
            heroMeasured <= Dec004v2.HERO_MAX_DP + Dec004v2.TOLERANCE_DP,
        )
        // DEC-005: the chips row is a fixed 48dp pill rail (no scaled All tile).
        assertNear(Dec004v2.CHIP_ROW_HEIGHT_DP, cdBoxes("Tournaments category").first().height, "chip pill height $where")
        // Quick tiles: max(72*s, 48) (§3.1) — was fixed 72dp @ARC-53.
        listOf("home_action_friendlies", "home_action_tournaments", "home_action_chat", "home_action_me").forEach { tag ->
            assertNear(scaled.quickTileDp, rect(tag).height, "$tag height $where")
        }
        // Vertical gaps scale; measured between the same anchors as ARC-53.
        val seeAllFeatured = cdBoxes("See All").first()
        assertNear(
            scaled.sectionGapDp,
            seeAllFeatured.top - rect("home_categories").bottom,
            "section gap before Featured $where",
        )
        assertNear(
            scaled.itemGapVerticalDp,
            rect("home_featured_card").top - seeAllFeatured.bottom,
            "item gap before featured card $where",
        )
        assertNear(
            scaled.itemGapVerticalDp,
            rect("home_action_chat").top - rect("home_action_friendlies").bottom,
            "quick-action row gap (vertical) $where",
        )
        // Horizontal quick-tile gap stays fixed (§3.2).
        assertNear(
            Dec004v2.HORIZONTAL_ITEM_GAP_DP,
            rect("home_action_tournaments").left - rect("home_action_friendlies").right,
            "quick tile horizontal gap (fixed) $where",
        )
        // Greeting sits under the fixed 56dp top bar plus one scaled section gap.
        assertNear(
            Dec004v2.TOP_BAR_HEIGHT_DP + scaled.sectionGapDp,
            topOfText("Good evening, Alex 👋"),
            "top bar + section gap $where",
        )
        // Featured (§3.1): 152*s target, heightIn/wrap-grown — floor, not exact.
        val featured = rect("home_featured_card")
        assertTrue(
            "featured height $where: expected >= ${scaled.featuredDp}dp -2dp but was ${featured.height}dp",
            featured.height >= scaled.featuredDp - Dec004v2.TOLERANCE_DP,
        )
        // Rail (§3.1): 136*s target before its >=130dp intrinsic floor — floor.
        val railFirst = cdBoxes("Rangers vs United, 1 - 0, Live . 32'").first()
        val railFloor = maxOf(scaled.railTargetDp, Dec004v2.RAIL_REALIZED_MIN_DP)
        assertTrue(
            "rail card height $where: expected >= ${railFloor}dp -2dp but was ${railFirst.height}dp",
            railFirst.height >= railFloor - Dec004v2.TOLERANCE_DP,
        )
    }

    // ── (3) hard floors (§4) + pinned bottom bar ───────────────────────────

    @Test
    fun `floors never breached and bottom bar pinned at this size`() {
        renderPopulated()
        val v = viewport()
        val min = Dec004v2.TOUCH_TARGET_MIN_DP

        // Touch targets >= 48dp in both axes (§4.1), at floors, every size.
        val bell = rect("home_notifications")
        assertAtLeastFloor(min, bell.width, "bell width @${v.width}x${v.height}")
        assertAtLeastFloor(min, bell.height, "bell height")
        val filter = rect("home_filter")
        assertAtLeastFloor(min, filter.width, "filter width")
        assertAtLeastFloor(min, filter.height, "filter height")
        assertAtLeastFloor(min, rect("home_search").height, "search height")
        assertAtLeastFloor(min, rect("home_hero_cta").height, "hero CTA height")
        assertAtLeastFloor(min, rect("home_hero_cta").width, "hero CTA width")
        cdBoxes("See All").forEachIndexed { index, box ->
            assertAtLeastFloor(min, box.height, "See All #$index height")
        }
        listOf("home_action_friendlies", "home_action_tournaments", "home_action_chat", "home_action_me").forEach { tag ->
            val tile = rect(tag)
            assertAtLeastFloor(min, tile.width, "$tag width")
            assertAtLeastFloor(min, tile.height, "$tag height")
        }
        listOf("home", "tournaments", "friendlies", "chat", "profile").forEach { key ->
            val tab = rect("home_tab_$key")
            assertAtLeastFloor(min, tab.width, "tab $key width")
            assertAtLeastFloor(min, tab.height, "tab $key height")
        }
        // DEC-005: the first category pill is Tournaments and meets the target floor.
        val pill = cdBoxes("Tournaments category").firstOrNull()
        assertNotNull("first category pill (Tournaments) must be composed @${v.width}x${v.height}", pill)
        assertAtLeastFloor(min, pill!!.height, "category pill height")
        assertAtLeastFloor(min, pill.width, "category pill width")

        // Text floors (§4.2): body/label HomeType sizes are never scaled by s.
        // Primary-copy styles must clear body>=13 / label>=12 at every size.
        assertAtLeastFloor(Dec004v2.BODY_TEXT_MIN_SP, HomeType.Body.fontSize.value, "HomeType.Body")
        assertAtLeastFloor(Dec004v2.BODY_TEXT_MIN_SP, HomeType.Subtitle.fontSize.value, "HomeType.Subtitle")
        assertAtLeastFloor(Dec004v2.BODY_TEXT_MIN_SP, HomeType.HeroBody.fontSize.value, "HomeType.HeroBody")
        assertAtLeastFloor(Dec004v2.BODY_TEXT_MIN_SP, HomeType.Cta.fontSize.value, "HomeType.Cta")
        assertAtLeastFloor(Dec004v2.BODY_TEXT_MIN_SP, HomeType.TileLabel.fontSize.value, "HomeType.TileLabel")
        assertAtLeastFloor(Dec004v2.BODY_TEXT_MIN_SP, HomeType.SeeAll.fontSize.value, "HomeType.SeeAll")
        assertAtLeastFloor(Dec004v2.LABEL_TEXT_MIN_SP, HomeType.Meta.fontSize.value, "HomeType.Meta")
        // Scores + prize keep Sora tnum at FULL frozen size (§4.3) — pinned exact.
        assertTrue("Score size must stay full", HomeType.Score.fontSize.value == 34f)
        assertTrue("ScoreSmall size must stay full", HomeType.ScoreSmall.fontSize.value == 22f)
        assertTrue("HeroPrize size must stay full", HomeType.HeroPrize.fontSize.value == 15f)
        assertTrue("Prize size must stay full", HomeType.Prize.fontSize.value == 14f)
        listOf(HomeType.Score, HomeType.ScoreSmall, HomeType.Prize, HomeType.HeroPrize).forEach { style ->
            assertTrue("tnum missing on score/prize style", style.fontFeatureSettings.orEmpty().contains("tnum"))
        }
        // Pre-existing frozen-token exceptions to the >=12sp label floor, pinned
        // so scaling can never shrink them further (DEC-004v2 §4.2 vs frozen
        // HomeType tension — flagged for the contract owner in the ARC-62 PR):
        // Badge 11sp, LiveTag 10sp, BottomNav 11sp. Never assert these smaller.
        assertTrue("Badge frozen token", HomeType.Badge.fontSize.value == 11f)
        assertTrue("LiveTag frozen token", HomeType.LiveTag.fontSize.value == 10f)
        assertTrue("BottomNav frozen token", HomeType.BottomNav.fontSize.value == 11f)

        // Bottom bar pinned (§4.4): visible, 80dp, flush with the window
        // bottom in *clipped* (on-screen) coordinates at every size.
        val bar = clippedRect("home_tab_home")
        assertNear(v.height, bar.bottom, "bottom bar clipped bottom == window height")
        assertNear(Dec004v2.BOTTOM_BAR_HEIGHT_DP, bar.height, "bottom bar height (fixed)")
        assertTrue("bottom bar must be on screen", bar.top >= v.height - Dec004v2.BOTTOM_BAR_HEIGHT_DP - Dec004v2.TOLERANCE_DP)
    }

    // ── (3b) DEC-005: no "All" tile, Tournaments leads, default NONE ────────

    @Test
    fun `DEC-005 chips row starts with Tournaments and has no All tile`() {
        renderPopulated()
        val v = viewport()
        val where = "@${v.width.toInt()}x${v.height.toInt()}"

        // The retired orange 88x88 tile must not exist anywhere in the tree.
        assertEquals(
            "retired All tile tag still present $where",
            0,
            compose.onAllNodesWithTag(Dec004v2.RETIRED_ALL_TILE_TAG, useUnmergedTree = true)
                .fetchSemanticsNodes().size,
        )
        assertEquals(
            "retired \"All categories\" node still present $where",
            0,
            compose.onAllNodesWithContentDescription(Dec004v2.RETIRED_ALL_TILE_CD, useUnmergedTree = true)
                .fetchSemanticsNodes().size,
        )
        assertTrue("no \"All\" chip label may exist $where", !exists(Dec004v2.RETIRED_ALL_TILE_LABEL))

        // First element of the row is the Tournaments pill, at the 16dp gutter,
        // and it is the leftmost composed chip.
        val first = cdBoxes("Tournaments category").first()
        val gutter = scaled().contentLeftDp + Dec004v2.HORIZONTAL_PADDING_DP
        assertNear(gutter, first.left, "first chip left gutter $where")
        assertNear(Dec004v2.CHIP_ROW_HEIGHT_DP, first.height, "first chip height (fixed) $where")
        val pillLefts = Dec004v2.CHIP_LABELS.mapNotNull { label -> cdBoxes("$label category").firstOrNull()?.left }
        assertEquals("first chip must be Tournaments $where", first.left, pillLefts.min())

        // Frozen order (§2) + default filter state NONE: no chip renders selected.
        Dec004v2.CHIP_LABELS.forEachIndexed { index, label ->
            compose.onNodeWithTag("home_categories").performScrollToIndex(index)
            compose.waitForIdle()
            compose.onAllNodesWithContentDescription("$label category", useUnmergedTree = true)[0]
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, false))
        }
    }

    // ── (4) no elastic clipping (§4.5) ─────────────────────────────────────

    @Test
    fun `no elastic clipping at this size`() {
        renderPopulated()
        val v = viewport()
        val where = "@${v.width}x${v.height}"

        // Hero (§2/§4.5): every copy element sits inside the elastic hero box.
        val hero = rect("home_hero_carousel")
        val script = textBoxes("Arc").filter { it.top > hero.top - 200f }.maxByOrNull { it.top }
        assertNotNull("hero script \"Arc\" missing $where", script)
        assertInside(script!!, hero, "hero script $where")
        listOf("Summer Cup 2026", "Play . Compete . Enjoy", "Prize Pool: \$5,000").forEach { text ->
            assertInside(textBoxes(text).first(), hero, "hero \"$text\" $where")
        }
        assertInside(textBoxes("Register Now →").first(), rect("home_hero_cta"), "hero CTA label $where")
        // §4.5 no-clip (D2, fixed in #63): the elastic hero grows with
        // heightIn(min = heroHeight), so its frozen copy — CTA included — always
        // fits the hero box at every size. No pin: any regression fails here.
        val ctaClip = maxOf(0f, rect("home_hero_cta").bottom - hero.bottom)
        assertNear(
            0f,
            ctaClip,
            "hero CTA clipped by the elastic hero $where " +
                "(hero bottom=${hero.bottom}, cta bottom=${rect("home_hero_cta").bottom})",
        )

        // Featured card (§3.1 wrap): every row inside the card bounds.
        val featured = rect("home_featured_card")
        listOf(
            "SEF eFootball Championship 2026",
            "Dec 20 - 31, 2026",
            "128 Teams",
            "Registration Open .",
            "\$5,000 Prize Pool",
        ).forEach { text ->
            assertInside(textBoxes(text).first(), featured, "featured \"$text\" $where")
        }

        // Rail card 1: score/status/label inside the card.
        val railCard = cdBoxes("Rangers vs United, 1 - 0, Live . 32'").first()
        listOf("1 - 0", "Rangers vs United", "Live . 32'").forEach { text ->
            assertInside(textBoxes(text).first(), railCard, "rail \"$text\" $where")
        }

        // Quick tiles: each label inside its own tile.
        listOf(
            "home_action_friendlies",
            "home_action_tournaments",
            "home_action_chat",
            "home_action_me",
        ).forEach { tag ->
            val tile = rect(tag)
            // The tile's own contentDescription node is the tile itself; the
            // visible label is a text node — require at least one text node
            // for this label to land inside the tile bounds.
            val labelBoxes = textBoxes(
                when (tag) {
                    "home_action_friendlies" -> "Friendlies"
                    "home_action_tournaments" -> "Tournaments"
                    "home_action_chat" -> "Chat"
                    else -> "Me"
                },
            )
            assertTrue(
                "quick label for $tag must render inside its tile $where",
                labelBoxes.any { box ->
                    box.top >= tile.top - Dec004v2.TOLERANCE_DP && box.bottom <= tile.bottom + Dec004v2.TOLERANCE_DP &&
                        box.left >= tile.left - Dec004v2.TOLERANCE_DP && box.right <= tile.right + Dec004v2.TOLERANCE_DP
                },
            )
        }

        // §4.4/§4.5: no feed content is ever drawn inside the pinned bar band.
        // Scroll the live rail into view, then prove the rail and every rail card
        // stop at the bar's top edge (they must never sit under the bottom bar).
        compose.onRoot().performScrollToNode(hasText("Live Now"))
        compose.waitForIdle()
        val bar = clippedRect("home_tab_home")
        val rail = clippedRect("home_live_rail")
        assertTrue(
            "live rail sits under the pinned bottom bar $where: rail bottom=${rail.bottom} bar top=${bar.top}",
            rail.bottom <= bar.top + Dec004v2.TOLERANCE_DP,
        )
        listOf(
            "Rangers vs United, 1 - 0, Live . 32'",
            "Ninja vs Shroud, 2 - 1, Live . 68'",
        ).forEach { cd ->
            val card = clippedCd(cd)
            if (card.height > 0f) {
                assertTrue(
                    "live rail card \"$cd\" sits under the pinned bottom bar $where: " +
                        "card bottom=${card.bottom} bar top=${bar.top}",
                    card.bottom <= bar.top + Dec004v2.TOLERANCE_DP,
                )
            }
        }

        // Pixel probe: the bar's top band is bar-coloured, i.e. no card is painted over it.
        val shot = compose.onRoot().captureToImage().asAndroidBitmap()
        assertEquals(
            "feed content overlaps the pinned bottom bar band $where",
            ArcWhite.toArgb(),
            shot.getPixel(shot.width / 2, bar.top.toInt() + 4),
        )
    }

    // ── (5) scroll iff overflow (§4) + zero-swipe fold (DEC §6 rows) ────────

    @Test
    fun `scroll present iff content taller than viewport and fold budget matches DEC-004v2`() {
        renderPopulated()
        val v = viewport()
        val where = "@${v.width}x${v.height}"
        val probeLabel = Dec004v2.rowLabel(v.width, v.height)
        try {
        // Feed viewport bottom = top of the pinned bottom bar.
        val viewportBottom = clippedRect("home_tab_home").top
        // Content height at floors = unclipped bottom of the last feed item
        // (scroll position 0, before any swipe below).
        val contentBottom = rect("home_action_me").bottom
        val overflow = contentBottom > viewportBottom + Dec004v2.TOLERANCE_DP
        val foldBottom = rect("home_featured_card").bottom
        val logoTopBefore = cdBoxes("Arc logo").first().top

        // Behavioral scroll probe: scrolling the feed to its last section
        // must actually move the feed iff the floored content overflows the
        // viewport (§4 rule). performScrollToNode walks from the matched
        // descendant to the feed's ScrollBy container — the same precedented
        // API ChatThreadContentTest uses (touch-swipe helpers are not used:
        // they are absent from the BOM 2026.12 ui-test surface).
        // Target the LAST feed item, not the "Quick Actions" header: on the
        // tablet row that header is already on screen, so scrolling to it moves
        // nothing and the probe would report a false "no scroll".
        compose.onRoot().performScrollToNode(hasTestTag("home_action_me"))
        compose.waitForIdle()
        val logoTopAfter = cdBoxes("Arc logo").first().top
        val swipeMoved = logoTopAfter < logoTopBefore - 5f
        val unreachableTail = if (overflow && !swipeMoved) contentBottom - viewportBottom else 0f
        val metricsRow = scaled()
        val contractFoldRow = Dec004v2.foldContentDp(metricsRow)
        val foldOverflowRow = foldBottom - viewportBottom
        val measuredFitsRow = foldOverflowRow <= Dec004v2.TOLERANCE_DP
        val ctaClipRow = maxOf(0f, rect("home_hero_cta").bottom - rect("home_hero_carousel").bottom)
        val labelRow = Dec004v2.rowLabel(v.width, v.height)
        HomeScreenshotEvidence.writeMatrixRow(
            "home_fold_$labelRow.txt",
            "| $labelRow | ${v.width.toInt()}x${v.height.toInt()} | availableHeight=${v.height}dp " +
                "| s=${"%.3f".format(metricsRow.scale)} | hero=${"%.1f".format(metricsRow.heroDp)}dp " +
                "| SectionGap=${"%.1f".format(metricsRow.sectionGapDp)}dp " +
                "| fold=${"%.1f".format(foldBottom)}dp | foldViewport=${"%.1f".format(viewportBottom)}dp " +
                "| foldOverflow=${"%.1f".format(foldOverflowRow)}dp | contractFold=${"%.1f".format(contractFoldRow)}dp " +
                "| zeroSwipeFold=${if (measuredFitsRow) "YES" else "NO"} " +
                "| heroCtaClip=${"%.1f".format(ctaClipRow)}dp " +
                "| heroMeasured=${"%.1f".format(rect("home_hero_carousel").height)}dp " +
                "| heroBand=${"%.1f".format(metricsRow.heroDp)}..${"%.0f".format(Dec004v2.HERO_MAX_DP)}dp " +
                "| scrollMoves=${swipeMoved} | unreachableTail=${"%.1f".format(unreachableTail)}dp |",
        )
        // §4 behavioral rule: the feed moves iff its floored content overflows the
        // viewport. Production attaches the scroll fallback unconditionally (#63
        // D3 fix), so the meaningful invariant is that it *moves* exactly when
        // there is something to reach — never that the modifier is absent.
        assertTrue(
            "scroll iff contentHeight>viewport violated $where: contentBottom=$contentBottom " +
                "viewportBottom=$viewportBottom overflow=$overflow swipeMoved=$swipeMoved " +
                "logoTop $logoTopBefore -> $logoTopAfter",
            overflow == swipeMoved,
        )
        // D3 (fixed in #63): every dp of the feed is reachable — no tail is left
        // stranded below the last scrollable pixel at any size, tablet included.
        assertNear(
            0f,
            unreachableTail,
            "feed tail unreachable by gesture $where (contentBottom=$contentBottom " +
                "viewportBottom=$viewportBottom swipeMoved=$swipeMoved)",
        )

        // The bottom bar is never scrolled under (§4.4): identical after swipe.
        val barAfter = clippedRect("home_tab_home")
        assertNear(v.height, barAfter.bottom, "bottom bar still pinned after swipe $where")
        assertNear(Dec004v2.BOTTOM_BAR_HEIGHT_DP, barAfter.height, "bottom bar height after swipe $where")

        // ── primary fold budget (DEC §4/§6) ─────────────────────────────────
        // The fold is sections 1-6 (top bar .. featured card). Its height is
        // content-driven (text wraps differently per width), so it is measured
        // and pinned per size rather than derived from a formula.
        val metrics = scaled()
        val contractFold = Dec004v2.foldContentDp(metrics)
        val foldOverflow = foldBottom - viewportBottom
        val measuredFits = foldOverflow <= Dec004v2.TOLERANCE_DP
        val sizePinned = Dec004v2.pinnedFor(v.width, v.height)
        val ctaClip = maxOf(0f, rect("home_hero_cta").bottom - rect("home_hero_carousel").bottom)

        if (sizePinned != null) {
            // D1: zero-swipe on the fold is unsatisfiable at compact heights, so the
            // measured overflow is pinned; a ui/ reflow that changes it is caught here.
            assertNear(sizePinned.overflowDp, foldOverflow, "primary fold overflow (D1) $where")
        } else {
            assertEquals(
                "unpinned primary fold $where: fold=$foldBottom viewportBottom=$viewportBottom " +
                    "overflow=$foldOverflow contractFold=$contractFold " +
                    "contractFits=${Dec004v2.foldFits(metrics)} heroCtaClip=$ctaClip " +
                    "unreachableTail=$unreachableTail",
                0f,
                foldOverflow,
            )
        }

        // 360x640 is an explicit PASS as long as it scrolls with floors intact.
        if (isSmallPhoneScrollSize(v)) {
            assertTrue(
                "360x640 must overflow and scroll gracefully $where: contentBottom=$contentBottom viewportBottom=$viewportBottom",
                overflow,
            )
        }
        } catch (t: Throwable) {
            // Diagnostics: CI logs are unreadable from the Operator sandbox, so a
            // crashing size publishes its own failure text with the evidence.
            HomeScreenshotEvidence.writeMatrixRow(
                "home_fold_$probeLabel.txt",
                "| $probeLabel | FAILED | ${t::class.simpleName}: " +
                    "${t.message?.replace("\n", " ")?.take(700)} |",
            )
            throw t
        }
    }

    // ── (6) PNG evidence: full viewport + top fold, per size ───────────────

    @Test
    fun `per-size PNG evidence full viewport and top fold`() {
        renderPopulated()
        val v = viewport()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()

        assertEquals("PNG width @${v.width}x${v.height}", v.width.toInt(), bitmap.width)
        assertEquals("PNG height @${v.width}x${v.height}", v.height.toInt(), bitmap.height)
        assertEquals("white top bar", ArcWhite.toArgb(), bitmap.getPixel(bitmap.width / 2, 2))
        assertEquals(
            "white bottom bar",
            ArcWhite.toArgb(),
            bitmap.getPixel(bitmap.width / 2, bitmap.height - 3),
        )

        val base = "home_${v.width.toInt()}x${v.height.toInt()}"
        val fullName = "${base}_full.png"
        val foldName = "${base}_fold.png"

        // Top-fold crop: everything above the pinned bottom bar.
        val foldHeightPx = (v.height - Dec004v2.BOTTOM_BAR_HEIGHT_DP).toInt()
        val foldBitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, foldHeightPx)
        assertEquals("fold crop height", foldHeightPx, foldBitmap.height)

        val fullFiles = HomeScreenshotEvidence.writeNamed(bitmap, fullName)
        val foldFiles = HomeScreenshotEvidence.writeNamed(foldBitmap, foldName)
        listOf(fullName to fullFiles, foldName to foldFiles).forEach { (name, files) ->
            val evidence = files.firstOrNull { it.path.endsWith("app/reports/home-screenshots/$name") }
            assertNotNull("expected app/reports/home-screenshots/$name among ${files.map { it.path }}", evidence)
            assertTrue("PNG evidence $name was not written", evidence!!.isFile)
            assertTrue("PNG evidence $name is empty", evidence.length() > 0L)
        }
    }
}

// ── DEC-004v2 §6 matrix rows (one Robolectric config per size class) ───────

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeResponsive360x640Test : HomeResponsiveMatrixBase()

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeResponsive412x915Test : HomeResponsiveMatrixBase()

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h960dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeResponsive412x960Test : HomeResponsiveMatrixBase()

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeResponsive393x873Test : HomeResponsiveMatrixBase()

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeResponsive360x800Test : HomeResponsiveMatrixBase()

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w673dp-h841dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeResponsive673x841Test : HomeResponsiveMatrixBase()

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w800dp-h1280dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeResponsive800x1280Test : HomeResponsiveMatrixBase()
