package com.arc.app.feature.chat.voice

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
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
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class VoiceCleanupJournalTest {
    private val a = "11111111-1111-4111-8111-111111111111"
    private val b = "22222222-2222-4222-8222-222222222222"

    @Test fun `markers survive a new journal instance and are independently cleared`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = context.preferencesDataStoreFile("journal-${System.nanoTime()}")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val preferences = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
        try {
            val journal = VoiceCleanupJournal(preferences)
            assertTrue(journal.pendingAccounts().isEmpty())
            journal.markPending(b); journal.markPending(a); journal.markPending(a)
            val reopened = VoiceCleanupJournal(preferences)
            assertEquals(setOf(a, b), reopened.pendingAccounts())
            reopened.clearPending(a)
            assertEquals(setOf(b), journal.pendingAccounts())
            journal.clearPending(b)
            assertTrue(reopened.pendingAccounts().isEmpty())
        } finally { scope.cancel(); file.delete() }
    }

    @Test fun `corrupt entries block reads and cannot be silently overwritten`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = context.preferencesDataStoreFile("journal-corrupt-${System.nanoTime()}")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val preferences = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
        try {
            val journal = VoiceCleanupJournal(preferences)
            for (invalid in listOf("garbage", "voice-cleanup-v1\n../bad", "voice-cleanup-v1\n$a\n$a", "voice-cleanup-v1\n")) {
                preferences.edit { it[VoiceCleanupJournal.KEY] = invalid }
                try { journal.pendingAccounts(); fail("corruption accepted: $invalid") } catch (_: IOException) { }
                try { journal.markPending(b); fail("corruption overwritten: $invalid") } catch (_: IOException) { }
                try { journal.clearPending(a); fail("corruption cleared: $invalid") } catch (_: IOException) { }
            }
        } finally { scope.cancel(); file.delete() }
    }
}
