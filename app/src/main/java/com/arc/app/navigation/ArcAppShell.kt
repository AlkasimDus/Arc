package com.arc.app.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MailOutline
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.arc.app.R
import com.arc.app.feature.chat.ChatRoutes
import com.arc.app.feature.chat.ChatScreen
import com.arc.app.feature.chat.ChatThreadScreen
import com.arc.app.feature.friendlies.FriendliesScreen
import com.arc.app.feature.friendmatch.navigation.FriendMatchRouteScreen
import com.arc.app.feature.friendmatch.navigation.FriendMatchRoutes
import com.arc.app.feature.friendmatch.overlay.onboarding.gameStoreIntent
import com.arc.app.feature.friendmatch.overlay.onboarding.overlaySettingsIntent
import com.arc.app.feature.friendmatch.ui.common.FriendMatchUiController
import com.arc.app.feature.friendmatch.ui.common.rememberFriendMatchUiController
import com.arc.app.feature.home.ui.HomeCallbacks
import com.arc.app.feature.home.ui.HomeScreen
import com.arc.app.feature.profile.ProfileScreen
import com.arc.app.feature.tournaments.ui.S1TournamentListRoute
import com.arc.app.feature.tournaments.ui.S2TournamentDetailRoute
import com.arc.app.feature.tournaments.ui.S3BracketRoute
import com.arc.app.feature.tournaments.ui.S4ChampionLeagueRoute
import com.arc.app.feature.tournaments.ui.TournamentUiRoutes
import com.arc.app.ui.theme.ArcColors
import com.arc.app.ui.theme.ArcSpacing

/**
 * 5-tab navigation shell (docs/04-ui-ux-spec.md §1, approved).
 * Bottom bar shows only on top-level destinations; full-screen forms,
 * threads and bracket view will hide it (registered here as they land).
 *
 * [tournamentsContent] is a test seam: Robolectric shell tests substitute a
 * deterministic stub so they never construct Hilt graphs or hit the network,
 * while production uses the real [TournamentsScreen]. [friendMatchController]
 * is the equivalent seam for Friend Match route tests.
 */
@Composable
fun ArcAppShell(
    homeContent: @Composable (onNavigate: (String) -> Unit) -> Unit = { onNavigate ->
        HomeScreen(callbacks = HomeCallbacks(onNavigate = onNavigate))
    },
    tournamentsContent: @Composable (onNavigate: (String) -> Unit) -> Unit = { onNavigate ->
        S1TournamentListRoute(onNavigate = onNavigate)
    },
    chatContent: @Composable (onNavigate: (String) -> Unit) -> Unit = { onNavigate ->
        ChatScreen(onNavigate = onNavigate)
    },
    onSignOut: () -> Unit = {},
    friendMatchController: FriendMatchUiController? = null,
    isFriendMatchAuthenticated: Boolean = true,
    onFriendMatchLogin: () -> Unit = {},
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val context = LocalContext.current
    val fmController = friendMatchController ?: rememberFriendMatchUiController()

    val friendMatchNavigate: (String) -> Unit = { target -> navController.navigate(target) }
    val friendMatchBack: () -> Unit = { navController.popBackStack() }
    val overlaySettingsLauncher: () -> Unit = {
        runCatching { context.startActivity(overlaySettingsIntent(context)) }
    }
    val overlayStoreLauncher: () -> Unit = {
        val packageId = fmController.uiState.value.overlayOnboarding.config.efootballPackageId
        gameStoreIntent(packageId)?.let { runCatching { context.startActivity(it) } }
    }
    val overlayPermissionProvider: () -> Boolean = {
        com.arc.app.feature.friendmatch.overlay.onboarding.isOverlayPermissionGranted(context)
    }
    val friendMatchScreen: @Composable (String) -> Unit = { route ->
        if (FriendMatchRoutes.baseRoute(route) == FriendMatchRoutes.HOME) {
            FriendliesScreen(
                controller = fmController,
                onNavigate = friendMatchNavigate,
                onBack = friendMatchBack,
                isAuthenticated = isFriendMatchAuthenticated,
                onLogin = onFriendMatchLogin,
                overlaySettingsLauncher = overlaySettingsLauncher,
                overlayStoreLauncher = overlayStoreLauncher,
                overlayPermissionProvider = overlayPermissionProvider,
            )
        } else {
            FriendMatchRouteScreen(
                route = route,
                controller = fmController,
                onNavigate = friendMatchNavigate,
                onBack = friendMatchBack,
                isAuthenticated = isFriendMatchAuthenticated,
                onLogin = onFriendMatchLogin,
                overlaySettingsLauncher = overlaySettingsLauncher,
                overlayStoreLauncher = overlayStoreLauncher,
                overlayPermissionProvider = overlayPermissionProvider,
            )
        }
    }

    Scaffold(
        bottomBar = {
            val onTopLevel = currentDestination?.hierarchy
                ?.any { dest -> topLevelDestinations.any { it.route == dest.route } } == true
            if (onTopLevel && currentDestination?.route != TopLevelDestination.Home.route) {
                NavigationBar(
                    modifier = Modifier.height(ArcSpacing.BottomNavHeight),
                    containerColor = ArcColors.Surface1,
                    contentColor = ArcColors.Text2,
                ) {
                    topLevelDestinations.forEach { destination ->
                        val selected = currentDestination?.hierarchy
                            ?.any { it.route == destination.route } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(destination.route) {
                                    popUpTo(navController.graph.startDestinationId) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = ArcColors.Orange,
                                selectedTextColor = ArcColors.Orange,
                                unselectedIconColor = ArcColors.Text3,
                                unselectedTextColor = ArcColors.Text3,
                                indicatorColor = ArcColors.Surface3,
                            ),
                            icon = {
                                Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                                    Icon(
                                        imageVector = destination.icon,
                                        contentDescription = stringResource(destination.labelRes),
                                    )
                                    if (selected) {
                                        Box(
                                            modifier = Modifier
                                                .size(4.dp)
                                                .background(ArcColors.OrangeFill, CircleShape),
                                        )
                                    }
                                }
                            },
                            label = { Text(stringResource(destination.labelRes)) },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = TopLevelDestination.Home.route,
            modifier = Modifier.padding(innerPadding),
        ) {
            composable(TopLevelDestination.Home.route) {
                homeContent { route -> navController.navigate(route) }
            }
            composable(TopLevelDestination.Tournaments.route) {
                tournamentsContent { route -> navController.navigate(route) }
            }
            composable(TopLevelDestination.Friendlies.route) {
                friendMatchScreen(FriendMatchRoutes.HOME)
            }
            composable(TopLevelDestination.Chat.route) {
                chatContent { route -> navController.navigate(route) }
            }
            composable(ChatRoutes.THREAD_PATTERN) { entry ->
                ChatThreadScreen(
                    conversationId = entry.arguments?.getString("conversationId").orEmpty(),
                    onBack = { navController.popBackStack() },
                )
            }
            composable(TopLevelDestination.Profile.route) {
                ProfileScreen(onSignOut = onSignOut)
            }
            // Tournaments increment routes — hidden bottom bar: not top-level
            // destinations (docs/04 §1). SCR-09: creation is superseded by the
            // Arc Champion League screen.
            composable(TournamentUiRoutes.CHAMPION_LEAGUE) {
                S4ChampionLeagueRoute(onBack = { navController.popBackStack() })
            }
            composable(TournamentUiRoutes.DETAIL_PATTERN) { entry ->
                S2TournamentDetailRoute(
                    tournamentId = entry.arguments?.getString("id").orEmpty(),
                    onBack = { navController.popBackStack() },
                    onNavigate = { route -> navController.navigate(route) },
                )
            }
            composable(TournamentUiRoutes.BRACKET_PATTERN) { entry ->
                S3BracketRoute(
                    tournamentId = entry.arguments?.getString("id").orEmpty(),
                    onBack = { navController.popBackStack() },
                    onNavigate = { route -> navController.navigate(route) },
                )
            }
            // Friend Match routes (contract §7) — guarded by auth and current
            // server-backed membership inside FriendMatchRouteScreen.
            composable(FriendMatchRoutes.HOME) { friendMatchScreen(FriendMatchRoutes.HOME) }
            composable(FriendMatchRoutes.ROOMS) { friendMatchScreen(FriendMatchRoutes.ROOMS) }
            composable(FriendMatchRoutes.ROOM_DETAIL) { entry ->
                friendMatchScreen(
                    FriendMatchRoutes.roomDetail(entry.arguments?.getString(FriendMatchRoutes.ARG_LISTING_ID).orEmpty()),
                )
            }
            composable(FriendMatchRoutes.CREATE_ROOM) { friendMatchScreen(FriendMatchRoutes.CREATE_ROOM) }
            composable(FriendMatchRoutes.REQUESTS) { friendMatchScreen(FriendMatchRoutes.REQUESTS) }
            composable(FriendMatchRoutes.REQUEST_DETAIL) { entry ->
                friendMatchScreen(
                    FriendMatchRoutes.requestDetail(entry.arguments?.getString(FriendMatchRoutes.ARG_REQUEST_ID).orEmpty()),
                )
            }
            composable(FriendMatchRoutes.LOBBY_HOME) { friendMatchScreen(FriendMatchRoutes.LOBBY_HOME) }
            composable(FriendMatchRoutes.LOBBY) { entry ->
                friendMatchScreen(
                    FriendMatchRoutes.lobby(entry.arguments?.getString(FriendMatchRoutes.ARG_SESSION_ID).orEmpty()),
                )
            }
            composable(FriendMatchRoutes.HISTORY) { friendMatchScreen(FriendMatchRoutes.HISTORY) }
            composable(FriendMatchRoutes.STATS) { friendMatchScreen(FriendMatchRoutes.STATS) }
            composable(FriendMatchRoutes.FRIENDS) { friendMatchScreen(FriendMatchRoutes.FRIENDS) }
            composable(FriendMatchRoutes.FRIEND_PROFILE) { entry ->
                friendMatchScreen(
                    FriendMatchRoutes.friendProfile(entry.arguments?.getString(FriendMatchRoutes.ARG_USER_ID).orEmpty()),
                )
            }
            composable(FriendMatchRoutes.SETTINGS) { friendMatchScreen(FriendMatchRoutes.SETTINGS) }
        }
    }
}

// internal: ArcNavigationTest locks the tab set/order (Stage 9a).
internal val topLevelDestinations = listOf(
    TopLevelDestination.Home,
    TopLevelDestination.Tournaments,
    TopLevelDestination.Friendlies,
    TopLevelDestination.Chat,
    TopLevelDestination.Profile,
)

sealed class TopLevelDestination(
    val route: String,
    val labelRes: Int,
    val icon: ImageVector,
) {
    data object Home : TopLevelDestination("home", R.string.nav_home, Icons.Filled.Home)
    // Core-icons only (dex budget): Star/PlayArrow are placeholders until custom
    // brand vectors land per docs/05 §7.
    data object Tournaments :
        TopLevelDestination("tournaments", R.string.nav_tournaments, Icons.Filled.Star)
    data object Friendlies :
        TopLevelDestination("friendlies", R.string.nav_friendlies, Icons.Filled.PlayArrow)
    data object Chat : TopLevelDestination("chat", R.string.nav_chat, Icons.Filled.MailOutline)
    data object Profile : TopLevelDestination("profile", R.string.nav_profile, Icons.Filled.Person)
}
