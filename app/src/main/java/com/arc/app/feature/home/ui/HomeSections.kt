package com.arc.app.feature.home.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arc.app.R
import com.arc.app.feature.home.ui.theme.HomeColors
import com.arc.app.feature.home.ui.theme.HomeShape
import com.arc.app.feature.home.ui.theme.HomeSpacing
import com.arc.app.feature.home.ui.theme.HomeType
import kotlinx.coroutines.launch

/** (1) Top bar — official Arc logo badge, brand name, notifications with orange dot. */
@Composable
fun HomeTopBar(unreadChat: Int, onNotifications: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .padding(horizontal = HomeSpacing.Horizontal),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.foundation.Image(
            painter = painterResource(R.drawable.ic_arc_logo),
            contentDescription = "Arc logo",
            modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)),
        )
        Spacer(Modifier.width(8.dp))
        Text("Arc", style = HomeType.Brand)
        Spacer(Modifier.weight(1f))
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
                HomeIcon(R.drawable.ic_home_bell, contentDescription = null, tint = HomeColors.Ink, size = 22.dp)
            }
            if (unreadChat > 0) {
                Box(
                    modifier = Modifier
                        .padding(top = 11.dp, end = 11.dp)
                        .size(8.dp)
                        .background(HomeColors.Orange, CircleShape),
                )
            }
        }
    }
}

/** (2) Greeting + companion subtitle. */
@Composable
fun HomeGreeting(handle: String) {
    Column(modifier = Modifier.padding(horizontal = HomeSpacing.Horizontal)) {
        Text(
            text = "Good evening, $handle 👋",
            style = HomeType.Greeting,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text("Your ultimate eFootball companion", style = HomeType.Subtitle)
    }
}

/** (3) Search pill + separate navy filter button, both >= 48dp. */
@Composable
fun HomeSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: (String) -> Unit,
    onFilter: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = HomeSpacing.Horizontal),
        horizontalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSubmit(query) }),
            textStyle = HomeType.Body.copy(color = HomeColors.Ink),
            modifier = Modifier
                .weight(1f)
                .height(HomeSpacing.TouchTarget)
                .background(HomeColors.Track, HomeShape.Pill)
                .padding(horizontal = 16.dp)
                .semantics { contentDescription = "Search tournaments, teams, players" }
                .testTag("home_search"),
            decorationBox = { inner ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HomeIcon(R.drawable.ic_home_search, contentDescription = null, tint = HomeColors.Muted, size = 18.dp)
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) {
                            Text(
                                "Search tournaments, teams, players...",
                                style = HomeType.Body.copy(color = HomeColors.Muted),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        } else {
                            inner()
                        }
                    }
                }
            },
        )
        Box(
            modifier = Modifier
                .size(HomeSpacing.TouchTarget)
                .background(HomeColors.Navy, RoundedCornerShape(14.dp))
                .clickable(onClick = onFilter)
                .semantics { contentDescription = "Filter home feed" }
                .testTag("home_filter"),
            contentAlignment = Alignment.Center,
        ) {
            HomeIcon(R.drawable.ic_home_sliders, contentDescription = null, tint = HomeColors.White, size = 20.dp)
        }
    }
}

private data class HeroSlide(
    val title: String,
    val tagline: String,
    val prize: String,
    val cta: String,
)

private val HeroSlides = listOf(
    HeroSlide("Summer Cup 2026", "Play . Compete . Enjoy", "$5,000", "Register Now"),
    HeroSlide("Winter Cup 2027", "Play . Compete . Enjoy", "$3,500", "Register Now"),
    HeroSlide("Arc Masters 2026", "Play . Compete . Enjoy", "$2,000", "Join Now"),
)

/** (4) Hero carousel — navy card, stadium #10 placeholder with L92%->R35% gradient. */
@Composable
fun HomeHeroCarousel(onHeroAction: () -> Unit) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val currentPage = listState.firstVisibleItemIndex.coerceIn(0, HeroSlides.lastIndex)

    Column {
        LazyRow(
            state = listState,
            contentPadding = PaddingValues(horizontal = HomeSpacing.Horizontal),
            horizontalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap),
            modifier = Modifier.testTag("home_hero_carousel"),
        ) {
            itemsIndexed(HeroSlides) { _, slide ->
                Box(
                    modifier = Modifier
                        .fillParentMaxWidth()
                        .height(300.dp)
                        .clip(HomeShape.Hero)
                        .background(HomeColors.Navy),
                ) {
                    androidx.compose.foundation.Image(
                        painter = painterResource(R.drawable.ic_home_hero_stadium),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Text(
                        text = "#10",
                        style = HomeType.HeroTitle.copy(fontSize = 52.sp, color = HomeColors.White.copy(alpha = 0.85f)),
                        modifier = Modifier.align(Alignment.TopEnd).padding(top = 88.dp, end = 28.dp),
                    )
                    Box(
                        modifier = Modifier.fillMaxSize().background(
                            Brush.horizontalGradient(
                                0f to HomeColors.Navy.copy(alpha = 0.92f),
                                1f to HomeColors.Navy.copy(alpha = 0.35f),
                            ),
                        ),
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(250.dp)
                            .padding(20.dp),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text("Arc", style = HomeType.HeroScript)
                        Text(slide.title, style = HomeType.HeroTitle, maxLines = 2)
                        Spacer(Modifier.height(10.dp))
                        Box(Modifier.size(width = 48.dp, height = 3.dp).background(HomeColors.Orange))
                        Spacer(Modifier.height(12.dp))
                        Text(slide.tagline, style = HomeType.HeroBody)
                        Spacer(Modifier.height(8.dp))
                        Text("Prize Pool: ${slide.prize}", style = HomeType.HeroPrize)
                        Spacer(Modifier.height(16.dp))
                        Box(
                            modifier = Modifier
                                .height(HomeSpacing.TouchTarget)
                                .clip(HomeShape.Tile)
                                .background(HomeColors.Orange)
                                .clickable(onClick = onHeroAction)
                                .semantics {
                                    role = Role.Button
                                    contentDescription = "${slide.cta} for ${slide.title}"
                                }
                                .padding(horizontal = 20.dp)
                                .testTag("home_hero_cta"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("${slide.cta} →", style = HomeType.Cta)
                        }
                    }
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.Center,
        ) {
            HeroSlides.forEachIndexed { index, slide ->
                Box(
                    modifier = Modifier
                        .size(48.dp, 28.dp)
                        .clickable { scope.launch { listState.animateScrollToItem(index) } }
                        .semantics {
                            role = Role.Tab
                            selected = currentPage == index
                            contentDescription = "Hero slide ${index + 1}: ${slide.title}"
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = if (currentPage == index) 22.dp else 6.dp, height = 6.dp)
                            .background(
                                if (currentPage == index) HomeColors.Orange else HomeColors.BarInactive,
                                HomeShape.Pill,
                            ),
                    )
                }
            }
        }
    }
}

private data class CategoryItem(val label: String, val iconRes: Int)

private val CategoryItems = listOf(
    CategoryItem("Tournaments", R.drawable.ic_home_trophy),
    CategoryItem("Friendlies", R.drawable.ic_home_gamepad),
    CategoryItem("Teams", R.drawable.ic_home_teams),
    CategoryItem("Rankings", R.drawable.ic_home_bars),
    CategoryItem("Favorites", R.drawable.ic_home_star),
)

/** (5) "All" orange 88x88 tile + grey category pills. */
@Composable
fun HomeCategoryChips(selectedLabel: String = "All", onCategory: (String) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = HomeSpacing.Horizontal),
        horizontalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap),
        modifier = Modifier.testTag("home_categories"),
    ) {
        item {
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .background(HomeColors.Orange, HomeShape.AllTile)
                    .clickable { onCategory("All") }
                    .semantics {
                        role = Role.Tab
                        selected = selectedLabel == "All"
                        contentDescription = "All categories"
                    }
                    .testTag("home_category_all"),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    HomeIcon(R.drawable.ic_home_trophy, contentDescription = null, tint = HomeColors.White, size = 24.dp)
                    Spacer(Modifier.height(4.dp))
                    Text("All", style = HomeType.TileWhite)
                }
            }
        }
        items(CategoryItems, key = { it.label }) { item ->
            Row(
                modifier = Modifier
                    .height(HomeSpacing.TouchTarget)
                    .background(HomeColors.Track, HomeShape.Pill)
                    .clickable { onCategory(item.label) }
                    .semantics {
                        role = Role.Tab
                        selected = selectedLabel == item.label
                        contentDescription = "${item.label} category"
                    }
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HomeIcon(item.iconRes, contentDescription = null, tint = HomeColors.Navy, size = 18.dp)
                Text(item.label, style = HomeType.TileLabel, maxLines = 1, softWrap = false)
            }
        }
    }
}

/** (6) Featured Tournaments placeholder card matching the approved render. */
@Composable
fun FeaturedTournamentCard(onOpen: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = HomeSpacing.Horizontal)
            .height(152.dp)
            .clip(HomeShape.Card)
            .background(HomeColors.Card)
            .border(1.dp, HomeColors.Line, HomeShape.Card)
            .clickable(onClick = onOpen)
            .semantics { contentDescription = "SEF eFootball Championship 2026, registration open, 5000 dollar prize pool" }
            .testTag("home_featured_card"),
    ) {
        Box(
            modifier = Modifier
                .width(132.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp))
                .background(HomeColors.Navy),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .width(18.dp)
                    .height(220.dp)
                    .graphicsLayer { rotationZ = 12f }
                    .clip(RoundedCornerShape(9.dp))
                    .background(HomeColors.Orange),
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                HomeIcon(R.drawable.ic_home_trophy, contentDescription = null, tint = HomeColors.White, size = 28.dp)
                Spacer(Modifier.height(4.dp))
                Text("SEF", style = HomeType.HeroTitle.copy(fontSize = 20.sp), maxLines = 1)
                Text(
                    "Sade Esport\nFederation",
                    style = HomeType.Meta.copy(fontSize = 10.sp, color = HomeColors.White.copy(alpha = 0.85f)),
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f).fillMaxHeight().padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                "SEF eFootball Championship 2026",
                style = HomeType.TileLabel.copy(fontSize = 15.sp, lineHeight = 20.sp),
                maxLines = 2,
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    HomeIcon(R.drawable.ic_home_calendar, contentDescription = null, tint = HomeColors.Muted, size = 12.dp)
                    Text("Dec 20 - 31, 2026", style = HomeType.Meta.copy(fontSize = 11.sp), maxLines = 1, softWrap = false)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    HomeIcon(R.drawable.ic_home_people, contentDescription = null, tint = HomeColors.Muted, size = 12.dp)
                    Text("128 Teams", style = HomeType.Meta.copy(fontSize = 11.sp), maxLines = 1, softWrap = false)
                }
            }
            Row(
                modifier = Modifier
                    .background(HomeColors.BadgeBg, HomeShape.Pill)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(Modifier.size(6.dp).background(HomeColors.BadgeDot, CircleShape))
                Text("Registration Open .", style = HomeType.Badge, maxLines = 1, softWrap = false)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("$5,000 Prize Pool", style = HomeType.Prize, maxLines = 1, softWrap = false)
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .size(HomeSpacing.TouchTarget)
                        .background(HomeColors.Orange, CircleShape)
                        .semantics { contentDescription = "Open SEF eFootball Championship 2026" },
                    contentAlignment = Alignment.Center,
                ) {
                    HomeIcon(R.drawable.ic_home_arrow, contentDescription = null, tint = HomeColors.White, size = 20.dp)
                }
            }
        }
    }
}

private data class LiveMatch(
    val id: String,
    val label: String,
    val left: String,
    val right: String,
    val score: String,
    val leftAvatar: Int,
    val rightAvatar: Int?,
    val status: String,
    val crestStyle: Boolean = false,
)

private val LiveMatches = listOf(
    LiveMatch(
        id = "rangers-united",
        label = "Rangers FC vs United FC",
        left = "Rangers",
        right = "United",
        score = "1 - 0",
        leftAvatar = R.drawable.ic_home_crest_rangers,
        rightAvatar = R.drawable.ic_home_crest_united,
        status = "Live . 32'",
        crestStyle = true,
    ),
    LiveMatch(
        id = "ninja-shroud",
        label = "Ninja vs Shroud",
        left = "Ninja",
        right = "Shroud",
        score = "2 - 1",
        leftAvatar = R.drawable.ic_home_avatar_ninja,
        rightAvatar = R.drawable.ic_home_avatar_shroud,
        status = "Live . 68'",
    ),
    LiveMatch(
        id = "tenz-s1mple",
        label = "TenZ vs s1mple",
        left = "TenZ",
        right = "s1mple",
        score = "0 - 0",
        leftAvatar = R.drawable.ic_home_avatar_tenz,
        rightAvatar = R.drawable.ic_home_avatar_s1mple,
        status = "Live . 12'",
    ),
)

/** (7) Live Now horizontal rail — third card clips at right edge, no wrap. */
@Composable
fun HomeLiveRail(onLiveMatch: (String) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = HomeSpacing.Horizontal),
        horizontalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap),
        modifier = Modifier.testTag("home_live_rail"),
    ) {
        items(LiveMatches, key = { it.id }) { match ->
            Column(
                modifier = Modifier
                    .width(268.dp)
                    .clip(HomeShape.Card)
                    .background(HomeColors.Card)
                    .border(1.dp, HomeColors.Line, HomeShape.Card)
                    .clickable { onLiveMatch(match.id) }
                    .semantics { contentDescription = "${match.label}, ${match.score}, ${match.status}" }
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(HomeShape.Tile)
                        .background(if (match.crestStyle) HomeColors.Navy else HomeColors.Track)
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    androidx.compose.foundation.Image(
                        painter = painterResource(match.leftAvatar),
                        contentDescription = null,
                        modifier = Modifier.size(36.dp),
                    )
                    Text(
                        match.score,
                        style = if (match.crestStyle) HomeType.Score else HomeType.ScoreSmall,
                        maxLines = 1,
                        softWrap = false,
                    )
                    androidx.compose.foundation.Image(
                        painter = painterResource(match.rightAvatar ?: match.leftAvatar),
                        contentDescription = null,
                        modifier = Modifier.size(36.dp),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("${match.left} vs ${match.right}", style = HomeType.Meta.copy(color = HomeColors.Ink), maxLines = 1, softWrap = false)
                    Box(
                        modifier = Modifier
                            .background(HomeColors.Orange, HomeShape.Pill)
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    ) {
                        Text("LIVE", style = HomeType.LiveTag, maxLines = 1)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(6.dp).background(HomeColors.Green, CircleShape))
                    Text(match.status, style = HomeType.Meta.copy(fontSize = 11.sp), maxLines = 1)
                }
            }
        }
    }
}

private data class QuickAction(
    val label: String,
    val bg: Color,
    val solid: Color,
    val iconRes: Int,
    val tag: String,
)

private val QuickActions = listOf(
    QuickAction("Join Tournament", HomeColors.PeachBg, HomeColors.PeachSolid, R.drawable.ic_home_trophy, "home_action_join"),
    QuickAction("Create Friendly", HomeColors.BlueBg, HomeColors.BlueSolid, R.drawable.ic_home_gamepad, "home_action_friendly"),
    QuickAction("My Stats", HomeColors.LavenderBg, HomeColors.LavenderSolid, R.drawable.ic_home_bars, "home_action_stats"),
    QuickAction("Invite Friend", HomeColors.MintBg, HomeColors.MintSolid, R.drawable.ic_home_people, "home_action_invite"),
)

/** (8) Quick Actions 2x2 tiles h72 r16 gap12. */
@Composable
fun HomeQuickActions(callbacks: HomeCallbacks) {
    val handlers = listOf(
        callbacks.onJoinTournament,
        callbacks.onCreateFriendly,
        callbacks.onMyStats,
        callbacks.onInviteFriend,
    )
    Column(
        modifier = Modifier.padding(horizontal = HomeSpacing.Horizontal),
        verticalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap),
    ) {
        QuickActions.chunked(2).forEachIndexed { row, actions ->
            Row(horizontalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap)) {
                actions.forEachIndexed { col, action ->
                    val onClick = handlers[row * 2 + col]
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(72.dp)
                            .clip(HomeShape.Tile)
                            .background(action.bg)
                            .clickable(onClick = onClick)
                            .semantics { contentDescription = action.label }
                            .padding(12.dp)
                            .testTag(action.tag),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(HomeShape.IconTile)
                                .background(action.solid),
                            contentAlignment = Alignment.Center,
                        ) {
                            HomeIcon(action.iconRes, contentDescription = null, tint = HomeColors.White, size = 20.dp)
                        }
                        Text(
                            action.label,
                            style = HomeType.TileLabel.copy(fontSize = 12.sp),
                            maxLines = 2,
                            modifier = Modifier.weight(1f),
                        )
                        HomeIcon(R.drawable.ic_home_arrow, contentDescription = null, tint = action.solid, size = 16.dp)
                    }
                }
            }
        }
    }
}

private data class BottomTab(
    val label: String,
    val route: String,
    val iconRes: Int,
    val badge: Int = 0,
)

private val BottomTabs = listOf(
    BottomTab("Home", HomeRoutes.HOME, R.drawable.ic_home_home),
    BottomTab("Tournaments", HomeRoutes.TOURNAMENTS, R.drawable.ic_home_trophy),
    BottomTab("Friendlies", HomeRoutes.FRIENDLIES, R.drawable.ic_home_play),
    BottomTab("Chat", HomeRoutes.CHAT, R.drawable.ic_home_chat, 3),
    BottomTab("Me", HomeRoutes.PROFILE, R.drawable.ic_home_person),
)

/** (9) Navy bottom bar, top r24 h80, Home active orange + 3x24 underline, Chat red badge. */
@Composable
fun HomeBottomBar(unreadChat: Int, onNavigate: (String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(HomeSpacing.BottomBarHeight)
            .clip(HomeShape.BarTop)
            .background(HomeColors.Navy),
    ) {
        BottomTabs.forEach { tab ->
            val selected = tab.route == HomeRoutes.HOME
            val tint = if (selected) HomeColors.Orange else HomeColors.BarInactive
            val badge = if (tab.route == HomeRoutes.CHAT) unreadChat else 0
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable { onNavigate(tab.route) }
                    .semantics {
                        role = Role.Tab
                        this.selected = selected
                        contentDescription = if (badge > 0) "${tab.label}, $badge unread" else tab.label
                    }
                    .testTag("home_tab_${tab.route}"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(contentAlignment = Alignment.TopEnd) {
                    HomeIcon(tab.iconRes, contentDescription = null, tint = tint, size = 22.dp)
                    if (badge > 0) {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .background(HomeColors.Red, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                badge.toString(),
                                style = HomeType.LiveTag.copy(fontSize = 9.sp),
                                maxLines = 1,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(tab.label, style = HomeType.BottomNav.copy(color = tint), maxLines = 1, softWrap = false)
                if (selected) {
                    Spacer(Modifier.height(3.dp))
                    Box(Modifier.size(width = 24.dp, height = 3.dp).background(HomeColors.Orange))
                }
            }
        }
    }
}

/** Shared tintable vector glyph from feature/home resources. */
@Composable
private fun HomeIcon(
    resId: Int,
    contentDescription: String?,
    tint: Color,
    size: androidx.compose.ui.unit.Dp = 20.dp,
) {
    androidx.compose.material3.Icon(
        painter = painterResource(resId),
        contentDescription = contentDescription,
        tint = tint,
        modifier = Modifier.size(size),
    )
}
