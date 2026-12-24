package com.arc.app.feature.friendmatch.ui.matchhub

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.arc.app.feature.friendmatch.overlay.onboarding.OverlayOnboardingContent
import com.arc.app.feature.friendmatch.overlay.onboarding.OverlayOnboardingIntent
import com.arc.app.feature.friendmatch.overlay.onboarding.OverlayOnboardingUiState
import com.arc.app.core.designsystem.ArcAppearanceSelector
import com.arc.app.feature.friendmatch.overlay.onboarding.OverlayPermissionStatus

/** Contract §7 `friend-match/settings` — permission status and privacy controls. */
@Composable
fun FriendMatchSettingsContent(
    onboardingState: OverlayOnboardingUiState,
    onIntent: (OverlayOnboardingIntent) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenStore: () -> Unit,
    onFallbackContinue: () -> Unit,
    onBack: () -> Unit,
) {
    if (onboardingState.permissionStatus == OverlayPermissionStatus.UNKNOWN) {
        Column(modifier = Modifier.fillMaxSize()) {
            com.arc.app.feature.friendmatch.ui.common.FmTopBar(title = "Friend Match settings", onBack = onBack)
            ArcAppearanceSelector(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            )
            com.arc.app.feature.friendmatch.ui.common.FmLoadingState("Checking permissions…")
        }
    } else {
        OverlayOnboardingContent(
            state = onboardingState,
            onIntent = onIntent,
            onOpenSettings = onOpenSettings,
            onOpenStore = onOpenStore,
            onFallbackContinue = onFallbackContinue,
            onBack = onBack,
        )
    }
}
