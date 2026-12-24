package com.arc.app.feature.friendmatch.ui.board

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import com.arc.app.core.designsystem.ArcTheme
import com.arc.app.core.image.PlayerAvatar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The shape of a `RoomListingCard` (contract §3), for [BoardListTest]. */
internal data class BoardRow(val id: String, val host: String, val expiresAtMs: Long, val status: String = "OPEN")

/** Counts how often it runs, by row. */
@Composable
private fun BoardCard(row: BoardRow, now: State<Long>, compositions: MutableMap<String, Int>) {
    compositions[row.id] = (compositions[row.id] ?: 0) + 1
    Row(Modifier.fillMaxWidth().height(88.dp)) {
        PlayerAvatar(row.host, avatarUrl = null)
        Text("${row.host} ${row.status}")
        CountdownText(row.expiresAtMs, now)
    }
}

/** ARC-31 — 600 listings: how much is composed, and by what. Counted, so it does not flake. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BoardListTest {

    @get:Rule
    val compose = createComposeRule()

    private val compositions = mutableMapOf<String, Int>()
    private val state = LazyListState()
    private var rows by mutableStateOf(listings(600))
    private var loadMoreCalls = 0

    private fun listings(count: Int) = List(count) {
        BoardRow(id = "listing-$it", host = "Player $it", expiresAtMs = FIFTEEN_MINUTES)
    }

    private fun show() {
        compose.setContent {
            ArcTheme {
                val now = rememberBoardClock { compose.mainClock.currentTime }
                BoardList(
                    items = rows,
                    key = BoardRow::id,
                    state = state,
                    onLoadMore = { loadMoreCalls++ },
                    modifier = Modifier.fillMaxSize(),
                ) { BoardCard(it, now, compositions) }
            }
        }
        compose.waitForIdle()
    }

    private fun scrollTo(index: Int) {
        compose.onNode(hasScrollAction()).performScrollToIndex(index)
        compose.waitForIdle()
    }

    /** What [change] composed, by row. */
    private fun recomposedBy(change: () -> Unit): Map<String, Int> {
        val before = compositions.toMap()
        change()
        compose.waitForIdle()
        return compositions.mapValues { (id, count) -> count - (before[id] ?: 0) }.filterValues { it > 0 }
    }

    @Test
    fun `opening the board composes a screenful, not the list`() {
        show()
        assertTrue("composed ${compositions.size} of 600", compositions.size in 5..25)
    }

    @Test
    fun `scrolling through everything composes each row about once`() {
        show()
        for (index in 0 until 600 step 5) scrollTo(index)
        assertEquals(600, compositions.size)
        val total = compositions.values.sum()
        assertTrue("$total compositions for 600 rows", total <= 660)
    }

    @Test
    fun `a minute of ticks changes the countdowns without recomposing a row`() {
        show()
        val visible = state.layoutInfo.visibleItemsInfo.size
        val recomposed = recomposedBy { compose.mainClock.advanceTimeBy(61_000) }
        assertEquals(emptyMap<String, Int>(), recomposed)
        val moved = compose.onAllNodesWithContentDescription("Expires in 13 min").fetchSemanticsNodes().size
        assertTrue("$moved countdowns moved on, $visible rows visible", moved >= visible)
    }

    @Test
    fun `a refresh with one change recomposes that row only`() {
        show()
        val recomposed = recomposedBy {
            // A refetch builds new objects for every listing.
            rows = rows.map { if (it.id == "listing-3") it.copy(status = "FULL") else it.copy() }
        }
        assertEquals(mapOf("listing-3" to 1), recomposed)
    }

    @Test
    fun `new listings above keep the reading position`() {
        show()
        scrollTo(300)
        val recomposed = recomposedBy {
            rows = List(3) { BoardRow("new-$it", "New $it", FIFTEEN_MINUTES) } + rows
        }
        val visible = state.layoutInfo.visibleItemsInfo.map { it.key }
        assertEquals("listing-300", visible.first())
        assertEquals(303, state.firstVisibleItemIndex)
        // Off screen, the list may prepare a few neighbors.
        assertEquals(emptySet<Any>(), recomposed.keys intersect visible.toSet())
        assertTrue("$recomposed", recomposed.size <= 5)
    }

    @Test
    fun `a listing that two pages both returned does not crash the list`() {
        rows = listings(40) + listings(45).drop(35)
        show()
        scrollTo(44)
        assertEquals(45, state.layoutInfo.totalItemsCount)
    }

    @Test
    fun `the next page is asked for near the end only`() {
        show()
        scrollTo(400)
        assertEquals(0, loadMoreCalls)
        scrollTo(599)
        assertEquals(1, loadMoreCalls)
        rows = listings(650)
        compose.waitForIdle()
        assertEquals("the end moved away", 1, loadMoreCalls)
        scrollTo(649)
        assertEquals(2, loadMoreCalls)
    }

    @Test
    fun `countdown text`() {
        assertEquals("15:00", formatCountdown(900))
        assertEquals("00:09", formatCountdown(9))
        assertEquals("1:00:05", formatCountdown(3_605))
        assertEquals(1L, secondsUntil(expiresAtMs = 1_500, nowMs = 1_000))
        assertEquals(0L, secondsUntil(expiresAtMs = 1_000, nowMs = 1_000))
        assertEquals(0L, secondsUntil(expiresAtMs = 1_000, nowMs = 9_000))
    }

    private companion object {
        const val FIFTEEN_MINUTES = 15 * 60_000L
    }
}
