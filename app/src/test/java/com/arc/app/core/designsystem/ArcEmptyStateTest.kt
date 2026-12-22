package com.arc.app.core.designsystem

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Stage 9b — first Robolectric UI test: the shared empty-state component
 * (docs/04 §empty/loading/error states) renders title + body on the JVM,
 * giving us a CI-style UI suite without a device (PRD release criterion 2).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ArcEmptyStateTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun rendersTitleAndBody() {
        compose.setContent {
            ArcEmptyState(
                icon = Icons.Filled.Star,
                title = "No tournaments yet",
                body = "Create the first bracket or browse open tournaments to join.",
            )
        }
        compose.onNodeWithText("No tournaments yet").assertExists()
        compose.onNodeWithText("Create the first bracket or browse open tournaments to join.")
            .assertExists()
    }

    @Test
    fun rendersDifferentContent() {
        compose.setContent {
            ArcEmptyState(
                icon = Icons.Filled.Star,
                title = "Custom title",
                body = "Custom body text.",
            )
        }
        compose.onNodeWithText("Custom title").assertExists()
        compose.onNodeWithText("Custom body text.").assertExists()
    }
}
