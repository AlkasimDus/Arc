package com.arc.app.feature.home.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.arc.app.feature.home.ui.theme.HomeMetrics
import com.arc.app.feature.home.ui.theme.HomeSizeClass
import com.arc.app.feature.home.ui.theme.HomeSpacing
import com.arc.app.feature.home.ui.theme.LocalHomeMetrics

/**
 * Cache-window presets — the current Compose replacement for `beyondBoundsItemCount`.
 * Items inside the window are composed while idle, ahead of the viewport, so the next card is
 * ready before the user scrolls to it.
 */
object StableListDefaults {
    /** Live rail: one 268dp card plus the 12dp gap ahead of the viewport (horizontal, fixed). */
    val RailAhead: Dp = 280.dp

    /** Nothing retained behind the rail viewport. */
    val RailBehind: Dp = 0.dp

    /** Baseline feed card height the column tuning is derived from (scale=1f). */
    val FeedCardHeight: Dp = 176.dp

    /** Two feed cards plus the 12dp gap ahead of the viewport. */
    val FeedAhead: Dp = FeedCardHeight * 2 + 12.dp

    /** One feed card behind the viewport for cheap back-scroll. */
    val FeedBehind: Dp = FeedCardHeight

    /**
     * Vertical-scale-aware feed card height hint for prefetch tuning, clamped to >=120dp so
     * cache windows track denser cards on compact phones without collapsing.
     */
    fun scaledFeedCardHeight(metrics: HomeMetrics): Dp = maxOf(metrics.vs(FeedCardHeight), 120.dp)

    /** Live rail cache window: [RailAhead]/[RailBehind], refilled while the layout is idle. */
    fun RailCacheWindow(): LazyLayoutCacheWindow =
        LazyLayoutCacheWindow(
            ahead = RailAhead,
            behind = RailBehind,
            isNonScrollCachingEnabled = true,
        )

    /** Feed column cache window: [FeedAhead]/[FeedBehind], refilled while the layout is idle. */
    fun FeedCacheWindow(cardHeight: Dp = FeedCardHeight): LazyLayoutCacheWindow =
        LazyLayoutCacheWindow(
            ahead = cardHeight * 2 + 12.dp,
            behind = cardHeight,
            isNonScrollCachingEnabled = true,
        )
}

/**
 * Horizontal carousel (live rail, hero, chips) with HOMEPAGE-SPEC defaults: 16dp content padding,
 * 12dp gap, rail-tuned cache window.
 *
 * Emit items with [stableItems] so every card carries a stable key (match/tournament id) and its
 * content type. Keep card widths fixed: the live rail must clip its third card at the viewport
 * edge exactly like the render — a LazyRow never wraps or shrinks cards to fit.
 */
@Composable
fun StableLazyRow(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(horizontal = HomeSpacing.Horizontal),
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(HomeSpacing.ItemGap),
    verticalAlignment: Alignment.Vertical = Alignment.Top,
    cacheWindow: LazyLayoutCacheWindow = StableListDefaults.RailCacheWindow(),
    content: LazyListScope.() -> Unit,
) {
    LazyRow(
        modifier = modifier,
        state = state,
        contentPadding = contentPadding,
        horizontalArrangement = horizontalArrangement,
        verticalAlignment = verticalAlignment,
        cacheWindow = cacheWindow,
        content = content,
    )
}

/**
 * Vertical feed list with HOMEPAGE-SPEC defaults: 16dp side padding, vertical section gap scaled
 * via [LocalHomeMetrics.vs], and feed-tuned cache window scaled and clamped to >=120dp so
 * prefetch tracks denser cards. Centered and capped at 600dp on
 * [HomeSizeClass.Medium]/[HomeSizeClass.Expanded]. Emit items with [stableItems].
 */
@Composable
fun StableLazyColumn(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(horizontal = HomeSpacing.Horizontal),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(
        LocalHomeMetrics.current.vs(HomeSpacing.SectionGap),
    ),
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    cacheWindow: LazyLayoutCacheWindow = StableListDefaults.FeedCacheWindow(
        cardHeight = StableListDefaults.scaledFeedCardHeight(LocalHomeMetrics.current),
    ),
    content: LazyListScope.() -> Unit,
) {
    val metrics = LocalHomeMetrics.current
    val columnModifier = if (metrics.sizeClass != HomeSizeClass.Compact) {
        Modifier
            .widthIn(max = metrics.contentMaxWidth ?: 600.dp)
            .fillMaxWidth()
    } else {
        Modifier.fillMaxWidth()
    }
    Box(
        modifier = modifier,
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = columnModifier,
            state = state,
            contentPadding = contentPadding,
            verticalArrangement = verticalArrangement,
            horizontalAlignment = horizontalAlignment,
            cacheWindow = cacheWindow,
            content = content,
        )
    }
}

/**
 * [LazyListScope.items] with the contract this app relies on: [key] is required and must be the
 * stable id (match id, tournament id), [contentType] is required and names the card variant so
 * equal-variant items can reuse compositions.
 */
fun <T> LazyListScope.stableItems(
    items: List<T>,
    key: (item: T) -> String,
    contentType: (item: T) -> Any?,
    itemContent: @Composable LazyItemScope.(item: T) -> Unit,
): Unit = items(items = items, key = key, contentType = contentType, itemContent = itemContent)

/** Single keyed item (hero slide, banner) with an explicit content type. */
fun LazyListScope.stableItem(
    key: String,
    contentType: Any?,
    itemContent: @Composable LazyItemScope.() -> Unit,
): Unit = item(key = key, contentType = contentType, content = itemContent)
