package com.arc.app.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MailOutline
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arc.app.R

/**
 * Composite canvas of every ARC-78 shared component (frozen DS v1).
 * Single source for the `@Preview` render and the Robolectric screenshot
 * test (`ArcDesignSystemTest`), so the shot always shows shipping code.
 */
@Composable
fun ArcComponentsCanvas(modifier: Modifier = Modifier) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedTab by remember { mutableStateOf(0) }
    var selectedSegment by remember { mutableStateOf(0) }
    var selectedNav by remember { mutableStateOf(0) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ArcCanvas),
    ) {
        ArcTopBar(
            wordmark = "Arc",
            logo = painterResource(R.drawable.ic_arc_logo),
            actions = {
                ArcTopBarAction(Icons.Filled.Person, "Profile", {})
            },
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ArcDetailTopBar(
                title = "Match details",
                onBack = {},
                actions = {
                    ArcTopBarAction(
                        icon = Icons.Filled.Search,
                        contentDescription = "Search",
                        onClick = {},
                    )
                },
            )
            ArcSearchField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = "Search teams, players",
                onFilterClick = {},
                filterIcon = Icons.Filled.Menu,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ArcPrimaryButton(
                    text = "Join match",
                    onClick = {},
                    modifier = Modifier.weight(1f),
                )
                ArcSecondaryButton(
                    text = "Cancel",
                    onClick = {},
                    modifier = Modifier.weight(1f),
                )
            }
            ArcTintedButton(
                text = "View bracket",
                onClick = {},
                modifier = Modifier.fillMaxWidth(),
            )
            ArcTabs(
                tabs = listOf("Overview", "Fixtures", "Table"),
                selectedIndex = selectedTab,
                onSelected = { selectedTab = it },
            )
            ArcSegmented(
                options = listOf("Home", "Away"),
                selectedIndex = selectedSegment,
                onSelected = { selectedSegment = it },
            )
        }
        Spacer(Modifier.weight(0.2f))
        ArcBottomNav(
            items = listOf(
                ArcBottomNavItem("Home", Icons.Filled.Home),
                ArcBottomNavItem("Tournaments", Icons.Filled.Star),
                ArcBottomNavItem("Friendlies", Icons.Filled.PlayArrow),
                ArcBottomNavItem("Chat", Icons.Filled.MailOutline, badgeCount = 3),
                ArcBottomNavItem("Me", Icons.Filled.Person),
            ),
            selectedIndex = selectedNav,
            onItemSelected = { selectedNav = it },
        )
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 915)
@Composable
private fun ArcComponentsCanvasPreview() {
    ArcComponentsCanvas()
}
