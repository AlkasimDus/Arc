package com.arc.app.feature.friendmatch.ui.lobby

import com.arc.app.core.designsystem.ArcTheme
import com.arc.app.feature.friendmatch.ui.common.GameAttemptStatusUi
import com.arc.app.feature.friendmatch.ui.common.GameAttemptUi
import com.arc.app.feature.friendmatch.ui.common.JoinMethodUi
import com.arc.app.feature.friendmatch.ui.common.MatchSessionUi
import com.arc.app.feature.friendmatch.ui.common.NotCountedLabel
import com.arc.app.feature.friendmatch.ui.common.ParticipantRoleUi
import com.arc.app.feature.friendmatch.ui.common.PrivateGameCodeUi
import com.arc.app.feature.friendmatch.ui.common.PublicPlayerUi
import com.arc.app.feature.friendmatch.ui.common.SessionStatusUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction

/** ARC-27 — Play check, scoreboard, masked code card, 30s auto-hide, quick chat. */
class LobbyStateTest {

    private val host = PublicPlayerUi(userId = "host-1", displayName = "HostOne")
    private val joiner = PublicPlayerUi(userId = "joiner-1", displayName = "JoinerTwo")

    private fun session(status: SessionStatusUi = SessionStatusUi.READY_CHECK) = MatchSessionUi(
        sessionId = "session-1",
        host = host,
        joiner = joiner,
        status = status,
        seriesFormat = com.arc.app.feature.friendmatch.ui.common.SeriesFormatUi.BO3,
        maxGames = 3,
        winsNeeded = 2,
        currentGameNo = 1,
        expiresAt = "2026-12-19T12:05:00Z",
    )

    private val code = PrivateGameCodeUi(
        sessionId = "session-1",
        gameNo = 1,
        code = "01234567",
        revealedAt = "2026-12-19T12:01:00Z",
    )

    @Test
    fun `revealed code auto hides after 30 seconds and on background`() {
        val revealed = reduceLobby(
            LobbyUiState(session = session(SessionStatusUi.CODE_EXCHANGE), currentUserId = "joiner-1"),
            LobbyIntent.CodeRevealed(code, nowMillis = 10_000L),
        )
        assertEquals("01234567", visibleRevealedCode(revealed, 10_000L)?.code)
        assertEquals("01234567", visibleRevealedCode(revealed, 39_999L)?.code)
        assertNull(visibleRevealedCode(revealed, 40_000L))
        assertNull(visibleRevealedCode(reduceLobby(revealed, LobbyIntent.Backgrounded), 10_000L))
    }

    @Test
    fun `role gates host code entry joiner reveal and pre-code removal`() {
        val hostState = LobbyUiState(session = session(SessionStatusUi.READY_CHECK), currentUserId = "host-1")
        assertTrue(canRemoveParticipant(hostState))
        val revealedHost = hostState.copy(overlayPromptShown = true, revealedCode = code, revealedAtMillis = 1L)
        assertFalse(canRemoveParticipant(revealedHost))

        val hostExchange = hostState.copy(session = session(SessionStatusUi.CODE_EXCHANGE))
        assertTrue(canSetCode(hostExchange))
        assertEquals("Enter exactly 8 digits, keeping leading zeroes.", validateHostCode("1234 5678", null))

        val joinerExchange = hostState.copy(session = session(SessionStatusUi.CODE_EXCHANGE), currentUserId = "joiner-1")
        assertTrue(canRevealCode(joinerExchange))
        assertFalse(canSetCode(joinerExchange))
        assertEquals("•••• ••••", maskGameCode())
    }

    @Test
    fun `confirmation dispute and void results are visibly not counted`() {
        val pending = GameAttemptUi(
            status = GameAttemptStatusUi.RESULT_PENDING,
            hostScore = 2,
            joinerScore = 1,
            submittedBy = "host-1",
        )
        val state = LobbyUiState(
            session = session(SessionStatusUi.RESULT_PENDING),
            attempt = pending,
            currentUserId = "joiner-1",
        )
        assertTrue(canConfirmOrDispute(state))
        assertTrue(resultFeedback(state)!!.contains(NotCountedLabel))
        assertFalse(pending.isCounted)
        val void = pending.copy(status = GameAttemptStatusUi.VOID, voidedAt = "2026-12-19T12:10:00Z")
        assertTrue(attemptDisplayLabel(void).contains(NotCountedLabel))
        assertTrue(resultFeedback(state.copy(attempt = void))!!.contains(NotCountedLabel))
    }

    @Test
    fun `own proposal cannot be confirmed and quick chat presets contain no secrets`() {
        val own = LobbyUiState(
            session = session(SessionStatusUi.RESULT_PENDING),
            attempt = GameAttemptUi(status = GameAttemptStatusUi.RESULT_PENDING, submittedBy = "host-1"),
            currentUserId = "host-1",
        )
        assertFalse(canConfirmOrDispute(own))
        assertTrue(PresetQuickChat.isNotEmpty())
        assertTrue(PresetQuickChat.none { it.contains("01234567") })
        assertEquals(
            listOf("Ready when you are"),
            reduceLobby(own, LobbyIntent.QuickChatSelected("Ready when you are")).quickChat,
        )
    }

    @Test
    fun `join method toggles between overlay and manual without blocking fallback`() {
        val state = reduceLobby(
            LobbyUiState(currentUserId = "joiner-1"),
            LobbyIntent.SetJoinMethod(JoinMethodUi.OVERLAY, "key-1"),
        )
        assertEquals(JoinMethodUi.OVERLAY, state.joinMethod)
        assertEquals(JoinMethodUi.MANUAL, reduceLobby(state, LobbyIntent.SetJoinMethod(JoinMethodUi.MANUAL, "key-2")).joinMethod)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MatchLobbyContentTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `scoreboard ready check and play button render`() {
        val intents = mutableListOf<LobbyIntent>()
        compose.setContent {
            ArcTheme {
                MatchLobbyContent(
                    state = LobbyUiState(
                        isLoading = false,
                        session = MatchSessionUi(
                            sessionId = "session-1",
                            host = PublicPlayerUi(userId = "host-1", displayName = "HostOne"),
                            joiner = PublicPlayerUi(userId = "joiner-1", displayName = "JoinerTwo"),
                            status = SessionStatusUi.READY_CHECK,
                            seriesFormat = com.arc.app.feature.friendmatch.ui.common.SeriesFormatUi.BO3,
                            maxGames = 3,
                            winsNeeded = 2,
                        ),
                        currentUserId = "host-1",
                    ),
                    overlayPermissionGranted = false,
                    efootballConfigured = false,
                    onIntent = { intents += it },
                    onServerIntent = { intents += it },
                    onOpenOverlayOnboarding = {},
                    onOpenSafety = { _, _ -> },
                    onBack = {},
                )
            }
        }
        compose.onNodeWithText("BEST OF 3 · FIRST TO 2").assertExists()
        compose.onNodeWithText("Game 1 of 3").assertExists()
        compose.onNodeWithText("You").assertExists()
        compose.onNodeWithText("JoinerTwo").assertExists()
        compose.onNodeWithContentDescription("Series progress: 0 host wins, 0 joiner wins; game 1 of 3").assertExists()
        compose.onNodeWithContentDescription("Ready check status").assertExists()
        compose.onNodeWithContentDescription("Mark yourself ready to play").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil { intents.any { it is LobbyIntent.SetReady && it.ready } }
        compose.onNodeWithText("Ready when you are").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil { intents.any { it is LobbyIntent.QuickChatSelected } }
    }

    @Test
    fun `masked fallback code card reveals on demand`() {
        val intents = mutableListOf<LobbyIntent>()
        compose.setContent {
            ArcTheme {
                MatchLobbyContent(
                    state = LobbyUiState(
                        isLoading = false,
                        session = MatchSessionUi(
                            sessionId = "session-1",
                            host = PublicPlayerUi(userId = "host-1", displayName = "HostOne"),
                            joiner = PublicPlayerUi(userId = "joiner-1", displayName = "JoinerTwo"),
                            status = SessionStatusUi.CODE_EXCHANGE,
                        ),
                        currentUserId = "joiner-1",
                        joinMethod = JoinMethodUi.MANUAL,
                    ),
                    overlayPermissionGranted = false,
                    efootballConfigured = false,
                    onIntent = { intents += it },
                    onServerIntent = { intents += it },
                    onOpenOverlayOnboarding = {},
                    onOpenSafety = { _, _ -> },
                    onBack = {},
                )
            }
        }
        compose.onNodeWithText("•••• ••••").assertExists()
        compose.onNodeWithText("Reveal code").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil { intents.any { it is LobbyIntent.RevealCode } }
        compose.onNodeWithText("I'm in the room").assertExists()
    }
}
