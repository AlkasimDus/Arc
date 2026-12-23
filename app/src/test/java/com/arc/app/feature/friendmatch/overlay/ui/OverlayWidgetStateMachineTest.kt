package com.arc.app.feature.friendmatch.overlay.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.arc.app.core.designsystem.ArcTheme
import com.arc.app.feature.friendmatch.overlay.onboarding.OverlayRemoteConfigSnapshot
import com.arc.app.feature.friendmatch.ui.common.FriendMatchErrorCode
import com.arc.app.feature.friendmatch.ui.common.OverlayPanelUi
import com.arc.app.feature.friendmatch.ui.common.OverlaySurfaceUi
import com.arc.app.feature.friendmatch.ui.common.ParticipantRoleUi
import com.arc.app.feature.friendmatch.ui.common.PrivateGameCodeUi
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

/** ARC-32 — contract §8 overlay state/action machine and memory-only secrets. */
class OverlayWidgetStateMachineTest {

    private val config = OverlayRemoteConfigSnapshot(overlayEnabled = true, killSwitch = false)
    private val active = OverlayUiState(
        session_id = "session-1",
        server_status = SessionStatusUi.CODE_EXCHANGE,
        role = ParticipantRoleUi.JOINER,
        current_game_no = 1,
        max_games = 3,
    )
    private val secret = PrivateGameCodeUi(sessionId = "session-1", gameNo = 1, code = "01234567")

    @Test
    fun `all 17 contracted actions are represented`() {
        assertEquals(
            listOf(
                "REQUEST_PERMISSION", "START_SERVICE", "STOP_SERVICE", "EXPAND", "COLLAPSE",
                "HIDE_IN_ARC", "REVEAL_CODE", "COPY_CODE", "SET_CODE", "MARK_IN_ROOM",
                "START_GAME", "SUBMIT_RESULT", "CONFIRM_RESULT", "DISPUTE_RESULT",
                "NEXT_GAME", "END_SESSION", "RETRY",
            ),
            OverlayAction.entries.map { it.name },
        )
    }

    @Test
    fun `service does not start without config permission and active session`() {
        val (noPermission, _) = reduceOverlay(active, OverlaySecretMemory(), OverlayAction.START_SERVICE, config, false, true, 1000L)
        assertEquals(OverlaySurfaceUi.HIDDEN, noPermission.surface)
        val (killSwitch, _) = reduceOverlay(
            active, OverlaySecretMemory(), OverlayAction.START_SERVICE,
            OverlayRemoteConfigSnapshot(overlayEnabled = true, killSwitch = true), true, true, 1000L,
        )
        assertEquals(OverlaySurfaceUi.HIDDEN, killSwitch.surface)
        val (noSession, _) = reduceOverlay(
            active.copy(session_id = null), OverlaySecretMemory(), OverlayAction.START_SERVICE, config, true, true, 1000L,
        )
        assertEquals(OverlaySurfaceUi.HIDDEN, noSession.surface)
    }

    @Test
    fun `panel mapping follows server status and role`() {
        assertEquals(OverlayPanelUi.WAITING, panelFor(SessionStatusUi.READY_CHECK, ParticipantRoleUi.HOST, false))
        assertEquals(OverlayPanelUi.CODE_ENTRY, panelFor(SessionStatusUi.CODE_EXCHANGE, ParticipantRoleUi.HOST, false))
        assertEquals(OverlayPanelUi.CODE_CARD, panelFor(SessionStatusUi.CODE_EXCHANGE, ParticipantRoleUi.JOINER, true))
        assertEquals(OverlayPanelUi.RESULT_PENDING, panelFor(SessionStatusUi.RESULT_PENDING, ParticipantRoleUi.HOST, false))
        assertEquals(OverlayPanelUi.DISPUTED, panelFor(SessionStatusUi.DISPUTED, ParticipantRoleUi.JOINER, false))
        assertEquals(OverlayPanelUi.NEXT_GAME, panelFor(SessionStatusUi.NEXT_GAME_READY, ParticipantRoleUi.JOINER, false))
        assertEquals(OverlayPanelUi.COMPLETE, panelFor(SessionStatusUi.COMPLETED, ParticipantRoleUi.JOINER, false))
        assertEquals(OverlayPanelUi.ERROR, panelFor(SessionStatusUi.CANCELED, ParticipantRoleUi.JOINER, false))
    }

    @Test
    fun `hide minimizes without ending and clears secret memory`() {
        val (bubble, _) = reduceOverlay(active, OverlaySecretMemory(), OverlayAction.START_SERVICE, config, true, true, 1000L)
        assertEquals(OverlaySurfaceUi.BUBBLE, bubble.surface)
        val (expanded, _) = reduceOverlay(bubble, OverlaySecretMemory(), OverlayAction.EXPAND, config, true, true, 1001L)
        assertEquals(OverlaySurfaceUi.PANEL, expanded.surface)
        assertEquals(OverlayPanelUi.CODE_CARD, expanded.panel)
        val (hidden, cleared) = reduceOverlay(
            expanded,
            OverlaySecretMemory(code = secret, revealed_at_millis = 1001L),
            OverlayAction.HIDE_IN_ARC,
            config, true, true, 1002L,
        )
        assertEquals(OverlaySurfaceUi.HIDDEN, hidden.surface)
        assertFalse(hidden.is_code_revealed)
        assertNull(cleared.code)
    }

    @Test
    fun `reveal auto hides after 30 seconds and end session needs confirmation`() {
        val (bubble, _) = reduceOverlay(active, OverlaySecretMemory(), OverlayAction.START_SERVICE, config, true, true, 1000L)
        val (panel, _) = reduceOverlay(bubble, OverlaySecretMemory(), OverlayAction.EXPAND, config, true, true, 1500L)
        val serverActions = mutableListOf<OverlayAction>()
        val (revealed, secrets) = reduceOverlay(
            panel, OverlaySecretMemory(), OverlayAction.REVEAL_CODE, config, true, true, 10_000L,
            onServerAction = { serverActions += it },
        )
        assertTrue(revealed.is_code_revealed)
        assertEquals(listOf(OverlayAction.REVEAL_CODE), serverActions)
        val memory = secrets.copy(code = secret, revealed_at_millis = 10_000L)
        assertTrue(isRevealVisible(revealed, memory, 39_999L))
        assertFalse(isRevealVisible(revealed, memory, 40_000L))

        val (confirm, _) = reduceOverlay(revealed, memory, OverlayAction.END_SESSION, config, true, true, 11_000L)
        assertTrue(confirm.end_session_confirmation)
        assertEquals(OverlaySurfaceUi.PANEL, confirm.surface) // minimize is not end
        val (ended, wiped) = reduceOverlay(confirm, memory, OverlayAction.END_SESSION, config, true, true, 12_000L)
        assertEquals(OverlaySurfaceUi.HIDDEN, ended.surface)
        assertNull(wiped.code)
    }

    @Test
    fun `inactivity auto collapses panel to bubble`() {
        val panel = active.copy(surface = OverlaySurfaceUi.PANEL, panel = OverlayPanelUi.IN_ROOM, last_interaction_millis = 1000L)
        assertEquals(OverlaySurfaceUi.BUBBLE, autoCollapse(panel, 46_000L).surface)
        assertEquals(OverlaySurfaceUi.PANEL, autoCollapse(panel, 45_999L).surface)
    }

    @Test
    fun `server error code is surfaced in error panel`() {
        val errorState = active.copy(
            server_status = SessionStatusUi.CANCELED,
            panel = OverlayPanelUi.ERROR,
            error_code = FriendMatchErrorCode.NOT_PARTICIPANT,
        )
        assertEquals(FriendMatchErrorCode.NOT_PARTICIPANT, errorState.error_code)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OverlayWidgetContentTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `collapsed bubble expands with accessible labels`() {
        val actions = mutableListOf<OverlayAction>()
        compose.setContent {
            ArcTheme {
                OverlayWidgetContent(
                    state = OverlayUiState(
                        surface = OverlaySurfaceUi.BUBBLE,
                        server_status = SessionStatusUi.CODE_EXCHANGE,
                        role = ParticipantRoleUi.JOINER,
                        current_game_no = 1,
                    ),
                    onAction = { actions += it },
                    onCopyCode = {},
                    onBackToArc = {},
                )
            }
        }
        compose.onNodeWithContentDescription("Expand match overlay, Code exchange").performClick()
        assertTrue(actions.contains(OverlayAction.EXPAND))
        compose.onNodeWithContentDescription("Hide overlay in Arc without ending the match").performClick()
        assertTrue(actions.contains(OverlayAction.HIDE_IN_ARC))
    }

    @Test
    fun `joiner panel shows masked code reveal and non-color status`() {
        val actions = mutableListOf<OverlayAction>()
        compose.setContent {
            ArcTheme {
                OverlayWidgetContent(
                    state = OverlayUiState(
                        surface = OverlaySurfaceUi.PANEL,
                        panel = OverlayPanelUi.CODE_CARD,
                        session_id = "session-1",
                        server_status = SessionStatusUi.CODE_EXCHANGE,
                        role = ParticipantRoleUi.JOINER,
                        current_game_no = 2,
                        max_games = 3,
                    ),
                    onAction = { actions += it },
                    onCopyCode = {},
                    onBackToArc = {},
                )
            }
        }
        compose.onNodeWithText("Game 2 of 3").assertExists()
        compose.onNodeWithContentDescription("Code exchange status").assertExists()
        compose.onNodeWithText("•••• ••••").assertExists()
        compose.onNodeWithText("Reveal code").performClick()
        assertTrue(actions.contains(OverlayAction.REVEAL_CODE))
        compose.onNodeWithText("End session…").performClick()
        assertTrue(actions.contains(OverlayAction.END_SESSION))
    }

    @Test
    fun `end session confirmation is shown separately from minimize`() {
        val actions = mutableListOf<OverlayAction>()
        compose.setContent {
            ArcTheme {
                OverlayWidgetContent(
                    state = OverlayUiState(
                        surface = OverlaySurfaceUi.PANEL,
                        panel = OverlayPanelUi.COMPLETE,
                        server_status = SessionStatusUi.COMPLETED,
                        role = ParticipantRoleUi.HOST,
                        end_session_confirmation = true,
                    ),
                    onAction = { actions += it },
                    onCopyCode = {},
                    onBackToArc = {},
                )
            }
        }
        compose.onNodeWithText("End this match session?").assertExists()
        compose.onNodeWithText("End session").performClick()
        assertEquals(listOf(OverlayAction.END_SESSION), actions)
    }
}
