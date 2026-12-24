package com.arc.app.feature.friendmatch.overlay.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** ARC-32, ARC-45 — what each state shows, says and lets the player do. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OverlayWidgetContentTest {

    private class RecordingCallbacks : OverlayWidgetCallbacks {
        val actions = mutableListOf<OverlayAction>()
        val edits = mutableListOf<OverlayEdit>()
        val copies = mutableListOf<String>()
        var backToArc = 0

        override fun onAction(action: OverlayAction) { actions += action }
        override fun onEdit(edit: OverlayEdit) { edits += edit }
        override fun onCopy(text: String) { copies += text }
        override fun onBackToArc() { backToArc++ }
    }

    @get:Rule
    val compose = createComposeRule()

    private val callbacks = RecordingCallbacks()
    private var sample by mutableStateOf(OverlaySample.READY_CHECK)
    private var fontScale by mutableStateOf(1f)
    private var now by mutableStateOf(SAMPLE_NOW)

    /** In the space that the overlay window grants it on a common phone. */
    private fun show(first: OverlaySample) {
        sample = first
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                OverlayTheme {
                    Box(Modifier.sizeIn(maxWidth = 340.dp, maxHeight = 640.dp)) {
                        key(sample) {
                            OverlayWidgetContent(sample.state, callbacks, now, sample.secrets, sample.secondsLeft)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun next(sample: OverlaySample) {
        this.sample = sample
        compose.waitForIdle()
    }

    private fun assertNoCode() {
        compose.onAllNodesWithContentDescription(REVEALED).assertCountEquals(0)
        compose.onAllNodesWithText("0000", substring = true, useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun `every state fits, with 48 dp targets and its main action in reach, up to 200 percent text`() {
        show(OverlaySample.READY_CHECK)
        for (scale in listOf(1f, 1.3f, 2f)) {
            fontScale = scale
            for (state in OverlaySample.entries) {
                next(state)
                val name = "$state at $scale"
                val density = compose.density.density
                val isBubble = state.name.startsWith("BUBBLE")
                val root = compose.onNodeWithTag(if (isBubble) "overlay_bubble" else "overlay_panel")
                    .fetchSemanticsNode().size
                assertTrue("$name is $root", root.width <= 340 * density && root.height <= 640 * density)
                compose.onAllNodes(hasClickAction() and !hasSetTextAction()).fetchSemanticsNodes().forEach {
                    val target = "$name: ${it.config}"
                    assertTrue(target, it.size.height >= 48 * density && it.size.width >= 48 * density)
                }
            }
        }
    }

    @Test
    fun `the main action stays in reach when landscape leaves little height`() {
        val primary = mapOf(
            OverlaySample.HOST_CODE_ENTERED to "overlay_share_code",
            OverlaySample.JOINER_CODE_HIDDEN to "overlay_reveal_code",
            OverlaySample.RESULT_ENTRY to "overlay_report_result",
            OverlaySample.RESULT_CONFIRM to "overlay_confirm_result",
            OverlaySample.SERIES_WON to "overlay_back_to_arc",
        )
        sample = OverlaySample.READY_CHECK
        compose.setContent {
            OverlayTheme {
                Box(Modifier.sizeIn(maxWidth = 340.dp, maxHeight = 236.dp)) {
                    key(sample) { OverlaySampleContent(sample, callbacks) }
                }
            }
        }
        primary.forEach { (state, tag) ->
            next(state)
            compose.onNodeWithTag(tag).assertIsDisplayed()
        }
    }

    @Test
    fun `the bubble says what comes next and offers both custom actions`() {
        show(OverlaySample.BUBBLE_CODE_READY)
        val bubble = compose.onNodeWithContentDescription("Arc match overlay: Get the room code")
        bubble.performClick()
        assertEquals(listOf(OverlayAction.EXPAND), callbacks.actions)

        val custom = bubble.fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertEquals(listOf("Expand panel", "End session"), custom.map { it.label })
        callbacks.actions.clear()
        compose.runOnUiThread { custom.last().action() }
        assertEquals("it opens the question, it does not end", listOf(OverlayAction.EXPAND, OverlayAction.END_SESSION), callbacks.actions)

        next(OverlaySample.BUBBLE_WAITING)
        compose.onNodeWithContentDescription("Arc match overlay: Waiting for Kenji T. to start the game…").assertExists()
    }

    @Test
    fun `no bubble ever carries a code`() {
        show(OverlaySample.BUBBLE_CODE_READY)
        val secrets = OverlaySample.JOINER_CODE_REVEALED.secrets
        OverlaySample.entries.filter { it.name.startsWith("BUBBLE") }.forEach {
            next(it)
            assertFalse(isRevealVisible(it.state.copy(is_code_revealed = true), secrets, SAMPLE_NOW))
            assertNoCode()
        }
    }

    @Test
    fun `the joiner has to ask for the code, sees it count down and loses it after 30 seconds`() {
        show(OverlaySample.JOINER_CODE_HIDDEN)
        assertNoCode()
        compose.onNodeWithContentDescription("Room code hidden").assertExists()
        compose.onNodeWithTag("overlay_reveal_code").performClick()
        assertEquals(listOf(OverlayAction.REVEAL_CODE), callbacks.actions)

        next(OverlaySample.JOINER_CODE_REVEALED)
        compose.onNodeWithContentDescription(REVEALED).assertIsDisplayed()
        compose.onNodeWithTag("overlay_auto_hide").assertExists()
        compose.onNodeWithContentDescription("Hides in 30 seconds").assertExists()
        now = SAMPLE_NOW + 29_000
        compose.onNodeWithContentDescription("Hides in 1 second").assertExists()
        now = SAMPLE_NOW + 30_000
        compose.waitForIdle()
        assertNoCode()
        compose.onNodeWithTag("overlay_reveal_code").assertExists()
    }

    @Test
    fun `copying takes the digits only and never puts them on the button`() {
        show(OverlaySample.JOINER_CODE_LAST_SECONDS)
        compose.onNodeWithTag("overlay_copy_code").performClick()
        compose.onNodeWithContentDescription("Copy password").performClick()
        assertEquals(listOf("00000000", "0000"), callbacks.copies)
        assertEquals(listOf(OverlayAction.COPY_CODE), callbacks.actions)
        compose.onNodeWithText("Copied").assertExists()
    }

    @Test
    fun `large text puts the two groups of the code on two lines`() {
        show(OverlaySample.JOINER_CODE_REVEALED)
        fun height() = compose.onNodeWithContentDescription(REVEALED).fetchSemanticsNode().size.height
        val oneLine = height()
        fontScale = 2f
        compose.waitForIdle()
        assertTrue("$oneLine then ${height()}", height() > oneLine * 2)
    }

    @Test
    fun `the host enters digits, hidden from screen readers and from idle eyes`() {
        show(OverlaySample.HOST_CODE_EMPTY)
        compose.onNodeWithTag("overlay_share_code").assertIsNotEnabled()
        compose.onNodeWithTag("overlay_code_input")
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))
            .performTextInput("0")
        assertEquals("0", (callbacks.edits.last() as OverlayEdit.HostCode).text)

        next(OverlaySample.HOST_CODE_ENTERED)
        compose.onNodeWithTag("overlay_share_code").assertIsEnabled().performClick()
        assertEquals(listOf(OverlayAction.SET_CODE), callbacks.actions)
        compose.onAllNodesWithText("0", useUnmergedTree = true).assertCountEquals(8)
        now = SAMPLE_NOW + 30_000
        compose.waitForIdle()
        compose.onAllNodesWithText("0", useUnmergedTree = true).assertCountEquals(0)
        compose.onAllNodesWithText("•", useUnmergedTree = true).assertCountEquals(8)
    }

    @Test
    fun `the checklist shows the rules of this match`() {
        show(OverlaySample.HOST_CODE_EMPTY)
        compose.onNodeWithText("Rules: 6 min · ET · pens · 3 subs").assertExists()
        compose.onNodeWithText("Create 1 vs 1 Match Room").assertExists()
    }

    @Test
    fun `steppers and quick pick edit the same score`() {
        show(OverlaySample.RESULT_ENTRY)
        compose.onNodeWithText("I won").assertIsSelected()
        compose.onNodeWithTag("overlay_plus_own").performClick()
        compose.onNodeWithTag("overlay_minus_opponent").performClick()
        compose.onNodeWithText("Draw").performClick()
        compose.onNodeWithText("Kenji T. won").performClick()
        assertEquals(
            listOf(OverlayScore(4, 2), OverlayScore(3, 1), OverlayScore(3, 3), OverlayScore(3, 4)),
            callbacks.edits.map { (it as OverlayEdit.Draft).score },
        )
        compose.onNodeWithTag("overlay_report_result").performClick()
        assertEquals(listOf(OverlayAction.SUBMIT_RESULT), callbacks.actions)
    }

    @Test
    fun `only the other player can confirm or dispute`() {
        show(OverlaySample.RESULT_CONFIRM)
        compose.onNodeWithText("Kenji T. reported").assertExists()
        compose.onNodeWithContentDescription("You 1 – 2 Kenji T.").assertExists()
        compose.onNodeWithTag("overlay_confirm_result").performClick()
        compose.onNodeWithTag("overlay_dispute").performClick()
        assertEquals(listOf(OverlayAction.CONFIRM_RESULT, OverlayAction.DISPUTE_RESULT), callbacks.actions)

        next(OverlaySample.RESULT_REPORTED)
        compose.onNodeWithTag("overlay_confirm_result").assertDoesNotExist()
        compose.onNodeWithTag("overlay_dispute").assertDoesNotExist()
        compose.onNodeWithText("Waiting for Kenji T. to confirm…").assertExists()
    }

    @Test
    fun `between games it offers the next one, then waits`() {
        show(OverlaySample.BETWEEN_GAMES_HOST)
        compose.onNodeWithText("Level at 1–1").assertExists()
        compose.onNodeWithText("Play game 3").performClick()
        assertEquals(listOf(OverlayAction.NEXT_GAME), callbacks.actions)
        next(OverlaySample.BETWEEN_GAMES_WAITING)
        compose.onNodeWithTag("overlay_next_game").assertDoesNotExist()
    }

    @Test
    fun `the series ends in words from this player's side`() {
        show(OverlaySample.SERIES_WON)
        compose.onNodeWithText("You win the series 2–1", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("overlay_back_to_arc").performClick()
        assertEquals(1, callbacks.backToArc)
        next(OverlaySample.SERIES_LOST)
        compose.onNodeWithText("Kenji T. wins the series 2–1", useUnmergedTree = true).assertExists()
        next(OverlaySample.SERIES_DRAWN)
        compose.onNodeWithText("Series drawn 1–1", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("overlay_done").performClick()
        assertEquals(listOf(OverlayAction.HIDE_IN_ARC), callbacks.actions)
    }

    @Test
    fun `ending asks inside the panel, and minimizing is something else`() {
        show(OverlaySample.MENU)
        compose.onNodeWithTag("overlay_end_session").performClick()
        next(OverlaySample.END_CONFIRMATION)
        compose.onNodeWithText("End this match?").assertExists()
        compose.onNodeWithTag("overlay_end_session_confirm").performClick()
        compose.onNodeWithText("Keep playing").performClick()
        compose.onNodeWithTag("overlay_minimize").performClick()
        assertEquals(
            listOf(OverlayAction.END_SESSION, OverlayAction.END_SESSION, OverlayAction.COLLAPSE),
            callbacks.actions,
        )
        assertEquals(listOf<OverlayEdit>(OverlayEdit.CancelConfirmation), callbacks.edits)
    }

    @Test
    fun `offline nothing can be sent, and trying again is one tap away`() {
        show(OverlaySample.OFFLINE)
        compose.onNodeWithText("Reconnecting…", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("overlay_confirm_result").assertIsNotEnabled()
        compose.onNodeWithText("Retry").performClick()
        assertEquals(listOf(OverlayAction.RETRY), callbacks.actions)

        next(OverlaySample.ERROR_RATE_LIMITED)
        compose.onNodeWithText("You're doing that too fast. Try again in 40 seconds.", useUnmergedTree = true).assertExists()
    }

    private companion object {
        const val REVEALED = "Room code: 0 0 0 0 0 0 0 0"
    }
}
