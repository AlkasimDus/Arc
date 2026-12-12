package com.nova.gms.assistant.ui.screens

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nova.gms.assistant.AppViewModel
import com.nova.gms.assistant.model.Format
import com.nova.gms.assistant.ui.components.SectionCard
import com.nova.gms.assistant.ui.components.StatusChip

@Composable
fun DeviceScreen(viewModel: AppViewModel) {
    val state by viewModel.uiState.collectAsState()
    val device = state.device

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = device.model,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "${device.manufacturer} ${device.brand}",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.padding(4.dp))
                if (device.isNova7i) {
                    StatusChip(com.nova.gms.assistant.model.CompatibilityStatus.SUPPORTED, compact = true)
                    Text(
                        text = "Nova 7i family detected — official microG-hw supported model",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                } else {
                    StatusChip(com.nova.gms.assistant.model.CompatibilityStatus.PARTIAL, compact = true)
                    Text(
                        text = "Not a known Nova 7i — proceed only with care",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.padding(4.dp))

        SectionCard(title = "Identification") {
            DeviceInfoRow("Device", "${device.device}")
            DeviceInfoRow("Product", "${device.product}")
            DeviceInfoRow("Board", "${device.board}")
            DeviceInfoRow("Hardware", "${device.hardware}")
            DeviceInfoRow("CPU", "${device.cpu}")
        }

        Spacer(modifier = Modifier.padding(4.dp))

        SectionCard(title = "Firmware") {
            DeviceInfoRow("Android", "${device.androidVersion} (API ${device.androidSdk}, level code: ${device.apiLevelLabel})")
            DeviceInfoRow("EMUI / HarmonyOS", device.softwareVersion)
            DeviceInfoRow("Build (display)", device.buildId)
            DeviceInfoRow("CUST", device.custCode)
            DeviceInfoRow("Release type", device.releaseType)
        }

        Spacer(modifier = Modifier.padding(4.dp))

        SectionCard(title = "Resources") {
            DeviceInfoRow("RAM", Format.bytes(device.ramTotalBytes))
            DeviceInfoRow("Storage total", Format.bytes(device.storageTotalBytes))
            DeviceInfoRow("Storage free", Format.bytes(device.storageFreeBytes))
            DeviceInfoRow("Last update (build)", device.lastKnownUpdate.take(80))
        }

        Spacer(modifier = Modifier.padding(4.dp))

        SectionCard(title = "Fingerprint (raw)") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
            ) {
                Text(
                    text = device.fingerprint,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(12.dp),
                    lineHeight = 16.sp,
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
        ) {
            Row(modifier = Modifier.padding(14.dp)) {
                Icon(
                    Icons.Filled.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
                Spacer(modifier = Modifier.padding(horizontal = 8.dp))
                Text(
                    text = "Nothing on this screen is a promise. The bootloader state cannot be read from an app; verify with Settings > About phone > Build number. Root detection is a heuristic.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun DeviceInfoRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
        Text(
            text = "$label:",
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.38f),
        )
        Text(
            text = value,
            fontSize = 13.sp,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(0.62f),
        )
    }
}
