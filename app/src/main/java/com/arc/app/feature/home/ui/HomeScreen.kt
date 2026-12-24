package com.arc.app.feature.home.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.arc.app.core.designsystem.ArcEmptyState
import com.arc.app.feature.home.ui.theme.HomeColors
import com.arc.app.feature.home.ui.theme.HomeShape
import com.arc.app.feature.home.ui.theme.HomeSpacing
import com.arc.app.feature.home.ui.theme.HomeType

/**
 * HOMEPAGE-SPEC v1 — Arc Light-default Home tab, top -> bottom sections 1..9.
 * Stateless: all data arrives through [state], all navigation through [callbacks].
 */
@Composable
fun HomeScreen(
    state: HomeUiState = HomeUiState.Default,
    callbacks: HomeCallbacks = HomeCallbacks(),
) {
    when (state) {
        HomeUiState.SignedOut -> Column(
            modifier = Modifier
                .fillMaxSize()
                .background(HomeColors.Canvas),
        ) {
            ArcEmptyState(
                icon = Icons.Filled.Home,
                title = "Welcome to Arc",
                body = "Your hub before and after every match — tournaments, friendlies and chat live here.",
            )
        }
        is HomeUiState.Populated -> HomeContent(state = state, callbacks = callbacks)
    }
}

@Composable
private fun HomeContent(state: HomeUiState.Populated, callbacks: HomeCallbacks) {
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
            HomeGreeting(handle = state.handle)
            // (3) Search + filter
            HomeSearchBar(
                query = state.searchQuery,
                onQueryChange = callbacks.onSearchQueryChange,
                onSubmit = callbacks.onSearchSubmit,
                onFilter = callbacks.onFilter,
            )
            // (4) Hero carousel
            HomeHeroCarousel(onHeroAction = callbacks.onHeroAction)
            // (5) Category chips
            HomeCategoryChips(onCategory = callbacks.onCategory)
            // (6) Featured Tournaments
            Column(verticalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap)) {
                HomeSectionHeader(
                    title = "Featured Tournaments",
                    actionLabel = "See All →",
                    onAction = callbacks.onSeeAllFeatured,
                )
                FeaturedTournamentCard(onOpen = callbacks.onFeaturedTournament)
            }
            // (7) Live Now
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
                    HomeSeeAll(onClick = callbacks.onSeeAllLive)
                }
                HomeLiveRail(onLiveMatch = callbacks.onLiveMatch)
            }
            // (8) Quick Actions
            Column(verticalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap)) {
                Text(
                    "Quick Actions",
                    style = HomeType.SectionTitle,
                    modifier = Modifier.padding(horizontal = HomeSpacing.Horizontal),
                )
                HomeQuickActions(callbacks = callbacks)
            }
        }
        // (9) Navy bottom bar
        HomeBottomBar(unreadChat = state.unreadChat, onNavigate = callbacks.onNavigate)
    }
}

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
