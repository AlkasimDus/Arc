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
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.Density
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
 * [StableLazyRow] + [stableItems]: keys keep item compositions alive across reorders, the cache
 * window presets carry the beyond-bounds tuning, virtualization keeps far cards uncomposed until
 * scrolled, and the live rail keeps its fixed-card clip with no wrap.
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
    fun `tuned cache window presets and lazy virtualization`() {
        // The presets are the beyond-bounds successor: explicit, directly testable tuning.
        val rail = StableListDefaults.RailCacheWindow()
        assertEquals(280, with(Density(1f)) { rail.calculateAheadWindow(412) })
        assertEquals(0, with(Density(1f)) { rail.calculateBehindWindow(412) })
        assertTrue(rail.isNonScrollCachingEnabled)
        val feed = StableListDefaults.FeedCacheWindow(176.dp)
        assertEquals(176 * 2 + 12, with(Density(1f)) { feed.calculateAheadWindow(412) })
        assertEquals(176, with(Density(1f)) { feed.calculateBehindWindow(412) })
        assertTrue(feed.isNonScrollCachingEnabled)

        compose.setContent {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp),
            ) {
                StableLazyRow(modifier = Modifier.fillMaxWidth()) {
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

        // Virtualization: only the viewport is composed; far cards stay out of the tree.
        compose.onNodeWithTag("card_0").assertExists()
        compose.onNodeWithTag("card_6").assertDoesNotExist()

        // Scrolling brings the far card in on demand.
        compose.onNode(hasScrollAction()).performScrollToIndex(6)
        compose.waitForIdle()
        val far = compose.onNodeWithTag("card_6").getBoundsInRoot()
        val edge = compose.onNodeWithTag("card_7").getBoundsInRoot()
        assertEquals(0.dp, far.top)
        assertEquals(far.top, edge.top)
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
            StableLazyRow(modifier = Modifier.fillMaxWidth()) {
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

        fun bounds(id: String) = compose.onNodeWithTag("rail_$id").getBoundsInRoot()

        // At rest: one row, 16dp padding, fixed 268dp card, second card clipped at the edge.
        val first = bounds("rangers")
        val second = bounds("ninja")
        java.io.File("/tmp/arc52-diag.txt").appendText("TEST2a first=$first second=$second\n")
        assertEquals(first.top, second.top)
        assertEquals(HomeSpacing.Horizontal, first.left)
        assertEquals(284.dp, first.right)
        assertEquals(412.dp, second.right)

        // Scrolling one card forward: the THIRD card takes the clipped edge slot — no wrap.
        compose.onNode(hasScrollAction()).performScrollToIndex(1)
        compose.waitForIdle()
        val ninjaNow = bounds("ninja")
        val third = bounds("tenz")
        java.io.File("/tmp/arc52-diag.txt").appendText("TEST2b ninja=$ninjaNow third=$third\n")
        assertEquals(ninjaNow.top, third.top)
        assertEquals(284.dp, ninjaNow.right)
        assertEquals(296.dp, third.left)
        assertEquals(412.dp, third.right)
    }
}
