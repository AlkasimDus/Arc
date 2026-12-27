package com.arc.app.feature.home.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.arc.app.R
import com.arc.app.core.designsystem.ArcEmptyState
import com.arc.app.core.designsystem.ArcOrange
import com.arc.app.core.designsystem.ArcSearchField
import com.arc.app.core.designsystem.ArcTopBar
import com.arc.app.feature.home.domain.HomeUiState
import com.arc.app.feature.home.domain.model.HomeRecentActivity
import com.arc.app.feature.home.domain.model.HomeRoute
import com.arc.app.feature.home.ui.theme.HomeColors
import com.arc.app.feature.home.ui.theme.HomeMetrics
import com.arc.app.feature.home.ui.theme.HomeShape
import com.arc.app.feature.home.ui.theme.HomeSizeClass
import com.arc.app.feature.home.ui.theme.HomeSpacing
import com.arc.app.feature.home.ui.theme.HomeType
import com.arc.app.feature.home.ui.theme.LocalHomeMetrics
import kotlin.math.max

/**
 * HOMEPAGE-SPEC v1 / DEC-004v2 — Arc Light-default Home tab, top -> bottom sections 1..9.
 * Stateless input is the domain [HomeUiState] (ARC-57); all navigation emits
 * domain [HomeRoute] targets through [callbacks].
 *
 * Responsive metrics (v1.2.4): the root measures the `safeDrawing`-adjusted available
 * height with [BoxWithConstraints] and provides [LocalHomeMetrics] once for all populated
 * sections. Widths, touch targets, typography and Sora `tnum` scores/prize stay frozen.
 *
 * DEC-008 (ARC-85) rebaselines the VERTICAL budget only: the hero card is cropped by
 * [com.arc.app.feature.home.ui.theme.HomeResponsive.HERO_CROP] (owner red-box directive — the
 * card ends ~16dp below the CTA / figure waist instead of trailing `107dp` of empty navy) and
 * the section-gap token drops `24 -> 16dp` for a calmer top-to-bottom rhythm. §3.2 horizontal
 * metrics, §4 floors and the pinned DEC-007 bar are untouched.
 */
@Composable
fun HomeScreen(
    state: HomeUiState = HomePreviewSeed.populated(),
    callbacks: HomeCallbacks = HomeCallbacks(),
    timeOfDay: String = "evening",
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(HomeColors.Canvas)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .testTag("home_root"),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            // safeDrawing-adjusted height: status bar, cutout, nav/gesture bar and IME.
            val availableHeight = maxHeight
            val widthSizeClass = when {
                maxWidth >= 840.dp -> HomeSizeClass.Expanded
                maxWidth >= 600.dp -> HomeSizeClass.Medium
                else -> HomeSizeClass.Compact
            }
            // DEC-004v2 §2/§3 with the DEC-008 (ARC-85) hero crop: s, the hero target and the
            // hero ceiling come from HomeResponsive, all scale-driven from this measurement.
            // Medium/Expanded keep s = 1.0 and the (cropped) max band.
            val metrics = HomeMetrics.forViewport(availableHeight, widthSizeClass)
            CompositionLocalProvider(LocalHomeMetrics provides metrics) {
                HomeStateContent(
                    state = state,
                    callbacks = callbacks,
                    timeOfDay = timeOfDay,
                    availableHeight = availableHeight,
                    metrics = metrics,
                )
            }
        }
    }
}

@Composable
private fun HomeStateContent(
    state: HomeUiState,
    callbacks: HomeCallbacks,
    timeOfDay: String,
    availableHeight: Dp,
    metrics: HomeMetrics,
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
            availableHeight = availableHeight,
            metrics = metrics,
        )
    }
}

@Composable
private fun HomeContent(
    state: HomeUiState.Populated,
    callbacks: HomeCallbacks,
    timeOfDay: String,
    availableHeight: Dp,
    metrics: HomeMetrics,
) {
    var query by remember { mutableStateOf("") }
    val columnModifier = if (metrics.contentMaxWidth != null) {
        Modifier.widthIn(max = metrics.contentMaxWidth)
    } else {
        Modifier.fillMaxWidth()
    }
    val sectionGap = metrics.vs(HomeSpacing.SectionGap)
    val itemGap = metrics.vs(HomeSpacing.ItemGap)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(HomeColors.Canvas)
            .testTag("home_column"),
        contentAlignment = Alignment.TopCenter,
    ) {
    Column(
        modifier = columnModifier
            .fillMaxSize()
            .testTag("home_feed_column"),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .height(availableHeight - HomeSpacing.BottomBarHeight)
                .verticalScroll(rememberScrollState())
                .padding(bottom = sectionGap)
                .testTag("home_feed"),
            verticalArrangement = Arrangement.spacedBy(sectionGap),
        ) {
            // (1) Shared ArcTopBar — fixed 56dp, white + hairline
            ArcTopBar(
                wordmark = "Arc",
                logo = painterResource(R.drawable.ic_arc_logo),
                logoContentDescription = "Arc logo",
                actions = {
                    HomeNotificationsAction(
                        unreadChat = state.unreadChat,
                        onNotifications = callbacks.onNotifications,
                    )
                },
            )
            // (2) Greeting
            HomeGreeting(handle = state.handle, timeOfDay = timeOfDay)
            // (3) Shared ArcSearchField + 48dp filter button — fixed 48dp
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = HomeSpacing.Horizontal),
                horizontalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ArcSearchField(
                    value = query,
                    onValueChange = {
                        query = it
                        callbacks.onSearchQueryChange(it)
                    },
                    modifier = Modifier.weight(1f).testTag("home_search"),
                    placeholder = "Search tournaments, teams, players...",
                    onSearch = { callbacks.onSearchSubmit(query) },
                    searchContentDescription = "Search tournaments, teams, players",
                )
                HomeFilterButton(onFilter = callbacks.onFilter)
            }
            // Stale-cache offline banner (ARC-52 component swaps in when merged)
            if (state.isStale) {
                OfflineRetryBanner(onRetry = callbacks.onRetry)
            }
            // (4) Hero carousel — DEC-008 cropped heroHeight, art bottom-anchored, frozen CTA/copy
            HomeHeroCarousel(hero = state.hero, onHeroAction = callbacks.onHeroAction)
            // (5) Category chips — DEC-005: grey 48dp pills starting with Tournaments, no All tile
            HomeCategoryChips(onCategory = callbacks.onCategory)
            // (6) Featured Tournaments
            state.featured?.let { featured ->
                Column(verticalArrangement = Arrangement.spacedBy(itemGap)) {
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
                Column(verticalArrangement = Arrangement.spacedBy(itemGap)) {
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
            Column(verticalArrangement = Arrangement.spacedBy(itemGap)) {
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
        // (9) DEC-007 white bottom bar — pinned outside the scroll flow, fixed 80dp.
        HomeBottomBar(unreadChat = state.unreadChat, onRoute = callbacks.onRoute)
    }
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

/** 48dp bell action with orange unread dot, hosted in ArcTopBar's actions slot. */
@Composable
private fun HomeNotificationsAction(unreadChat: Int, onNotifications: () -> Unit) {
    Box(contentAlignment = Alignment.TopEnd) {
        Box(
            modifier = Modifier
                .size(HomeSpacing.TouchTarget)
                .clickable(onClick = onNotifications)
                .semantics {
                    role = Role.Button
                    contentDescription = if (unreadChat > 0) {
                        "Notifications, $unreadChat unread"
                    } else {
                        "Notifications"
                    }
                }
                .testTag("home_notifications"),
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.material3.Icon(
                painter = painterResource(R.drawable.ic_home_bell),
                contentDescription = null,
                tint = HomeColors.Ink,
                modifier = Modifier.size(22.dp),
            )
        }
        if (unreadChat > 0) {
            Box(
                modifier = Modifier
                    .padding(top = 11.dp, end = 11.dp)
                    .size(8.dp)
                    .background(ArcOrange, CircleShape),
            )
        }
    }
}
