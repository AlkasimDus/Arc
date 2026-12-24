package com.arc.app.feature.friendmatch.ui.history

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.arc.app.core.designsystem.ArcTheme
import com.arc.app.feature.friendmatch.ui.common.ConfirmedGameScoreUi
import com.arc.app.feature.friendmatch.ui.common.GameStatsUi
import com.arc.app.feature.friendmatch.ui.common.HeadToHeadUi
import com.arc.app.feature.friendmatch.ui.common.MatchHistoryItemUi
import com.arc.app.feature.friendmatch.ui.common.PageUi
import com.arc.app.feature.friendmatch.ui.common.ParticipantRoleUi
import com.arc.app.feature.friendmatch.ui.common.PlayerStatsBucketUi
import com.arc.app.feature.friendmatch.ui.common.PlayerStatsUi
import com.arc.app.feature.friendmatch.ui.common.PublicPlayerUi
import com.arc.app.feature.friendmatch.ui.common.SeriesResultUi
import com.arc.app.feature.friendmatch.ui.common.SeriesStatsUi
import com.arc.app.feature.friendmatch.ui.stats.HeadToHeadContent
import com.arc.app.feature.friendmatch.ui.stats.HeadToHeadUiState
import com.arc.app.feature.friendmatch.ui.stats.StatsContent
import com.arc.app.feature.friendmatch.ui.stats.StatsUiState
import com.arc.app.feature.friendmatch.ui.stats.formatStreak
import com.arc.app.feature.friendmatch.ui.stats.formatWinRate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** ARC-34 — history expansion, Not counted labeling, server stats, head-to-head. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HistoryStatsContentTest {

    @get:Rule
    val compose = createComposeRule()

    private val item = MatchHistoryItemUi(
        sessionId = "session-1",
        opponent = PublicPlayerUi(userId = "opp-1", displayName = "SokotoStriker"),
        seriesResult = SeriesResultUi.WIN,
        hostSeriesWins = 2,
        joinerSeriesWins = 0,
        games = listOf(
            ConfirmedGameScoreUi(1, 2, 0),
            ConfirmedGameScoreUi(2, 1, 0),
        ),
    )

    @Test
    fun `empty Matches state uses the line art pitch instead of the info icon`() {
        compose.setContent {
            ArcTheme {
                HistoryContent(
                    state = HistoryUiState(),
                    onIntent = {},
                    onOpenHeadToHead = {},
                    onOpenSafety = { _, _ -> },
                    onBack = {},
                )
            }
        }

        compose.onNodeWithText("No matches yet").assertExists()
        compose.onNodeWithTag("history_empty_pitch").assertExists()
        compose.onNodeWithContentDescription("Line-art football pitch").assertExists()
    }

    @Test
    fun `history expands to confirmed game scores and reports unconfirmed as not counted`() {
        val expanded = mutableListOf<String>()
        compose.setContent {
            ArcTheme {
                HistoryContent(
                    state = HistoryUiState(items = listOf(item.copy(seriesResult = null))),
                    onIntent = {
                        if (it is HistoryIntent.ToggleExpanded) expanded += it.sessionId
                    },
                    onOpenHeadToHead = {},
                    onOpenSafety = { _, _ -> },
                    onBack = {},
                )
            }
        }
        compose.onNodeWithText("vs SokotoStriker · Recently · DREAM TEAM").assertExists()
        compose.onNodeWithContentDescription("Not counted status").assertExists()
        compose.onNodeWithText("Show games").performClick()
        assertEquals(listOf("session-1"), expanded)
    }

    @Test
    fun `expanded history shows only confirmed games with caller perspective`() {
        compose.setContent {
            ArcTheme {
                HistoryContent(
                    state = HistoryUiState(
                        items = listOf(item.copy(myRole = ParticipantRoleUi.JOINER)),
                        expandedSessionIds = setOf("session-1"),
                    ),
                    onIntent = {},
                    onOpenHeadToHead = {},
                    onOpenSafety = { _, _ -> },
                    onBack = {},
                )
            }
        }
        compose.onNodeWithText("Game 1 · 0–2").assertExists()
        compose.onNodeWithText("Game 2 · 0–1").assertExists()
        compose.onNodeWithContentDescription("Win status").assertExists()
    }

    @Test
    fun `stats cards display server aggregates and defined win rates`() {
        val stats = PlayerStatsUi(
            series = SeriesStatsUi(wins = 4, losses = 1, draws = 1, winRate = 0.8),
            games = GameStatsUi(wins = 7, losses = 3, draws = 2, goalsFor = 21, goalsAgainst = 12, winRate = 0.7),
            currentStreak = -2,
            bestWinStreak = 5,
            byFormat = mapOf("BO3" to PlayerStatsBucketUi(series = SeriesStatsUi(wins = 2, winRate = 1.0))),
        )
        compose.setContent {
            ArcTheme {
                StatsContent(state = StatsUiState(stats = stats), onIntent = {}, onBack = {})
            }
        }
        compose.onNodeWithText("4W · 1D · 1L").assertExists()
        compose.onNodeWithText("Win rate 80%").assertExists()
        compose.onNodeWithText("L2").assertExists()
        compose.onNodeWithText("Best 5").assertExists()
        compose.onNodeWithText("2W·0D·0L").assertExists()
        compose.onNodeWithText("Games").performClick()
        compose.onNodeWithText("7W · 2D · 3L").assertExists()
        compose.onNodeWithText("21 : 12").assertExists()
        compose.onNodeWithText("Best of 3").assertExists()
        compose.onNodeWithText("0W·0D·0L").assertExists()
    }

    @Test
    fun `win rate and streak formatting handle undefined and zero`() {
        assertEquals("—", formatWinRate(null))
        assertEquals("0%", formatWinRate(0.0))
        assertEquals("Current: None · Best win streak: 0", formatStreak(0, 0))
        assertEquals("Current: W3 · Best win streak: 3", formatStreak(3, 3))
    }

    @Test
    fun `head to head limits recent matches to five`() {
        val recent = (1..7).map { index ->
            item.copy(sessionId = "s-$index", seriesResult = SeriesResultUi.WIN)
        }
        compose.setContent {
            ArcTheme {
                HeadToHeadContent(
                    state = HeadToHeadUiState(
                        data = HeadToHeadUi(
                            opponent = PublicPlayerUi(userId = "opp-1", displayName = "SokotoStriker"),
                            series = SeriesStatsUi(wins = 3, losses = 2, winRate = 0.6),
                            recentMatches = PageUi(recent),
                        ),
                    ),
                    onBack = {},
                )
            }
        }
        compose.onNodeWithText("vs SokotoStriker").assertExists()
        compose.onNodeWithText("Last confirmed matches").assertExists()
        assertEquals(5, compose.onAllNodesWithText("2–0").fetchSemanticsNodes().size)
    }
}
