package com.nova.gms.assistant.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.BottomNavigation
import androidx.compose.material3.BottomNavigationItem
import androidx.compose.material3.Icon
import androidx.compose.material3.ItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.nova.gms.assistant.AppViewModel
import com.nova.gms.assistant.ui.NovaGmsAssistantTheme

private sealed class Tab(val route: String, val label: String, val icon: ImageVector) {
    object Dashboard : Tab("dashboard", "Dashboard", Icons.Filled.Home)
    object Install : Tab("install", "Install", Icons.Filled.Build)
    object Tests : Tab("tests", "Tests", Icons.Filled.VerifiedUser)
    object Device : Tab("device", "Device", Icons.Filled.Smartphone)
    object Troubleshoot : Tab("troubleshoot", "Help", Icons.Filled.Description)
    object Logs : Tab("logs", "Logs", Icons.Filled.Description)
}

private val bottomTabs = listOf(
    Tab.Dashboard, Tab.Install, Tab.Tests, Tab.Device, Tab.Troubleshoot, Tab.Logs,
)

private val routes = setOf("dashboard", "install", "tests", "device", "troubleshoot", "logs")

@Composable
fun AppRoot(activity: android.app.Activity) {
    NovaGmsAssistantTheme {
        val navController = rememberNavController()
        val context = LocalContext.current
        val viewModel: AppViewModel = androidx.lifecycle.viewmodel.compose.viewModel()

        Scaffold(
            topBar = {
                CenterAlignedTopAppBar(
                    title = {
                        Text(
                            text = "Nova GMS Assistant",
                            fontSize = 18.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    navigationIcon = {
                        TextButton(onClick = {
                            val current = navController.currentDestination?.route ?: "dashboard"
                            if (current == "dashboard") navController.navigate("about") else navController.navigate("dashboard")
                        }) {
                            Text(text = "About", color = MaterialTheme.colorScheme.primary)
                        }
                    },
                    actions = {
                        TextButton(onClick = { navController.navigate("compatibility") }) {
                            Text(text = "Compat", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                )
            },
            bottomBar = {
                BottomNavigation(
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    bottomTabs.forEach { tab ->
                        val selected = routes.contains(navController.currentDestination?.route ?: "") &&
                                navController.currentDestination?.route == tab.route
                        BottomNavigationItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo("dashboard") { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) },
                            colors = ItemDefaults.bottomNavigationItemColors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        )
                    }
                }
            },
        ) { padding ->
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                NavHost(
                    navController = navController,
                    startDestination = "dashboard",
                    builder = {
                        composable("dashboard") { DashboardScreen(viewModel, navController) }
                        composable("install") { InstallerScreen(viewModel) }
                        composable("tests") { TestsScreen(viewModel) }
                        composable("device") { DeviceScreen(viewModel) }
                        composable("troubleshoot") { TroubleshootingScreen() }
                        composable("logs") { LogsScreen(viewModel, context) }
                        composable("compatibility") { CompatibilityScreen(viewModel) }
                        composable("recovery") { RecoveryScreen(viewModel) }
                        composable("about") { AboutScreen(viewModel) }
                    },
                )
            }
        }
    }
}
