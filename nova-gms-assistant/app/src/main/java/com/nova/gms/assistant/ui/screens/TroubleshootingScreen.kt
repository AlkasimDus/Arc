package com.nova.gms.assistant.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class HelpEntry(
    val question: String,
    val answer: String,
)

private val helpEntries = listOf(
    HelpEntry(
        "microG won't install / AppGallery doesn't offer it",
        "Check the CUST code in Device > Fingerprint. microG-hw requires C636. The AppGallery region may need to match (Me > Settings > Region). Do NOT download -lh or random 'GMS installer' bundles from unofficial sources.",
    ),
    HelpEntry(
        "microG is installed but Self-Check fails",
        "On EMUI 12 (the Nova 7i's newest firmware) the -hw build fails the 'system signature spoofing' check because EMUI 12 does not grant the HW_SIGNATURE_OR_SYSTEM permission. This is expected; notifications and some Google apps can still work. See microG issue #4080.",
    ),
    HelpEntry(
        "Google apps crash / won't sign in",
        "Open microG Services → Self-Check. Verify microG Services and microG Companion are BOTH installed from the -hw release. Clear app data for the affected app. Do not install official GMS from third-party sources — it will NOT work and WILL interfere.",
    ),
    HelpEntry(
        "Play Store-like installs don't work",
        "Use Aurora Store with the 'microG installer' method in its settings. Ensure microG Services is running and background optimization is disabled for microG Services.",
    ),
    HelpEntry(
        "WhatsApp won't work / won't register",
        "WhatsApp registration never required GMS. Check the phone number, and that the SIM is working. For real-time-location thumbnails on the -hw builds, verify the fix is present in the latest microG (see Huawei FAQ).",
    ),
    HelpEntry(
        "Google Maps shows blank tiles",
        "Maps via microG is partial. Check the microG Self-Check (notifications + location backends). Maps will NOT behave like official GMS — expect partial/limited functionality.",
    ),
    HelpEntry(
        "'Unknown sources' prompt appears",
        "Grant the permission ONLY to the browser or file manager you used to download. Do not grant it to any unknown app.",
    ),
    HelpEntry(
        "Battery optimization kills microG",
        "Settings > Apps > microG Services > Battery > Unrestricted. Also disable any system-level battery saver for the microG packages.",
    ),
    HelpEntry(
        "Should I unlock the bootloader or root?",
        "NO. microG does not require root or bootloader unlocking. Unlocking the bootloader wipes all data and voids the warranty; root is a security trade-off. Never use this project to bypass these protections.",
    ),
    HelpEntry(
        "Banking / payment apps won't work",
        "Expected. Payment and banking apps use Play Integrity / safety net / device certification, which microG does not fake. These apps require a certified device.",
    ),
)

@Composable
fun TroubleshootingScreen() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Text(
            text = "Troubleshooting",
            fontSize = 20.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "These are the known failure modes and their fixes. Nothing here is a guarantee — if the official-path self-check keeps failing, the correct answer is to stop and consider an officially supported device.",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            lineHeight = 17.sp,
        )
        Spacer(modifier = Modifier.height(12.dp))

        helpEntries.forEach { entry ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = entry.question,
                        fontSize = 13.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = entry.answer,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 18.sp,
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}
