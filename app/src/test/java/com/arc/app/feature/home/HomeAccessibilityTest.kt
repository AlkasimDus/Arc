package com.arc.app.feature.home

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import com.arc.app.feature.home.ui.HomePreviewSeed
import com.arc.app.feature.home.ui.HomeScreen
import com.arc.app.feature.home.ui.theme.HomeColors
import com.arc.app.feature.home.ui.theme.HomeType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * ARC-53 accessibility pass over the approved homepage: 48dp touch targets,
 * TalkBack role/selected/contentDescription on chips, tabs and cards, and
 * tabular figures on every score and prize string.
 *
 * The two owner-approved visual exceptions are asserted as *accepted*, never
 * as failures: EX-1 (white CTA label on Arc orange) and EX-2 (white LIVE/badge
 * label on Arc red). Both are pinned to their token pair, and their real WCAG
 * ratio is recorded in the acceptance log below.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-mdpi")
class HomeAccessibilityTest {

    @get:Rule
    val compose = createComposeRule()

    private fun render() {
        compose.setContent { HomeScreen(state = HomePreviewSeed.populated()) }
        compose.waitForIdle()
    }

    private fun assertTarget(tag: String, label: String) {
        compose.onNodeWithTag(tag).assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag(tag).assertWidthIsAtLeast(48.dp)
        assertTrue("$label must be clickable for TalkBack", clickable(tag))
    }

    private fun clickable(tag: String): Boolean =
        compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().any { node ->
            node.config.contains(SemanticsActions.OnClick)
        }

    @Test
    fun `every primary control meets the 48dp touch target`() {
        render()

        assertTarget("home_notifications", "notifications bell")
        assertTarget("home_filter", "filter button")
        assertTarget("home_hero_cta", "hero CTA")
        compose.onNodeWithTag("home_search").assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag("home_featured_card").assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag("home_action_friendlies").assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag("home_action_tournaments").assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag("home_action_chat").assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag("home_action_me").assertHeightIsAtLeast(48.dp)

        listOf("home", "tournaments", "friendlies", "chat", "profile").forEach { key ->
            compose.onNodeWithTag("home_tab_$key").assertHeightIsAtLeast(48.dp)
            compose.onNodeWithTag("home_tab_$key").assertWidthIsAtLeast(48.dp)
        }

        // DEC-005: the chips row STARTS with the Tournaments pill (the orange
        // 88x88 All tile is retired) and every pill keeps a >=48dp target.
        val firstPill = compose.onNodeWithTag("home_categories", useUnmergedTree = true)
            .onChildren()
            .onFirst()
            .getUnclippedBoundsInRoot()
        val firstPillHeight = (firstPill.bottom - firstPill.top).value
        val firstPillWidth = (firstPill.right - firstPill.left).value
        assertTrue("first chip height was ${firstPillHeight}dp", firstPillHeight >= 48f)
        assertTrue("first chip width was ${firstPillWidth}dp", firstPillWidth >= 48f)
        compose.onAllNodesWithContentDescription("Tournaments category").fetchSemanticsNodes()
            .forEach { assertTrue("chip pill shorter than 48dp", it.size.height >= 48) }
    }

    /**
     * Known a11y delta (reported, not fixed here — `feature/home/ui/` is out of
     * scope): the hero page dots are 48dp wide but only 28dp tall.
     */
    @Test
    fun `hero page dots keep the 48dp width and the reported 28dp height`() {
        render()

        val dot = compose.onNodeWithContentDescription("Hero slide 1: Summer Cup 2026")
            .getUnclippedBoundsInRoot()
        val dotWidth = (dot.right - dot.left).value
        val dotHeight = (dot.bottom - dot.top).value
        assertTrue("hero dot width was ${dotWidth}dp", kotlin.math.abs(dotWidth - 48f) <= 1f)
        assertTrue("hero dot height was ${dotHeight}dp", kotlin.math.abs(dotHeight - 28f) <= 1f)
    }

    @Test
    fun `DEC-005 chips expose tab role and default NONE with no All tile`() {
        render()

        // The retired orange 88x88 All tile is gone from the semantics tree.
        compose.onAllNodesWithTag(Dec004v2.RETIRED_ALL_TILE_TAG, useUnmergedTree = true)
            .assertCountEquals(0)
        compose.onAllNodesWithContentDescription(Dec004v2.RETIRED_ALL_TILE_CD, useUnmergedTree = true)
            .assertCountEquals(0)

        // The row starts with the Tournaments pill: Role.Tab, cd "<Label> category",
        // and filter state NONE means no chip renders selected.
        compose.onAllNodesWithContentDescription("Tournaments category", useUnmergedTree = true)[0]
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, false))

        Dec004v2.CHIP_LABELS.forEach { label ->
            compose.onNodeWithTag("home_categories").performScrollToIndex(Dec004v2.CHIP_LABELS.indexOf(label))
            compose.waitForIdle()
            compose.onAllNodesWithContentDescription("$label category", useUnmergedTree = true).fetchSemanticsNodes()
                .forEach { node ->
                    assertEquals(Role.Tab, node.config[SemanticsProperties.Role])
                    assertEquals(
                        "$label pill must not be active by default (filter state NONE)",
                        false,
                        node.config.contains(SemanticsProperties.Selected) &&
                            node.config[SemanticsProperties.Selected],
                    )
                }
        }
    }

    @Test
    fun `bottom tabs expose tab role selection and the chat badge count`() {
        render()

        compose.onNodeWithTag("home_tab_home")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
        compose.onNodeWithTag("home_tab_home")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))

        listOf("tournaments" to "Tournaments", "friendlies" to "Friendlies", "profile" to "Me")
            .forEach { (key, label) ->
                compose.onNodeWithTag("home_tab_$key")
                    .assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, false))
                // Quick-action tiles carry the same label, so match one-or-more.
                assertTrue(
                    "tab label \"$label\" missing",
                    compose.onAllNodesWithContentDescription(label).fetchSemanticsNodes().isNotEmpty(),
                )
            }

        // Unread chat count is announced, not colour-only.
        compose.onNodeWithContentDescription("Chat, 3 unread").assertExists()
        compose.onNodeWithTag("home_tab_chat")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
    }

    @Test
    fun `cards announce their content and open actions`() {
        render()

        compose.onNodeWithContentDescription(
            "SEF eFootball Championship 2026, registration open, $5,000 prize pool",
        ).assertExists()
        compose.onNodeWithContentDescription("Open SEF eFootball Championship 2026").assertExists()
        compose.onNodeWithTag("home_featured_card").assert(hasClickAction())

        compose.onNodeWithContentDescription("Rangers vs United, 1 - 0, Live . 32'").assertExists()
        compose.onNodeWithContentDescription("Ninja vs Shroud, 2 - 1, Live . 68'").assertExists()

        // Quick-action tiles announce their destination label (the same labels the tabs use).
        listOf("Friendlies", "Tournaments", "Chat", "Me").forEach { label ->
            assertTrue(
                "quick action \"$label\" missing its description",
                compose.onAllNodesWithContentDescription(label).fetchSemanticsNodes().isNotEmpty(),
            )
        }
    }

    @Test
    fun `See All and notification actions expose button semantics`() {
        render()

        compose.onNodeWithTag("home_notifications")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        compose.onNodeWithContentDescription("Notifications, 3 unread").assertExists()
        compose.onNodeWithContentDescription("Filter home feed").assertExists()
        compose.onNodeWithContentDescription("Register Now for Summer Cup 2026").assertExists()

        val seeAll = compose.onAllNodesWithContentDescription("See All").fetchSemanticsNodes()
        assertEquals(2, seeAll.size)
        seeAll.forEach { node ->
            assertEquals(Role.Button, node.config[SemanticsProperties.Role])
            assertTrue(node.config.contains(SemanticsActions.OnClick))
        }
    }

    @Test
    fun `scores and prize strings use tabular figures`() {
        listOf("Score" to HomeType.Score, "ScoreSmall" to HomeType.ScoreSmall,
            "Prize" to HomeType.Prize, "HeroPrize" to HomeType.HeroPrize)
            .forEach { (label, style) ->
                assertTrue(
                    "$label must set tabular numerals so scores do not jitter",
                    style.fontFeatureSettings.orEmpty().contains("tnum"),
                )
            }
    }

    /**
     * EX-1 / EX-2 acceptance record. Both pairs are the owner-approved visual
     * exceptions; the assertions pin the exact tokens and prove the ratio is
     * the documented exception (below AA large-text 3.0 / normal-text 4.5).
     */
    @Test
    fun `EX-1 white on orange CTA and EX-2 white on red LIVE are accepted exceptions`() {
        // EX-1: CallToAction white label on the Arc orange CTA fill.
        assertEquals(HomeColors.White, HomeType.Cta.color)
        val ex1 = contrastRatio(HomeColors.White, HomeColors.Orange)

        // EX-2: LIVE chip / unread badge white label on the Arc red fill.
        assertEquals(HomeColors.White, HomeType.LiveTag.color)
        val ex2 = contrastRatio(HomeColors.White, HomeColors.Red)

        assertTrue("EX-1 acceptance expects a sub-AA ratio, measured $ex1", ex1 < 4.5)
        assertTrue("EX-2 acceptance expects a sub-AA ratio, measured $ex2", ex2 < 4.5)

        // Acceptance log: these are waived by the owner, never counted as failures.
        println("ACCEPTED VISUAL EXCEPTION EX-1 white-on-orange CTA ratio=%.2f".format(ex1))
        println("ACCEPTED VISUAL EXCEPTION EX-2 white-on-red LIVE/badge ratio=%.2f".format(ex2))
    }

    private fun contrastRatio(foreground: Color, background: Color): Double {
        val lighter = max(luminance(foreground), luminance(background))
        val darker = min(luminance(foreground), luminance(background))
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun luminance(color: Color): Double {
        fun channel(value: Float): Double {
            val c = value.toDouble()
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
    }
}
