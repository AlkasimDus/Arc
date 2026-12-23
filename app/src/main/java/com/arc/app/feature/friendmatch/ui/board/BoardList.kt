package com.arc.app.feature.friendmatch.ui.board

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

/**
 * Virtualized list for the room board and the request board (ARC-31).
 *
 * - [key] must be the server id. It keeps the reading position when rows are added above.
 * - [row] should be one call to a composable that takes the item, such as `{ RoomCard(it, now) }`.
 *   The lambda runs again whenever the list changes; the card inside it is skipped for every item
 *   that is still equal. Code written straight into the lambda is never skipped.
 * - Paging can return one listing twice, when a new one pushes it onto the next page. Two equal
 *   keys crash a `LazyColumn`, so later duplicates are dropped here.
 * - [T] should be an immutable data class. Do not hand the current time to the card as a number;
 *   use [CountdownText], or every tick recomposes every visible card.
 *
 * @param onLoadMore called when the end comes near, and again when the reader returns to it, which
 *   retries a failed page. Ignore it while a page is loading. Null when there is no more.
 */
@Composable
fun <T : Any> BoardList(
    items: List<T>,
    key: (T) -> String,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    onLoadMore: (() -> Unit)? = null,
    row: @Composable (T) -> Unit,
) {
    val unique = remember(items) { items.distinctBy(key) }
    LazyColumn(
        state = state,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier,
    ) {
        items(items = unique, key = key, contentType = { ROW }) { row(it) }
    }

    if (onLoadMore != null) {
        val loadMore by rememberUpdatedState(onLoadMore)
        LaunchedEffect(state, unique.size) {
            snapshotFlow { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1) >= unique.size - PREFETCH_ROWS }
                .distinctUntilChanged()
                .filter { it && unique.isNotEmpty() }
                .collect { loadMore() }
        }
    }
}

private const val ROW = "row"
private const val PREFETCH_ROWS = 10
