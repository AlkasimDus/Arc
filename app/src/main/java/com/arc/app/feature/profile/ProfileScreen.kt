package com.arc.app.feature.profile

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.arc.app.R
import com.arc.app.core.designsystem.ArcAppearanceSelector
import com.arc.app.core.designsystem.ArcEmptyState

/**
 * SCR-18 — Player profile (full profile lands in the accounts increment).
 * Interlude adds the sign-out entry point so two-account smoke tests work.
 */
@Composable
fun ProfileScreen(
    onSignOut: () -> Unit = {},
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = stringResource(R.string.nav_profile),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
        ArcAppearanceSelector(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        )
        ArcEmptyState(
            icon = Icons.Filled.Person,
            title = stringResource(R.string.profile_title),
            body = stringResource(R.string.profile_body),
            modifier = Modifier.weight(1f),
        )
        OutlinedButton(
            onClick = onSignOut,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
        ) {
            Text(stringResource(R.string.auth_log_out))
        }
    }
}
