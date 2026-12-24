package com.arc.app.feature.friendmatch.service

import com.arc.app.feature.friendmatch.data.session.FriendMatchSessionRepository
import com.arc.app.feature.friendmatch.data.session.GameCodeVault
import com.arc.app.feature.friendmatch.data.session.ServerClock
import com.arc.app.feature.friendmatch.overlay.ui.OverlayProgress
import com.arc.app.feature.friendmatch.overlay.ui.OverlayWidgetController
import com.arc.app.feature.friendmatch.overlay.ui.OverlayWidgetHost
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Puts the bubble and panel from `overlay/ui` into the overlay window. */
@Module
@InstallIn(SingletonComponent::class)
object OverlayContentModule {

    /** Not a singleton: every service gets its own, and what it remembers ends with that service. */
    @Provides
    fun provideOverlayContent(
        repository: FriendMatchSessionRepository,
        vault: GameCodeVault,
        clock: ServerClock,
    ): OverlayContent {
        val progress = OverlayProgress()
        // Not the window's scope: a result still has to arrive when the player leaves for Arc right
        // after tapping. It only ever runs single calls, which end by themselves.
        val calls = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        return OverlayContent { state, controls ->
            OverlayWidgetHost(state, controls, vault, clock) {
                OverlayWidgetController(repository, vault, controls, progress, calls, clock::elapsedMs)
            }
        }
    }
}
