package com.arc.app.feature.chat.voice

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.currentUserOrNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.onAwait
import kotlinx.coroutines.selects.onJoin
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

/** Authenticated identity source; a caller-provided account ID is never sufficient authorization. */
fun interface VoiceAccountProvider {
    fun currentAccountId(): String?
}

sealed interface VoiceSessionState {
    data object Closed : VoiceSessionState
    data class Open(val accountId: String, val generation: Long) : VoiceSessionState
    data class Closing(val accountId: String, val generation: Long) : VoiceSessionState
    data class CleanupPending(val accountId: String) : VoiceSessionState
}

interface VoiceWriterLease : Closeable

sealed interface VoiceLeaseResult {
    data class Granted(val lease: VoiceWriterLease) : VoiceLeaseResult
    data object SessionClosed : VoiceLeaseResult
}

sealed interface VoiceLogoutBarrierResult {
    data object SafeToClean : VoiceLogoutBarrierResult
    data object TimedOut : VoiceLogoutBarrierResult
    data object JournalUnavailable : VoiceLogoutBarrierResult
    data class StopFailed(val component: String) : VoiceLogoutBarrierResult
}

sealed interface VoiceCleanupResult {
    data object Cleared : VoiceCleanupResult
    data object NotQuiescent : VoiceCleanupResult
    data object Failed : VoiceCleanupResult
}

sealed interface VoiceStartupResult {
    data object Ready : VoiceStartupResult
    data object CleanupPending : VoiceStartupResult
    data object JournalUnavailable : VoiceStartupResult
}

interface VoiceLifecycleCoordinator {
    val state: StateFlow<VoiceSessionState>
    suspend fun prepareStartup(): VoiceStartupResult
    suspend fun openSession(accountId: String): Boolean
    suspend fun acquireWriter(accountId: String, worker: Job): VoiceLeaseResult
    suspend fun registerMedia(accountId: String, handle: VoiceMediaHandle): Boolean
    suspend fun unregisterMedia(handle: VoiceMediaHandle)
    suspend fun closeForLogout(accountId: String, timeoutMs: Long): VoiceLogoutBarrierResult
    suspend fun cleanupAndClose(accountId: String): VoiceCleanupResult
}

/** Private startup-only cleanup capability; not part of the playback contract. */
interface VoiceCacheStartupMaintenance {
    suspend fun cleanTemporaryFilesAtStartup()
    suspend fun clearAllAfterStartup()
}

/**
 * App-scoped lifecycle owner. It composes the already-tested journal, writer
 * admission, media registry, and ordered barrier; it deliberately adds no new
 * admission or drain primitives. Suspendable drain and filesystem work always
 * run outside [stateMutex].
 */
@Singleton
class DefaultVoiceLifecycleCoordinator @Inject internal constructor(
    private val accountProvider: VoiceAccountProvider,
    private val journal: VoiceCleanupJournal,
    private val writers: VoiceWriterAdmission,
    private val media: VoiceMediaRegistry,
    private val drafts: VoiceDraftStore,
    private val cacheProvider: Provider<VoicePlaybackCache>,
    private val voiceApplicationScope: VoiceApplicationScope,
) : VoiceLifecycleCoordinator {
    private val stateMutex = Mutex()
    private val startupMutex = Mutex()
    private val cleanupMutex = Mutex()
    private val mutableState = MutableStateFlow<VoiceSessionState>(VoiceSessionState.Closed)
    override val state: StateFlow<VoiceSessionState> = mutableState.asStateFlow()

    private var startupReady = false
    private var generation = 0L
    private var barrier: VoiceLogoutBarrier? = null
    private var barrierAccount: String? = null
    private var safeToClean = false
    private val writersCleanupCompleted = AtomicBoolean(false)
    private val mediaCleanupCompleted = AtomicBoolean(false)

    override suspend fun prepareStartup(): VoiceStartupResult = startupMutex.withLock {
        if (startupReady) return@withLock VoiceStartupResult.Ready

        // An unreadable journal is never equivalent to an empty one. The only
        // conservative action available through the frozen journal API is to
        // clear both owned local trees and keep admission blocked; do not edit or
        // silently rewrite the journal from the coordinator.
        val pendingAccounts = try {
            journal.pendingAccounts()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return@withLock clearAllForUnreadableJournal()
        }

        for (accountId in pendingAccounts) {
            try {
                drafts.clearAccountAfterDrain(accountId)
                when (cacheProvider.get().evictAccount(accountId)) {
                    VoiceCacheEvictionResult.Cleared -> Unit
                    VoiceCacheEvictionResult.Busy -> {
                        mutableState.value = VoiceSessionState.CleanupPending(accountId)
                        return@withLock VoiceStartupResult.CleanupPending
                    }
                    is VoiceCacheEvictionResult.Failed -> {
                        mutableState.value = VoiceSessionState.CleanupPending(accountId)
                        return@withLock VoiceStartupResult.CleanupPending
                    }
                }
                journal.clearPending(accountId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableState.value = VoiceSessionState.CleanupPending(accountId)
                return@withLock VoiceStartupResult.CleanupPending
            }
        }

        try {
            val maintenance = cacheProvider.get() as? VoiceCacheStartupMaintenance
                ?: throw IOException("Voice cache cannot clean startup temporary files")
            maintenance.cleanTemporaryFilesAtStartup()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            mutableState.value = VoiceSessionState.CleanupPending(UNKNOWN_ACCOUNT)
            return@withLock VoiceStartupResult.CleanupPending
        }

        startupReady = true
        mutableState.value = VoiceSessionState.Closed
        VoiceStartupResult.Ready
    }

    private suspend fun clearAllForUnreadableJournal(): VoiceStartupResult {
        return try {
            drafts.clearAllAfterStartup()
            val maintenance = cacheProvider.get() as? VoiceCacheStartupMaintenance
                ?: throw IOException("Voice cache cannot perform conservative startup cleanup")
            maintenance.clearAllAfterStartup()
            // VoiceCleanupJournal intentionally exposes no corrupt-record reset.
            // Keep voice unavailable until an owner-approved recovery clears it.
            mutableState.value = VoiceSessionState.CleanupPending(UNKNOWN_ACCOUNT)
            VoiceStartupResult.JournalUnavailable
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            mutableState.value = VoiceSessionState.CleanupPending(UNKNOWN_ACCOUNT)
            VoiceStartupResult.JournalUnavailable
        }
    }

    override suspend fun openSession(accountId: String): Boolean {
        if (!isCanonicalUuid(accountId) || accountProvider.currentAccountId() != accountId) return false
        if (prepareStartup() != VoiceStartupResult.Ready) return false
        var rollbackWriters = false
        val opened = stateMutex.withLock {
            when (val current = mutableState.value) {
                VoiceSessionState.Closed -> {
                    if (!writers.open(accountId)) return@withLock false
                    if (!media.open(accountId)) {
                        writers.closeAdmission(accountId)
                        rollbackWriters = true
                        return@withLock false
                    }
                    generation += 1
                    mutableState.value = VoiceSessionState.Open(accountId, generation)
                    barrier = null
                    barrierAccount = null
                    safeToClean = false
                    writersCleanupCompleted.set(false)
                    mediaCleanupCompleted.set(false)
                    true
                }
                is VoiceSessionState.Open -> current.accountId == accountId &&
                    accountProvider.currentAccountId() == accountId
                else -> false
            }
        }
        if (rollbackWriters) {
            writers.cancelAndDrain(accountId, 1_000)
            writers.cleanupCompleted(accountId)
        }
        return opened
    }

    override suspend fun acquireWriter(accountId: String, worker: Job): VoiceLeaseResult {
        val sessionGeneration = stateMutex.withLock {
            val current = mutableState.value as? VoiceSessionState.Open
                ?: return VoiceLeaseResult.SessionClosed
            if (current.accountId != accountId || accountProvider.currentAccountId() != accountId ||
                !worker.isActive) return VoiceLeaseResult.SessionClosed
            current.generation
        }

        val admitted = CompletableDeferred<Boolean>()
        val released = CompletableDeferred<Unit>()
        val registration = voiceApplicationScope.scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                val result = writers.withWriter(accountId) {
                    val stillOpen = stateMutex.withLock {
                        val current = mutableState.value as? VoiceSessionState.Open
                        current != null && current.accountId == accountId &&
                            current.generation == sessionGeneration && accountProvider.currentAccountId() == accountId &&
                            worker.isActive
                    }
                    if (!stillOpen) {
                        admitted.complete(false)
                        return@withWriter false
                    }

                    // The registered helper coroutine owns this lease. Logout
                    // cancels it; its finally block cancels and joins the actual
                    // short-lived writer job before the barrier can report drain.
                    admitted.complete(true)
                    try {
                        select<Unit> {
                            worker.onJoin { Unit }
                            released.onAwait { Unit }
                        }
                    } finally {
                        withContext(NonCancellable) {
                            if (!released.isCompleted) {
                                worker.cancel(CancellationException("Voice session is closing"))
                            }
                            worker.join()
                        }
                    }
                    true
                }
                if (result != true) admitted.complete(false)
            } catch (cancelled: CancellationException) {
                admitted.completeExceptionally(cancelled)
                withContext(NonCancellable) {
                    worker.cancel(CancellationException("Voice writer admission was cancelled"))
                    worker.join()
                }
                throw cancelled
            } catch (error: Exception) {
                admitted.completeExceptionally(error)
            }
        }

        var leaseGranted = false
        try {
            if (!admitted.await()) return VoiceLeaseResult.SessionClosed
            leaseGranted = true
            VoiceLeaseResult.Granted(object : VoiceWriterLease {
                private val closed = AtomicBoolean(false)
                override fun close() {
                    if (closed.compareAndSet(false, true)) released.complete(Unit)
                }
            })
        } finally {
            if (!leaseGranted) registration.cancel()
        }
    }

    override suspend fun registerMedia(accountId: String, handle: VoiceMediaHandle): Boolean = stateMutex.withLock {
        val current = mutableState.value as? VoiceSessionState.Open ?: return@withLock false
        current.accountId == accountId && accountProvider.currentAccountId() == accountId &&
            media.register(accountId, handle)
    }

    override suspend fun unregisterMedia(handle: VoiceMediaHandle) {
        // The registry enforces that an in-flight logout drain retains ownership.
        media.unregister(handle)
    }

    override suspend fun closeForLogout(
        accountId: String,
        timeoutMs: Long,
    ): VoiceLogoutBarrierResult {
        if (timeoutMs < 0L || !isCanonicalUuid(accountId) || accountProvider.currentAccountId() != accountId) {
            return VoiceLogoutBarrierResult.JournalUnavailable
        }
        val alreadySafe = stateMutex.withLock {
            val sameAccount = when (val current = mutableState.value) {
                is VoiceSessionState.Closing -> current.accountId == accountId
                is VoiceSessionState.CleanupPending -> current.accountId == accountId
                else -> false
            }
            sameAccount && barrierAccount == accountId && safeToClean
        }
        if (alreadySafe) return VoiceLogoutBarrierResult.SafeToClean
        if (mutableState.value == VoiceSessionState.Closed && !openSession(accountId)) {
            return VoiceLogoutBarrierResult.JournalUnavailable
        }

        val activeBarrier = stateMutex.withLock {
            when (val current = mutableState.value) {
                is VoiceSessionState.Open -> {
                    if (current.accountId != accountId) return@withLock null
                    mutableState.value = VoiceSessionState.Closing(accountId, current.generation)
                    safeToClean = false
                    VoiceLogoutBarrier(accountId, writers, media, journal::markPending).also {
                        barrier = it
                        barrierAccount = accountId
                    }
                }
                is VoiceSessionState.Closing -> {
                    if (current.accountId != accountId || barrierAccount != accountId) null else barrier
                }
                is VoiceSessionState.CleanupPending -> {
                    if (current.accountId != accountId || barrierAccount != accountId) null
                    else {
                        val gen = generation
                        mutableState.value = VoiceSessionState.Closing(accountId, gen)
                        barrier
                    }
                }
                VoiceSessionState.Closed -> null
            }
        } ?: return VoiceLogoutBarrierResult.JournalUnavailable

        val drain = try {
            activeBarrier.closeAndDrain(timeoutMs)
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                stateMutex.withLock {
                    if (barrierAccount == accountId) {
                        mutableState.value = VoiceSessionState.CleanupPending(accountId)
                        safeToClean = false
                    }
                }
            }
            throw cancelled
        }
        val result = when (drain) {
            VoiceDrainResult.SAFE_TO_CLEAN -> VoiceLogoutBarrierResult.SafeToClean
            VoiceDrainResult.TIMEOUT -> VoiceLogoutBarrierResult.TimedOut
            VoiceDrainResult.JOURNAL_FAILURE -> VoiceLogoutBarrierResult.JournalUnavailable
            VoiceDrainResult.STOP_FAILURE -> VoiceLogoutBarrierResult.StopFailed("media-or-writer")
            VoiceDrainResult.INVALID_STATE -> VoiceLogoutBarrierResult.StopFailed("admission")
        }
        stateMutex.withLock {
            if (barrierAccount == accountId) {
                safeToClean = result == VoiceLogoutBarrierResult.SafeToClean
                if (!safeToClean) mutableState.value = VoiceSessionState.CleanupPending(accountId)
            }
        }
        return result
    }

    override suspend fun cleanupAndClose(accountId: String): VoiceCleanupResult = cleanupMutex.withLock {
        val mayClean = stateMutex.withLock {
            val sameAccount = when (val current = mutableState.value) {
                is VoiceSessionState.Closing -> current.accountId == accountId
                is VoiceSessionState.CleanupPending -> current.accountId == accountId
                else -> false
            }
            sameAccount && barrierAccount == accountId && safeToClean
        }
        if (!mayClean) return@withLock VoiceCleanupResult.NotQuiescent

        try {
            drafts.clearAccountAfterDrain(accountId)
            when (cacheProvider.get().evictAccount(accountId)) {
                VoiceCacheEvictionResult.Cleared -> Unit
                VoiceCacheEvictionResult.Busy -> {
                    stateMutex.withLock {
                        if (barrierAccount == accountId) mutableState.value = VoiceSessionState.CleanupPending(accountId)
                    }
                    return@withLock VoiceCleanupResult.NotQuiescent
                }
                is VoiceCacheEvictionResult.Failed -> {
                    stateMutex.withLock {
                        if (barrierAccount == accountId) mutableState.value = VoiceSessionState.CleanupPending(accountId)
                    }
                    return@withLock VoiceCleanupResult.Failed
                }
            }
            journal.clearPending(accountId)
            if (!writersCleanupCompleted.get()) {
                if (!writers.cleanupCompleted(accountId)) {
                    stateMutex.withLock {
                        if (barrierAccount == accountId) mutableState.value = VoiceSessionState.CleanupPending(accountId)
                    }
                    return@withLock VoiceCleanupResult.Failed
                }
                writersCleanupCompleted.set(true)
            }
            if (!mediaCleanupCompleted.get()) {
                if (!media.cleanupCompleted(accountId)) {
                    stateMutex.withLock {
                        if (barrierAccount == accountId) mutableState.value = VoiceSessionState.CleanupPending(accountId)
                    }
                    return@withLock VoiceCleanupResult.Failed
                }
                mediaCleanupCompleted.set(true)
            }
            stateMutex.withLock {
                if (barrierAccount == accountId) {
                    mutableState.value = VoiceSessionState.Closed
                    barrier = null
                    barrierAccount = null
                    safeToClean = false
                }
            }
            VoiceCleanupResult.Cleared
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                stateMutex.withLock {
                    if (barrierAccount == accountId) {
                        mutableState.value = VoiceSessionState.CleanupPending(accountId)
                    }
                }
            }
            throw cancelled
        } catch (_: Exception) {
            stateMutex.withLock {
                if (barrierAccount == accountId) {
                    mutableState.value = VoiceSessionState.CleanupPending(accountId)
                }
            }
            VoiceCleanupResult.Failed
        }
    }

    private fun isCanonicalUuid(value: String): Boolean = try {
        UUID.fromString(value).toString() == value
    } catch (_: IllegalArgumentException) {
        false
    }

    companion object {
        private const val UNKNOWN_ACCOUNT = "unknown"
    }
}

@Module
@InstallIn(SingletonComponent::class)
object VoiceLifecycleModule {
    @Provides
    @Singleton
    fun provideVoiceAccountProvider(supabase: SupabaseClient): VoiceAccountProvider =
        VoiceAccountProvider { supabase.auth.currentUserOrNull()?.id }

    @Provides
    @Singleton
    internal fun provideVoiceWriterAdmission(): VoiceWriterAdmission = VoiceWriterAdmission()

    @Provides
    @Singleton
    internal fun provideVoiceMediaRegistry(): VoiceMediaRegistry = VoiceMediaRegistry()

    @Provides
    @Singleton
    fun provideVoiceDraftRepository(store: VoiceDraftStore): VoiceDraftRepository = store

    @Provides
    @Singleton
    fun provideVoiceLifecycleCoordinator(
        implementation: DefaultVoiceLifecycleCoordinator,
    ): VoiceLifecycleCoordinator = implementation
}
