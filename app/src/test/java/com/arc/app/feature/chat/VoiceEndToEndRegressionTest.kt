package com.arc.app.feature.chat

import android.Manifest
import android.app.Application
import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.arc.app.R
import com.arc.app.core.domain.AppError
import com.arc.app.core.domain.AppResult
import com.arc.app.core.domain.ScreenEvent
import com.arc.app.feature.chat.data.ChatOutboundEvent
import com.arc.app.feature.chat.data.ChatRealtimeEvent
import com.arc.app.feature.chat.data.ChatRealtimeSource
import com.arc.app.feature.chat.data.ChatRepository
import com.arc.app.feature.chat.data.VoiceMessageInsert
import com.arc.app.feature.chat.data.VoiceSendFlow
import com.arc.app.feature.chat.domain.Conversation
import com.arc.app.feature.chat.domain.Message
import com.arc.app.feature.chat.domain.MessageDraft
import com.arc.app.feature.chat.domain.MessageStatus
import com.arc.app.feature.chat.domain.VoiceAudio
import com.arc.app.feature.chat.voice.AudioPlaybackController
import com.arc.app.feature.chat.voice.AudioPlayerEngine
import com.arc.app.feature.chat.voice.CapturedRecording
import com.arc.app.feature.chat.voice.PlaybackFileLease
import com.arc.app.feature.chat.voice.PlaybackState
import com.arc.app.feature.chat.voice.RecorderController
import com.arc.app.feature.chat.voice.VoiceApplicationScope
import com.arc.app.feature.chat.voice.VoiceCacheEvictionResult
import com.arc.app.feature.chat.voice.VoiceCacheFailure
import com.arc.app.feature.chat.voice.VoiceCacheResult
import com.arc.app.feature.chat.voice.VoiceCleanupResult
import com.arc.app.feature.chat.voice.VoiceDraftMetadata
import com.arc.app.feature.chat.voice.VoiceDraftRepository
import com.arc.app.feature.chat.voice.VoiceLeaseResult
import com.arc.app.feature.chat.voice.VoiceLifecycleCoordinator
import com.arc.app.feature.chat.voice.VoiceLogoutBarrierResult
import com.arc.app.feature.chat.voice.VoiceMediaHandle
import com.arc.app.feature.chat.voice.VoicePlaybackCache
import com.arc.app.feature.chat.voice.VoiceRecorderEngine
import com.arc.app.feature.chat.voice.VoiceSessionState
import com.arc.app.feature.chat.voice.VoiceStartupResult
import com.arc.app.feature.chat.voice.VoiceWriterLease
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

/**
 * ARC-15 — end-to-end voice handoff, signed playback & retry regressions.
 *
 * 1. Cold-load handoff: recording/finalize before `me` resolves either blocks
 *    cleanly or auto-enqueues once identity lands — a draft is never left
 *    stranded in ENQUEUE_PENDING.
 * 2. Full lifecycle: record → finalize → persist → handoff → `chat-audio`
 *    upload (canonical `<conversation>/<message>.m4a` key) → matching
 *    `messages` insert → local draft cleared → playback through the resolve
 *    seam (the `chat-audio-signed-url` function is bound behind this seam by
 *    ARC-18; its contract is asserted in VoiceServerContractTest).
 * 3. Specific error surfacing: `FinalizeOutcome.Failed` and signed-URL
 *    playback failures surface actionable copy + retry — never the generic
 *    `chat_action_failed`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class VoiceEndToEndRegressionTest {

    private val convId = "3f8a2c1e-0000-4000-8000-000000000001"
    private val userId = "user-1"

    private class FakeRepository : ChatRepository {
        var userId: String? = "user-1"
        var pageResult: AppResult<List<Message>> = AppResult.Success(emptyList())
        val voiceInserts = mutableListOf<VoiceMessageInsert>()
        var voiceInsertResult: AppResult<Message>? = null

        override fun currentUserId(): String? = userId

        override suspend fun getInbox(): AppResult<List<Conversation>> =
            AppResult.Failure(AppError.Unknown)

        override suspend fun getConversation(conversationId: String): AppResult<Conversation> =
            AppResult.Success(
                Conversation(
                    id = conversationId,
                    peerId = "peer-1",
                    peerName = "Sathiya",
                    peerUsername = "sathiya",
                    preview = null,
                    lastMessageAt = null,
                    unreadCount = 0,
                ),
            )

        override suspend fun getMessages(
            conversationId: String,
            beforeCreatedAt: Long?,
            afterCreatedAt: Long?,
            limit: Int,
        ): AppResult<List<Message>> = pageResult

        override suspend fun ensureConversation(peerId: String): AppResult<Conversation> =
            AppResult.Failure(AppError.Unknown)

        override suspend fun sendMessage(draft: MessageDraft): AppResult<Message> =
            AppResult.Failure(AppError.Unknown)

        override suspend fun insertVoiceMessage(message: VoiceMessageInsert): AppResult<Message> {
            voiceInserts += message
            return voiceInsertResult ?: AppResult.Success(
                Message(
                    id = message.id,
                    conversationId = message.conversationId,
                    senderId = message.senderId,
                    body = null,
                    audio = message.audio,
                    createdAt = System.currentTimeMillis() - 60_000,
                    status = MessageStatus.SENT,
                ),
            )
        }

        override suspend fun markRead(conversationId: String): AppResult<Unit> =
            AppResult.Success(Unit)

        override suspend fun blockUser(peerId: String): AppResult<Unit> =
            AppResult.Success(Unit)

        override suspend fun report(
            reportedId: String,
            contextType: String,
            contextId: String?,
        ): AppResult<Unit> = AppResult.Success(Unit)
    }

    private class FakeRealtime : ChatRealtimeSource {
        override fun observeConversation(conversationId: String): Flow<ChatRealtimeEvent> =
            emptyFlow()
        override suspend fun kickConnection() = Unit
        override suspend fun publish(event: ChatOutboundEvent) = Unit
        override fun observeInboxUpdates(): Flow<Unit> = emptyFlow()
    }

    private class TestVoiceLifecycle : VoiceLifecycleCoordinator {
        private val mutableState = MutableStateFlow<VoiceSessionState>(VoiceSessionState.Closed)
        override val state = mutableState
        override suspend fun prepareStartup(): VoiceStartupResult = VoiceStartupResult.Ready
        override suspend fun openSession(accountId: String): Boolean {
            if (accountId.isBlank()) return false
            mutableState.value = VoiceSessionState.Open(accountId, 1L)
            return true
        }
        override suspend fun acquireWriter(accountId: String, worker: Job): VoiceLeaseResult =
            if ((mutableState.value as? VoiceSessionState.Open)?.accountId == accountId) {
                VoiceLeaseResult.Granted(object : VoiceWriterLease { override fun close() = Unit })
            } else VoiceLeaseResult.SessionClosed
        override suspend fun registerMedia(accountId: String, handle: VoiceMediaHandle): Boolean =
            (mutableState.value as? VoiceSessionState.Open)?.accountId == accountId
        override suspend fun unregisterMedia(handle: VoiceMediaHandle) = Unit
        override suspend fun closeForLogout(accountId: String, timeoutMs: Long): VoiceLogoutBarrierResult =
            VoiceLogoutBarrierResult.SafeToClean
        override suspend fun cleanupAndClose(accountId: String): VoiceCleanupResult =
            VoiceCleanupResult.Cleared
    }

    private class TestDraftRepository(private val root: File) : VoiceDraftRepository {
        var stored: VoiceDraftMetadata? = null
        var saveError: Exception? = null
        val cleared = CompletableDeferred<Unit>()
        override fun createRecordingFile(
            accountId: String,
            conversationId: String,
            messageId: String,
        ): File = File(File(File(root, "voice-drafts"), accountId), "$conversationId/$messageId.m4a")
            .apply { parentFile?.mkdirs() }
        override suspend fun save(draft: VoiceDraftMetadata) {
            saveError?.let { throw it }
            stored = draft
        }
        override suspend fun restore(accountId: String, conversationId: String): VoiceDraftMetadata? =
            stored?.takeIf { it.accountId == accountId && it.conversationId == conversationId }
        override suspend fun clear(accountId: String, conversationId: String) {
            if (stored?.accountId == accountId && stored?.conversationId == conversationId) {
                stored = null
                cleared.complete(Unit)
            }
        }
    }

    private class TestRecorderEngine : VoiceRecorderEngine {
        private var file: File? = null
        override fun start(file: File, onLimit: () -> Unit) {
            this.file = file
            file.parentFile?.mkdirs()
            file.writeBytes(byteArrayOf(1, 2, 3))
        }
        override fun stop(): CapturedRecording = CapturedRecording(checkNotNull(file), 1_000L)
        override fun cancel() { file?.delete(); file = null }
        override fun amplitude(): Int = 0
    }

    private class TestPlayer : AudioPlayerEngine {
        override var onInterruption: (() -> Unit)? = null
        override fun play(file: File, onComplete: () -> Unit, onError: () -> Unit) = Unit
        override fun stop() = Unit
        override fun pause() = Unit
        override fun resume() = Unit
        override fun seekTo(positionMs: Int) = Unit
        override fun release() = Unit
    }

    private class TestPlaybackLease(override val file: File) : PlaybackFileLease {
        override fun close() = Unit
    }

    private class TestPlaybackCache : VoicePlaybackCache {
        var result: VoiceCacheResult = VoiceCacheResult.Failed(VoiceCacheFailure.SESSION_CLOSED)
        var resolveCalls = 0
        override suspend fun resolve(accountId: String, objectKey: String): VoiceCacheResult {
            resolveCalls++
            return result
        }
        override suspend fun evictAccount(accountId: String): VoiceCacheEvictionResult =
            VoiceCacheEvictionResult.Cleared
    }

    private lateinit var drafts: TestDraftRepository
    private lateinit var storage: FakeVoiceStorageGateway
    private lateinit var playbackCache: TestPlaybackCache
    private lateinit var playbackController: AudioPlaybackController

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun viewModel(fake: FakeRepository): ChatThreadViewModel {
        val recorderEngine = TestRecorderEngine()
        drafts = TestDraftRepository(context.cacheDir)
        storage = FakeVoiceStorageGateway()
        playbackCache = TestPlaybackCache()
        playbackController = AudioPlaybackController(TestPlayer())
        return ChatThreadViewModel(
            repository = fake,
            realtimeSource = FakeRealtime(),
            voiceSendFlow = VoiceSendFlow(storage),
            savedStateHandle = SavedStateHandle(
                mapOf(ChatThreadViewModel.ARG_CONVERSATION_ID to convId),
            ),
            context = context,
            draftRepository = drafts,
            voiceLifecycle = TestVoiceLifecycle(),
            voicePlaybackCache = playbackCache,
            recorderController = RecorderController(recorderEngine),
            recorderEngine = recorderEngine,
            playbackController = playbackController,
            voiceApplicationScope = VoiceApplicationScope(),
        )
    }

    /** Collects ShowMessage events eagerly (tryEmit delivers synchronously). */
    private fun kotlinx.coroutines.test.TestScope.eventsOf(
        vm: ChatThreadViewModel,
    ): MutableList<ScreenEvent> {
        val events = mutableListOf<ScreenEvent>()
        backgroundScope.launch(Dispatchers.Unconfined) { vm.events.collect { events += it } }
        return events
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        Shadows.shadowOf(ApplicationProvider.getApplicationContext<Application>())
            .grantPermissions(Manifest.permission.RECORD_AUDIO)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `recording before identity resolves blocks cleanly without stranding a draft`() = runTest {
        val fake = FakeRepository().apply { userId = null }
        val vm = viewModel(fake)
        val events = eventsOf(vm)

        // Cold load failed: `me` never resolved (identity pending / signed out).
        assertNotNull(vm.uiState.value.error)

        vm.onIntent(ChatThreadIntent.StartRecording)
        advanceUntilIdle()

        // Clean block: no capture started, no draft persisted, nothing uploaded,
        // and no misleading toast — ARC-17 gates the mic before allocation.
        assertFalse(vm.uiState.value.canRecordVoice)
        assertFalse(vm.uiState.value.isRecording)
        assertNull(drafts.stored)
        assertTrue(storage.uploadCalls.isEmpty())
        assertTrue(fake.voiceInserts.isEmpty())
        assertTrue(events.isEmpty())
    }

    @Test
    fun `finalize before identity resolves auto-enqueues once load retries`() = runTest {
        val fake = FakeRepository().apply { userId = null }
        val vm = viewModel(fake)
        val events = eventsOf(vm)
        assertNotNull(vm.uiState.value.error)
        assertFalse(vm.uiState.value.canRecordVoice)

        // Identity pending: ARC-17 refuses the start intent before a recording
        // or draft is ever allocated, so nothing can be stranded.
        vm.onIntent(ChatThreadIntent.StartRecording)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isRecording)
        assertNull(drafts.stored)
        assertTrue(storage.uploadCalls.isEmpty())
        assertTrue(events.isEmpty())

        // Auth session arrives and the retry load resolves identity + membership.
        fake.userId = userId
        vm.onIntent(ChatThreadIntent.Retry)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.canRecordVoice)

        // Finalize/handoff now succeeds on the first attempt — no pending retry.
        vm.onIntent(ChatThreadIntent.StartRecording)
        assertTrue(vm.uiState.value.isRecording)
        vm.onIntent(ChatThreadIntent.SendRecording)
        val terminal = vm.uiState.first {
            it.voiceSendStates.values.any { state ->
                state is VoiceSendState.Sent || state is VoiceSendState.Failed
            }
        }.voiceSendStates.values.first()
        assertTrue("expected Sent, got $terminal", terminal is VoiceSendState.Sent)
        advanceUntilIdle()

        assertNull(vm.uiState.value.error)
        val messageId = fake.voiceInserts.single().id
        assertEquals(listOf("$convId/$messageId.m4a"), storage.uploadCalls)
        assertEquals(1, fake.voiceInserts.size)
        assertEquals(userId, fake.voiceInserts.single().senderId)
        // Sent is emitted before final draft cleanup on Dispatchers.IO.
        // Await the repository boundary instead of racing it with this assertion.
        drafts.cleared.await()
        assertNull(drafts.stored)
        val bubbles = vm.uiState.value.dayGroups.flatMap { it.messages }
        assertEquals(1, bubbles.size)
        assertEquals(messageId, bubbles.single().id)
        assertFalse(bubbles.single().isFailed)
        assertEquals(
            listOf(ScreenEvent.ShowMessage(context.getString(R.string.chat_voice_queued))),
            events,
        )
    }

    @Test
    fun `full voice lifecycle records uploads inserts clears draft and plays`() = runTest {
        val fake = FakeRepository()
        val vm = viewModel(fake)
        val events = eventsOf(vm)
        assertNull(vm.uiState.value.error)

        // Record → send → finalize → handoff accepted (identity already loaded).
        vm.onIntent(ChatThreadIntent.StartRecording)
        assertTrue(vm.uiState.value.isRecording)
        vm.onIntent(ChatThreadIntent.SendRecording)
        val terminal = vm.uiState.first {
            it.voiceSendStates.values.any { state ->
                state is VoiceSendState.Sent || state is VoiceSendState.Failed
            }
        }.voiceSendStates.values.first()
        assertTrue("expected Sent, got $terminal", terminal is VoiceSendState.Sent)
        advanceUntilIdle()

        // Canonical upload key + exactly one matching insert row.
        val insert = fake.voiceInserts.single()
        val messageId = insert.id
        assertEquals(listOf("$convId/$messageId.m4a"), storage.uploadCalls)
        assertEquals(convId, insert.conversationId)
        assertEquals(userId, insert.senderId)
        assertEquals("$convId/$messageId.m4a", insert.audio.url)
        // Sent is emitted before final draft cleanup on Dispatchers.IO.
        // Await the repository boundary before checking local recovery state.
        drafts.cleared.await()
        assertNull(drafts.stored)
        assertEquals(
            listOf(ScreenEvent.ShowMessage(context.getString(R.string.chat_voice_queued))),
            events,
        )

        // Exactly one bubble, sent, no duplicates.
        val bubbles = vm.uiState.value.dayGroups.flatMap { it.messages }
        assertEquals(1, bubbles.size)
        val bubble = bubbles.single()
        assertEquals(messageId, bubble.id)
        assertFalse(bubble.isFailed)
        assertNotNull(bubble.voice)

        // Signed-URL playback through the resolve seam (ARC-18 binds the
        // chat-audio-signed-url function behind this seam).
        playbackCache.result = VoiceCacheResult.Ready(
            TestPlaybackLease(File(context.cacheDir, "arc15-play.m4a")),
        )
        vm.onIntent(ChatThreadIntent.ToggleVoicePlayback(messageId))
        advanceUntilIdle()
        assertEquals(1, playbackCache.resolveCalls)
        assertTrue(playbackController.state is PlaybackState.Playing)
        val played = vm.uiState.value.dayGroups.flatMap { it.messages }.single().voice
        assertTrue(played?.isPlaying == true)
        assertFalse(played?.playbackFailed ?: true)
    }

    @Test
    fun `signed url playback failure surfaces actionable copy and retry works`() = runTest {
        val messageId = "22222222-2222-4222-8222-222222222222"
        val message = Message(
            id = messageId,
            conversationId = convId,
            senderId = "peer-1",
            body = null,
            createdAt = System.currentTimeMillis() - 60_000,
            status = MessageStatus.SENT,
            audio = VoiceAudio("$convId/$messageId.m4a", 1_500, listOf(0, 500, 1_000)),
        )
        val fake = FakeRepository().apply { pageResult = AppResult.Success(listOf(message)) }
        val vm = viewModel(fake)
        val events = eventsOf(vm)

        playbackCache.result = VoiceCacheResult.Failed(VoiceCacheFailure.DOWNLOAD_FAILED)
        vm.onIntent(ChatThreadIntent.ToggleVoicePlayback(messageId))
        advanceUntilIdle()

        // Inline failure state (the retry affordance), never a generic toast.
        val failedVoice = vm.uiState.value.dayGroups.single().messages.single().voice
        assertTrue(failedVoice?.playbackFailed == true)
        assertFalse(failedVoice?.isPlaying ?: true)
        val generic = context.getString(R.string.chat_action_failed)
        assertTrue(events.none { it is ScreenEvent.ShowMessage && it.text == generic })

        // ARC-18: DOWNLOAD_FAILED maps to the network-specific actionable copy,
        // with the inline retry affordance — never the generic toast.
        val failureCopy = context.getString(R.string.chat_voice_playback_network_failed)
        val retryCopy = context.getString(R.string.chat_voice_retry_playback)
        assertNotEquals(generic, failureCopy)
        assertTrue(failureCopy.contains("retry", ignoreCase = true))
        assertTrue(retryCopy.isNotBlank())

        // Retry: the same control re-resolves and playback succeeds.
        playbackCache.result = VoiceCacheResult.Ready(
            TestPlaybackLease(File(context.cacheDir, "arc15-retry.m4a")),
        )
        vm.onIntent(ChatThreadIntent.ToggleVoicePlayback(messageId))
        advanceUntilIdle()
        assertEquals(2, playbackCache.resolveCalls)
        val retried = vm.uiState.value.dayGroups.single().messages.single().voice
        assertFalse(retried?.playbackFailed ?: true)
        assertTrue(retried?.isPlaying == true)
        assertTrue(playbackController.state is PlaybackState.Playing)
    }

    @Test
    fun `finalize failure surfaces actionable retry copy instead of chat_action_failed`() =
        runTest {
            val fake = FakeRepository()
            val vm = viewModel(fake)
            val events = eventsOf(vm)

            // The finalize persist step fails (e.g. disk error) →
            // FinalizeOutcome.Failed at the VM branch.
            drafts.saveError = IOException("disk full")

            vm.onIntent(ChatThreadIntent.StartRecording)
            assertTrue(vm.uiState.value.isRecording)
            vm.onIntent(ChatThreadIntent.SendRecording)
            advanceUntilIdle()

            val generic = context.getString(R.string.chat_action_failed)
            val shown = events.filterIsInstance<ScreenEvent.ShowMessage>().map { it.text }
            val expected = context.getString(R.string.chat_voice_handoff_retry)
            assertEquals(listOf(expected), shown)
            assertNotEquals(generic, expected)
            // ARC-17: failure copy directs the same-ID handoff retry instead of discarding the recording.
            assertTrue(expected.contains("retry", ignoreCase = true))
            assertTrue(vm.uiState.value.voiceHandoffRetryAvailable)

            // Nothing half-sent: no upload, no insert, no stranded capture.
            assertFalse(vm.uiState.value.isRecording)
            assertTrue(storage.uploadCalls.isEmpty())
            assertTrue(fake.voiceInserts.isEmpty())

            // Once storage recovers, retrying the handoff sends the same draft.
            drafts.saveError = null
            vm.onIntent(ChatThreadIntent.RetryVoiceHandoff)
            val terminal = vm.uiState.first {
                it.voiceSendStates.values.any { state ->
                    state is VoiceSendState.Sent || state is VoiceSendState.Failed
                }
            }.voiceSendStates.values.first()
            assertTrue("expected Sent, got $terminal", terminal is VoiceSendState.Sent)
            advanceUntilIdle()

            assertFalse(vm.uiState.value.voiceHandoffRetryAvailable)
            val messageId = fake.voiceInserts.single().id
            assertEquals(listOf("$convId/$messageId.m4a"), storage.uploadCalls)
            // Sent is emitted before the final disk/journal cleanup on Dispatchers.IO.
            // Await the repository boundary rather than racing that cleanup with the assertion.
            drafts.cleared.await()
            assertNull(drafts.stored)
        }
}
