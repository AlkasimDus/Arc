package com.nova.gms.assistant.ui.screens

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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nova.gms.assistant.AppViewModel
import com.nova.gms.assistant.model.CompatibilityStatus
import com.nova.gms.assistant.ui.components.StatusChip

/**
 * The compatibility matrix.
 *
 * This is NOT a list of vendor promises — it is a direct, honest summary of
 * what can be observed on THIS device right now, plus known limits.
 */
@Composable
fun CompatibilityScreen(viewModel: AppViewModel) {
    val state by viewModel.uiState.collectAsState()

    val rows = buildFeatureRows(state)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        OutlinedButton(onClick = { viewModel.refresh() }, modifier = Modifier.fillMaxWidth()) {
            Text("Refresh detection")
        }
        Spacer(modifier = Modifier.height(12.dp))

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
        ) {
            Text(
                text = "This matrix is derived from runtime device state + test results. It never claims more than the observation supports. Known limits vs. official Google Play Services are stated alongside each line.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 18.sp,
                modifier = Modifier.padding(12.dp),
            )
        }
        Spacer(modifier = Modifier.height(12.dp))

        rows.forEach { row ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = row.title,
                            fontSize = 14.sp,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        StatusChip(row.status, compact = true)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = row.description,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 17.sp,
                    )
                    if (row.detail.isNotBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = row.detail,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.outline,
                            lineHeight = 16.sp,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
        ) {
            Text(
                text = "Scope: official GMS cannot be installed legitimately on this HMS device. The closest legitimate experience is microG + Aurora Store. All statuses above must be re-verified after the install.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 18.sp,
                modifier = Modifier.padding(12.dp),
            )
        }
    }
}

private data class FeatureRow(
    val title: String,
    val description: String,
    val status: CompatibilityStatus,
    val detail: String,
)

private fun buildFeatureRows(state: com.nova.gms.assistant.data.AppState): List<FeatureRow> {
    val results = state.testResults.associateBy { it.id }
    val microgDetected = state.inventory.microgServices.isNotEmpty()
    val auroraDetected = state.inventory.playStoreReplacement.isNotEmpty()
    val whatsappDetected = state.inventory.whatsapp.isNotEmpty()
    val mapsDetected = state.inventory.maps.isNotEmpty()

    return listOf(
        FeatureRow(
            title = "Google Play Services",
            description = "Compatibility APIs for apps that call Google Play Services.",
            status = results["play-services"]?.status ?: CompatibilityStatus.NOT_TESTED,
            detail = if (microgDetected) "microG Services detected — NOT Google's official Play Services." else "No Play Services package detected.",
        ),
        FeatureRow(
            title = "Google Play Store",
            description = "Certified Google Play Store or a legitimate replacement.",
            status = when {
                microgDetected && auroraDetected -> CompatibilityStatus.PARTIAL
                auroraDetected -> CompatibilityStatus.PARTIAL
                else -> results["play-store"]?.status ?: CompatibilityStatus.NOT_TESTED
            },
            detail = if (auroraDetected) "Aurora Store detected — legitimate replacement, NOT the official certified Play Store." else "No Play Store or replacement detected.",
        ),
        FeatureRow(
            title = "Google account sign-in",
            description = "Signing in with a Google account in Google apps.",
            status = results["account-signin"]?.status ?: CompatibilityStatus.NOT_TESTED,
            detail = "Sign-in works where microG supplies Google APIs; Play Certification and Play Integrity are NOT provided.",
        ),
        FeatureRow(
            title = "App downloads",
            description = "Installing apps via the Play Store/replacement or AppGallery.",
            status = if (auroraDetected) CompatibilityStatus.PARTIAL else CompatibilityStatus.NOT_TESTED,
            detail = if (auroraDetected) "Aurora Store routes downloads via microG; Apps that enforce Play Integrity/certification may still refuse to run." else "No Aurora Store; use AppGallery for HMS builds.",
        ),
        FeatureRow(
            title = "Push notifications",
            description = "Cloud messaging (FCM) on this device.",
            status = if (microgDetected) CompatibilityStatus.PARTIAL else CompatibilityStatus.NOT_TESTED,
            detail = "microG supports FCM. On EMUI 12 the microG-hw + FCM binding is unverified; verify in the microG Services self-check after install.",
        ),
        FeatureRow(
            title = "Google Maps",
            description = "Google Maps functionality.",
            status = results["maps"]?.status ?: CompatibilityStatus.NOT_TESTED,
            detail = "Maps support via microG is partial; location and routing may work but official certification is NOT provided.",
        ),
        FeatureRow(
            title = "WhatsApp",
            description = "WhatsApp installation and operation (registration works even without GMS).",
            status = when {
                whatsappDetected && microgDetected -> CompatibilityStatus.PARTIAL
                whatsappDetected -> CompatibilityStatus.PARTIAL
                else -> CompatibilityStatus.NOT_TESTED
            },
            detail = if (whatsappDetected) "WhatsApp is installed — it does NOT require GMS for core chat/registration. microG improves real-time-location thumbnail support on the -hw builds." else "Install WhatsApp from AppGallery / Aurora Store.",
        ),
        FeatureRow(
            title = "Google-dependent apps",
            description = "Apps that require Google Play Services (most Google apps).",
            status = when {
                microgDetected -> CompatibilityStatus.PARTIAL
                else -> CompatibilityStatus.NOT_TESTED
            },
            detail = "microG supplies most of the required APIs — NOT the official Play Services. Banking, payment, DRM and Play-Integrity-dependent apps will fail even with microG installed.",
        ),
        FeatureRow(
            title = "Device stability after reboot",
            description = "MicrosG/services surviving a reboot.",
            status = results["reboot-stability"]?.status ?: CompatibilityStatus.NOT_TESTED,
            detail = "Must be verified manually after the install — run the self-check after reboot.",
        ),
    )
}
