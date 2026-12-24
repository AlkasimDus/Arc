package com.arc.app.feature.friendmatch.data.session

import android.content.Context
import android.os.SystemClock
import com.arc.app.core.lifecycle.AppForegroundMonitor
import com.arc.app.feature.auth.data.AuthRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Qualifier
import javax.inject.Singleton

/** Outlives every screen and service; the shared session belongs to the process (ARC-40). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class FriendMatchScope

@Module
@InstallIn(SingletonComponent::class)
object SessionDataModule {

    @Provides
    @Singleton
    @FriendMatchScope
    fun provideFriendMatchScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides
    @Singleton
    fun provideServerClock(): ServerClock =
        ServerClock(monotonicMs = SystemClock::elapsedRealtime, deviceWallMs = System.currentTimeMillis())

    @Provides
    @Singleton
    fun provideGameCodeVault(
        @FriendMatchScope scope: CoroutineScope,
        foreground: AppForegroundMonitor,
    ): GameCodeVault = GameCodeVault(scope).also { vault ->
        // Crossing the app boundary hides whichever surface was showing the code (contract §8).
        scope.launch { foreground.isForeground.drop(1).collect { vault.clear() } }
    }

    @Provides
    @Singleton
    fun provideFriendMatchSessionRepository(
        @ApplicationContext context: Context,
        supabase: SupabaseClient,
        auth: AuthRepository,
        vault: GameCodeVault,
        clock: ServerClock,
        foreground: AppForegroundMonitor,
        @FriendMatchScope scope: CoroutineScope,
    ): FriendMatchSessionRepository = SharedSessionRepository(
        gateway = SupabaseSessionGateway(supabase, clock),
        realtime = SupabaseSessionRealtimeSource(supabase),
        vault = vault,
        clock = clock,
        scope = scope,
        identity = auth.sessionStatus.signedInUser(),
        recovery = sessionRecoverySignals(context, foreground.isForeground),
    )
}

/** Null once signed out. A failed token refresh is a network problem, not a logout, so it is skipped. */
private fun StateFlow<SessionStatus>.signedInUser(): Flow<String?> =
    filter { it is SessionStatus.Authenticated || it is SessionStatus.NotAuthenticated }
        .map { (it as? SessionStatus.Authenticated)?.session?.user?.id }
