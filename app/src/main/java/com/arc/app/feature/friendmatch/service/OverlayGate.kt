package com.arc.app.feature.friendmatch.service

import android.os.Build
import com.arc.app.core.config.FriendMatchFlags

/** Why the overlay may or may not run. Everything except [ALLOWED] means: use the in-app flow. */
enum class OverlayGate {
    ALLOWED,
    DISABLED_BY_CONFIG,

    /** Overlay windows of this type need Android 8.0; Arc itself supports 7.0. */
    UNSUPPORTED_OS,
    PERMISSION_MISSING,
    NO_ACTIVE_SESSION,

    /** Starting needs a user who is in Arc right now, never a push or a realtime event. */
    ARC_NOT_IN_FOREGROUND,

    /** Android refused the service or the window. */
    REFUSED_BY_SYSTEM,
}

/** The contract §8 enablement rule, plus the OS floor. */
internal fun overlayGate(
    flags: FriendMatchFlags,
    canDrawOverlays: Boolean,
    hasActiveSession: Boolean,
    sdkInt: Int = Build.VERSION.SDK_INT,
): OverlayGate = when {
    !flags.overlayEnabled || flags.overlayKillSwitch -> OverlayGate.DISABLED_BY_CONFIG
    sdkInt < Build.VERSION_CODES.O -> OverlayGate.UNSUPPORTED_OS
    !canDrawOverlays -> OverlayGate.PERMISSION_MISSING
    !hasActiveSession -> OverlayGate.NO_ACTIVE_SESSION
    else -> OverlayGate.ALLOWED
}
