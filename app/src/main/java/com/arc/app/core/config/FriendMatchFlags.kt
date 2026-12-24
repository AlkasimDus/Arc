package com.arc.app.core.config

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Current values of the contract §9 keys that gate the overlay and the game launch. */
data class FriendMatchFlags(
    val overlayEnabled: Boolean = FriendMatchRemoteConfigKeys.DEFAULT_OVERLAY_ENABLED,
    val overlayKillSwitch: Boolean = FriendMatchRemoteConfigKeys.DEFAULT_OVERLAY_KILL_SWITCH,
    val efootballPackageId: String = FriendMatchRemoteConfigKeys.DEFAULT_EFOOTBALL_ANDROID_PACKAGE_ID,
)

/** A flow, so that flipping the kill switch takes a running overlay down at once. */
interface FriendMatchFlagsProvider {
    val flags: StateFlow<FriendMatchFlags>
}

/**
 * The safe defaults: overlay and series are enabled out of the box, but the
 * independent overlay kill switch stays fail-closed (`true`), so activation
 * remains gated until a provider flips it, and the game launch stays
 * disabled while the package ID is unverified. No remote-config vendor has
 * been chosen (contract §9); a real provider replaces this Hilt binding.
 */
class SafeDefaultFriendMatchFlagsProvider : FriendMatchFlagsProvider {
    override val flags: StateFlow<FriendMatchFlags> = MutableStateFlow(FriendMatchFlags()).asStateFlow()
}
