package com.arc.app.feature.chat.voice

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import javax.inject.Provider

@RunWith(RobolectricTestRunner::class)
class VoiceLifecycleCoordinatorTest {
    private val account = "11111111-1111-4111-8111-111111111111"
    private val otherAccount = "22222222-2222-4222-8222-222222222222"

    private class BlockingJournalDataStore : DataStore<Preferences> {
        private val preferences = MutableStateFlow(emptyPreferences())
        val markerStarted = CompletableDeferred<Unit>()
        val allowWrite = CompletableDeferred<Unit>()

        override val data: Flow<Preferences> get() = preferences

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            markerStarted.complete(Unit)
            allowWrite.await()
            return transform(preferences.value).also { preferences.value = it }
        }
    }

    private class FakeCache : VoicePlaybackCache, VoiceCacheStartupMaintenance {
        val evicted = mutableListOf<String>()
        var clearAllCalls = 0
        var cleanTempCalls = 0
        var result: VoiceCacheEvictionResult = VoiceCacheEvictionResult.Cleared
        override suspend fun resolve(accountId: String, objectKey: String) =
            VoiceCacheResult.Failed(VoiceCacheFailure.SESSION_CLOSED)
        override suspend fun evictAccount(accountId: String): VoiceCacheEvictionResult {
            evicted += accountId
            return result
        }
        override suspend fun cleanTemporaryFilesAtStartup() { cleanTempCalls++ }
        override suspend fun clearAllAfterStartup() { clearAllCalls++ }
    }

    private data class Fixture(
        val coordinator: DefaultVoiceLifecycleCoordinator,
        val journal: VoiceCleanupJournal,
        val journalData: DataStore<Preferences>,
        val cache: FakeCache,
        val voiceApplicationScope: VoiceApplicationScope,
        val journalScope: kotlinx.coroutines.CoroutineScope,
        val draftScope: kotlinx.coroutines.CoroutineScope,
        val journalFile: File,
        val draftFile: File,
        val draftRoot: File,
    ) {
        fun close() {
            voiceApplicationScope.scope.cancel()
            journalScope.cancel()
            draftScope.cancel()
            journalFile.delete()
            draftFile.delete()
            draftRoot.deleteRecursively()
        }
    }

    private fun fixture(
        context: Context,
        currentAccount: () -> String? = { account },
        journalDataOverride: DataStore<Preferences>? = null,
    ): Fixture {
        val journalFile = context.preferencesDataStoreFile("lifecycle-journal-${System.nanoTime()}")
        val draftFile = context.preferencesDataStoreFile("lifecycle-drafts-${System.nanoTime()}")
        val journalScope = kotlinx.coroutines.CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val draftScope = kotlinx.coroutines.CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val journalData = journalDataOverride
            ?: PreferenceDataStoreFactory.create(scope = journalScope, produceFile = { journalFile })
        val draftData = PreferenceDataStoreFactory.create(scope = draftScope, produceFile = { draftFile })
        val draftRoot = File(context.cacheDir, "lifecycle-drafts-${System.nanoTime()}")
        val journal = VoiceCleanupJournal(journalData)
        val drafts = VoiceDraftStore(
            preferences = draftData,
            draftDirectory = draftRoot,
            keyValidator = VoiceKeyValidatorModule.provideVoiceKeyValidator(),
            measureDuration = { 1_500L },
        )
        val cache = FakeCache()
        val voiceApplicationScope = VoiceApplicationScope()
        val coordinator = DefaultVoiceLifecycleCoordinator(
            accountProvider = VoiceAccountProvider(currentAccount),
            journal = journal,
            writers = VoiceWriterAdmission(),
            media = VoiceMediaRegistry(),
            drafts = drafts,
            cacheProvider = Provider { cache },
            voiceApplicationScope = voiceApplicationScope,
        )
        return Fixture(
            coordinator, journal, journalData, cache, voiceApplicationScope,
            journalScope, draftScope, journalFile, draftFile, draftRoot,
        )
    }

    @Test fun `open close drains registered media before account cleanup and clears marker`() = runTest {
        val fixture = fixture(ApplicationProvider.getApplicationContext())
        try {
            val coordinator = fixture.coordinator
            assertEquals(VoiceStartupResult.Ready, coordinator.prepareStartup())
            assertTrue(coordinator.openSession(account))
            assertEquals(VoiceSessionState.Open(account, 1L), coordinator.state.value)
            var stopped = 0
            assertTrue(coordinator.registerMedia(account, object : VoiceMediaHandle {
                override suspend fun stopAndJoin() { stopped++ }
            }))
            val worker = SupervisorJob()
            assertTrue(coordinator.acquireWriter(account, worker) is VoiceLeaseResult.Granted)

            assertEquals(VoiceLogoutBarrierResult.SafeToClean, coordinator.closeForLogout(account, 1_000))
            assertEquals(1, stopped)
            assertEquals(setOf(account), fixture.journal.pendingAccounts())
            assertEquals(VoiceCleanupResult.Cleared, coordinator.cleanupAndClose(account))
            assertEquals(emptySet<String>(), fixture.journal.pendingAccounts())
            assertEquals(listOf(account), fixture.cache.evicted)
            assertEquals(VoiceSessionState.Closed, coordinator.state.value)
        } finally { fixture.close() }
    }

    @Test fun `cancellation before marker persistence completes keeps session blocked until retry`() = runTest {
        val blockingJournal = BlockingJournalDataStore()
        val fixture = fixture(
            ApplicationProvider.getApplicationContext(),
            journalDataOverride = blockingJournal,
        )
        try {
            val coordinator = fixture.coordinator
            assertTrue(coordinator.openSession(account))
            var stopped = 0
            assertTrue(coordinator.registerMedia(account, object : VoiceMediaHandle {
                override suspend fun stopAndJoin() { stopped++ }
            }))

            val closing = launch { coordinator.closeForLogout(account, 1_000) }
            blockingJournal.markerStarted.await()
            closing.cancel()
            blockingJournal.allowWrite.complete(Unit)
            closing.join()

            assertEquals(VoiceSessionState.CleanupPending(account), coordinator.state.value)
            assertEquals(setOf(account), fixture.journal.pendingAccounts())
            assertEquals(0, stopped)
            assertFalse(coordinator.openSession(account))
            assertEquals(VoiceLeaseResult.SessionClosed, coordinator.acquireWriter(account, Job()))
            assertFalse(coordinator.registerMedia(account, object : VoiceMediaHandle {
                override suspend fun stopAndJoin() = Unit
            }))

            assertEquals(VoiceLogoutBarrierResult.SafeToClean, coordinator.closeForLogout(account, 1_000))
            assertEquals(1, stopped)
            assertEquals(VoiceCleanupResult.Cleared, coordinator.cleanupAndClose(account))
            assertEquals(emptySet<String>(), fixture.journal.pendingAccounts())
        } finally { fixture.close() }
    }

    @Test fun `caller identity mismatch cannot open another account`() = runTest {
        val fixture = fixture(
            ApplicationProvider.getApplicationContext(),
            currentAccount = { account },
        )
        try {
            assertFalse(fixture.coordinator.openSession(otherAccount))
            assertEquals(VoiceSessionState.Closed, fixture.coordinator.state.value)
        } finally { fixture.close() }
    }

    @Test fun `timed out media drain keeps marker and blocks cleanup until retry succeeds`() = runTest {
        val fixture = fixture(ApplicationProvider.getApplicationContext())
        try {
            val coordinator = fixture.coordinator
            assertTrue(coordinator.openSession(account))
            var blockStop = true
            assertTrue(coordinator.registerMedia(account, object : VoiceMediaHandle {
                override suspend fun stopAndJoin() {
                    if (blockStop) awaitCancellation()
                }
            }))
            assertEquals(VoiceLogoutBarrierResult.TimedOut, coordinator.closeForLogout(account, 1))
            assertEquals(VoiceSessionState.CleanupPending(account), coordinator.state.value)
            assertEquals(VoiceCleanupResult.NotQuiescent, coordinator.cleanupAndClose(account))
            assertEquals(setOf(account), fixture.journal.pendingAccounts())
            blockStop = false
            assertEquals(VoiceLogoutBarrierResult.SafeToClean, coordinator.closeForLogout(account, 1_000))
            assertEquals(VoiceCleanupResult.Cleared, coordinator.cleanupAndClose(account))
            assertEquals(VoiceSessionState.Closed, coordinator.state.value)
        } finally { fixture.close() }
    }

    @Test fun `startup retries each durable marker before opening a session`() = runTest {
        val fixture = fixture(ApplicationProvider.getApplicationContext())
        try {
            fixture.journal.markPending(otherAccount)
            fixture.journal.markPending(account)
            assertEquals(VoiceStartupResult.Ready, fixture.coordinator.prepareStartup())
            assertEquals(setOf(account, otherAccount), fixture.cache.evicted.toSet())
            assertTrue(fixture.journal.pendingAccounts().isEmpty())
            assertEquals(1, fixture.cache.cleanTempCalls)
            assertTrue(fixture.coordinator.openSession(account))
        } finally { fixture.close() }
    }

    @Test fun `corrupt journal triggers conservative cleanup and remains fail closed`() = runTest {
        val fixture = fixture(ApplicationProvider.getApplicationContext())
        try {
            // Corrupt the persisted journal directly; it must not be treated as empty.
            fixture.journalData.edit { it[VoiceCleanupJournal.KEY] = "unreadable" }

            assertEquals(VoiceStartupResult.JournalUnavailable, fixture.coordinator.prepareStartup())
            assertEquals(1, fixture.cache.clearAllCalls)
            try {
                fixture.journal.pendingAccounts()
                fail("corrupt marker was silently treated as empty")
            } catch (_: java.io.IOException) { }
            assertEquals(VoiceSessionState.CleanupPending("unknown"), fixture.coordinator.state.value)
            assertFalse(fixture.coordinator.openSession(account))
        } finally { fixture.close() }
    }
}
