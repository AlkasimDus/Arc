package com.arc.app.feature.friendmatch.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.arc.app.feature.friendmatch.ui.common.FriendMatchFilters
import com.arc.app.feature.friendmatch.ui.common.TeamTypeUi
import com.arc.app.ui.components.ArcSegmentedControl
import com.arc.app.ui.theme.ArcColors
import com.arc.app.ui.theme.ArcType

/** Supported board filters only; all fields map to the frozen list_rooms contract. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FriendMatchFiltersSheet(
    filters: FriendMatchFilters,
    onApply: (FriendMatchFilters) -> Unit,
    onDismiss: () -> Unit,
) {
    var teamType by remember(filters) { mutableStateOf(filters.teamType) }
    var region by remember(filters) { mutableStateOf(filters.region.orEmpty()) }
    var language by remember(filters) { mutableStateOf(filters.language.orEmpty()) }
    val teamOptions = listOf("All teams", "Dream Team", "Authentic")
    val selectedTeam = when (teamType) {
        null -> teamOptions[0]
        TeamTypeUi.DREAM_TEAM -> teamOptions[1]
        TeamTypeUi.AUTHENTIC_TEAM -> teamOptions[2]
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = ArcColors.Surface1,
        contentColor = ArcColors.Text,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Filters", style = ArcType.Title)
            Text("Team type", style = ArcType.Overline)
            ArcSegmentedControl(
                options = teamOptions,
                selected = selectedTeam,
                onSelect = { choice ->
                    teamType = when (choice) {
                        "Dream Team" -> TeamTypeUi.DREAM_TEAM
                        "Authentic" -> TeamTypeUi.AUTHENTIC_TEAM
                        else -> null
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                contentDescription = "Team type filter",
            )
            OutlinedTextField(
                value = region,
                onValueChange = { region = it.take(64) },
                label = { Text("Region (optional)") },
                supportingText = { Text("Leave blank to include every region.") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = language,
                onValueChange = { language = it.take(35) },
                label = { Text("Language (optional)") },
                supportingText = { Text("Use a language tag, for example en or en-GB.") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = {
                        teamType = null
                        region = ""
                        language = ""
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("Clear") }
                androidx.compose.material3.Button(
                    onClick = {
                        onApply(
                            filters.copy(
                                teamType = teamType,
                                region = region.trim().takeIf { it.isNotEmpty() },
                                language = language.trim().takeIf { it.isNotEmpty() },
                            ),
                        )
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("Apply filters", color = ArcColors.OrangeInk) }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}
