package com.arc.app.core.designsystem

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.arc.app.ui.components.ArcFilterChip

/** Persisted Light / Dark / System control shared by Profile and Friend Match Settings. */
@Composable
fun ArcAppearanceSelector(modifier: Modifier = Modifier) {
    val appearance = LocalArcAppearance.current
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("Appearance", style = MaterialTheme.typography.titleMedium)
        Text(
            text = "Choose Light, Dark, or follow your device setting.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ArcAppearance.entries.forEach { option ->
                ArcFilterChip(
                    label = option.label,
                    selected = appearance.selected == option,
                    onClick = { appearance.select(option) },
                    a11yLabel = "Appearance ${option.label}",
                    modifier = Modifier.testTag("appearance_option_${option.name.lowercase()}"),
                )
            }
        }
    }
}
