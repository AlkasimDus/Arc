package com.nova.gms.assistant.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.nova.gms.assistant.AppViewModel
import com.nova.gms.assistant.data.VerifyFileResult
import com.nova.gms.assistant.installer.ExpectedHashes
import com.nova.gms.assistant.model.CompatibilityStatus
import com.nova.gms.assistant.model.Format
import com.nova.gms.assistant.ui.components.SectionCard
import com.nova.gms.assistant.ui.components.StatTile
import com.nova.gms.assistant.ui.components.StatusChip

@Composable
fun DashboardScreen(viewModel: AppViewModel, navController: NavController) {
    val state by viewModel.uiState.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current

    val filePicker = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        uri?.let { handlePickedFile(context, it, viewModel) }
    }

    androidx.compose.foundation.layout.Box(modifier = Modifier.fillMaxSize()) {
        androidx.compose.foundation.layout.Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            // ── Hero banner ────────────────────────────────────────────
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                color = Color(0xFF16222B),
                contentColor = Color(0xFFE6E9EF),
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text(
                        text = "Huawei Nova 7i",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF4DD0E1),
                    )
                    Text(
                        text = "GMS compatibility installer",
                        fontSize = 13.sp,
                        color = Color(0xFFC4C9D6),
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusChip(state.readiness.overall, compact = true)
                        Spacer(modifier = Modifier.size(12.dp))
                        if (state.device.isNova7i) {
                            Text(
                                text = "Nova 7i detected",
                                color = Color(0xFF4DD0E1),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        } else {
                            Text(
                                text = "Model not on Nova 7i list",
                                color = Color(0xFFFFB74D),
                                fontSize = 13.sp,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Not an official Google install. Official GMS was never released for post-May-2019 HMS devices. microG + Aurora Store is the documented, legitimate path.",
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = Color(0xFFC4C9D6),
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // ── Honesty banner ─────────────────────────────────────────
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF2A2200)),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.Warning,
                        contentDescription = null,
                        tint = Color(0xFFFFB74D),
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.size(12.dp))
                    Text(
                        text = "No physical Nova 7i is required to build or inspect this project — but running the checks here and completing the install requires one (or a non-HMS test device). Battery optimization, reboot, account sign-in and maps are NOT auto-tested.",
                        fontSize = 12.sp,
                        color = Color(0xFFFFD28A),
                        lineHeight = 18.sp,
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // ── Device snapshot ────────────────────────────────────────
            SectionCard(title = "Device snapshot") {
                InfoRow("Model", "${state.device.manufacturer} ${state.device.model}")
                InfoRow("Software", "${state.device.softwareVersion} (Android ${state.device.androidVersion}, API ${state.device.androidSdk})")
                InfoRow("CUST", state.device.custCode)
                InfoRow("Release", state.device.releaseType)
                InfoRow("Storage", "${Format.bytes(state.device.storageFreeBytes)} free of ${Format.bytes(state.device.storageTotalBytes)}")
                InfoRow("RAM", Format.bytes(state.device.ramTotalBytes))
            }

            Spacer(modifier = Modifier.height(14.dp))

            // ── Readiness ───────────────────────────────────────────────
            SectionCard(title = "Readiness checks") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("Supported", state.readiness.supported.toString(), Modifier.weight(1f))
                    StatTile("Partial", state.readiness.partial.toString(), Modifier.weight(1f))
                    StatTile("Unsupported", state.readiness.unsupported.toString(), Modifier.weight(1f))
                    StatTile("Not tested", state.readiness.notTested.toString(), Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = { viewModel.refresh() },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Run checks again")
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // ── Install progress ────────────────────────────────────────
            SectionCard(title = "Installation progress") {
                val total = state.steps.size
                val done = state.steps.count { it.status == CompatibilityStatus.SUPPORTED }
                Text(
                    text = "$done / $total steps done",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                )
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { if (total == 0) 0f else done.toFloat() / total.toFloat() },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(99.dp)),
                    color = Color(0xFF4DD0E1),
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
                val next = state.steps.firstOrNull { it.status != CompatibilityStatus.SUPPORTED }
                if (next != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Next: ${next.title}",
                        fontSize = 13.sp,
                        color = Color(0xFF4DD0E1),
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = next.guidance,
                        fontSize = 12.sp,
                        color = Color(0xFFC4C9D6),
                        lineHeight = 18.sp,
                    )
                } else {
                    Text(
                        text = "All install steps are done. Run compatibility tests to verify.",
                        fontSize = 13.sp,
                        color = Color(0xFF4DD0E1),
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Button(onClick = { navController.navigate("install") }, modifier = Modifier.fillMaxWidth()) {
                    Text("Open Install wizard")
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // ── Tests summary ──────────────────────────────────────────
            SectionCard(title = "Compatibility tests") {
                val results = state.testResults
                if (results.isEmpty()) {
                    Text(
                        text = "Tests have not been run yet. Each test reports what it can observe — never a fabricated pass.",
                        fontSize = 13.sp,
                        color = Color(0xFFC4C9D6),
                    )
                } else {
                    val passed = results.count { it.status == CompatibilityStatus.SUPPORTED }
                    val partial = results.count { it.status == CompatibilityStatus.PARTIAL }
                    Text(
                        text = "$passed passed · $partial partial · ${results.size - passed - partial} not supported / not tested",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { viewModel.runTests() },
                    enabled = !state.isExecutingTests,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (state.isExecutingTests) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    }
                    Spacer(modifier = Modifier.size(8.dp))
                    Text("Run compatibility tests")
                }
                Spacer(modifier = Modifier.height(6.dp))
                TextButton(onClick = { navController.navigate("tests") }) {
                    Text("Open tests screen")
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // ── Verify APK ──────────────────────────────────────────────
            SectionCard(title = "Verify APK file (signature + digest)") {
                Text(
                    text = "Download the -hw APK(s) from the official release page, then pick the file here. We compare its SHA-256 against the documented value. ALWAYS verify before installing.",
                    fontSize = 12.sp,
                    color = Color(0xFFC4C9D6),
                    lineHeight = 18.sp,
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(onClick = { filePicker.launch(arrayOf("application/octet-stream")) }) {
                    Text("Pick APK file…")
                }
                state.verifyFileResult?.let { result ->
                    Spacer(modifier = Modifier.height(10.dp))
                    VerifyFileResultCard(result)
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // ── Quick actions ──────────────────────────────────────────
            SectionCard(title = "Quick actions") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuickActionButton("Open official release page") {
                        openUrl(context, ExpectedHashes.RELEASE_URL)
                    }
                    QuickActionButton("Open AppGallery (if installed)") {
                        openPackage(context, "com.huawei.clientservices.appstore")
                    }
                    QuickActionButton("Open Google Maps (if installed)") {
                        openPackage(context, "com.google.android.apps.maps")
                    }
                    QuickActionButton("Open Logs screen") {
                        navController.navigate("logs")
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(
            text = "$label",
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.36f),
        )
        Text(
            text = value,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(0.64f),
            lineHeight = 17.sp,
        )
    }
}

@Composable
private fun VerifyFileResultCard(result: VerifyFileResult) {
    val ok = result.matchesExpected
    val color = if (ok) Color(0xFF4DD0E1) else Color(0xFFFF7B72)
    Surface(
        modifier = Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp)),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (ok) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                    contentDescription = null,
                    tint = color,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.padding(horizontal = 8.dp))
                Text(
                    text = if (ok) "Verified" else "Mismatch — DO NOT INSTALL",
                    fontWeight = FontWeight.Bold,
                    color = color,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            InfoRow("File", result.filename)
            InfoRow("Size", "${Format.bytes(result.sizeBytes)}")
            InfoRow("SHA-256", result.sha256Hex)
            if (result.whichExpected != null) {
                InfoRow("Expected", "${result.whichExpected}")
            }
        }
    }
}

@Composable
private fun QuickActionButton(label: String, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        onClick = onClick,
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(14.dp),
        )
    }
}

private fun openUrl(context: Context, url: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(null)
        context.startActivity(intent)
    }
}

private fun openPackage(context: Context, packageName: String) {
    runCatching {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName)
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }
}

private fun handlePickedFile(context: Context, uri: Uri, viewModel: AppViewModel) {
    runCatching {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return
        val filename = queryDisplayName(context, uri) ?: "selected.apk"
        viewModel.verifyFile(bytes, filename)
    }
}

private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
    val cursor = context.contentResolver.query(uri, null, null, null, null)
    cursor?.use {
        if (it.moveToFirst()) {
            val idx = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) it.getString(idx) else null
        } else null
    }
}.getOrNull()
