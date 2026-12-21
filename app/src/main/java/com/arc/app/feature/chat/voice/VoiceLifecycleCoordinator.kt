package com.arc.app.feature.chat.voice

import java.io.Closeable
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.withLock

/** Sentinel for fail-closed startup when an unreadable journal hides the real account set. */
private const val UNKNOWN_ACCOUNT = "unknown"

/** A generation identifies one opening, not merely one account. */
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

/** Frozen interface; an implementation must only admit coordinator-scoped worker jobs. */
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

/**
 * Testable orchestration core over the existing journal, writer admission, and
 * media registry primitives. It adds no admission or drain rules of its own:
 * marker-before-drain ordering lives in [VoiceLogoutBarrier], and every failure
 * path leaves admission closed with the marker retained until a retry succeeds.
 */
internal class VoiceLifecycleOrchestrator(
    private val pendingAccounts: suspend () -> Set<String>,
    private val markPending: suspend (String) -> Unit,
    private val clearPending: suspend (String) -> Unit,
    private val cleanAccount: suspend (String) -> Unit,
    private val currentAccountId: () -> String?,
    private val clearAll: suspend () -> Unit,
) : VoiceLifecycleCoordinator {
    private val operation = kotlinx.coroutines.sync.Mutex()
    private val logoutOperation = kotlinx.coroutines.sync.Mutex()
    private val writers = VoiceWriterAdmission()
    private val media = VoiceMediaRegistry()
    private val mutableState = kotlinx.coroutines.flow.MutableStateFlow<VoiceSessionState>(VoiceSessionState.Closed)
    override val state: StateFlow<VoiceSessionState> = mutableState
    private val ownedWorkers = mutableSetOf<Job>()
    private val workersLock = Any()
    private var startupReady = false
    private var generation = 0L
    private var barrier: VoiceLogoutBarrier? = null
    private var drained = false

    override suspend fun prepareStartup(): VoiceStartupResult = operation.withLock {
        if (barrier != null || (mutableState.value != VoiceSessionState.Closed &&
            mutableState.value !is VoiceSessionState.CleanupPending)) return@withLock VoiceStartupResult.CleanupPending
        startupReady = false
        val pending = try { pendingAccounts() } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) {
            // OD-8 corrupt journal: the pending set is unknowable, so conservatively
            // remove all local voice data and stay fail closed until a retry can
            // read the journal again. Never treat an unreadable journal as empty.
            try { clearAll() } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { /* the journal failure already fails closed */ }
            mutableState.value = VoiceSessionState.CleanupPending(UNKNOWN_ACCOUNT)
            return@withLock VoiceStartupResult.JournalUnavailable
        }
        for (account in pending) {
            mutableState.value = VoiceSessionState.CleanupPending(account)
            try { cleanAccount(account); clearPending(account) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { return@withLock VoiceStartupResult.CleanupPending }
            mutableState.value = VoiceSessionState.Closed
        }
        mutableState.value = VoiceSessionState.Closed
        startupReady = true
        VoiceStartupResult.Ready
    }

    override suspend fun openSession(accountId: String): Boolean = operation.withLock {
        // Identity reconciliation: a caller-supplied account is never sufficient
        // authorization; it must match the authenticated account of record.
        if (!startupReady || mutableState.value != VoiceSessionState.Closed || accountId.isBlank() ||
            currentAccountId() != accountId) return@withLock false
        if (!writers.open(accountId) || !media.open(accountId)) return@withLock false
        generation += 1
        barrier = VoiceLogoutBarrier(accountId, writers, media, markPending)
        drained = false
        mutableState.value = VoiceSessionState.Open(accountId, generation)
        true
    }

    /** Only this helper can establish a worker eligible for [acquireWriter]. */
    suspend fun <T : Any> withWriter(accountId: String, block: suspend () -> T): T? =
        writers.withWriter(accountId) {
            val job = checkNotNull(kotlinx.coroutines.currentCoroutineContext()[Job])
            synchronized(workersLock) { ownedWorkers.add(job) }
            try { block() } finally { synchronized(workersLock) { ownedWorkers.remove(job) } }
        }

    override suspend fun acquireWriter(accountId: String, worker: Job): VoiceLeaseResult {
        val open = mutableState.value as? VoiceSessionState.Open ?: return VoiceLeaseResult.SessionClosed
        val current = kotlinx.coroutines.currentCoroutineContext()[Job]
        if (open.accountId != accountId || current !== worker || !worker.isActive ||
            !synchronized(workersLock) { worker in ownedWorkers }) return VoiceLeaseResult.SessionClosed
        // The surrounding helper owns the registered child until it and its children finish.
        return VoiceLeaseResult.Granted(object : VoiceWriterLease { override fun close() = Unit })
    }

    override suspend fun registerMedia(accountId: String, handle: VoiceMediaHandle): Boolean {
        val open = mutableState.value as? VoiceSessionState.Open ?: return false
        return open.accountId == accountId && media.register(accountId, handle)
    }
    override suspend fun unregisterMedia(handle: VoiceMediaHandle) = media.unregister(handle)

    override suspend fun closeForLogout(accountId: String, timeoutMs: Long): VoiceLogoutBarrierResult = logoutOperation.withLock {
        val selected = operation.withLock {
            val current = mutableState.value
            val open = current as? VoiceSessionState.Open
            val closing = current as? VoiceSessionState.Closing
            if ((open?.accountId ?: closing?.accountId) != accountId) return@withLock null
            if (open != null) mutableState.value = VoiceSessionState.Closing(accountId, open.generation)
            drained = false
            barrier
        } ?: return@withLock VoiceLogoutBarrierResult.StopFailed("session")

        // No state mutex is held while the barrier waits for worker/media stops.
        val result = selected.closeAndDrain(timeoutMs)
        operation.withLock {
            when (result) {
                VoiceDrainResult.SAFE_TO_CLEAN -> { drained = true; VoiceLogoutBarrierResult.SafeToClean }
                VoiceDrainResult.TIMEOUT -> VoiceLogoutBarrierResult.TimedOut
                VoiceDrainResult.JOURNAL_FAILURE -> VoiceLogoutBarrierResult.JournalUnavailable
                VoiceDrainResult.STOP_FAILURE, VoiceDrainResult.INVALID_STATE -> VoiceLogoutBarrierResult.StopFailed("drain")
            }
        }
    }

    override suspend fun cleanupAndClose(accountId: String): VoiceCleanupResult = operation.withLock {
        val current = mutableState.value as? VoiceSessionState.Closing
        if (current?.accountId != accountId || !drained) return@withLock VoiceCleanupResult.NotQuiescent
        try { cleanAccount(accountId); clearPending(accountId) }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { return@withLock VoiceCleanupResult.Failed }
        if (!writers.cleanupCompleted(accountId) || !media.cleanupCompleted(accountId)) return@withLock VoiceCleanupResult.Failed
        barrier = null; drained = false
        mutableState.value = VoiceSessionState.Closed
        VoiceCleanupResult.Cleared
    }
}
