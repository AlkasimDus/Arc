package com.arc.app.feature.friendmatch.overlay.onboarding

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.arc.app.feature.friendmatch.ui.common.FmMessageBanner
import com.arc.app.feature.friendmatch.ui.common.FmPrimaryButton
import com.arc.app.feature.friendmatch.ui.common.FmSecondaryButton
import com.arc.app.feature.friendmatch.ui.common.FmStatusChip
import com.arc.app.feature.friendmatch.ui.common.FmStatusTone
import com.arc.app.feature.friendmatch.ui.common.FmTopBar
import com.arc.app.core.designsystem.ArcAppearanceSelector
import com.arc.app.feature.friendmatch.ui.common.JoinMethodUi

/**
 * ARC-28 — overlay permission onboarding and in-app fallback.
 *
 * `SYSTEM_ALERT_WINDOW` is requested ONLY from a user-initiated active-session
 * Play flow, after a clear rationale. Notification permission is handled
 * separately: denying notifications never blocks the manual in-app fallback.
 * The actual manifest permission and foreground service are ARC-33's scope;
 * this package owns explanation, status, and fallback UI.
 */
enum class OverlayPermissionStatus {
    GRANTED,
    DENIED,
    REVOKED,
    RESTRICTED,
    UNKNOWN,
}

data class OverlayRemoteConfigSnapshot(
    val overlayEnabled: Boolean = true,
    val killSwitch: Boolean = true,
    val seriesEnabled: Boolean = true,
    val efootballPackageId: String = "",
)

data class OverlayOnboardingUiState(
    val permissionStatus: OverlayPermissionStatus = OverlayPermissionStatus.UNKNOWN,
    val notificationGranted: Boolean = false,
    val efootballInstalled: Boolean? = null,
    val config: OverlayRemoteConfigSnapshot = OverlayRemoteConfigSnapshot(),
    val activeSession: Boolean = false,
    val rationaleShown: Boolean = false,
    val dismissed: Boolean = false,
    val joinMethod: JoinMethodUi = JoinMethodUi.MANUAL,
    val permissionCheckedOnReturn: Boolean = false,
    val announcement: String? = null,
)

sealed interface OverlayOnboardingIntent {
    data object ShowRationale : OverlayOnboardingIntent
    data object OpenSettings : OverlayOnboardingIntent
    data object RefreshPermission : OverlayOnboardingIntent
    data object UseInAppFallback : OverlayOnboardingIntent
    data object OpenStore : OverlayOnboardingIntent
    data object RetryInstallCheck : OverlayOnboardingIntent
    data object Dismiss : OverlayOnboardingIntent
}

/** Effective enablement formula from contract §8; fails closed by default. */
fun isOverlayEffectivelyEnabled(
    config: OverlayRemoteConfigSnapshot,
    permissionGranted: Boolean,
    activeSession: Boolean,
): Boolean = config.overlayEnabled &&
    !config.killSwitch &&
    permissionGranted &&
    activeSession

fun isOverlayPermissionGranted(context: Context): Boolean =
    Settings.canDrawOverlays(context)

fun overlaySettingsIntent(context: Context): Intent =
    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))

fun isConfiguredGameInstalled(context: Context, packageId: String): Boolean? {
    if (packageId.isBlank()) return null // "not configured" — never guess a package
    return try {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(packageId, 0) != null
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }
}

fun gameStoreIntent(packageId: String): Intent? =
    if (packageId.isBlank()) null else Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageId"))

fun reduceOverlayOnboarding(
    state: OverlayOnboardingUiState,
    intent: OverlayOnboardingIntent,
    permissionGranted: Boolean,
): OverlayOnboardingUiState = when (intent) {
    OverlayOnboardingIntent.ShowRationale -> state.copy(rationaleShown = true, dismissed = false)
    OverlayOnboardingIntent.OpenSettings -> state.copy(rationaleShown = true, permissionCheckedOnReturn = false)
    OverlayOnboardingIntent.RefreshPermission -> state.copy(
        permissionStatus = if (permissionGranted) OverlayPermissionStatus.GRANTED
        else if (state.permissionCheckedOnReturn) OverlayPermissionStatus.REVOKED
        else OverlayPermissionStatus.DENIED,
        permissionCheckedOnReturn = true,
        rationaleShown = false,
        joinMethod = if (permissionGranted) state.joinMethod else JoinMethodUi.MANUAL,
        announcement = if (permissionGranted) "Overlay permission granted" else "Using in-app code card instead",
    )
    OverlayOnboardingIntent.UseInAppFallback -> state.copy(
        joinMethod = JoinMethodUi.MANUAL,
        dismissed = true,
        rationaleShown = false,
        announcement = "In-app fallback active",
    )
    OverlayOnboardingIntent.OpenStore -> state.copy(announcement = "Opening app store")
    OverlayOnboardingIntent.RetryInstallCheck -> state.copy(announcement = "Checking for eFootball")
    OverlayOnboardingIntent.Dismiss -> state.copy(dismissed = true, rationaleShown = false)
}

@Composable
fun OverlayOnboardingContent(
    state: OverlayOnboardingUiState,
    onIntent: (OverlayOnboardingIntent) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenStore: () -> Unit,
    onFallbackContinue: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val effective = isOverlayEffectivelyEnabled(
        config = state.config,
        permissionGranted = state.permissionStatus == OverlayPermissionStatus.GRANTED,
        activeSession = state.activeSession,
    )
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FmTopBar(title = "Overlay setup", onBack = onBack)
        ArcAppearanceSelector(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        )
        com.arc.app.feature.friendmatch.ui.common.FmLiveAnnouncement(state.announcement)
        Text(
            text = "Optional in-game helper",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Text(
            text = "If you enable the overlay, a small edge bubble can show the room code and result controls while you play eFootball. It never automates gameplay or reads the screen.",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FmStatusChip(
                label = "Overlay: ${if (effective) "Enabled" else "Off"}",
                tone = if (effective) FmStatusTone.POSITIVE else FmStatusTone.NEUTRAL,
            )
            FmStatusChip(
                label = "In-app fallback: Available",
                tone = FmStatusTone.POSITIVE,
            )
        }
        if (state.config.killSwitch || !state.config.overlayEnabled) {
            FmMessageBanner(
                title = if (state.config.killSwitch) {
                    "Overlay is paused by the safety switch"
                } else {
                    "Overlay is disabled by configuration"
                },
                body = if (state.config.killSwitch) {
                    "The overlay will stay hidden while the safety switch is on. You can still prepare Android permission settings and use the in-app code card."
                } else {
                    "You can still exchange codes and report results inside Arc."
                },
                tone = FmStatusTone.NEUTRAL,
            )
        }
        if (state.rationaleShown) {
            FmMessageBanner(
                title = "Allow display over other apps?",
                body = "Android will open Settings so you can grant display-over-other-apps access. This is optional — the in-app code card works without it.",
                tone = FmStatusTone.CAUTION,
            )
        }
        if (state.permissionStatus == OverlayPermissionStatus.REVOKED) {
            FmMessageBanner(
                title = "Overlay access was turned off",
                body = "Your match continues in Arc with the manual code card. No background prompts will interrupt you.",
                tone = FmStatusTone.NEGATIVE,
            )
        }

        if (!state.rationaleShown) {
            FmPrimaryButton(
                text = "Set up overlay",
                onClick = { onIntent(OverlayOnboardingIntent.ShowRationale) },
                // The safety switch prevents activation, not user-initiated setup.
                enabled = state.config.overlayEnabled,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
        } else {
            FmPrimaryButton(
                text = "Open Android settings",
                onClick = onOpenSettings,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
        }
        FmSecondaryButton(
            text = "Continue without overlay (in-app code card)",
            onClick = {
                onIntent(OverlayOnboardingIntent.UseInAppFallback)
                onFallbackContinue()
            },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        FmSecondaryButton(
            text = "Check permission status",
            onClick = {
                val granted = isOverlayPermissionGranted(context)
                onIntent(OverlayOnboardingIntent.RefreshPermission)
            },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )

        Spacer(Modifier.height(8.dp))
        Text(
            text = "Separate permissions",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Text(
            text = "Notifications: ${if (state.notificationGranted) "Allowed" else "Off"}. Denying notifications never blocks the in-app fallback.",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Text(
            text = "Permission status: ${state.permissionStatus.name}",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 16.dp),
        )

        if (state.efootballInstalled == false) {
            FmMessageBanner(
                title = "eFootball isn't installed",
                body = "Install it from the store or continue with the in-app code card and retry when ready.",
                tone = FmStatusTone.CAUTION,
                actionLabel = if (state.config.efootballPackageId.isBlank()) "Not configured" else "Open store",
                onAction = if (state.config.efootballPackageId.isBlank()) null else onOpenStore,
            )
            if (state.config.efootballPackageId.isNotBlank()) {
                FmSecondaryButton(
                    text = "Retry install check",
                    onClick = { onIntent(OverlayOnboardingIntent.RetryInstallCheck) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
            }
        }
    }
}
