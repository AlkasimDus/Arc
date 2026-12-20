package com.arc.app.feature.chat.voice

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import android.content.Context
import java.io.File

@RunWith(RobolectricTestRunner::class)
class VoiceDraftStoreTest {
    @Test fun `completed draft restores and missing file is discarded`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val storeFile = context.preferencesDataStoreFile("test-${System.nanoTime()}")
        val preferences = PreferenceDataStoreFactory.create(scope = scope, produceFile = { storeFile })
        val dir = File(context.cacheDir, "voice-drafts-test-${System.nanoTime()}").apply { mkdirs() }
        val file = File(dir, "recording.m4a").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val store = VoiceDraftStore(preferences, dir) { 1_500L }
        try {
            store.save("user", "thread", LocalVoiceDraft(file, 1_500, listOf(2, 1000)))
            assertEquals(file.canonicalFile, store.restore("user", "thread")?.file?.canonicalFile)
            assertNull(store.restore("other-user", "thread"))
            file.delete()
            assertNull(store.restore("user", "thread"))
        } finally { scope.cancel(); file.delete(); dir.delete(); storeFile.delete() }
    }

    @Test fun `untrusted path or corrupt duration cannot be persisted`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val storeFile = context.preferencesDataStoreFile("test-${System.nanoTime()}")
        val preferences = PreferenceDataStoreFactory.create(scope = scope, produceFile = { storeFile })
        val dir = File(context.cacheDir, "voice-drafts-test-${System.nanoTime()}").apply { mkdirs() }
        val outside = File.createTempFile("outside", ".m4a", context.cacheDir).apply { writeText("x") }
        val store = VoiceDraftStore(preferences, dir) { 1_500L }
        try {
            try { store.save("user", "thread", LocalVoiceDraft(outside, 1_500, listOf(2))); fail("expected rejection") }
            catch (_: IllegalArgumentException) { }
            assertNull(store.restore("user", "thread"))
        } finally { scope.cancel(); outside.delete(); dir.delete(); storeFile.delete() }
    }
    @Test fun `logout removes voice data and preserves unrelated cache`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val storeFile = context.preferencesDataStoreFile("logout-${System.nanoTime()}")
        val preferences = PreferenceDataStoreFactory.create(scope = scope, produceFile = { storeFile })
        val root = File(context.cacheDir, "logout-test-${System.nanoTime()}").apply { mkdirs() }
        val drafts = File(root, "voice-drafts").apply { mkdirs() }
        val recording = File(drafts, "recording.m4a").apply { writeText("draft") }
        val audio = File(root, "chat-audio/thread").apply { mkdirs() }
        File(audio, "message.m4a").writeText("cached")
        val unrelated = File(root, "unrelated").apply { writeText("keep") }
        val store = VoiceDraftStore(preferences, drafts) { 1_500L }
        try {
            store.save("user", "thread", LocalVoiceDraft(recording, 1_500, listOf(100)))
            store.clearForLogout()
            assertNull(store.restore("user", "thread"))
            assertFalse(drafts.exists())
            assertFalse(File(root, "chat-audio").exists())
            assertTrue(unrelated.exists())
        } finally { scope.cancel(); root.deleteRecursively(); storeFile.delete() }
    }

}
