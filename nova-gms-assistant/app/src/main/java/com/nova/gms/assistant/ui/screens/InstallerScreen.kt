package com.nova.gms.assistant.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nova.gms.assistant.AppViewModel
import com.nova.gms.assistant.model.CompatibilityStatus
import com.nova.gms.assistant.model.InstallStep
import com.nova.gms.assistant.ui.components.StatusChip

@Composable
fun InstallerScreen(viewModel: AppViewModel) {
    val state by viewModel.uiState.collectAsState()
    val steps = state.steps
    val done = steps.count { it.status == CompatibilityStatus.SUPPORTED }
    val total = steps.size

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        // Progress header
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = "Guided installation",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "$done / $total steps complete",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Spacer(modifier = Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = { if (total == 0) 0f else done.toFloat() / total.toFloat() },
                    modifier = Modifier.fillMaxWidth().height(10.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(99.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
                Text(
                    text = "Every step here is manual by design: the app never installs, flashes, uninstalls or modifies the system partition. Undo is always available in Settings > Apps.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        steps.forEachIndexed { index, step ->
            InstallStepCard(
                step = step,
                number = index + 1,
                onMarkDone = { viewModel.markStepDone(step.id) },
                onUndo = { viewModel.undoStep(step.id) },
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        OutlinedButton(onClick = { viewModel.resetSteps() }, modifier = Modifier.fillMaxWidth()) {
            Text("Reset all steps")
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun InstallStepCard(
    step: InstallStep,
    number: Int,
    onMarkDone: () -> Unit,
    onUndo: () -> Unit,
) {
    val done = step.status == CompatibilityStatus.SUPPORTED
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (done) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(99.dp),
                    color = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                ) {
                    Text(
                        text = "$number",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (done) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                Spacer(modifier = Modifier.padding(horizontal = 8.dp))
                Text(
                    text = step.title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                StatusChip(step.status, compact = true)
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = step.description,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 18.sp,
            )
            if (step.guidance.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = step.guidance,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.primary,
                    fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                    lineHeight = 17.sp,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row {
                if (!done) {
                    Button(onClick = onMarkDone, modifier = Modifier.height(36.dp)) {
                        Text("Mark done", fontSize = 13.sp)
                    }
                } else {
                    TextButton(onClick = onUndo) {
                        Text("Undo", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
