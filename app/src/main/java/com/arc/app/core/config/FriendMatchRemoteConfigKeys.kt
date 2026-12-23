package com.arc.app.core.config

/**
 * Stable, provider-neutral remote-config keys for Friend Match v0.2.
 * Keep these names and safe defaults aligned with
 * app/src/main/res/raw/friend_match_remote_config_defaults.json.
 * The package ID intentionally has no hard-coded value until the product owner verifies it.
 */
object FriendMatchRemoteConfigKeys {
    const val EFOOTBALL_ANDROID_PACKAGE_ID = "friend_match_efootball_android_package_id"
    const val OVERLAY_KILL_SWITCH = "friend_match_overlay_kill_switch"
    const val SERIES_ENABLED = "friend_match_series_enabled"
    const val OVERLAY_ENABLED = "friend_match_overlay_enabled"

    const val DEFAULT_EFOOTBALL_ANDROID_PACKAGE_ID = ""
    const val DEFAULT_OVERLAY_KILL_SWITCH = true
    const val DEFAULT_SERIES_ENABLED = false
    const val DEFAULT_OVERLAY_ENABLED = false
}
