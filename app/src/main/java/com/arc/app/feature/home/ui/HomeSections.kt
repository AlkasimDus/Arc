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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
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
import com.arc.app.feature.home.domain.model.FeaturedTournament
import com.arc.app.feature.home.domain.model.HeroItem
import com.arc.app.feature.home.domain.model.HomeRecentActivity
import com.arc.app.feature.home.domain.model.HomeRoute
import com.arc.app.feature.home.domain.model.LiveMatch
import com.arc.app.feature.home.domain.model.QuickAction
import com.arc.app.feature.home.ui.theme.HomeColors
import com.arc.app.feature.home.ui.theme.HomeShape
import com.arc.app.feature.home.ui.theme.HomeSpacing
import com.arc.app.feature.home.ui.theme.HomeType
import com.arc.app.feature.home.ui.theme.LocalHomeMetrics
import java.text.NumberFormat
import java.util.Locale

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
fun HomeGreeting(handle: String, timeOfDay: String = "evening") {
    Column(modifier = Modifier.padding(horizontal = HomeSpacing.Horizontal)) {
        Text(
            text = "Good $timeOfDay, $handle 👋",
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

/** (4) Hero carousel — navy card, stadium #10 placeholder with L92%->R35% gradient. */
@Composable
fun HomeHeroCarousel(hero: HeroItem, onHeroAction: () -> Unit) {
    // DEC-004v2 §2: elastic hero height from the measured available height.
    val heroHeight = LocalHomeMetrics.current.heroHeight
    val pageCount = hero.pageCount.coerceAtLeast(1)
    val activePage = hero.activePage.coerceIn(0, pageCount - 1)

    Column {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = HomeSpacing.Horizontal)
                .height(heroHeight)
                .clip(HomeShape.Hero)
                .background(HomeColors.Navy)
                .testTag("home_hero_carousel"),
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
                Text(hero.script, style = HomeType.HeroScript)
                Text(hero.title, style = HomeType.HeroTitle, maxLines = 2)
                Spacer(Modifier.height(10.dp))
                Box(Modifier.size(width = 48.dp, height = 3.dp).background(HomeColors.Orange))
                Spacer(Modifier.height(12.dp))
                if (hero.tagline.isNotBlank()) {
                    Text(hero.tagline, style = HomeType.HeroBody)
                    Spacer(Modifier.height(8.dp))
                }
                hero.prizeLabel?.let { prize ->
                    Text("Prize Pool: $prize", style = HomeType.HeroPrize)
                    Spacer(Modifier.height(16.dp))
                }
                Box(
                    modifier = Modifier
                        .height(HomeSpacing.TouchTarget)
                        .clip(HomeShape.Tile)
                        .background(HomeColors.Orange)
                        .clickable(onClick = onHeroAction)
                        .semantics {
                            role = Role.Button
                            contentDescription = "${hero.ctaLabel} for ${hero.title}"
                        }
                        .padding(horizontal = 20.dp)
                        .testTag("home_hero_cta"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("${hero.ctaLabel} →", style = HomeType.Cta)
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.Center,
        ) {
            (0 until pageCount).forEach { index ->
                Box(
                    modifier = Modifier
                        .size(48.dp, 28.dp)
                        .semantics {
                            role = Role.Tab
                            selected = activePage == index
                            contentDescription = "Hero slide ${index + 1}: ${hero.title}"
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = if (activePage == index) 22.dp else 6.dp, height = 6.dp)
                            .background(
                                if (activePage == index) HomeColors.Orange else HomeColors.BarInactive,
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

/** (5) "All" orange 88dp-wide tile + grey category pills. */
@Composable
fun HomeCategoryChips(selectedLabel: String = "All", onCategory: (String) -> Unit) {
    // DEC-004v2 §3.1/§3.2: All-tile height scales with s (>=48dp floor);
    // its 88dp width and the horizontal gaps stay fixed.
    val metrics = LocalHomeMetrics.current
    LazyRow(
        contentPadding = PaddingValues(horizontal = HomeSpacing.Horizontal),
        horizontalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap),
        modifier = Modifier.testTag("home_categories"),
    ) {
        item {
            Box(
                modifier = Modifier
                    .width(88.dp)
                    .height(maxOf(metrics.vs(88.dp), HomeSpacing.TouchTarget))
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

/** (6) Featured Tournaments card driven by the domain [FeaturedTournament]. */
@Composable
fun FeaturedTournamentCard(featured: FeaturedTournament, onOpen: () -> Unit) {
    // DEC-004v2 §3.1: 152dp baseline scaled by s as a height floor; the card
    // wraps taller when its intrinsic content needs it, never clipping.
    val featuredMinHeight = LocalHomeMetrics.current.vs(152.dp)
    val organizer = featured.organizer?.takeIf { it.isNotBlank() }
    val initials = organizer?.split(Regex("\\s+"))
        ?.mapNotNull { it.firstOrNull()?.uppercaseChar()?.toString() }
        ?.take(3)
        ?.joinToString("")
        ?.takeIf { it.isNotEmpty() } ?: "Arc"
    val teams = featured.maxParticipants ?: featured.participantCount
    val prize = featured.prizePool?.let { "$" + NumberFormat.getNumberInstance(Locale.US).format(it) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = HomeSpacing.Horizontal)
            .heightIn(min = featuredMinHeight)
            .clip(HomeShape.Card)
            .background(HomeColors.Card)
            .border(1.dp, HomeColors.Line, HomeShape.Card)
            .clickable(onClick = onOpen)
            .semantics {
                contentDescription = "${featured.name}, " +
                    (if (featured.registrationOpen) "registration open, " else "") +
                    (prize?.let { "$it prize pool" } ?: "no prize pool")
            }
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
                    // Layout-capped to the scaled card floor so the decorative
                    // diagonal stripe (drawn overflowing, clipped by the card)
                    // never drives the wrap-grown card height (DEC-004v2 §3.1).
                    .heightIn(max = featuredMinHeight)
                    .height(220.dp)
                    .graphicsLayer { rotationZ = 12f }
                    .clip(RoundedCornerShape(9.dp))
                    .background(HomeColors.Orange),
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                HomeIcon(R.drawable.ic_home_trophy, contentDescription = null, tint = HomeColors.White, size = 28.dp)
                Spacer(Modifier.height(4.dp))
                Text(initials, style = HomeType.HeroTitle.copy(fontSize = 20.sp), maxLines = 1)
                if (!organizer.isNullOrBlank()) {
                    Text(
                        organizer,
                        style = HomeType.Meta.copy(fontSize = 10.sp, color = HomeColors.White.copy(alpha = 0.85f)),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                    )
                }
            }
        }
        Column(
            modifier = Modifier.weight(1f).fillMaxHeight().padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                featured.name,
                style = HomeType.TileLabel.copy(fontSize = 15.sp, lineHeight = 20.sp),
                maxLines = 2,
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                featured.startsAt?.let { date ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        HomeIcon(R.drawable.ic_home_calendar, contentDescription = null, tint = HomeColors.Muted, size = 12.dp)
                        Text(date, style = HomeType.Meta.copy(fontSize = 11.sp), maxLines = 1, softWrap = false)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    HomeIcon(R.drawable.ic_home_people, contentDescription = null, tint = HomeColors.Muted, size = 12.dp)
                    Text("$teams Teams", style = HomeType.Meta.copy(fontSize = 11.sp), maxLines = 1, softWrap = false)
                }
            }
            if (featured.registrationOpen) {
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
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (prize != null) {
                    Text("$prize Prize Pool", style = HomeType.Prize, maxLines = 1, softWrap = false)
                }
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .size(HomeSpacing.TouchTarget)
                        .background(HomeColors.Orange, CircleShape)
                        .semantics { contentDescription = "Open ${featured.name}" },
                    contentAlignment = Alignment.Center,
                ) {
                    HomeIcon(R.drawable.ic_home_arrow, contentDescription = null, tint = HomeColors.White, size = 20.dp)
                }
            }
        }
    }
}

/** (7) Live Now horizontal rail — third card clips at right edge, no wrap. */
@Composable
fun HomeLiveRail(matches: List<LiveMatch>, onLiveMatch: (String) -> Unit) {
    // DEC-004v2 §3.1: 136dp rail target scaled by s as a height floor; the
    // 268dp card width (§3.2) is horizontal and never scaled.
    val railMinHeight = LocalHomeMetrics.current.vs(136.dp)
    LazyRow(
        contentPadding = PaddingValues(horizontal = HomeSpacing.Horizontal),
        horizontalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap),
        modifier = Modifier.testTag("home_live_rail"),
    ) {
        items(matches, key = { it.id }) { match ->
            val left = match.playerA.displayName
            val right = match.playerB.displayName
            val label = "$left vs $right"
            val score = "${match.scoreA} - ${match.scoreB}"
            val status = if (match.minute != null) "Live . ${match.minute}'" else if (match.isLive) "Live" else match.status
            val crestStyle = left.equals("Rangers", ignoreCase = true) || left.equals("United", ignoreCase = true)
            val leftAvatar = placeholderAvatar(left)
            val rightAvatar = placeholderAvatar(right)

            Column(
                modifier = Modifier
                    .width(268.dp)
                    .heightIn(min = railMinHeight)
                    .clip(HomeShape.Card)
                    .background(HomeColors.Card)
                    .border(1.dp, HomeColors.Line, HomeShape.Card)
                    .clickable { onLiveMatch(match.id) }
                    .semantics { contentDescription = "$label, $score, $status" }
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(HomeShape.Tile)
                        .background(if (crestStyle) HomeColors.Navy else HomeColors.Track)
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    androidx.compose.foundation.Image(
                        painter = painterResource(leftAvatar),
                        contentDescription = null,
                        modifier = Modifier.size(36.dp),
                    )
                    Text(
                        score,
                        style = if (crestStyle) HomeType.Score else HomeType.ScoreSmall,
                        maxLines = 1,
                        softWrap = false,
                    )
                    androidx.compose.foundation.Image(
                        painter = painterResource(rightAvatar),
                        contentDescription = null,
                        modifier = Modifier.size(36.dp),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(label, style = HomeType.Meta.copy(color = HomeColors.Ink), maxLines = 1, softWrap = false)
                    if (match.isLive) {
                        Box(
                            modifier = Modifier
                                .background(HomeColors.Orange, HomeShape.Pill)
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        ) {
                            Text("LIVE", style = HomeType.LiveTag, maxLines = 1)
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(6.dp).background(HomeColors.Green, CircleShape))
                    Text(status, style = HomeType.Meta.copy(fontSize = 11.sp), maxLines = 1)
                }
            }
        }
    }
}

private fun placeholderAvatar(name: String): Int = when {
    name.equals("Rangers", ignoreCase = true) -> R.drawable.ic_home_crest_rangers
    name.equals("United", ignoreCase = true) -> R.drawable.ic_home_crest_united
    name.equals("Ninja", ignoreCase = true) -> R.drawable.ic_home_avatar_ninja
    name.equals("Shroud", ignoreCase = true) -> R.drawable.ic_home_avatar_shroud
    name.equals("TenZ", ignoreCase = true) -> R.drawable.ic_home_avatar_tenz
    name.equals("s1mple", ignoreCase = true) -> R.drawable.ic_home_avatar_s1mple
    else -> R.drawable.ic_home_people
}

private data class QuickTileStyle(
    val bg: Color,
    val solid: Color,
    val iconRes: Int,
)

private fun quickTileStyle(tintKey: String): QuickTileStyle = when (tintKey) {
    "primary" -> QuickTileStyle(HomeColors.PeachBg, HomeColors.PeachSolid, R.drawable.ic_home_trophy)
    "accent" -> QuickTileStyle(HomeColors.BlueBg, HomeColors.BlueSolid, R.drawable.ic_home_gamepad)
    "success" -> QuickTileStyle(HomeColors.MintBg, HomeColors.MintSolid, R.drawable.ic_home_people)
    "warning" -> QuickTileStyle(HomeColors.LavenderBg, HomeColors.LavenderSolid, R.drawable.ic_home_bars)
    else -> QuickTileStyle(HomeColors.Track, HomeColors.Navy, R.drawable.ic_home_arrow)
}

/** (8) Quick Actions 2x2 tiles r16, driven by domain [QuickAction]. */
@Composable
fun HomeQuickActions(actions: List<QuickAction>, onAction: (QuickAction) -> Unit) {
    // DEC-004v2 §3.1: tile height 72dp scales with s (>=48dp floor) and the
    // vertical row gap scales; the horizontal tile gap stays fixed (§3.2).
    val metrics = LocalHomeMetrics.current
    Column(
        modifier = Modifier.padding(horizontal = HomeSpacing.Horizontal),
        verticalArrangement = Arrangement.spacedBy(metrics.vs(HomeSpacing.ItemGap)),
    ) {
        actions.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap)) {
                row.forEach { action ->
                    val style = quickTileStyle(action.tintKey)
                    val label = stringResource(action.labelRes)
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(maxOf(metrics.vs(72.dp), HomeSpacing.TouchTarget))
                            .clip(HomeShape.Tile)
                            .background(style.bg)
                            .clickable { onAction(action) }
                            .semantics { contentDescription = label }
                            .padding(12.dp)
                            .testTag("home_action_${action.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(HomeShape.IconTile)
                                .background(style.solid),
                            contentAlignment = Alignment.Center,
                        ) {
                            HomeIcon(style.iconRes, contentDescription = null, tint = HomeColors.White, size = 20.dp)
                        }
                        Text(
                            label,
                            style = HomeType.TileLabel.copy(fontSize = 12.sp),
                            maxLines = 2,
                            modifier = Modifier.weight(1f),
                        )
                        HomeIcon(R.drawable.ic_home_arrow, contentDescription = null, tint = style.solid, size = 16.dp)
                    }
                }
            }
        }
    }
}

/**
 * Stale-cache banner shown when [HomeUiState.Populated.isStale] is true.
 * TODO(ARC-52): replace this ui-local stub with Agent 5's OfflineRetryBanner once merged.
 */
@Composable
fun OfflineRetryBanner(onRetry: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = HomeSpacing.Horizontal)
            .clip(HomeShape.Tile)
            .background(HomeColors.Card)
            .border(1.dp, HomeColors.Line, HomeShape.Tile)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap),
    ) {
        HomeIcon(R.drawable.ic_home_bell, contentDescription = null, tint = HomeColors.Amber, size = 20.dp)
        Text(
            "You're offline. Showing your last saved feed.",
            style = HomeType.Meta.copy(color = HomeColors.Secondary),
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier
                .height(HomeSpacing.TouchTarget)
                .clip(HomeShape.Tile)
                .background(HomeColors.Track)
                .clickable(onClick = onRetry)
                .semantics { role = Role.Button; contentDescription = "Retry loading home feed" }
                .padding(horizontal = 16.dp)
                .testTag("home_offline_retry"),
            contentAlignment = Alignment.Center,
        ) {
            Text("Retry", style = HomeType.Badge.copy(color = HomeColors.Ink))
        }
    }
}

/** Recent Activity section — hidden by HomeContent when all activity buckets are empty. */
@Composable
fun HomeRecentActivitySection(activity: HomeRecentActivity) {
    // Vertical section gap scales with s (DEC-004v2 §3.1); rail gaps below are horizontal/fixed.
    val itemGap = LocalHomeMetrics.current.vs(HomeSpacing.ItemGap)
    Column(verticalArrangement = Arrangement.spacedBy(itemGap)) {
        Text(
            HomePreviewSeed.RECENT_ACTIVITY_TITLE,
            style = HomeType.SectionTitle,
            modifier = Modifier.padding(horizontal = HomeSpacing.Horizontal),
        )
        val entries = buildList<Pair<String, String>> {
            activity.notifications.forEach { n ->
                add(Pair(n.title?.takeIf { it.isNotBlank() } ?: n.type, n.body ?: n.type))
            }
            activity.friendlies.forEach { f ->
                add(Pair("Friendly vs ${f.opponent.displayName}", f.result ?: f.status))
            }
            activity.sessions.forEach { s ->
                val opponent = s.opponent?.displayName ?: "Opponent"
                add(Pair("Match vs $opponent", "${s.hostSeriesWins} - ${s.joinerSeriesWins} · ${s.seriesFormat}"))
            }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = HomeSpacing.Horizontal),
            horizontalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap),
            modifier = Modifier.testTag("home_recent_activity"),
        ) {
            items(entries, key = { "${it.first}-${it.second}" }) { entry ->
                Column(
                    modifier = Modifier
                        .width(220.dp)
                        .clip(HomeShape.Card)
                        .background(HomeColors.Card)
                        .border(1.dp, HomeColors.Line, HomeShape.Card)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(entry.first, style = HomeType.TileLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        entry.second,
                        style = HomeType.Meta,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private data class BottomTab(
    val label: String,
    val routeKey: String,
    val iconRes: Int,
    val target: HomeRoute? = null,
)

private val BottomTabs = listOf(
    BottomTab("Home", "home", R.drawable.ic_home_home),
    BottomTab("Tournaments", "tournaments", R.drawable.ic_home_trophy, HomeRoute.Tournaments),
    BottomTab("Friendlies", "friendlies", R.drawable.ic_home_play, HomeRoute.Friendlies),
    BottomTab("Chat", "chat", R.drawable.ic_home_chat, HomeRoute.Chat),
    BottomTab("Me", "profile", R.drawable.ic_home_person, HomeRoute.Me),
)

/** (9) Navy bottom bar, top r24 h80, Home active orange + 3x24 underline, Chat red badge. */
@Composable
fun HomeBottomBar(
    unreadChat: Int,
    onNavigate: (String) -> Unit = {},
    onRoute: (HomeRoute) -> Unit = { route -> onNavigate(route.shellRoute()) },
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(HomeSpacing.BottomBarHeight)
            .clip(HomeShape.BarTop)
            .background(HomeColors.Navy),
    ) {
        BottomTabs.forEach { tab ->
            val selected = tab.routeKey == "home"
            val tint = if (selected) HomeColors.Orange else HomeColors.BarInactive
            val badge = if (tab.routeKey == "chat") unreadChat else 0
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable { tab.target?.let(onRoute) }
                    .semantics {
                        role = Role.Tab
                        this.selected = selected
                        contentDescription = if (badge > 0) "${tab.label}, $badge unread" else tab.label
                    }
                    .testTag("home_tab_${tab.routeKey}"),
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
