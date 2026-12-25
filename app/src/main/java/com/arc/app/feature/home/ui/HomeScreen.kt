package com.arc.app.feature.home.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arc.app.core.designsystem.ArcEmptyState
import com.arc.app.feature.home.domain.HomeUiState
import com.arc.app.feature.home.domain.model.HomeRecentActivity
import com.arc.app.feature.home.domain.model.HomeRoute
import com.arc.app.feature.home.ui.theme.HomeColors
import com.arc.app.feature.home.ui.theme.HomeShape
import com.arc.app.feature.home.ui.theme.HomeSpacing
import com.arc.app.feature.home.ui.theme.HomeType

/**
 * HOMEPAGE-SPEC v1 — Arc Light-default Home tab, top -> bottom sections 1..9.
 * Stateless input is the domain [HomeUiState] (ARC-57); all navigation emits
 * domain [HomeRoute] targets through [callbacks].
 */
@Composable
fun HomeScreen(
    state: HomeUiState = HomePreviewSeed.populated(),
    callbacks: HomeCallbacks = HomeCallbacks(),
    timeOfDay: String = "evening",
) {
    when (state) {
        HomeUiState.Loading -> Column(
            modifier = Modifier
                .fillMaxSize()
                .background(HomeColors.Canvas),
        ) {
            ArcEmptyState(
                icon = Icons.Filled.Home,
                title = "Loading your home feed",
                body = "Tournaments, friendlies and live matches will appear here.",
            )
        }
        is HomeUiState.Error -> Column(
            modifier = Modifier
                .fillMaxSize()
                .background(HomeColors.Canvas),
        ) {
            // D5: ArcEmptyState is fillMaxSize; give it a bounded, weighted slot so the
            // Retry CTA below always gets its full >=48dp height instead of collapsing to 0dp.
            Box(modifier = Modifier.weight(1f)) {
                ArcEmptyState(
                    icon = Icons.Filled.Home,
                    title = "Couldn't load your home feed",
                    body = state.message,
                )
            }
            Box(
                modifier = Modifier
                    .padding(horizontal = HomeSpacing.Horizontal, vertical = HomeSpacing.Horizontal)
                    .fillMaxWidth()
                    .heightIn(min = HomeSpacing.TouchTarget)
                    .clip(HomeShape.Tile)
                    .background(HomeColors.Orange)
                    // D8: single owner — callbacks.onRetry() (wired by the ViewModel/state).
                    .clickable(onClick = callbacks.onRetry)
                    .semantics { role = Role.Button; contentDescription = "Retry loading home feed" }
                    .padding(horizontal = 20.dp)
                    .testTag("home_error_retry"),
                contentAlignment = Alignment.Center,
            ) {
                Text("Retry", style = HomeType.Cta)
            }
        }
        is HomeUiState.Populated -> HomeContent(
            state = state,
            callbacks = callbacks,
            timeOfDay = timeOfDay,
        )
    }
}

@Composable
private fun HomeContent(
    state: HomeUiState.Populated,
    callbacks: HomeCallbacks,
    timeOfDay: String,
) {
    var query by remember { mutableStateOf("") }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(HomeColors.Canvas),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(bottom = HomeSpacing.SectionGap),
            verticalArrangement = Arrangement.spacedBy(HomeSpacing.SectionGap),
        ) {
            // (1) Top bar
            HomeTopBar(unreadChat = state.unreadChat, onNotifications = callbacks.onNotifications)
            // (2) Greeting
            HomeGreeting(handle = state.handle, timeOfDay = timeOfDay)
            // (3) Search + filter
            HomeSearchBar(
                query = query,
                onQueryChange = {
                    query = it
                    callbacks.onSearchQueryChange(it)
                },
                onSubmit = callbacks.onSearchSubmit,
                onFilter = callbacks.onFilter,
            )
            // Stale-cache offline banner (ARC-52 component swaps in when merged)
            if (state.isStale) {
                OfflineRetryBanner(onRetry = callbacks.onRetry)
            }
            // (4) Hero carousel
            HomeHeroCarousel(hero = state.hero, onHeroAction = callbacks.onHeroAction)
            // (5) Category chips
            HomeCategoryChips(onCategory = callbacks.onCategory)
            // (6) Featured Tournaments
            state.featured?.let { featured ->
                Column(verticalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap)) {
                    HomeSectionHeader(
                        title = "Featured Tournaments",
                        actionLabel = "See All →",
                        onAction = { callbacks.onRoute(HomeRoute.Tournaments) },
                    )
                    FeaturedTournamentCard(
                        featured = featured,
                        onOpen = { callbacks.onRoute(HomeRoute.Featured(featured.id)) },
                    )
                }
            }
            // (7) Live Now — hide the whole section when there are no live matches.
            if (state.live.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = HomeSpacing.Horizontal),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Live Now", style = HomeType.SectionTitle)
                        Spacer(Modifier.width(8.dp))
                        Row(
                            modifier = Modifier
                                .background(HomeColors.Red, HomeShape.Pill)
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("LIVE", style = HomeType.LiveTag)
                        }
                        Spacer(Modifier.weight(1f))
                        HomeSeeAll(onClick = { callbacks.onRoute(HomeRoute.Friendlies) })
                    }
                    HomeLiveRail(
                        matches = state.live,
                        onLiveMatch = { id -> callbacks.onRoute(HomeRoute.Live(id)) },
                    )
                }
            }
            // Recent Activity (hidden when all buckets empty)
            if (state.recentActivity.hasContent()) {
                HomeRecentActivitySection(activity = state.recentActivity)
            }
            // (8) Quick Actions
            Column(verticalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap)) {
                Text(
                    "Quick Actions",
                    style = HomeType.SectionTitle,
                    modifier = Modifier.padding(horizontal = HomeSpacing.Horizontal),
                )
                HomeQuickActions(
                    actions = state.quickActions,
                    onAction = { action -> callbacks.onRoute(action.route) },
                )
            }
        }
        // (9) Navy bottom bar
        HomeBottomBar(unreadChat = state.unreadChat, onRoute = callbacks.onRoute)
    }
}

private fun HomeRecentActivity.hasContent(): Boolean =
    notifications.isNotEmpty() || friendlies.isNotEmpty() || sessions.isNotEmpty()

@Composable
private fun HomeSectionHeader(title: String, actionLabel: String, onAction: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = HomeSpacing.Horizontal),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = HomeType.SectionTitle, modifier = Modifier.weight(1f))
        HomeSeeAll(onClick = onAction, label = actionLabel)
    }
}

@Composable
private fun HomeSeeAll(onClick: () -> Unit, label: String = "See All →") {
    Box(
        modifier = Modifier
            .height(HomeSpacing.TouchTarget)
            .clickable(onClick = onClick)
            .semantics {
                role = Role.Button
                contentDescription = label.trimEnd(' ', '→')
            }
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = HomeType.SeeAll, maxLines = 1, softWrap = false)
    }
}

@Preview(name = "Home — Arc Light default", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
private fun HomeScreenPreview() {
    HomeScreen(state = HomePreviewSeed.populated())
}
