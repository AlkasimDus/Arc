package com.arc.app.feature.chat.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.arc.app.R
import androidx.core.content.ContextCompat

/** Returns an explicit user-triggered permission action. Does not start a recorder itself. */
@Composable
fun rememberMicrophonePermissionRequest(onGranted: () -> Unit): () -> Unit {
    val context = LocalContext.current
    var showRationale by rememberSaveable { mutableStateOf(false) }
    var denied by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) { denied = false; onGranted() }
        else { denied = true; showRationale = true }
    }
    if (showRationale) {
        AlertDialog(
            onDismissRequest = { showRationale = false },
            title = { Text(stringResource(R.string.chat_microphone_permission_title)) },
            text = { Text(stringResource(R.string.chat_microphone_permission_body)) },
            confirmButton = { TextButton(onClick = {
                showRationale = false
                context.startActivity(microphoneSettingsIntent(context))
            }) { Text(stringResource(R.string.chat_microphone_open_settings)) } },
            dismissButton = { TextButton(onClick = {
                showRationale = false
                launcher.launch(Manifest.permission.RECORD_AUDIO)
            }) { Text(stringResource(R.string.chat_microphone_try_again)) } },
        )
    }
    return remember(context, denied, launcher, onGranted) {
        {
            when (microphonePermissionAction(
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
                denied,
            )) {
                MicrophonePermissionAction.START_RECORDING -> onGranted()
                MicrophonePermissionAction.REQUEST_PERMISSION -> launcher.launch(Manifest.permission.RECORD_AUDIO)
                MicrophonePermissionAction.SHOW_RATIONALE -> showRationale = true
            }
        }
    }
}

internal fun microphoneSettingsIntent(context: Context): Intent =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
