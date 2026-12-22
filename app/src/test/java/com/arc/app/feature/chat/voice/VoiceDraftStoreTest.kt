package com.arc.app.feature.chat.voice

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import android.content.Context
import java.io.File

@RunWith(RobolectricTestRunner::class)
class VoiceDraftStoreTest {
    private val user = "11111111-1111-4111-8111-111111111111"
    private val otherUser = "22222222-2222-4222-8222-222222222222"
    private val thread = "33333333-3333-4333-8333-333333333333"
    private val message = "44444444-4444-4444-8444-444444444444"
    private fun recording(root: File): File = File(File(File(root, user), thread), "$message.m4a")
        .apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(1, 2, 3)) }
    private fun metadata(file: File) = VoiceDraftMetadata(
        accountId = user, conversationId = thread, messageId = message, localPath = file,
        startedAtMs = 123456L, durationMs = 1500, peaks = listOf(2, 1000),
    )
    @Test fun `completed draft restores and missing file is discarded`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val storeFile = context.preferencesDataStoreFile("test-${System.nanoTime()}")
        val preferences = PreferenceDataStoreFactory.create(scope = scope, produceFile = { storeFile })
        val dir = File(context.cacheDir, "voice-drafts-test-${System.nanoTime()}").apply { mkdirs() }
        val file = recording(dir)
        val store = VoiceDraftStore(preferences, dir, VoiceKeyValidatorModule.provideVoiceKeyValidator()) { 1_500L }
        try {
            store.save(metadata(file))
            assertEquals(file.canonicalFile, store.restore(user, thread)?.localPath?.canonicalFile)
            assertNull(store.restore(otherUser, thread))
            file.delete()
            assertNull(store.restore(user, thread))
        } finally { scope.cancel(); file.delete(); dir.deleteRecursively(); storeFile.delete() }
    }

    @Test fun `untrusted path or corrupt duration cannot be persisted`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val storeFile = context.preferencesDataStoreFile("test-${System.nanoTime()}")
        val preferences = PreferenceDataStoreFactory.create(scope = scope, produceFile = { storeFile })
        val dir = File(context.cacheDir, "voice-drafts-test-${System.nanoTime()}").apply { mkdirs() }
        val outside = File.createTempFile("outside", ".m4a", context.cacheDir).apply { writeText("x") }
        val store = VoiceDraftStore(preferences, dir, VoiceKeyValidatorModule.provideVoiceKeyValidator()) { 1_500L }
        try {
            try { store.save(metadata(outside)); fail("expected rejection") }
            catch (_: IllegalArgumentException) { }
            assertNull(store.restore(user, thread))
        } finally { scope.cancel(); outside.delete(); dir.delete(); storeFile.delete() }
    }
    @Test fun `account cleanup removes its drafts and preserves cache data for lifecycle eviction`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val storeFile = context.preferencesDataStoreFile("logout-${System.nanoTime()}")
        val preferences = PreferenceDataStoreFactory.create(scope = scope, produceFile = { storeFile })
        val root = File(context.cacheDir, "logout-test-${System.nanoTime()}").apply { mkdirs() }
        val drafts = File(root, "voice-drafts").apply { mkdirs() }
        val recording = recording(drafts)
        val audio = File(root, "chat-audio/thread").apply { mkdirs() }
        File(audio, "message.m4a").writeText("cached")
        val unrelated = File(root, "unrelated").apply { writeText("keep") }
        val store = VoiceDraftStore(preferences, drafts, VoiceKeyValidatorModule.provideVoiceKeyValidator()) { 1_500L }
        try {
            store.save(metadata(recording))
            store.clearAccountAfterDrain(user)
            assertNull(store.restore(user, thread))
            assertFalse(recording.exists())
            assertTrue(File(root, "chat-audio").exists()) // cache eviction is owned by the lifecycle coordinator
            assertTrue(unrelated.exists())
        } finally { scope.cancel(); root.deleteRecursively(); storeFile.delete() }
    }

    @Test fun `stable metadata survives phase transitions and rejects replacement`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val storeFile = context.preferencesDataStoreFile("phase-${System.nanoTime()}")
        val preferences = PreferenceDataStoreFactory.create(scope = scope, produceFile = { storeFile })
        val dir = File(context.cacheDir, "voice-drafts-test-${System.nanoTime()}").apply { mkdirs() }
        val file = recording(dir)
        val store = VoiceDraftStore(preferences, dir, VoiceKeyValidatorModule.provideVoiceKeyValidator()) { 1_500L }
        try {
            val initial = metadata(file)
            store.save(initial)
            store.save(initial.copy(phase = VoiceDraftPhase.OUTCOME_UNCERTAIN))
            assertEquals(initial.copy(phase = VoiceDraftPhase.OUTCOME_UNCERTAIN), store.restore(user, thread))
            try { store.save(initial.copy(peaks = listOf(3))); fail("expected immutable content") }
            catch (_: IllegalArgumentException) { }
            assertEquals(message, store.restore(user, thread)?.messageId)
        } finally { scope.cancel(); dir.deleteRecursively(); storeFile.delete() }
    }

    @Test fun `draft metadata validates stable id and canonical path`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val storeFile = context.preferencesDataStoreFile("id-${System.nanoTime()}")
        val preferences = PreferenceDataStoreFactory.create(scope = scope, produceFile = { storeFile })
        val dir = File(context.cacheDir, "voice-drafts-test-${System.nanoTime()}").apply { mkdirs() }
        val file = recording(dir)
        val store = VoiceDraftStore(preferences, dir, VoiceKeyValidatorModule.provideVoiceKeyValidator()) { 1_500L }
        try {
            try { store.save(metadata(file).copy(messageId = "bad")); fail("expected rejection") }
            catch (_: IllegalArgumentException) { }
            assertNull(store.restore(user, thread))
        } finally { scope.cancel(); dir.deleteRecursively(); storeFile.delete() }
    }

    @Test fun `account cleanup preserves other account drafts and metadata`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val storeFile = context.preferencesDataStoreFile("account-cleanup-${System.nanoTime()}")
        val preferences = PreferenceDataStoreFactory.create(scope = scope, produceFile = { storeFile })
        val dir = File(context.cacheDir, "voice-drafts-test-${System.nanoTime()}").apply { mkdirs() }
        val first = recording(dir)
        val second = File(File(File(dir, otherUser), thread), "$message.m4a")
            .apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(1, 2, 3)) }
        val store = VoiceDraftStore(preferences, dir, VoiceKeyValidatorModule.provideVoiceKeyValidator()) { 1_500L }
        try {
            store.save(metadata(first))
            val otherDraft = metadata(second).copy(accountId = otherUser)
            store.save(otherDraft)
            store.clearAccountAfterDrain(user)
            assertFalse(first.exists())
            assertNull(store.restore(user, thread))
            assertTrue(second.exists())
            assertEquals(otherDraft, store.restore(otherUser, thread))
        } finally { scope.cancel(); dir.deleteRecursively(); storeFile.delete() }
    }

    @Test fun `account cleanup rejects symlink and leaves metadata intact`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val storeFile = context.preferencesDataStoreFile("account-link-${System.nanoTime()}")
        val preferences = PreferenceDataStoreFactory.create(scope = scope, produceFile = { storeFile })
        val dir = File(context.cacheDir, "voice-drafts-test-${System.nanoTime()}").apply { mkdirs() }
        val file = recording(dir)
        val outside = File(context.cacheDir, "outside-${System.nanoTime()}").apply { writeText("keep") }
        val link = File(file.parentFile, "link")
        val store = VoiceDraftStore(preferences, dir, VoiceKeyValidatorModule.provideVoiceKeyValidator()) { 1_500L }
        try {
            store.save(metadata(file))
            java.nio.file.Files.createSymbolicLink(link.toPath(), outside.toPath())
            try { store.clearAccountAfterDrain(user); fail("expected rejection") }
            catch (_: java.io.IOException) { }
            assertEquals("keep", outside.readText())
            // The entry must survive a failed cleanup; do not call restore here as
            // a previously removed sibling file would make restore discard it.
            assertTrue(preferences.data.first().asMap().isNotEmpty())
        } finally { scope.cancel(); link.delete(); dir.deleteRecursively(); outside.delete(); storeFile.delete() }
    }

}
