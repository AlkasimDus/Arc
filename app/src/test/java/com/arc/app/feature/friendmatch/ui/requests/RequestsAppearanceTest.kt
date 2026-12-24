package com.arc.app.feature.friendmatch.ui.requests

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.graphics.Color
import com.arc.app.core.designsystem.ArcTheme
import com.arc.app.ui.theme.ArcColors
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** ARC-46 / ARC-48 — selected Create Request options render as selected chips. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RequestsAppearanceTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `default format team ttl match length and substitutions use selected chip state`() {
        compose.setContent {
            ArcTheme(darkTheme = false) {
                RequestsContent(
                    state = RequestsUiState(createDraft = MatchRequestDraft()),
                    currentUserId = null,
                    seriesEnabled = true,
                    onIntent = {},
                    onCreate = {},
                    onAccept = {},
                    onCancel = {},
                    onBack = {},
                )
            }
        }

        compose.onNodeWithTag("create_request_format_single").assertIsSelected()
        assertEquals(Color(0xFFD95800), ArcColors.Orange)
        assertEquals(Color(0xFFFF6B00).copy(alpha = 0.12f), ArcColors.FilterSelectedFill)
        compose.onNodeWithTag("create_request_team_dream_team").assertIsSelected()
        compose.onNodeWithTag("create_request_ttl_15").assertIsSelected()
        compose.onNodeWithTag("create_request_length_10").assertIsSelected()
        compose.onNodeWithTag("create_request_max_subs_5").assertIsSelected()
    }
}
