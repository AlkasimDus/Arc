package com.arc.app.feature.friendmatch.ui.lobby

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import com.arc.app.ui.theme.ArcTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** ARC-44 / ui.md §5.7 — Series Complete states and actions. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SeriesCompleteScreenTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `won series renders games stats delta and actions`() {
        val clicks = mutableListOf<String>()
        compose.setContent {
            ArcTheme {
                SeriesCompleteContent(
                    state = SeriesCompleteUiState(
                        seriesWon = true,
                        mySeriesWins = 2,
                        opponentSeriesWins = 1,
                        opponentName = "Kenji T.",
                        formatLabel = "Best of 3",
                        teamTypeLabel = "Dream Team",
                        games = listOf(
                            SeriesCompleteGameUi(1, 'W', "3–2"),
                            SeriesCompleteGameUi(2, 'L', "1–2"),
                            SeriesCompleteGameUi(3, 'W', "2–0"),
                        ),
                        statsDelta = "+1 series win · +2 game wins · +6 goals",
                    ),
                    onBackToPlay = { clicks += "back" },
                    onAddFriend = { clicks += "friend" },
                    onReport = { clicks += "report" },
                )
            }
        }
        compose.onNodeWithContentDescription("Series result trophy").assertExists()
        compose.onNodeWithText("SERIES WON").assertExists()
        compose.onNodeWithText("You win 2–1").assertExists()
        compose.onNodeWithText("+1 series win · +2 game wins · +6 goals").assertExists()
        compose.onNodeWithText("Back to Play").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithContentDescription("Add Kenji T. as friend").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithText("Report").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf("back", "friend", "report"), clicks)
    }

    @Test
    fun `drawn series and void game render not counted`() {
        compose.setContent {
            ArcTheme {
                SeriesCompleteContent(
                    state = SeriesCompleteUiState(
                        seriesWon = null,
                        mySeriesWins = 1,
                        opponentSeriesWins = 1,
                        opponentName = "Musa",
                        formatLabel = "Best of 3",
                        games = listOf(
                            SeriesCompleteGameUi(1, 'W', "2–0"),
                            SeriesCompleteGameUi(2, 'D', "0–0", counted = false),
                        ),
                    ),
                    onBackToPlay = {},
                )
            }
        }
        compose.onNodeWithText("SERIES DRAWN").assertExists()
        compose.onNodeWithText("Series drawn 1–1").assertExists()
        compose.onNodeWithText("Not counted — void").assertExists()
    }
}
