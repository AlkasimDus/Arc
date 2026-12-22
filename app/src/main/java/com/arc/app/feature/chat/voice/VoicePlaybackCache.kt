package com.arc.app.feature.chat.voice

import android.content.Context
import android.media.MediaMetadataRetriever
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

interface VoicePlaybackCache {
    suspend fun resolve(accountId: String, objectKey: String): VoiceCacheResult
    suspend fun evictAccount(accountId: String): VoiceCacheEvictionResult
}

sealed interface VoiceCacheResult {
    data class Ready(val lease: PlaybackFileLease) : VoiceCacheResult
    data class Failed(val reason: VoiceCacheFailure) : VoiceCacheResult
}

interface PlaybackFileLease : Closeable {
    val file: File
}

/** Internal transfer point: a cancelled resolver releases a lease it never handed off. */
internal interface RetainablePlaybackFileLease : PlaybackFileLease {
    fun retainForPlayback(): Boolean
}

enum class VoiceCacheFailure {
    SESSION_CLOSED,
    INVALID_KEY,
    UNAUTHORIZED,
    NOT_FOUND,
    SIGNED_URL_EXPIRED,
    SIGNED_URL_FAILED,
    NETWORK_FAILURE,
    DOWNLOAD_FAILED,
    INVALID_CONTENT,
    CAPACITY_EXCEEDED,
    STORAGE_FAILURE,
}

sealed interface VoiceCacheEvictionResult {
    data object Cleared : VoiceCacheEvictionResult
    data object Busy : VoiceCacheEvictionResult
    data class Failed(val reason: VoiceCacheFailure) : VoiceCacheEvictionResult
}

/** App-private, account-isolated cache. Downloads never execute under its metadata mutex. */
@Singleton
class FileVoicePlaybackCache internal constructor(
    private val rootDirectory: File,
    private val reader: VoiceObjectReader,
    private val keyValidator: VoiceKeyValidator,
    private val lifecycle: VoiceLifecycleCoordinator,
    private val accountProvider: VoiceAccountProvider,
    private val maxCacheBytes: Long = MAX_CACHE_BYTES,
    private val maxObjectBytes: Long = MAX_OBJECT_BYTES,
    maxConcurrentDownloads: Int = MAX_CONCURRENT_DOWNLOADS,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val validateAudio: (File) -> Boolean = ::hasSupportedAudioDuration,
) : VoicePlaybackCache, VoiceCacheStartupMaintenance {
    @Inject constructor(
        @ApplicationContext context: Context,
        reader: VoiceObjectReader,
        keyValidator: VoiceKeyValidator,
        lifecycle: VoiceLifecycleCoordinator,
        accountProvider: VoiceAccountProvider,
    ) : this(
        rootDirectory = File(context.applicationContext.cacheDir, CACHE_DIRECTORY),
        reader = reader,
        keyValidator = keyValidator,
        lifecycle = lifecycle,
        accountProvider = accountProvider,
    )

    private val metadataLock = Mutex()
    private val downloadSlots = Semaphore(maxConcurrentDownloads.also { require(it > 0) })
    private val leaseLock = Any()
    private val activeLeases = mutableMapOf<String, Int>()

    override suspend fun resolve(accountId: String, objectKey: String): VoiceCacheResult {
        if (!isCanonicalUuid(accountId) || !keyValidator.isValid(objectKey)) {
            return VoiceCacheResult.Failed(VoiceCacheFailure.INVALID_KEY)
        }
        val initialSession = sessionFailure(accountId)
        if (initialSession != null) return VoiceCacheResult.Failed(initialSession)

        val worker = checkNotNull(currentCoroutineContext()[Job])
        val admission = lifecycle.acquireWriter(accountId, worker)
        val writerLease = (admission as? VoiceLeaseResult.Granted)?.lease
            ?: return VoiceCacheResult.Failed(VoiceCacheFailure.SESSION_CLOSED)
        return try {
            val admittedSession = lifecycle.state.value as? VoiceSessionState.Open
                ?: return VoiceCacheResult.Failed(VoiceCacheFailure.SESSION_CLOSED)
            if (admittedSession.accountId != accountId || accountProvider.currentAccountId() != accountId) {
                return VoiceCacheResult.Failed(VoiceCacheFailure.UNAUTHORIZED)
            }
            resolveAdmitted(accountId, objectKey, admittedSession.generation, worker)
        } finally {
            writerLease.close()
        }
    }

    private suspend fun resolveAdmitted(
        accountId: String,
        objectKey: String,
        generation: Long,
        worker: Job,
    ): VoiceCacheResult = withContext(Dispatchers.IO) {
        val target = try {
            targetFile(accountId, objectKey, createParents = false)
        } catch (_: Exception) {
            return@withContext VoiceCacheResult.Failed(VoiceCacheFailure.STORAGE_FAILURE)
        }

        val cached = try {
            metadataLock.withLock {
                sessionFailure(accountId, generation)?.let {
                    return@withLock VoiceCacheResult.Failed(it)
                }
                when (inspectExisting(target)) {
                    ExistingFile.Valid -> pinLocked(accountId, generation, target, worker)
                    ExistingFile.Invalid -> {
                        if (isPinned(target)) VoiceCacheResult.Failed(VoiceCacheFailure.STORAGE_FAILURE)
                        else if (target.delete() || !target.exists()) null
                        else VoiceCacheResult.Failed(VoiceCacheFailure.STORAGE_FAILURE)
                    }
                    ExistingFile.Missing -> null
                    ExistingFile.Unsafe -> VoiceCacheResult.Failed(VoiceCacheFailure.STORAGE_FAILURE)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            VoiceCacheResult.Failed(VoiceCacheFailure.STORAGE_FAILURE)
        }
        if (cached != null) return@withContext cached

        downloadSlots.withPermit {
            sessionFailure(accountId, generation)?.let {
                return@withPermit VoiceCacheResult.Failed(it)
            }
            val bytes = try {
                reader.download(objectKey)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: VoiceObjectReadException) {
                return@withPermit VoiceCacheResult.Failed(failure.reason.toCacheFailure())
            } catch (_: Exception) {
                return@withPermit VoiceCacheResult.Failed(VoiceCacheFailure.NETWORK_FAILURE)
            }
            if (bytes.isEmpty() || bytes.size.toLong() > maxObjectBytes) {
                return@withPermit VoiceCacheResult.Failed(VoiceCacheFailure.INVALID_CONTENT)
            }

            val temp = try {
                val parent = targetFile(accountId, objectKey, createParents = true).parentFile
                    ?: return@withPermit VoiceCacheResult.Failed(VoiceCacheFailure.STORAGE_FAILURE)
                File(parent, ".${UUID.randomUUID()}.tmp").also {
                    if (!it.createNewFile()) throw IOException("Could not create cache temporary file")
                }
            } catch (_: Exception) {
                return@withPermit VoiceCacheResult.Failed(VoiceCacheFailure.STORAGE_FAILURE)
            }
            try {
                FileOutputStream(temp).use { output ->
                    output.write(bytes)
                    output.fd.sync()
                }
                if (!validateAudio(temp)) {
                    return@withPermit VoiceCacheResult.Failed(VoiceCacheFailure.INVALID_CONTENT)
                }
                metadataLock.withLock {
                    sessionFailure(accountId, generation)?.let {
                        return@withLock VoiceCacheResult.Failed(it)
                    }
                    when (inspectExisting(target)) {
                        ExistingFile.Valid -> pinLocked(accountId, generation, target, worker)
                        ExistingFile.Unsafe -> VoiceCacheResult.Failed(VoiceCacheFailure.STORAGE_FAILURE)
                        ExistingFile.Invalid -> {
                            if (isPinned(target) || !(target.delete() || !target.exists())) {
                                VoiceCacheResult.Failed(VoiceCacheFailure.STORAGE_FAILURE)
                            } else publishLocked(accountId, generation, target, temp, bytes.size.toLong(), worker)
                        }
                        ExistingFile.Missing -> publishLocked(accountId, generation, target, temp, bytes.size.toLong(), worker)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                VoiceCacheResult.Failed(VoiceCacheFailure.STORAGE_FAILURE)
            } finally {
                if (temp.exists() && !temp.delete() && temp.exists()) {
                    // A leftover is never indexed or served; startup removes it.
                }
            }
        }
    }

    private fun publishLocked(
        accountId: String,
        generation: Long,
        target: File,
        temp: File,
        sizeBytes: Long,
        worker: Job,
    ): VoiceCacheResult {
        if (sizeBytes > maxCacheBytes) {
            return VoiceCacheResult.Failed(VoiceCacheFailure.CAPACITY_EXCEEDED)
        }
        if (!makeRoomLocked(sizeBytes, target)) {
            return VoiceCacheResult.Failed(VoiceCacheFailure.CAPACITY_EXCEEDED)
        }
        if (!isCurrentSession(accountId, generation)) {
            return VoiceCacheResult.Failed(VoiceCacheFailure.SESSION_CLOSED)
        }
        return try {
            // temp and target share a directory/filesystem; the underlying
            // same-filesystem rename publishes the completed file atomically.
            if (!temp.renameTo(target)) throw IOException("Could not publish voice cache file")
            if (!target.isFile || target.length() != sizeBytes) {
                target.delete()
                VoiceCacheResult.Failed(VoiceCacheFailure.STORAGE_FAILURE)
            } else {
                pinLocked(accountId, generation, target, worker)
            }
        } catch (_: Exception) {
            VoiceCacheResult.Failed(VoiceCacheFailure.STORAGE_FAILURE)
        }
    }

    override suspend fun evictAccount(accountId: String): VoiceCacheEvictionResult {
        if (!isCanonicalUuid(accountId)) return VoiceCacheEvictionResult.Failed(VoiceCacheFailure.INVALID_KEY)
        return try {
            withContext(Dispatchers.IO) {
                metadataLock.withLock {
                    when (val current = lifecycle.state.value) {
                        is VoiceSessionState.Open -> if (current.accountId == accountId) return@withLock VoiceCacheEvictionResult.Busy
                        is VoiceSessionState.Closing -> if (current.accountId != accountId) return@withLock VoiceCacheEvictionResult.Busy
                        is VoiceSessionState.CleanupPending -> if (current.accountId != accountId) return@withLock VoiceCacheEvictionResult.Busy
                        VoiceSessionState.Closed -> Unit
                    }
                    if (hasLeasesForAccount(accountId)) return@withLock VoiceCacheEvictionResult.Busy
                    val root = safeRoot(create = false)
                    if (!root.exists()) return@withLock VoiceCacheEvictionResult.Cleared
                    val accountDirectory = File(root, accountId)
                    if (!accountDirectory.exists()) return@withLock VoiceCacheEvictionResult.Cleared
                    if (!isSafeChild(root, accountDirectory) || !deleteTree(accountDirectory)) {
                        VoiceCacheEvictionResult.Failed(VoiceCacheFailure.STORAGE_FAILURE)
                    } else if (accountDirectory.exists()) {
                        VoiceCacheEvictionResult.Failed(VoiceCacheFailure.STORAGE_FAILURE)
                    } else {
                        VoiceCacheEvictionResult.Cleared
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            VoiceCacheEvictionResult.Failed(VoiceCacheFailure.STORAGE_FAILURE)
        }
    }

    override suspend fun cleanTemporaryFilesAtStartup() = withContext(Dispatchers.IO) {
        metadataLock.withLock {
            if (hasAnyLeases()) throw IOException("Voice cache still has live leases at startup")
            val root = safeRoot(create = false)
            if (!root.exists()) return@withLock
            walk(root).filter { it.isFile && it.name.endsWith(TEMP_SUFFIX) }.forEach { temp ->
                if (!temp.delete() && temp.exists()) throw IOException("Could not remove stale cache temporary file")
            }
        }
    }

    override suspend fun clearAllAfterStartup() = withContext(Dispatchers.IO) {
        metadataLock.withLock {
            if (hasAnyLeases()) throw IOException("Voice cache still has live leases during startup cleanup")
            val root = safeRoot(create = false)
            if (!root.exists()) return@withLock
            if (!deleteTree(root) || root.exists()) throw IOException("Could not clear voice cache")
        }
    }

    private fun pinLocked(accountId: String, generation: Long, file: File, worker: Job): VoiceCacheResult {
        val stateFailure = sessionFailure(accountId, generation)
            ?: if (worker.isActive) null else VoiceCacheFailure.SESSION_CLOSED
        if (stateFailure != null) return VoiceCacheResult.Failed(stateFailure)
        val path = file.canonicalPath
        synchronized(leaseLock) { activeLeases[path] = (activeLeases[path] ?: 0) + 1 }
        file.setLastModified(nowMillis())
        // Recheck immediately before the lease is returned; logout changes state
        // and closes writer admission before it can begin deletion.
        val recheck = sessionFailure(accountId, generation)
            ?: if (worker.isActive) null else VoiceCacheFailure.SESSION_CLOSED
        if (recheck != null) {
            release(path)
            return VoiceCacheResult.Failed(recheck)
        }
        return VoiceCacheResult.Ready(PinnedPlaybackLease(file, path, worker))
    }

    private inner class PinnedPlaybackLease(
        override val file: File,
        private val path: String,
        owner: Job,
    ) : RetainablePlaybackFileLease {
        private val ownership = AtomicInteger(LEASE_UNCLAIMED)

        init {
            // A failed or cancelled resolver may never transfer its lease to the
            // playback handle. Successful callers own the returned Closeable and
            // must release it explicitly, as required by the cache contract.
            owner.invokeOnCompletion { cause -> if (cause != null) releaseIfUnclaimed() }
        }

        override fun retainForPlayback(): Boolean {
            while (true) {
                when (ownership.get()) {
                    LEASE_UNCLAIMED -> if (ownership.compareAndSet(LEASE_UNCLAIMED, LEASE_RETAINED)) return true
                    LEASE_RETAINED -> return true
                    else -> return false
                }
            }
        }

        override fun close() {
            val previous = ownership.getAndSet(LEASE_CLOSED)
            if (previous != LEASE_CLOSED) release(path)
        }

        private fun releaseIfUnclaimed() {
            if (ownership.compareAndSet(LEASE_UNCLAIMED, LEASE_CLOSED)) release(path)
        }
    }

    private fun sessionFailure(accountId: String, expectedGeneration: Long? = null): VoiceCacheFailure? {
        val current = lifecycle.state.value as? VoiceSessionState.Open
            ?: return VoiceCacheFailure.SESSION_CLOSED
        if (current.accountId != accountId || accountProvider.currentAccountId() != accountId) {
            return VoiceCacheFailure.UNAUTHORIZED
        }
        if (expectedGeneration != null && current.generation != expectedGeneration) {
            return VoiceCacheFailure.UNAUTHORIZED
        }
        return null
    }

    private fun isCurrentSession(accountId: String, generation: Long): Boolean =
        sessionFailure(accountId, generation) == null

    private fun targetFile(accountId: String, objectKey: String, createParents: Boolean): File {
        check(keyValidator.isValid(objectKey))
        val segments = objectKey.split('/')
        check(segments.size == 2)
        val conversationId = segments[0]
        val messageFileName = segments[1]
        val root = safeRoot(create = createParents)
        val accountDirectory = childDirectory(root, accountId, createParents)
        val conversationDirectory = childDirectory(accountDirectory, conversationId, createParents)
        val target = File(conversationDirectory, messageFileName)
        val expected = File(conversationDirectory.canonicalFile, messageFileName)
        if (target.canonicalFile != expected) throw IOException("Unsafe cache target")
        return target
    }

    private fun safeRoot(create: Boolean): File {
        val parent = checkNotNull(rootDirectory.parentFile).canonicalFile
        val expected = File(parent, rootDirectory.name)
        if (rootDirectory.exists()) {
            if (rootDirectory.canonicalFile != expected || !rootDirectory.isDirectory) throw IOException("Unsafe cache root")
        } else if (create) {
            if (!rootDirectory.mkdirs() && !rootDirectory.isDirectory) throw IOException("Could not create cache root")
            if (rootDirectory.canonicalFile != expected || !rootDirectory.isDirectory) throw IOException("Unsafe cache root")
        } else if (rootDirectory.canonicalFile != expected) {
            throw IOException("Unsafe cache root")
        }
        return expected
    }

    private fun childDirectory(parent: File, name: String, create: Boolean): File {
        val child = File(parent, name)
        if (!child.exists() && create && !child.mkdirs() && !child.isDirectory) {
            throw IOException("Could not create cache directory")
        }
        if (child.exists() && (child.canonicalFile != File(parent.canonicalFile, name) || !child.isDirectory)) {
            throw IOException("Unsafe cache directory")
        }
        return child
    }

    private fun inspectExisting(target: File): ExistingFile {
        if (!target.exists()) return ExistingFile.Missing
        val parent = target.parentFile ?: return ExistingFile.Unsafe
        if (!isSafeChild(parent, target) || !target.isFile) return ExistingFile.Unsafe
        if (target.length() !in 1L..maxObjectBytes || !validateAudio(target)) return ExistingFile.Invalid
        return ExistingFile.Valid
    }

    private fun makeRoomLocked(requiredBytes: Long, target: File): Boolean {
        val root = safeRoot(create = false)
        if (!root.exists()) return requiredBytes <= maxCacheBytes
        val files = walk(root)
            .filter { it.isFile && it.name.endsWith(VOICE_EXTENSION) && !it.name.endsWith(TEMP_SUFFIX) }
        var total = files.sumOf { it.length() }
        if (total + requiredBytes <= maxCacheBytes) return true
        val candidates = files.asSequence()
            .filter { it.canonicalPath != target.canonicalPath && !isPinned(it) }
            .sortedBy { it.lastModified() }
        for (file in candidates) {
            val size = file.length()
            if (!file.delete() && file.exists()) continue
            total -= size
            if (total + requiredBytes <= maxCacheBytes) return true
        }
        return total + requiredBytes <= maxCacheBytes
    }

    private fun walk(directory: File): List<File> {
        if (!directory.exists()) return emptyList()
        val parent = directory.parentFile ?: return emptyList()
        if (!isSafeChild(parent, directory) || !directory.isDirectory) throw IOException("Unsafe cache directory tree")
        val result = mutableListOf<File>()
        val children = directory.listFiles() ?: throw IOException("Could not read voice cache")
        for (child in children) {
            if (!isSafeChild(directory, child)) throw IOException("Voice cache contains a symbolic link")
            result += child
            if (child.isDirectory) result += walk(child)
        }
        return result
    }

    private fun isSafeChild(parent: File, child: File): Boolean = try {
        child.canonicalFile == File(parent.canonicalFile, child.name)
    } catch (_: IOException) { false }

    private fun deleteTree(file: File): Boolean {
        if (!file.exists()) return true
        val parent = file.parentFile ?: return false
        if (!isSafeChild(parent, file)) return false
        if (file.isDirectory) {
            val children = file.listFiles() ?: return false
            for (child in children) if (!deleteTree(child)) return false
        }
        return file.delete() || !file.exists()
    }

    private fun isPinned(file: File): Boolean = synchronized(leaseLock) {
        (activeLeases[file.canonicalPath] ?: 0) > 0
    }

    private fun hasLeasesForAccount(accountId: String): Boolean = synchronized(leaseLock) {
        val prefix = try {
            File(rootDirectory, accountId).canonicalPath + File.separator
        } catch (_: IOException) {
            return@synchronized true
        }
        activeLeases.any { (path, count) -> count > 0 && path.startsWith(prefix) }
    }

    private fun hasAnyLeases(): Boolean = synchronized(leaseLock) { activeLeases.values.any { it > 0 } }

    private fun release(path: String) = synchronized(leaseLock) {
        val count = activeLeases[path] ?: return@synchronized
        if (count <= 1) activeLeases.remove(path) else activeLeases[path] = count - 1
    }

    private enum class ExistingFile { Missing, Valid, Invalid, Unsafe }

    companion object {
        const val MAX_CONCURRENT_DOWNLOADS = 3
        private const val LEASE_UNCLAIMED = 0
        private const val LEASE_RETAINED = 1
        private const val LEASE_CLOSED = 2
        const val MAX_CACHE_BYTES = 104_857_600L
        const val MAX_OBJECT_BYTES = 1_048_576L
        private const val CACHE_DIRECTORY = "chat-audio"
        private const val VOICE_EXTENSION = ".m4a"
        private const val TEMP_SUFFIX = ".tmp"

        private fun isCanonicalUuid(value: String): Boolean = try {
            UUID.fromString(value).toString() == value
        } catch (_: IllegalArgumentException) { false }

        private fun hasSupportedAudioDuration(file: File): Boolean {
            val retriever = MediaMetadataRetriever()
            return try {
                retriever.setDataSource(file.absolutePath)
                val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                duration != null && duration in 1_000L..60_000L
            } catch (_: Exception) {
                false
            } finally {
                runCatching { retriever.release() }
            }
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
object VoicePlaybackCacheModule {
    @Provides
    @Singleton
    fun provideVoicePlaybackCache(implementation: FileVoicePlaybackCache): VoicePlaybackCache = implementation

    @Provides
    @Singleton
    fun provideVoiceHttpClient(): io.ktor.client.HttpClient =
        com.arc.app.feature.chat.data.createVoiceHttpClient()

    @Provides
    @Singleton
    fun provideVoiceObjectReader(
        supabase: io.github.jan.supabase.SupabaseClient,
        http: io.ktor.client.HttpClient,
    ): VoiceObjectReader = com.arc.app.feature.chat.data.SupabaseSignedVoiceObjectReader(supabase, http)
}
