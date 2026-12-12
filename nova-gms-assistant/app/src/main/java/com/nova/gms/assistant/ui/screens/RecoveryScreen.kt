package com.nova.gms.assistant.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nova.gms.assistant.AppViewModel

@Composable
fun RecoveryScreen(viewModel: AppViewModel) {
    val state by viewModel.uiState.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Text(
            text = "Recovery & rollback",
            fontSize = 20.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "The rollback path is intentionally simple and reversible. It never requires flashing, unlocking the bootloader, or system-level modification.",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            lineHeight = 17.sp,
        )
        Spacer(modifier = Modifier.height(12.dp))

        RecoveryCard(
            title = "1. Undo the microG install (safest first)",
            body = "Settings > Apps & services > Search 'microG Services' > Uninstall, then 'microG Companion' > Uninstall. Optionally also uninstall Aurora Store. Reboot afterwards.",
            actions = listOf("microG Services" to "com.google.android.gms", "microG Companion" to "com.android.vending", "Aurora Store" to "ch.fairplay.aurora"),
            context = context,
        )

        RecoveryCard(
            title = "2. Reinstall the official package names if needed",
            body = "If a conflicting official-looking Play Services package was previously installed and uninstalled, re-check Settings > Apps. There is no legal way to reinstall official GMS on this device — if a real official package was part of your normal setup, re-install it through AppGallery if offered in your region.",
        )

        RecoveryCard(
            title = "3. Data wipe (only as a last resort)",
            body = "Factory reset is the only way back to a pristine state after a bad system-level install — but we never advise it for this project, because this project never requires it. If it is genuinely needed, back up first and confirm understanding in Settings.",
            warning = true,
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
        ) {
            Text(
                text = "Do NOT use third-party 'uninstaller' tools or system-mod packages to 'fix' this. Do NOT root, unlock the bootloader or flash custom firmware to solve GMS compatibility on the Nova 7i. None of these are required for the legitimate path.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.error,
                lineHeight = 18.sp,
                modifier = Modifier.padding(12.dp),
            )
        }
    }
}

@Composable
private fun RecoveryCard(
    title: String,
    body: String,
    warning: Boolean = false,
    actions: List<Pair<String, String>> = emptyList(),
    context: Context? = null,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (warning) MaterialTheme.colorScheme.error.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                color = if (warning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = body,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 18.sp,
            )
            if (actions.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                actions.forEach { (label, packageName) ->
                    OutlinedButton(
                        onClick = { openPackageSettings(context, packageName) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Open Settings: $label")
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                }
            }
        }
    }
    Spacer(modifier = Modifier.height(8.dp))
}

private fun openPackageSettings(context: Context?, packageName: String) {
    if (context == null) return
    runCatching {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", packageName)
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}
