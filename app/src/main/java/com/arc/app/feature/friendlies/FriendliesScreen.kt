package com.arc.app.feature.friendlies

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.arc.app.R
import com.arc.app.core.designsystem.ArcEmptyState

/** SCR-12 — Friendly board (FR-FR-01..05 land in the friendlies increment). */
@Composable
fun FriendliesScreen() {
    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = stringResource(R.string.nav_friendlies),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
        ArcEmptyState(
            icon = Icons.Filled.PlayArrow,
            title = "No open matches",
            body = "Post a match request and find someone to play right now.",
        )
    }
}
