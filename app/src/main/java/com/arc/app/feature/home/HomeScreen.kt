package com.arc.app.feature.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.arc.app.R
import com.arc.app.core.designsystem.ArcEmptyState

/** SCR-07 — Home dashboard (content lands with feature increments). */
@Composable
fun HomeScreen() {
    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
        ArcEmptyState(
            icon = Icons.Filled.Home,
            title = "Welcome to Arc",
            body = "Your hub before and after every match — tournaments, friendlies and chat live here.",
        )
    }
}
