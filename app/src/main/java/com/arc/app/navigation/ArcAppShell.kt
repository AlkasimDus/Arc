package com.arc.app.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MailOutline
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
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
import com.arc.app.feature.home.HomeScreen
import com.arc.app.feature.profile.ProfileScreen
import com.arc.app.feature.championleague.ChampionLeagueScreen
import com.arc.app.feature.tournaments.TournamentBracketScreen
import com.arc.app.feature.tournaments.TournamentDetailScreen
import com.arc.app.feature.tournaments.TournamentRoutes
import com.arc.app.feature.tournaments.TournamentsScreen

/**
 * 5-tab navigation shell (docs/04-ui-ux-spec.md §1, approved).
 * Bottom bar shows only on top-level destinations; full-screen forms,
 * threads and bracket view will hide it (registered here as they land).
 *
 * [tournamentsContent] is a test seam: Robolectric shell tests substitute a
 * deterministic stub so they never construct Hilt graphs or hit the network,
 * while production uses the real [TournamentsScreen].
 */
@Composable
fun ArcAppShell(
    tournamentsContent: @Composable (onNavigate: (String) -> Unit) -> Unit = { onNavigate ->
        TournamentsScreen(onNavigate = onNavigate)
    },
    chatContent: @Composable (onNavigate: (String) -> Unit) -> Unit = { onNavigate ->
        ChatScreen(onNavigate = onNavigate)
    },
    onSignOut: () -> Unit = {},
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination

    Scaffold(
        bottomBar = {
            val onTopLevel = currentDestination?.hierarchy
                ?.any { dest -> topLevelDestinations.any { it.route == dest.route } } == true
            if (onTopLevel) {
                NavigationBar {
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
                            icon = {
                                Icon(
                                    imageVector = destination.icon,
                                    contentDescription = stringResource(destination.labelRes),
                                )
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
            composable(TopLevelDestination.Home.route) { HomeScreen() }
            composable(TopLevelDestination.Tournaments.route) {
                tournamentsContent { route -> navController.navigate(route) }
            }
            composable(TopLevelDestination.Friendlies.route) { FriendliesScreen() }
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
            composable(TournamentRoutes.CHAMPION_LEAGUE) {
                ChampionLeagueScreen(onBack = { navController.popBackStack() })
            }
            composable(TournamentRoutes.DETAIL_PATTERN) { entry ->
                TournamentDetailScreen(
                    onBack = { navController.popBackStack() },
                    onNavigate = { route -> navController.navigate(route) },
                )
            }
            composable(TournamentRoutes.BRACKET_PATTERN) { entry ->
                TournamentBracketScreen(
                    tournamentId = entry.arguments?.getString("id").orEmpty(),
                    onBack = { navController.popBackStack() },
                )
            }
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
