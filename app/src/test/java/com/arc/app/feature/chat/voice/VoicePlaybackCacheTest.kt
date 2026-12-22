package com.arc.app.feature.chat.voice

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VoicePlaybackCacheTest {
    private val account = "11111111-1111-4111-8111-111111111111"
    private val conversation = "22222222-2222-4222-8222-222222222222"
    private val message = "33333333-3333-4333-8333-333333333333"
    private val key get() = "$conversation/$message.m4a"

    private class FakeLifecycle(accountId: String?) : VoiceLifecycleCoordinator {
        val mutableState = kotlinx.coroutines.flow.MutableStateFlow<VoiceSessionState>(
            if (accountId == null) VoiceSessionState.Closed else VoiceSessionState.Open(accountId, 7L),
        )
        override val state = mutableState
        override suspend fun prepareStartup() = VoiceStartupResult.Ready
        override suspend fun openSession(accountId: String) = true
        override suspend fun acquireWriter(accountId: String, worker: kotlinx.coroutines.Job): VoiceLeaseResult =
            if ((mutableState.value as? VoiceSessionState.Open)?.accountId == accountId) {
                VoiceLeaseResult.Granted(object : VoiceWriterLease { override fun close() = Unit })
            } else VoiceLeaseResult.SessionClosed
        override suspend fun registerMedia(accountId: String, handle: VoiceMediaHandle) = true
        override suspend fun unregisterMedia(handle: VoiceMediaHandle) = Unit
        override suspend fun closeForLogout(accountId: String, timeoutMs: Long) = VoiceLogoutBarrierResult.SafeToClean
        override suspend fun cleanupAndClose(accountId: String) = VoiceCleanupResult.Cleared
    }

    private fun cache(
        root: File,
        reader: VoiceObjectReader,
        lifecycle: FakeLifecycle = FakeLifecycle(account),
        accountProvider: VoiceAccountProvider = VoiceAccountProvider { account },
        budget: Long = FileVoicePlaybackCache.MAX_CACHE_BYTES,
    ) = FileVoicePlaybackCache(
        rootDirectory = root,
        reader = reader,
        keyValidator = VoiceKeyValidatorModule.provideVoiceKeyValidator(),
        lifecycle = lifecycle,
        accountProvider = accountProvider,
        maxCacheBytes = budget,
        validateAudio = { true },
    )

    private fun root(context: Context) = File(context.cacheDir, "cache-test-${System.nanoTime()}")

    private fun expectReady(result: VoiceCacheResult): VoiceCacheResult.Ready =
        result as? VoiceCacheResult.Ready ?: throw AssertionError("Expected Ready, got $result")

    @Test fun `authenticated miss writes complete private file and subsequent resolve is a hit`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = root(context)
        var downloads = 0
        val cache = cache(root, VoiceObjectReader { downloads++; byteArrayOf(1, 2, 3, 4) })
        try {
            val first = expectReady(cache.resolve(account, key))
            assertEquals(byteArrayOf(1, 2, 3, 4).toList(), first.lease.file.readBytes().toList())
            assertEquals("m4a", first.lease.file.extension)
            first.lease.close()
            val second = expectReady(cache.resolve(account, key))
            assertEquals(1, downloads)
            assertTrue(second.lease.file.isFile)
            second.lease.close()
            assertFalse(root.walkTopDown().any { it.name.endsWith(".tmp") })
        } finally { root.deleteRecursively() }
    }

    @Test fun `malformed key never reaches authenticated reader`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var downloads = 0
        val cache = cache(root(context), VoiceObjectReader { downloads++; byteArrayOf(1) })
        val result = cache.resolve(account, "../escape.m4a")
        assertEquals(VoiceCacheFailure.INVALID_KEY, (result as VoiceCacheResult.Failed).reason)
        assertEquals(0, downloads)
    }

    @Test fun `closed session and changed identity are rejected before download`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val closed = cache(root(context), VoiceObjectReader { error("must not download") }, FakeLifecycle(null))
        assertEquals(VoiceCacheFailure.SESSION_CLOSED, (closed.resolve(account, key) as VoiceCacheResult.Failed).reason)
        val changedIdentity = cache(
            root(context), VoiceObjectReader { error("must not download") },
            accountProvider = VoiceAccountProvider { "99999999-9999-4999-8999-999999999999" },
        )
        assertEquals(VoiceCacheFailure.UNAUTHORIZED, (changedIdentity.resolve(account, key) as VoiceCacheResult.Failed).reason)
    }

    @Test fun `reader failure is not mislabeled unauthorized`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cache = cache(root(context), VoiceObjectReader { throw IOException("offline") })
        // ARC-18: an unstructured reader failure is a network failure, never UNAUTHORIZED.
        assertEquals(VoiceCacheFailure.NETWORK_FAILURE, (cache.resolve(account, key) as VoiceCacheResult.Failed).reason)
    }

    @Test fun `oversized downloaded object is rejected before publication`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = root(context)
        val cache = cache(root, VoiceObjectReader { ByteArray(1_048_577) })
        assertEquals(VoiceCacheFailure.INVALID_CONTENT, (cache.resolve(account, key) as VoiceCacheResult.Failed).reason)
        assertFalse(root.walkTopDown().any { it.isFile })
    }

    @Test fun `simultaneous object downloads never exceed frozen limit of three`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = root(context)
        val active = AtomicInteger()
        val peak = AtomicInteger()
        val started = AtomicInteger()
        val enoughStarted = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val reader = VoiceObjectReader {
            val now = active.incrementAndGet()
            peak.updateAndGet { maxOf(it, now) }
            if (started.incrementAndGet() == FileVoicePlaybackCache.MAX_CONCURRENT_DOWNLOADS) enoughStarted.complete(Unit)
            release.await()
            active.decrementAndGet()
            byteArrayOf(9, 8, 7)
        }
        val cache = cache(root, reader)
        try {
            val jobs = (0 until 8).map { index ->
                async(Dispatchers.IO) {
                    val id = "${index.toString().padStart(8, '0')}-2222-4222-8222-222222222222"
                    cache.resolve(account, "$conversation/$id.m4a")
                }
            }
            enoughStarted.await()
            assertEquals(FileVoicePlaybackCache.MAX_CONCURRENT_DOWNLOADS, active.get())
            release.complete(Unit)
            jobs.awaitAll().forEach { result -> expectReady(result).lease.close() }
            assertEquals(3, peak.get())
        } finally {
            release.complete(Unit)
            root.deleteRecursively()
        }
    }

    @Test fun `account eviction is busy while session or read lease is active`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = root(context)
        val lifecycle = FakeLifecycle(account)
        val cache = cache(root, VoiceObjectReader { byteArrayOf(1, 2, 3) }, lifecycle)
        try {
            val lease = expectReady(cache.resolve(account, key)).lease
            assertEquals(VoiceCacheEvictionResult.Busy, cache.evictAccount(account))
            lease.close()
            lifecycle.mutableState.value = VoiceSessionState.Closing(account, 7L)
            assertEquals(VoiceCacheEvictionResult.Cleared, cache.evictAccount(account))
            assertFalse(File(root, account).exists())
        } finally { root.deleteRecursively() }
    }

    @Test fun `budget evicts least recently used unpinned entry`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = root(context)
        var clock = 1L
        val reader = VoiceObjectReader { byteArrayOf(1, 2, 3, 4) }
        val cache = FileVoicePlaybackCache(
            rootDirectory = root,
            reader = reader,
            keyValidator = VoiceKeyValidatorModule.provideVoiceKeyValidator(),
            lifecycle = FakeLifecycle(account),
            accountProvider = VoiceAccountProvider { account },
            maxCacheBytes = 6,
            maxObjectBytes = FileVoicePlaybackCache.MAX_OBJECT_BYTES,
            nowMillis = { clock++ },
            validateAudio = { true },
        )
        val first = expectReady(cache.resolve(account, key))
        val firstFile = first.lease.file
        first.lease.close()
        val secondId = "44444444-4444-4444-8444-444444444444"
        val second = expectReady(cache.resolve(account, "$conversation/$secondId.m4a"))
        try {
            assertFalse(firstFile.exists())
            assertTrue(second.lease.file.exists())
        } finally { second.lease.close(); root.deleteRecursively() }
    }

    @Test fun `successful resolver transfers lease ownership to caller until close`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = root(context)
        val lifecycle = FakeLifecycle(account)
        val cache = cache(root, VoiceObjectReader { byteArrayOf(1, 2, 3) }, lifecycle)
        try {
            val resolved = async(Dispatchers.IO) {
                expectReady(cache.resolve(account, key))
            }.await()
            lifecycle.mutableState.value = VoiceSessionState.Closing(account, 7L)
            assertEquals(VoiceCacheEvictionResult.Busy, cache.evictAccount(account))
            resolved.lease.close()
            assertEquals(VoiceCacheEvictionResult.Cleared, cache.evictAccount(account))
        } finally { root.deleteRecursively() }
    }

    @Test fun `cancelled resolver releases a lease that was never transferred`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = root(context)
        val lifecycle = FakeLifecycle(account)
        val cache = cache(root, VoiceObjectReader { byteArrayOf(4, 5, 6) }, lifecycle)
        val resolved = CompletableDeferred<PlaybackFileLease>()
        try {
            val resolver = launch(Dispatchers.IO) {
                val ready = expectReady(cache.resolve(account, key))
                resolved.complete(ready.lease)
                awaitCancellation()
            }
            val lease = resolved.await()
            resolver.cancelAndJoin()
            lifecycle.mutableState.value = VoiceSessionState.Closing(account, 7L)
            assertEquals(VoiceCacheEvictionResult.Cleared, cache.evictAccount(account))
            assertFalse(lease.file.exists())
        } finally { root.deleteRecursively() }
    }

    @Test fun `retained lease survives resolver cancellation until playback releases it`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = root(context)
        val lifecycle = FakeLifecycle(account)
        val cache = cache(root, VoiceObjectReader { byteArrayOf(7, 8, 9) }, lifecycle)
        val retained = CompletableDeferred<PlaybackFileLease>()
        try {
            val resolver = launch(Dispatchers.IO) {
                val ready = expectReady(cache.resolve(account, key))
                assertTrue((ready.lease as RetainablePlaybackFileLease).retainForPlayback())
                retained.complete(ready.lease)
                awaitCancellation()
            }
            val lease = retained.await()
            resolver.cancelAndJoin()
            lifecycle.mutableState.value = VoiceSessionState.Closing(account, 7L)
            assertEquals(VoiceCacheEvictionResult.Busy, cache.evictAccount(account))
            assertTrue(lease.file.exists())
            lease.close()
            assertEquals(VoiceCacheEvictionResult.Cleared, cache.evictAccount(account))
        } finally { root.deleteRecursively() }
    }

    @Test fun `symlinked account directory is rejected and reader is not called`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = root(context)
        val outside = File(context.cacheDir, "outside-cache-${System.nanoTime()}").apply { mkdirs() }
        root.mkdirs()
        var downloads = 0
        try {
            java.nio.file.Files.createSymbolicLink(File(root, account).toPath(), outside.toPath())
            val cache = cache(root, VoiceObjectReader { downloads++; byteArrayOf(1) })
            val result = cache.resolve(account, key)
            assertEquals(VoiceCacheFailure.STORAGE_FAILURE, (result as VoiceCacheResult.Failed).reason)
            assertEquals(0, downloads)
        } catch (_: UnsupportedOperationException) {
            // Symlink APIs may be unavailable on a host filesystem; Robolectric CI runs on Linux.
        } finally {
            root.deleteRecursively()
            outside.deleteRecursively()
        }
    }
}
