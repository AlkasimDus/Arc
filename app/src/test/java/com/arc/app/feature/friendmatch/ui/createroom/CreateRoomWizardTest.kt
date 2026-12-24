package com.arc.app.feature.friendmatch.ui.createroom

import com.arc.app.core.designsystem.ArcTheme
import com.arc.app.feature.friendmatch.ui.common.PlatformUi
import com.arc.app.feature.friendmatch.ui.common.formatGameCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult

/** ARC-29 — 3-step wizard, numeric 8-digit code, TTL 5..30, duplicate guard. */
class CreateRoomWizardTest {

    private fun confirmedState() = CreateRoomWizardState(platformConfirmed = true)

    @Test
    fun `setup advances to rules and platform is confirmed before publish`() {
        val advanced = reduceCreateRoom(CreateRoomWizardState(), CreateRoomIntent.Next)
        assertEquals(CreateRoomStep.RULES, advanced.step)
        assertTrue(advanced.inlineErrors.isEmpty())

        val codeStep = advanced.copy(step = CreateRoomStep.CODE)
        assertTrue(validateStep(codeStep, CreateRoomStep.CODE).containsKey("platform"))
        assertFalse(validateStep(codeStep.copy(platformConfirmed = true), CreateRoomStep.CODE).containsKey("platform"))
    }

    @Test
    fun `code input strips non digits and keeps leading zeroes`() {
        assertEquals("00123456", sanitizeCodeInput("00ab12 3456xyz"))
        assertEquals("0012 3456", formatGameCode("00123456"))
    }

    @Test
    fun `password without code is rejected and build requires full validation`() {
        val state = confirmedState().copy(
            step = CreateRoomStep.CODE,
            ttlMinutes = 35,
            password = "secret",
        )
        val errors = validateCreateRoom(state)
        assertTrue(errors.containsKey("ttl"))
        assertTrue(errors.containsKey("password"))
        assertNull(buildCreateListingInput(state, "key-1"))
        val fixed = state.copy(ttlMinutes = 15, code = "00123456")
        val input = buildCreateListingInput(fixed, "key-1")
        assertNotNull(input)
        assertEquals("00123456", input!!.roomCode)
        assertEquals("secret", input.roomPassword)
        assertEquals(PlatformUi.EFOOTBALL_ANDROID, input.platform)
        assertEquals(15, input.ttlMinutes)
    }

    @Test
    fun `duplicate submission with same idempotency key is blocked`() {
        val submitting = reduceCreateRoom(confirmedState(), CreateRoomIntent.Submit("key-1"))
        assertTrue(submitting.submitting)
        assertEquals(submitting, reduceCreateRoom(submitting, CreateRoomIntent.Submit("key-1")))
    }

    @Test
    fun `server failure clears idempotency key so retry is a fresh attempt`() {
        val submitting = reduceCreateRoom(confirmedState(), CreateRoomIntent.Submit("key-1"))
        val failed = reduceCreateRoom(
            submitting,
            CreateRoomIntent.Failed(
                com.arc.app.feature.friendmatch.ui.common.FriendMatchFailure.Rpc(
                    com.arc.app.feature.friendmatch.ui.common.FriendMatchRpcError(
                        com.arc.app.feature.friendmatch.ui.common.FriendMatchErrorCode.INVALID_CODE,
                        "bad code",
                        false,
                    ),
                ),
            ),
        )
        assertFalse(failed.submitting)
        assertNull(failed.idempotencyKey)
    }

    @Test
    fun `submitted wizard clears in-memory code and password`() {
        val state = confirmedState().copy(code = "00123456", password = "pw")
        val done = reduceCreateRoom(
            state,
            CreateRoomIntent.Submitted(
                com.arc.app.feature.friendmatch.ui.common.RoomListingCardUi(),
            ),
        )
        assertEquals("", done.code)
        assertEquals("", done.password)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CreateRoomContentTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `setup step shows eFootball instructions and the have-code action`() {
        compose.setContent {
            ArcTheme {
                CreateRoomContent(
                    state = CreateRoomWizardState(),
                    seriesEnabled = true,
                    onIntent = {},
                    onSubmit = {},
                    onCreated = {},
                    onBack = {},
                )
            }
        }
        compose.onNodeWithText("Create room · Step 1 of 3").assertExists()
        compose.onNodeWithText("Set up your room in eFootball").assertExists()
        compose.onNodeWithText("Open Match → Friend Match.").assertExists()
        compose.onNodeWithText("Create a 1 vs 1 Match Room and set the agreed rules.").assertExists()
        compose.onNodeWithText("I have the code").assertExists()
        compose.onNodeWithContentDescription("Abstract football pitch illustration").assertExists()
    }

    @Test
    fun `rules step keeps format and TTL labels on one line`() {
        compose.setContent {
            ArcTheme {
                CreateRoomContent(
                    state = CreateRoomWizardState(step = CreateRoomStep.RULES),
                    seriesEnabled = true,
                    onIntent = {},
                    onSubmit = {},
                    onCreated = {},
                    onBack = {},
                )
            }
        }
        compose.onNodeWithText("Match rules").assertExists()
        listOf("Single", "Best of 3", "Best of 5").forEach { compose.onNodeWithText(it).assertExists() }
        compose.onNodeWithText("Dream Team").assertExists()
        compose.onNodeWithText("Room password").assertExists()
        compose.onNodeWithText("15 min").assertExists()
        compose.onNodeWithTag("create-room-ttl-row").assertExists()
        val ttlChipLayout = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("30 min").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action ->
            assertTrue(action(ttlChipLayout))
        }
        assertEquals(1, ttlChipLayout.single().lineCount)
    }

    @Test
    fun `code step formats grouped digits`() {
        compose.setContent {
            ArcTheme {
                CreateRoomContent(
                    state = CreateRoomWizardState(platformConfirmed = true, step = CreateRoomStep.CODE, code = "00123456"),
                    seriesEnabled = false,
                    onIntent = {},
                    onSubmit = {},
                    onCreated = {},
                    onBack = {},
                )
            }
        }
        compose.onNodeWithText("0012 3456").assertExists()
        compose.onNodeWithContentDescription("Confirm eFootball Android platform").assertExists()
    }
}
