package com.arc.app.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Star
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.arc.app.core.designsystem.ArcEmptyState
import com.arc.app.feature.home.ui.HomeBottomBar
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Stage 9b — behavior tests for the 5-tab shell on the JVM (Robolectric):
 * bottom bar renders all five tabs, tapping a tab switches to its screen and
 * the correct empty state shows. This is the PRD release-criterion-2 "UI suite"
 * in CI-style local form (no device needed — Stage 10 can add instrumented runs).
 *
 * The tournaments destination is injected as a deterministic stub (shell test
 * seam, ArcAppShell docs): shell tests never build Hilt graphs or touch
 * the network — the real screen is covered by TournamentsContentTest.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ArcShellTest {

    @get:Rule
    val compose = createComposeRule()

    private fun setShell() {
        compose.setContent {
            ArcAppShell(
                homeContent = { onNavigate ->
                    ArcEmptyState(
                        icon = Icons.Filled.Home,
                        title = "Welcome to Arc",
                        body = "Your hub before and after every match.",
                    )
                    HomeBottomBar(unreadChat = 3, onNavigate = onNavigate)
                },
                tournamentsContent = { _ ->
                    ArcEmptyState(
                        icon = Icons.Filled.Star,
                        title = "No open tournaments",
                        body = "New brackets appear here as organizers open them.",
                    )
                },
            )
        }
    }

    @Test
    fun bottomBarShowsAllFiveTabs() {
        setShell()
        listOf("Home", "Tournaments", "Friendlies", "Chat", "Me").forEach { tab ->
            compose.onNodeWithText(tab).assertExists()
        }
    }

    @Test
    fun homeIsTheStartDestination() {
        setShell()
        compose.onNodeWithText("Welcome to Arc").assertExists()
    }

    @Test
    fun tappingTournamentsOpensItsEmptyState() {
        setShell()
        compose.onNodeWithText("Tournaments").performClick()
        compose.onNodeWithText("No open tournaments").assertExists()
    }

    @Test
    fun tappingMeOpensProfileTabWithLogout() {
        setShell()
        compose.onNodeWithText("Me").performClick()
        // Session gate guarantees signed-in → profile placeholder + log out (auth interlude).
        compose.onNodeWithText("Player profile").assertExists()
        compose.onNodeWithText("Log out").assertExists()
    }

    @Test
    fun tappingFriendliesOpensThePlayBoardDirectly() {
        setShell()
        compose.onNodeWithText("Friendlies").performClick()
        compose.onNodeWithText("Find a 1v1").assertExists()
        compose.onNodeWithText("Create room").assertExists()
        compose.onNodeWithText("Rooms").assertExists()
        compose.onNodeWithText("Requests").assertExists()
        compose.onNodeWithContentDescription("Friends").assertExists()
        compose.onNodeWithContentDescription("Notifications").assertExists()
        listOf("Play", "Lobby", "Matches", "Stats").forEach { tab ->
            compose.onNodeWithText(tab).assertExists()
        }
        compose.onNodeWithText("Match requests").assertDoesNotExist()
        compose.onNodeWithText("My matches").assertDoesNotExist()
        compose.onNodeWithText("Friend Match (1v1 eFootball)").assertDoesNotExist()
    }
}
