package com.arc.app.feature.friendmatch.service

import androidx.compose.runtime.Composable
import com.arc.app.feature.friendmatch.domain.session.SharedSessionState
import kotlinx.coroutines.flow.StateFlow

/** What the UI inside the overlay window may ask of its host. Call these from user taps only. */
interface OverlayControls {
    /** Call when a drag gesture begins. The window then follows that finger until it lifts. */
    fun startDrag()

    /**
     * The window normally refuses focus so that the game keeps receiving keys. The keyboard and
     * the clipboard both need focus, so turn this on for exactly as long as a text field is open.
     */
    fun setTextInputActive(active: Boolean)

    fun launchGame(): GameLaunchResult

    fun openArc()

    /** Contract `HIDE_IN_ARC`: removes the overlay and leaves the server session alone. */
    fun hide()
}

/** The bubble/panel UI. ARC-32 replaces the default Hilt binding; the window stays the same. */
fun interface OverlayContent {
    /** @param state null until the first snapshot has arrived. */
    @Composable
    fun Content(state: StateFlow<SharedSessionState?>, controls: OverlayControls)
}
