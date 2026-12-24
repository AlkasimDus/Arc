package com.arc.app.feature.friendlies

import androidx.compose.runtime.Composable
import com.arc.app.feature.friendmatch.navigation.FriendMatchRouteScreen
import com.arc.app.feature.friendmatch.navigation.FriendMatchRoutes
import com.arc.app.feature.friendmatch.ui.common.FriendMatchUiController

/**
 * SCR-12 / ARC-25 — the Friendlies bottom-nav tab renders the Friend Match Hub
 * directly, with no intermediate landing button or extra tap.
 */
@Composable
fun FriendliesScreen(
    controller: FriendMatchUiController,
    onNavigate: (String) -> Unit,
    onBack: () -> Unit,
    isAuthenticated: Boolean = true,
    onLogin: () -> Unit = {},
    overlaySettingsLauncher: () -> Unit = {},
    overlayStoreLauncher: () -> Unit = {},
    overlayPermissionProvider: () -> Boolean = { false },
) {
    FriendMatchRouteScreen(
        route = FriendMatchRoutes.HOME,
        controller = controller,
        onNavigate = onNavigate,
        onBack = onBack,
        isAuthenticated = isAuthenticated,
        onLogin = onLogin,
        overlaySettingsLauncher = overlaySettingsLauncher,
        overlayStoreLauncher = overlayStoreLauncher,
        overlayPermissionProvider = overlayPermissionProvider,
    )
}
