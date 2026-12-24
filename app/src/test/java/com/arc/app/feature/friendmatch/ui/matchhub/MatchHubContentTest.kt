package com.arc.app.feature.friendmatch.ui.matchhub

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.arc.app.core.designsystem.ArcTheme
import com.arc.app.feature.friendmatch.ui.common.SeriesFormatUi
import com.arc.app.feature.friendmatch.ui.roomboard.RoomBoardIntent
import com.arc.app.feature.friendmatch.ui.roomboard.RoomBoardUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MatchHubContentTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun playBoardShowsPitchEmptyStateActionsAndQuickAccess() {
        compose.setContent {
            ArcTheme {
                MatchHubContent(
                    activeSession = null,
                    roomsState = RoomBoardUiState(),
                    seriesEnabled = true,
                    overlayPermissionGranted = true,
                    overlayEnabled = true,
                    onRoomsIntent = {},
                    onJoin = {},
                    onOpenRooms = {},
                    onOpenRequests = {},
                    onOpenCreateRoom = {},
                    onOpenFriends = {},
                    onOpenNotifications = {},
                    onOpenHistory = {},
                    onOpenStats = {},
                    onOpenSettings = {},
                    onOpenLobby = {},
                )
            }
        }

        compose.onNodeWithText("Find a 1v1").assertExists()
        compose.onNodeWithText("Rooms").assertExists()
        compose.onNodeWithText("Requests").assertExists()
        compose.onNodeWithTag("empty_pitch_illustration").assertExists()
        compose.onNodeWithText("Create room").assertExists()
        compose.onNodeWithText("Post request").assertExists()
        listOf("Play", "Lobby", "Matches", "Stats").forEach {
            compose.onNodeWithText(it).assertExists()
        }
        compose.onNodeWithContentDescription("Friends").assertExists()
        compose.onNodeWithContentDescription("Notifications").assertExists()
    }

    @Test
    fun playBoardComposeRenderWritesPreviewScreenshot() {
        compose.setContent {
            ArcTheme {
                MatchHubContent(
                    activeSession = null,
                    roomsState = RoomBoardUiState(),
                    seriesEnabled = true,
                    overlayPermissionGranted = true,
                    overlayEnabled = true,
                    onRoomsIntent = {},
                    onJoin = {},
                    onOpenRooms = {},
                    onOpenRequests = {},
                    onOpenCreateRoom = {},
                    onOpenFriends = {},
                    onOpenNotifications = {},
                    onOpenHistory = {},
                    onOpenStats = {},
                    onOpenSettings = {},
                    onOpenLobby = {},
                )
            }
        }
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val screenshotDirectory = File(
            System.getProperty(
                "friendmatch.screenshotDir",
                File(System.getProperty("java.io.tmpdir"), "friend-match-screenshots").absolutePath,
            ),
        )
        val screenshot = screenshotDirectory.resolve("play-board.png")
        screenshotDirectory.mkdirs()
        FileOutputStream(screenshot).use { output ->
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
        }
        assertTrue(screenshot.isFile && screenshot.length() > 0L)
    }

    @Test
    fun formatChipUsesBoardIntentAndRequestsSegmentNavigates() {
        val intents = mutableListOf<RoomBoardIntent>()
        var requestsOpened = false
        compose.setContent {
            ArcTheme {
                MatchHubContent(
                    activeSession = null,
                    roomsState = RoomBoardUiState(),
                    seriesEnabled = true,
                    overlayPermissionGranted = true,
                    overlayEnabled = true,
                    onRoomsIntent = { intents += it },
                    onJoin = {},
                    onOpenRooms = {},
                    onOpenRequests = { requestsOpened = true },
                    onOpenCreateRoom = {},
                    onOpenFriends = {},
                    onOpenNotifications = {},
                    onOpenHistory = {},
                    onOpenStats = {},
                    onOpenSettings = {},
                    onOpenLobby = {},
                )
            }
        }
        compose.onNodeWithText("Best of 3").performClick()
        assertTrue(intents.any { it is RoomBoardIntent.SetFormat && it.format == SeriesFormatUi.BO3 })
        compose.onNodeWithText("Requests").performClick()
        assertEquals(true, requestsOpened)
    }
}
