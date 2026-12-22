package com.arc.app.feature.chat

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.arc.app.core.designsystem.ArcTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * SCR-25 chat confirm dialogs (docs/04 §E): Block (FR-CH-04), Report
 * (FR-CH-05, no tipping-off), Discard draft — render + confirm/dismiss.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChatDialogsTest {

    @get:Rule
    val compose = createComposeRule()

    private var confirmed = false
    private var dismissed = false

    private fun reset() {
        confirmed = false
        dismissed = false
    }

    @Test
    fun blockDialogConfirmsAndDismisses() {
        reset()
        compose.setContent {
            ArcTheme {
                ChatBlockDialog(
                    name = "Adam",
                    onConfirm = { confirmed = true },
                    onDismiss = { dismissed = true },
                )
            }
        }
        compose.onNodeWithText("Block Adam?").assertExists()
        compose.onNodeWithText(
            "They won't be able to message you and this conversation will be hidden.",
        ).assertExists()
        compose.onNodeWithText("Cancel").performClick()
        assertTrue(dismissed && !confirmed)
        compose.onNodeWithText("Block").performClick()
        assertTrue(confirmed)
    }

    @Test
    fun reportDialogUsesNeutralCopyAndConfirms() {
        reset()
        compose.setContent {
            ArcTheme {
                ChatReportDialog(
                    onConfirm = { confirmed = true },
                    onDismiss = { dismissed = true },
                )
            }
        }
        compose.onNodeWithText("Report this message?").assertExists()
        compose.onNodeWithText(
            "Our moderators will review it. The other player won't know.",
        ).assertExists()
        compose.onNodeWithText("Report").performClick()
        assertTrue(confirmed)
        assertTrue(!dismissed)
    }

    @Test
    fun discardDraftDialogKeepsOrDiscards() {
        reset()
        compose.setContent {
            ArcTheme {
                ChatDiscardDraftDialog(
                    onConfirm = { confirmed = true },
                    onDismiss = { dismissed = true },
                )
            }
        }
        compose.onNodeWithText("Discard draft?").assertExists()
        compose.onNodeWithText("Your message won't be sent.").assertExists()
        compose.onNodeWithText("Keep editing").performClick()
        assertTrue(dismissed && !confirmed)
        compose.onNodeWithText("Discard").performClick()
        assertTrue(confirmed)
    }
}
