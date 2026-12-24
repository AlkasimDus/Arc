package com.arc.app.feature.home.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.unit.dp
import com.arc.app.feature.home.ui.components.StableLazyRow
import com.arc.app.feature.home.ui.components.StableListDefaults
import com.arc.app.feature.home.ui.components.stableItems
import com.arc.app.feature.home.ui.theme.HomeSpacing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [StableLazyRow] + [stableItems]: keys keep item compositions alive across reorders, the tuned
 * cache window composes cards beyond the viewport while idle, and the live rail keeps its
 * fixed-card third-card clip with no wrap.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-mdpi")
class StableLazyListsTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `stable keys keep item compositions alive across a reorder`() {
        val data = mutableStateOf(listOf("alpha", "beta", "gamma", "delta"))
        val creations = mutableMapOf<String, Int>()

        compose.setContent {
            StableLazyRow(modifier = Modifier.fillMaxWidth()) {
                stableItems(data.value, key = { it }, contentType = { "chip" }) { id ->
                    // Re-runs only if the composition for this key is disposed and recreated.
                    LaunchedEffect(Unit) { creations[id] = (creations[id] ?: 0) + 1 }
                    // Remembers the id seen at first composition: a key-stable item shows "id:id".
                    val firstSeen = remember { id }
                    Text("$id:$firstSeen", modifier = Modifier.testTag("item_$id"))
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("alpha:alpha").assertExists()
        assertEquals(mapOf("alpha" to 1, "beta" to 1, "gamma" to 1, "delta" to 1), creations)

        // Reorder and drop one item: surviving keys must keep their compositions.
        compose.runOnUiThread { data.value = listOf("gamma", "alpha", "beta") }
        compose.waitForIdle()

        compose.onNodeWithTag("item_delta").assertDoesNotExist()
        compose.onNodeWithText("gamma:gamma").assertExists()
        // Would exist only if gamma's slot had been reused positionally with alpha's composition.
        compose.onNodeWithText("gamma:alpha").assertDoesNotExist()
        assertEquals(mapOf("alpha" to 1, "beta" to 1, "gamma" to 1, "delta" to 1), creations)
    }

    @Test
    fun `tuned cache window composes cards beyond the viewport while idle`() {
        compose.setContent {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp),
            ) {
                StableLazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    cacheWindow = LazyLayoutCacheWindow(ahead = 1_000.dp),
                ) {
                    stableItems((0 until 8).toList(), key = { "card_$it" }, contentType = { "card" }) { index ->
                        Box(
                            modifier = Modifier
                                .width(300.dp)
                                .height(150.dp)
                                .testTag("card_$index"),
                        )
                    }
                }
            }
        }
        compose.waitForIdle()

        // Diagnostics first: which cards exist, row/card bounds, and whether one more frame helps.
        fun describe(): String {
            val row = runCatching { compose.onNode(hasScrollAction()).getBoundsInRoot() }
            val cards = (0 until 8).map { i ->
                runCatching { compose.onNodeWithTag("card_$i").getBoundsInRoot() }
                    .getOrElse { "X:${it.message?.take(40)}" }
            }
            return "row=${row.getOrElse { "X" }} cards=$cards"
        }
        val before = (0 until 8).count { i ->
            compose.onAllNodes(hasTestTag("card_$i")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        val after = (0 until 8).count { i ->
            compose.onAllNodes(hasTestTag("card_$i")).fetchSemanticsNodes().isNotEmpty()
        }
        java.io.File("/tmp/arc52-diag.txt")
            .appendText("TEST1 before=$before after=$after ${describe()}\n")
        assertEquals("before=$before after=$after ${describe()}", 8, after)
        compose.onNodeWithTag("card_4").assertExists()
    }

    @Test
    fun `zero ahead window composes only the viewport`() {
        compose.setContent {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp),
            ) {
                StableLazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    cacheWindow = LazyLayoutCacheWindow(ahead = 0.dp),
                ) {
                    stableItems((0 until 8).toList(), key = { "card_$it" }, contentType = { "card" }) { index ->
                        Box(
                            modifier = Modifier
                                .width(300.dp)
                                .height(150.dp)
                                .testTag("card_$index"),
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("card_0").assertExists()
        // card_1 at 328dp still intersects the 412dp viewport; card_2 at 640dp does not.
        compose.onNodeWithTag("card_1").assertExists()
        compose.onNodeWithTag("card_2").assertDoesNotExist()
    }

    @Test
    fun `live rail keeps three fixed cards in one row with the third clipped at the edge`() {
        val matches = listOf("rangers", "ninja", "tenz")

        compose.setContent {
            StableLazyRow(
                modifier = Modifier.fillMaxWidth(),
                cacheWindow = StableListDefaults.RailCacheWindow(),
            ) {
                stableItems(matches, key = { it }, contentType = { "live" }) { id ->
                    Box(
                        modifier = Modifier
                            .width(268.dp)
                            .height(134.dp)
                            .testTag("rail_$id"),
                    )
                }
            }
        }
        compose.waitForIdle()

        val ids = listOf("rail_rangers", "rail_ninja", "rail_tenz")
        val bounds = ids.map { id ->
            runCatching { compose.onNodeWithTag(id).getBoundsInRoot() }
                .getOrElse { "X:${it.message?.take(40)}" }
        }
        val row = runCatching { compose.onNode(hasScrollAction()).getBoundsInRoot() }
            .getOrElse { "X" }
        java.io.File("/tmp/arc52-diag.txt")
            .appendText("TEST2 row=$row bounds=$bounds\n")
        assertEquals("row=$row bounds=$bounds", 3, bounds.count { it !is String })

        val first = compose.onNodeWithTag("rail_rangers").getBoundsInRoot()
        val second = compose.onNodeWithTag("rail_ninja").getBoundsInRoot()
        val third = compose.onNodeWithTag("rail_tenz").getBoundsInRoot()

        // One row: every card shares the same top — the rail never wraps.
        assertEquals(first.top, second.top)
        assertEquals(first.top, third.top)
        // Fixed widths start at the 16dp content padding and run past the 412dp viewport,
        // so the third card is clipped at the right edge exactly like the render.
        assertEquals(HomeSpacing.Horizontal, first.left)
        assertTrue(second.right.value > 412f)
        assertTrue(third.right.value > 412f)
    }
}
