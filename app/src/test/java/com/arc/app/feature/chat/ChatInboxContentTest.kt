package com.arc.app.feature.chat

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.arc.app.core.designsystem.ArcTheme
import com.arc.app.core.domain.AppError
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * SCR-16 / SCR-22 UI states (docs/04 §E): loaded rows with preview glyphs,
 * time, unread pill and voice preview; filter chips; search no-results;
 * loading skeletons; empty state; retryable error — on the JVM.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChatInboxContentTest {

    @get:Rule
    val compose = createComposeRule()

    private val captured = mutableListOf<ChatInboxIntent>()

    private fun conversation(
        id: String = "c1",
        name: String = "Adam",
        preview: String = "See you at the match",
        glyph: StatusGlyph = StatusGlyph.READ,
        voice: String? = null,
        time: String = "20:15",
        unread: Int = 0,
    ) = ChatConversationUi(
        id = id,
        name = name,
        initials = name.take(1).uppercase(),
        preview = preview,
        previewGlyph = glyph,
        voiceDurationLabel = voice,
        timeLabel = time,
        unreadCount = unread,
    )

    private fun state(
        isLoading: Boolean = false,
        error: AppError? = null,
        query: String = "",
        filter: ChatInboxFilter = ChatInboxFilter.ALL,
        conversations: List<ChatConversationUi> = emptyList(),
    ) = ChatInboxUiState(
        isLoading = isLoading,
        error = error,
        query = query,
        filter = filter,
        conversations = conversations,
    )

    private fun setContent(s: ChatInboxUiState) {
        compose.setContent {
            ArcTheme {
                ChatInboxContent(
                    state = s,
                    onIntent = { captured += it },
                )
            }
        }
    }

    @Test
    fun loadedRowsShowPreviewTimeAndUnreadPill() {
        setContent(
            state(
                conversations = listOf(
                    conversation(unread = 3),
                    conversation(
                        id = "c2",
                        name = "Momi",
                        voice = "1:31",
                        glyph = StatusGlyph.NONE,
                        time = "21:23",
                    ),
                ),
            ),
        )
        compose.onNodeWithText("Adam").assertExists()
        compose.onNodeWithText("See you at the match").assertExists()
        compose.onNodeWithText("20:15").assertExists()
        compose.onNodeWithContentDescription("3 unread messages").assertExists()
        compose.onNodeWithContentDescription("Read").assertExists()
        compose.onNodeWithText("Voice message (1:31)").performScrollTo().assertExists()
        compose.onNodeWithText("Adam").performClick()
        assertTrue(captured.contains(ChatInboxIntent.OpenConversation("c1")))
    }

    @Test
    fun loadingShowsSkeletonsInsteadOfRows() {
        setContent(state(isLoading = true))
        compose.onNodeWithText("Adam").assertDoesNotExist()
        compose.onNodeWithText("No conversations yet").assertDoesNotExist()
    }

    @Test
    fun emptyStateShowsHowToStart() {
        setContent(state())
        compose.onNodeWithText("No conversations yet").assertExists()
        compose.onNodeWithText(
            "Message an opponent after a match or from any player's profile.",
        ).assertExists()
    }

    @Test
    fun errorStateShowsMessageAndRetry() {
        setContent(state(error = AppError.Network))
        compose.onNodeWithText("Couldn't reach Arc. Check your connection.").assertExists()
        compose.onNodeWithText("Retry").performClick()
        assertTrue(captured.contains(ChatInboxIntent.Retry))
    }

    @Test
    fun searchWithNoMatchesShowsDistinctEmptyAndClearAction() {
        setContent(state(query = "zed", conversations = emptyList()))
        compose.onNodeWithText("No players match \"zed\"").assertExists()
        compose.onNodeWithText("Clear search").performClick()
        assertTrue(captured.contains(ChatInboxIntent.ClearSearch))
    }

    @Test
    fun unreadFilterChipSelectsAndTapsBackToAll() {
        setContent(
            state(
                filter = ChatInboxFilter.UNREAD,
                conversations = listOf(conversation(unread = 2)),
            ),
        )
        compose.onNodeWithText("Unread 2").assertIsSelected()
        compose.onNodeWithText("All").performClick()
        assertTrue(captured.contains(ChatInboxIntent.FilterChanged(ChatInboxFilter.ALL)))
    }
}
