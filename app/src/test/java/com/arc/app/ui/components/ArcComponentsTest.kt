package com.arc.app.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.arc.app.feature.friendmatch.ui.common.SeriesFormatUi
import com.arc.app.ui.theme.ArcTheme
import com.arc.app.ui.theme.ArcTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** ARC-44 — focused component tests for Arc palette, states and narrow-screen reflow. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ArcComponentsTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `primary and tonal buttons expose labels and click actions`() {
        val clicks = mutableListOf<String>()
        compose.setContent {
            ArcTheme {
                Column {
                    ArcButton(text = "Create room", onClick = { clicks += "primary" })
                    ArcButton(
                        text = "Join",
                        onClick = { clicks += "tonal" },
                        variant = ArcButtonVariant.TONAL_ORANGE,
                        a11yLabel = "Join KatsinaHost's room",
                    )
                }
            }
        }
        compose.onNodeWithText("Create room").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithContentDescription("Join KatsinaHost's room").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf("primary", "tonal"), clicks)
    }

    @Test
    fun `format chips and status pills carry accessible non-color labels`() {
        compose.setContent {
            ArcTheme {
                Column {
                    FormatChip(format = SeriesFormatUi.BO5)
                    StatusPill(label = "LIVE", tone = ArcTone.CYAN)
                    ResultPill(result = 'W')
                }
            }
        }
        compose.onNodeWithContentDescription("BEST OF 5 · FIRST TO 3 format").assertExists()
        compose.onNodeWithContentDescription("LIVE status").assertExists()
        compose.onNodeWithText("W").assertExists()
    }

    @Test
    fun `code input preserves leading zeroes and code display masks by default`() {
        assertEquals("0012 3456", formatCodeGrouped("00123456"))
        assertEquals("•••• ••••", maskCode())
        compose.setContent {
            ArcTheme {
                Column {
                    CodeInput(value = "00123456", onValueChange = {})
                    CodeDisplay(code = "00123456", revealed = false, onReveal = {})
                    CodeDisplay(code = "00123456", revealed = true, countdownSeconds = 30, copied = true, onCopy = {})
                }
            }
        }
        compose.onNodeWithContentDescription("Room code hidden, double tap to reveal").assertExists()
        compose.onNodeWithContentDescription("Room code 0012 3456").assertExists()
        compose.onNodeWithText("Copied ✓").assertExists()
    }

    @Test
    fun `stat ring and listing rule tags stay single line on narrow screens`() {
        compose.setContent {
            ArcTheme {
                Column(modifier = Modifier.width(320.dp)) {
                    StatRing(percent = 0.6f, centerLabel = "60%")
                    ListingCard(
                        hostName = "KatsinaHost",
                        hostHandle = "@katsina",
                        format = SeriesFormatUi.BO3,
                        ruleTags = listOf("Dream Team", "6 min", "Extra time", "Penalties", "3 subs"),
                        countdownLabel = "12:48",
                        ttlProgress = 0.7f,
                        hasPassword = true,
                        isJoining = false,
                        onJoin = {},
                    )
                }
            }
        }
        compose.onNodeWithContentDescription("Win rate 60 percent").assertExists()
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("30 min").assertDoesNotExist()
        compose.onNodeWithText("6 min").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action ->
            assertTrue(action(layouts))
        }
        assertEquals(1, layouts.single().lineCount)
    }
}
