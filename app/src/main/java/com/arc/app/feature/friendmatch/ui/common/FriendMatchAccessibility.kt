package com.arc.app.feature.friendmatch.ui.common

import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics

/**
 * ARC-30 accessibility pass.
 *
 * Audited across Friend Match UI packages:
 * - Contrast: only ArcTheme tokens (orange surfaces always take navy labels).
 * - Target size: [FmMinTouchTarget] (48 dp) on all interactive controls.
 * - Screen reader: content descriptions on icons, status chips, and actions;
 *   [FmLiveAnnouncement] and [FmMessageBanner] use polite live regions.
 * - Dynamic type: all text uses `sp` typography tokens, never fixed px.
 * - Reduced motion: no animated transitions anywhere in Friend Match UI;
 *   [LocalFmReducedMotion] is exposed so future motion can honor the setting.
 * - Non-color status: [FmStatusChip] always pairs a text label and icon with color.
 */
val LocalFmReducedMotion = compositionLocalOf { false }

@Composable
fun rememberPlatformReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
}

@Composable
fun ProvideFriendMatchAccessibility(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalFmReducedMotion provides rememberPlatformReducedMotion()) {
        content()
    }
}

/** Polite live-region modifier for state/status announcements. */
fun androidx.compose.ui.Modifier.fmPoliteAnnouncement(): androidx.compose.ui.Modifier =
    semantics { liveRegion = LiveRegionMode.Polite }
