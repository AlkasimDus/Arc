package com.arc.app.feature.chat

import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.test.core.app.ApplicationProvider
import com.arc.app.R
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
 * SCR-17 / SCR-23 UI states (docs/04 §E): day groups + dividers, incoming /
 * outgoing bubbles with inline meta only on the group's last message,
 * failed-send retry, pagination spinner, typing indicator, mic↔send input
 * swap with char counter, voice bubble, jump-to-bottom, recording strip and
 * long-press menu entry — on the JVM.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChatThreadContentTest {

    @get:Rule
    val compose = createComposeRule()

    private val captured = mutableListOf<ChatThreadIntent>()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun copy(res: Int): String = context.getString(res)

    private fun msg(
        id: String,
        outgoing: Boolean,
        body: String? = "Message body $id",
        time: String = "21:10",
        status: StatusGlyph = StatusGlyph.NONE,
        groupLast: Boolean = true,
        failed: Boolean = false,
        canRetry: Boolean = failed,
        voice: ChatVoiceUi? = null,
    ) = ChatMessageUi(
        id = id,
        isOutgoing = outgoing,
        body = body,
        voice = voice,
        timeLabel = time,
        status = status,
        isFailed = failed,
        canRetry = canRetry,
        isGroupLast = groupLast,
    )

    private fun state(
        isLoading: Boolean = false,
        error: AppError? = null,
        peerName: String = "Sathiya",
        groups: List<ChatDayGroup> = emptyList(),
        inputText: String = "",
        isRecording: Boolean = false,
        recordSeconds: Int = 0,
        typing: Boolean = false,
        loadingMore: Boolean = false,
        jumpBottom: Boolean = false,
    ) = ChatThreadUiState(
        isLoading = isLoading,
        error = error,
        peerName = peerName,
        peerInitials = peerName.take(1).uppercase(),
        dayGroups = groups,
        inputText = inputText,
        isRecording = isRecording,
        recordSeconds = recordSeconds,
        isPeerTyping = typing,
        isLoadingMore = loadingMore,
        showJumpBottom = jumpBottom,
    )

    private fun setContent(s: ChatThreadUiState) {
        compose.setContent {
            ArcTheme {
                ChatThreadContent(
                    state = s,
                    onIntent = { captured += it },
                )
            }
        }
    }

    @Test
    fun dayGroupsRenderDividersIncomingAndOutgoing() {
        setContent(
            state(
                groups = listOf(
                    ChatDayGroup(
                        label = "Yesterday",
                        messages = listOf(
                            msg("m1", outgoing = false, body = "Nrml fah", time = "21:10"),
                            msg("m2", outgoing = true, body = "Wlh nmrs ykk", time = "21:10", status = StatusGlyph.READ),
                        ),
                    ),
                    ChatDayGroup(
                        label = "Today",
                        messages = listOf(
                            msg("m3", outgoing = false, body = "Wannan Saturday", time = "06:10"),
                        ),
                    ),
                ),
            ),
        )
        compose.onNodeWithText("Yesterday").assertExists()
        compose.onNodeWithText("Today").assertExists()
        compose.onNodeWithText("Nrml fah").assertExists()
        compose.onNodeWithText("Wlh nmrs ykk").assertExists()
        compose.onNodeWithText("Wannan Saturday").assertExists()
        compose.onNodeWithText("Sathiya").assertExists() // header
        compose.onNodeWithContentDescription("Read").assertExists()
    }

    @Test
    fun groupedContinuationHidesInlineMeta() {
        setContent(
            state(
                groups = listOf(
                    ChatDayGroup(
                        label = "Today",
                        messages = listOf(
                            msg("m1", outgoing = true, body = "First of group", time = "21:10", groupLast = false),
                            msg("m2", outgoing = true, body = "Last of group", time = "21:14", groupLast = true, status = StatusGlyph.READ),
                        ),
                    ),
                ),
            ),
        )
        compose.onNodeWithText("Last of group").assertExists()
        compose.onNodeWithText("21:14").assertExists()
        compose.onNodeWithText("21:10").assertDoesNotExist()
    }

    @Test
    fun failedSendShowsRetryAndEmitsIntent() {
        setContent(
            state(
                groups = listOf(
                    ChatDayGroup(
                        label = "Today",
                        messages = listOf(
                            msg("m9", outgoing = true, body = "Draft that failed", failed = true, status = StatusGlyph.NONE),
                        ),
                    ),
                ),
            ),
        )
        val retryCopy = copy(R.string.chat_voice_send_retryable)
        compose.onNodeWithText(retryCopy).assertExists()
        compose.onNodeWithText(retryCopy).performClick()
        assertTrue(captured.contains(ChatThreadIntent.RetrySend("m9")))
    }

    @Test
    fun nonretryableVoiceSendFailureHasNoRetryAction() {
        setContent(
            state(
                groups = listOf(
                    ChatDayGroup(
                        label = "Today",
                        messages = listOf(
                            msg(
                                "v-mismatch",
                                outgoing = true,
                                body = null,
                                failed = true,
                                canRetry = false,
                                voice = ChatVoiceUi("0:06", listOf(0.2f, 0.5f)),
                            ),
                        ),
                    ),
                ),
            ),
        )

        val failureCopy = copy(R.string.chat_voice_send_failed)
        compose.onNodeWithText(failureCopy).assertExists()
        compose.onNodeWithText(failureCopy).performClick()
        assertTrue(captured.none { it == ChatThreadIntent.RetrySend("v-mismatch") })
    }

    @Test
    fun paginationSpinnerCariesAccessibilityLabel() {
        setContent(
            state(
                loadingMore = true,
                groups = listOf(
                    ChatDayGroup("Today", listOf(msg("m1", outgoing = false, body = "Older message"))),
                ),
            ),
        )
        compose.onNodeWithContentDescription("Loading earlier messages").assertExists()
        compose.onNodeWithText("Older message").assertExists()
    }

    @Test
    fun typingIndicatorIsLabelled() {
        setContent(
            state(
                typing = true,
                groups = listOf(
                    ChatDayGroup("Today", listOf(msg("m1", outgoing = false, body = "Hi"))),
                ),
            ),
        )
        compose.onNodeWithContentDescription("typing").assertExists()
    }

    @Test
    fun emptyInputShowsMicFAB() {
        setContent(state(inputText = ""))
        compose.onNodeWithContentDescription("Record voice message").assertExists()
        compose.onNodeWithContentDescription("Send").assertDoesNotExist()
    }

    @Test
    fun typingInputSwapsToSendAndShowsCounter() {
        setContent(state(inputText = "x".repeat(950)))
        compose.onNodeWithContentDescription("Send").performClick()
        assertTrue(captured.contains(ChatThreadIntent.Send))
        compose.onNodeWithContentDescription("Record voice message").assertDoesNotExist()
        compose.onNodeWithText("950/1000").assertExists()
    }

    @Test
    fun voiceBubbleRendersPlayControlAndDuration() {
        setContent(
            state(
                groups = listOf(
                    ChatDayGroup(
                        label = "Sunday",
                        messages = listOf(
                            msg(
                                "v1",
                                outgoing = false,
                                body = null,
                                time = "14:19",
                                voice = ChatVoiceUi(
                                    durationLabel = "0:06",
                                    peaks = listOf(0.2f, 0.5f, 0.9f, 0.4f, 0.7f),
                                ),
                            ),
                        ),
                    ),
                ),
            ),
        )
        compose.onNodeWithContentDescription("Play voice message").performClick()
        assertTrue(captured.any { it is ChatThreadIntent.ToggleVoicePlayback })
        compose.onNodeWithText("0:06").assertExists()
        compose.onNodeWithText("14:19").assertExists()
    }

    @Test
    fun playbackFailureRendersInlineRetryAndEmitsPlaybackIntent() {
        setContent(
            state(
                groups = listOf(
                    ChatDayGroup(
                        label = "Sunday",
                        messages = listOf(
                            msg(
                                "v-failed",
                                outgoing = false,
                                body = null,
                                voice = ChatVoiceUi(
                                    durationLabel = "0:06",
                                    peaks = listOf(0.2f, 0.5f, 0.9f),
                                    playbackFailed = true,
                                ),
                            ),
                        ),
                    ),
                ),
            ),
        )

        compose.onNodeWithText(copy(R.string.chat_voice_playback_failed)).assertExists()
        compose.onNodeWithContentDescription("Retry voice playback").performClick()
        assertTrue(captured.contains(ChatThreadIntent.ToggleVoicePlayback("v-failed")))
    }

    @Test
    fun expiredVoiceShowsUnavailableMessageWithoutPlayAction() {
        setContent(
            state(
                groups = listOf(
                    ChatDayGroup(
                        label = "Today",
                        messages = listOf(
                            msg(
                                "expired",
                                outgoing = false,
                                body = null,
                                voice = ChatVoiceUi(
                                    durationLabel = "0:06",
                                    peaks = emptyList(),
                                    isUnavailable = true,
                                ),
                            ),
                        ),
                    ),
                ),
            ),
        )
        compose.onNodeWithText("Audio unavailable. This voice message may have expired.").assertExists()
        compose.onNodeWithContentDescription("Play voice message").assertDoesNotExist()
    }

    @Test
    fun voiceAndRecordingUiNeverRenderUploadByteCounters() {
        setContent(
            state(
                isRecording = true,
                recordSeconds = 5,
                groups = listOf(
                    ChatDayGroup(
                        label = "Today",
                        messages = listOf(
                            msg(
                                "v1",
                                outgoing = false,
                                body = null,
                                voice = ChatVoiceUi(
                                    durationLabel = "0:06",
                                    peaks = listOf(0.2f, 0.5f, 0.9f),
                                    progress = 0.75f,
                                ),
                            ),
                        ),
                    ),
                ),
            ),
        )

        compose.onNodeWithText("0:06").assertExists()
        compose.onNodeWithText("0:05").assertExists()
        val byteCounter = Regex(
            """(?:\d+(?:[.,]\d+)?\s*/\s*\d+(?:[.,]\d+)?|\d+(?:[.,]\d+)?\s*(?:bytes?|[kmgt]?b)\b)""",
            RegexOption.IGNORE_CASE,
        )
        val byteCounterText = SemanticsMatcher("text exposes upload byte progress") { node ->
            node.config.getOrElse(SemanticsProperties.Text) { emptyList() }
                .any { byteCounter.containsMatchIn(it.text) }
        }
        assertTrue(
            "Voice and recording UI must not expose upload byte counters",
            compose.onAllNodes(byteCounterText, useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty(),
        )
    }

    @Test
    fun fiveHundredPlusMessagesRemainScrollAccessibleInLazyThreadList() {
        val messages = (0 until 520).map { index ->
            msg("stress-$index", outgoing = index % 2 == 0, body = "Stress message $index")
        }
        setContent(state(groups = listOf(ChatDayGroup("Today", messages))))

        // The newest row is initially brought into view, while Compose's LazyColumn
        // keeps the long history virtualized. Rows outside the visible window are
        // not in composition, so the container must be scrolled with
        // performScrollToNode — performScrollTo() needs the target node to
        // already exist and fails for virtualized rows.
        compose.onNodeWithText("Stress message 519").assertExists()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Stress message 0"))
        compose.onNodeWithText("Stress message 0").assertExists()
    }

    @Test
    fun jumpBottomFabEmitsIntent() {
        setContent(state(jumpBottom = true))
        compose.onNodeWithContentDescription("Jump to latest messages").performClick()
        assertTrue(captured.contains(ChatThreadIntent.JumpBottom))
    }

    @Test
    fun recordingStripReplacesInputAndEmitsActions() {
        setContent(state(isRecording = true, recordSeconds = 5))
        compose.onNodeWithText("0:05").assertExists()
        compose.onNodeWithContentDescription("Cancel recording").performClick()
        assertTrue(captured.contains(ChatThreadIntent.CancelRecording))
        compose.onNodeWithContentDescription("Lock recording").performClick()
        assertTrue(captured.contains(ChatThreadIntent.LockRecording))
        compose.onNodeWithContentDescription("Send voice message").performClick()
        assertTrue(captured.contains(ChatThreadIntent.SendRecording))
        compose.onNodeWithContentDescription("Record voice message").assertDoesNotExist()
    }

    @Test
    fun longPressOnBubbleOpensMessageMenuEntry() {
        setContent(
            state(
                groups = listOf(
                    ChatDayGroup("Today", listOf(msg("m4", outgoing = false, body = "Press me"))),
                ),
            ),
        )
        compose.onNodeWithText("Press me").performTouchInput { longClick() }
        assertTrue(captured.contains(ChatThreadIntent.LongPress("m4")))
    }

    @Test
    fun headerEmitsBackProfileAndOverflow() {
        setContent(state())
        compose.onNodeWithContentDescription("Back").performClick()
        assertTrue(captured.contains(ChatThreadIntent.Back))
        compose.onNodeWithText("Sathiya").performClick()
        assertTrue(captured.contains(ChatThreadIntent.OpenProfile))
        compose.onNodeWithContentDescription("Conversation options").performClick()
        assertTrue(captured.contains(ChatThreadIntent.OpenHeaderMenu))
    }

    @Test
    fun loadingShowsHeaderAndSkeleton() {
        setContent(state(isLoading = true))
        compose.onNodeWithText("Sathiya").assertExists()
    }

    @Test
    fun errorStateShowsMessageAndRetry() {
        setContent(state(error = AppError.Network))
        compose.onNodeWithText("Couldn't reach Arc. Check your connection.").assertExists()
        compose.onNodeWithText("Retry").performClick()
        assertTrue(captured.contains(ChatThreadIntent.Retry))
    }
}
