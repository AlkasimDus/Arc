package com.nova.gms.assistant.ui.screens

import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nova.gms.assistant.AppViewModel

@Composable
fun AboutScreen(viewModel: AppViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Text(
            text = "About Nova GMS Assistant",
            fontSize = 22.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "A legitimate Google-Services compatibility guide and checker for the Huawei Nova 7i (and other C636-supported Huawei models).",
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            lineHeight = 20.sp,
        )
        Spacer(modifier = Modifier.height(12.dp))

        InfoSection(
            title = "What this is",
            body = "An inspection + guided-install tool. It reads device state, detects conflicting packages, checks readiness, walks the user through the official microG + Aurora Store path, verifies APK file digests, and records compatibility tests.",
        )
        InfoSection(
            title = "What this is NOT",
            body = "NOT an official Google install. NOT a root/flash/bootloader tool. NOT a substitute for Google Play Services. Official GMS cannot be installed legitimately on this HMS device, and this app never attempts to fake it.",
        )
        InfoSection(
            title = "Official components used by this project",
            body = "microG Services (com.google.android.gms-…​-hw.apk) and microG Companion (com.android.vending-…​-hw.apk), released by the open-source microG project — see github.com/microg/GmsCore/releases. Aurora Store — https://aurora.needrom.dev/. Source attributions and GPG-verification guidance are in docs/verified-components.md of the source tree.",
        )
        InfoSection(
            title = "Licensing",
            body = "This project is the author's documentation + code, provided as-is. microG is Apache 2.0. Aurora Store is GPLv3. Google Play services and Google account are proprietary Google properties and are NOT reproduced or faked here. This is not affiliated with Huawei or Google.",
        )
        InfoSection(
            title = "Reporting issues",
            body = "File issues against the microG project (github.com/microg/GmsCore/issues) for microG behavior, and against this project (in the same repository this APK is built from) for the installer/checker itself.",
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = "This app collects no user data, sends no network requests, requests no Google passwords, and stores all logs locally.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 18.sp,
                modifier = Modifier.padding(12.dp),
            )
        }
    }
}

@Composable
private fun InfoSection(title: String, body: String) {
    Text(
        text = title,
        fontSize = 15.sp,
        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(top = 14.dp),
    )
    Spacer(modifier = Modifier.height(4.dp))
    Text(
        text = body,
        fontSize = 12.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        lineHeight = 18.sp,
    )
}
