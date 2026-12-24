package com.arc.app.feature.friendmatch.ui.safety

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.arc.app.feature.friendmatch.ui.common.FmErrorBanner
import com.arc.app.feature.friendmatch.ui.common.FmMinTouchTarget
import com.arc.app.feature.friendmatch.ui.common.ReportCategoryUi

/** Block/report dialogs used from board, lobby, overlay, and history (ARC-30). */
@Composable
fun FmSafetyDialogs(
    state: SafetyPromptUiState,
    onIntent: (SafetyIntent) -> Unit,
    onSubmitBlock: () -> Unit,
    onSubmitReport: () -> Unit,
) {
    val name = state.target?.displayName?.ifBlank { "this player" } ?: "this player"
    when (state.mode) {
        SafetyMode.CLOSED -> Unit
        SafetyMode.MENU -> AlertDialog(
            onDismissRequest = { onIntent(SafetyIntent.Dismiss) },
            title = { Text("$name", style = MaterialTheme.typography.titleMedium) },
            text = {
                Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = { onIntent(SafetyIntent.AskReport) },
                        modifier = Modifier.heightIn(min = FmMinTouchTarget),
                    ) { Text("Report player") }
                    TextButton(
                        onClick = { onIntent(SafetyIntent.AskBlock) },
                        modifier = Modifier.heightIn(min = FmMinTouchTarget),
                    ) { Text("Block player") }
                    TextButton(
                        onClick = { onIntent(SafetyIntent.Dismiss) },
                        modifier = Modifier.heightIn(min = FmMinTouchTarget),
                    ) { Text("Cancel") }
                }
            },
            confirmButton = {},
        )
        SafetyMode.BLOCK_CONFIRM -> AlertDialog(
            onDismissRequest = { onIntent(SafetyIntent.Dismiss) },
            title = { Text("Block $name?", style = MaterialTheme.typography.titleMedium) },
            text = {
                Column {
                    Text("You won't see each other on the board or in matches. Neither side is told who blocked whom.")
                    state.failure?.let { FmErrorBanner(failure = it) }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = onSubmitBlock,
                    enabled = !state.submitting,
                    modifier = Modifier.heightIn(min = FmMinTouchTarget),
                ) { Text(if (state.submitting) "Blocking…" else "Block") }
            },
            dismissButton = {
                TextButton(
                    onClick = { onIntent(SafetyIntent.Dismiss) },
                    modifier = Modifier.heightIn(min = FmMinTouchTarget),
                ) { Text("Cancel") }
            },
        )
        SafetyMode.REPORT_FORM -> AlertDialog(
            onDismissRequest = { onIntent(SafetyIntent.Dismiss) },
            title = { Text("Report $name", style = MaterialTheme.typography.titleMedium) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
                ) {
                    Text("Choose a reason. Reports go to human moderators and are never shown to the other player.")
                    ReportCategoryUi.entries.forEach { category ->
                        com.arc.app.feature.friendmatch.ui.common.FmSecondaryButton(
                            text = category.display,
                            onClick = { onIntent(SafetyIntent.SetCategory(category)) },
                            enabled = state.category != category,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    OutlinedTextField(
                        value = state.detail,
                        onValueChange = { onIntent(SafetyIntent.SetDetail(it)) },
                        label = { Text("Details (optional, up to 500 characters)") },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 4,
                    )
                    state.failure?.let { FmErrorBanner(failure = it) }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = onSubmitReport,
                    enabled = canSubmitReport(state),
                    modifier = Modifier.heightIn(min = FmMinTouchTarget),
                ) { Text(if (state.submitting) "Sending…" else "Send report") }
            },
            dismissButton = {
                TextButton(
                    onClick = { onIntent(SafetyIntent.Dismiss) },
                    modifier = Modifier.heightIn(min = FmMinTouchTarget),
                ) { Text("Cancel") }
            },
        )
    }
}
