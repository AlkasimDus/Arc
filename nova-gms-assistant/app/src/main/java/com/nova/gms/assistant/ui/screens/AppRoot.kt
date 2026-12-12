package com.nova.gms.assistant.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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

@Composable
fun AppRoot(activity: android.app.Activity) {
    NovaGmsAssistantTheme {
        val navController = rememberNavController()
        val context = LocalContext.current
        val viewModel: AppViewModel = androidx.lifecycle.viewmodel.compose.viewModel()

        Scaffold(
            topBar = {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = {
                            val current = navController.currentDestination?.route ?: "dashboard"
                            if (current == "dashboard") navController.navigate("about") else navController.navigate("dashboard")
                        }) {
                            Text(text = "About", color = MaterialTheme.colorScheme.primary)
                        }
                        Text(
                            text = "Nova GMS Assistant",
                            fontSize = 18.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                        TextButton(onClick = { navController.navigate("compatibility") }) {
                            Text(text = "Compat", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            },
            bottomBar = {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        bottomTabs.forEach { tab ->
                            val selected = navController.currentDestination?.route == tab.route
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .padding(horizontal = 2.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                        else Color.Transparent,
                                    )
                                    .clickable {
                                        navController.navigate(tab.route) {
                                            popUpTo("dashboard") { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = tab.label,
                                    tint = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = tab.label,
                                    fontSize = 11.sp,
                                    color = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            },
        ) { padding ->
            Box(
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
