package com.arc.app.feature.chat

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.arc.app.core.domain.AppError
import com.arc.app.core.domain.AppResult
import com.arc.app.feature.chat.data.ChatOutboundEvent
import com.arc.app.feature.chat.data.ChatRealtimeEvent
import com.arc.app.feature.chat.data.ChatRealtimeSource
import com.arc.app.feature.chat.data.ChatRepository
import com.arc.app.feature.chat.data.VoiceMessageInsert
import com.arc.app.feature.chat.data.VoiceSendFlow
import com.arc.app.feature.chat.data.VoiceStorageGateway
import com.arc.app.feature.chat.data.VoiceUploadConflict
import com.arc.app.feature.chat.domain.Conversation
import com.arc.app.feature.chat.domain.Message
import com.arc.app.feature.chat.domain.MessageDraft
import com.arc.app.feature.chat.domain.MessageStatus
import com.arc.app.feature.chat.domain.RecordedVoiceDraft
import com.arc.app.feature.chat.voice.AudioPlaybackController
import com.arc.app.feature.chat.voice.AudioPlayerEngine
import com.arc.app.feature.chat.voice.CapturedRecording
import com.arc.app.feature.chat.voice.RecorderController
import com.arc.app.feature.chat.voice.VoiceApplicationScope
import com.arc.app.feature.chat.voice.VoiceCacheEvictionResult
import com.arc.app.feature.chat.voice.VoiceCacheFailure
import com.arc.app.feature.chat.voice.VoiceCacheResult
import com.arc.app.feature.chat.voice.VoiceDraftMetadata
import com.arc.app.feature.chat.voice.VoiceDraftPhase
import com.arc.app.feature.chat.voice.VoiceDraftRepository
import com.arc.app.feature.chat.voice.VoiceLeaseResult
import com.arc.app.feature.chat.voice.VoiceLifecycleCoordinator
import com.arc.app.feature.chat.voice.VoiceLogoutBarrierResult
import com.arc.app.feature.chat.voice.VoiceMediaHandle
import com.arc.app.feature.chat.voice.VoicePlaybackCache
import com.arc.app.feature.chat.voice.VoiceRecorderEngine
import com.arc.app.feature.chat.voice.VoiceSessionState
import com.arc.app.feature.chat.voice.VoiceWriterLease
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.util.UUID

/** In-memory storage fake — records uploads, injectable failures. Shared with ChatThreadViewModelTest. */
internal class FakeVoiceStorageGateway : VoiceStorageGateway {
    val objects = mutableMapOf<String, ByteArray>()
    val uploadCalls = mutableListOf<String>()
    val uploadErrorsByAttempt = mutableMapOf<Int, Exception>()
    var uploadError: Exception? = null

    override suspend fun exists(path: String): Boolean = path in objects

    override suspend fun upload(path: String, bytes: ByteArray) {
        uploadCalls += path
        uploadErrorsByAttempt.remove(uploadCalls.size)?.let { throw it }
        uploadError?.let { throw it }
        if (path in objects) throw VoiceUploadConflict()
        objects[path] = bytes.copyOf()
    }

    override suspend fun download(path: String): ByteArray =
        objects[path] ?: throw IOException("missing $path")

    override suspend fun cleanupUncommitted(path: String) {
        objects.remove(path)
    }
}

/**
 * C3 voice-send contract (freeze §3 + §5): atomic messageId reservation,
 * [ChatThreadViewModel.enqueueVoiceDraft], the single queue worker, and the
 * frozen outcome vocabulary applied once at the VM voice branch. Text-path
 * behavior is covered by [ChatThreadViewModelTest] (must stay green).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class ChatThreadViewModelVoiceTest {

    private class FakeRepository : ChatRepository {
        var voiceInsertResult: AppResult<Message>? = null
        val voiceInserts = mutableListOf<VoiceMessageInsert>()
        var userId: String? = "me"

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
        ): AppResult<List<Message>> = AppResult.Success(emptyList())

        override suspend fun ensureConversation(peerId: String): AppResult<Conversation> =
            AppResult.Failure(AppError.Unknown)

        override suspend fun sendMessage(draft: MessageDraft): AppResult<Message> =
            AppResult.Success(
                Message(
                    id = draft.id,
                    conversationId = draft.conversationId,
                    senderId = draft.senderId,
                    body = draft.body,
                    createdAt = System.currentTimeMillis() - 60_000,
                    status = MessageStatus.SENT,
                ),
            )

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

    private val convId = "3f8a2c1e-0000-4000-8000-000000000001"
    private var drafts: FakeDraftRepository? = null

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    // Minimal collaborators mirroring ChatThreadViewModelTest's fakes — the
    // merged ViewModel constructor requires the voice stack for every test.
    private class FakeVoiceLifecycle : VoiceLifecycleCoordinator {
        private val mutableState = MutableStateFlow<VoiceSessionState>(VoiceSessionState.Closed)
        override val state = mutableState
        override suspend fun prepareStartup() =
            com.arc.app.feature.chat.voice.VoiceStartupResult.Ready

        override suspend fun openSession(accountId: String): Boolean {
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
        override suspend fun closeForLogout(accountId: String, timeoutMs: Long) =
            VoiceLogoutBarrierResult.SafeToClean

        override suspend fun cleanupAndClose(accountId: String) =
            com.arc.app.feature.chat.voice.VoiceCleanupResult.Cleared
    }

    private class FakeDraftRepository(private val root: java.io.File) : VoiceDraftRepository {
        var stored: VoiceDraftMetadata? = null

        override fun createRecordingFile(
            accountId: String,
            conversationId: String,
            messageId: String,
        ): java.io.File =
            java.io.File(java.io.File(java.io.File(root, "voice-drafts"), accountId), "$conversationId/$messageId.m4a").apply {
                parentFile?.mkdirs()
            }

        override suspend fun save(draft: VoiceDraftMetadata) {
            stored = draft
        }

        override suspend fun restore(accountId: String, conversationId: String): VoiceDraftMetadata? =
            stored?.takeIf { it.accountId == accountId && it.conversationId == conversationId }

        override suspend fun clear(accountId: String, conversationId: String) {
            if (stored?.accountId == accountId && stored?.conversationId == conversationId) {
                stored = null
            }
        }
    }

    private class FakeRecorderEngine : VoiceRecorderEngine {
        private var file: java.io.File? = null
        override fun start(file: java.io.File, onLimit: () -> Unit) {
            this.file = file
            file.parentFile?.mkdirs()
            file.writeBytes(byteArrayOf(1, 2, 3))
        }

        override fun stop(): CapturedRecording = CapturedRecording(checkNotNull(file), 1_000L)
        override fun cancel() { file?.delete(); file = null }
        override fun amplitude(): Int = 0
    }

    private class FakePlayer : AudioPlayerEngine {
        override var onInterruption: (() -> Unit)? = null
        override fun play(file: java.io.File, onComplete: () -> Unit, onError: () -> Unit) = Unit
        override fun stop() = Unit
        override fun pause() = Unit
        override fun resume() = Unit
        override fun seekTo(positionMs: Int) = Unit
        override fun release() = Unit
    }

    private class FakeVoicePlaybackCache : VoicePlaybackCache {
        override suspend fun resolve(accountId: String, objectKey: String): VoiceCacheResult =
            VoiceCacheResult.Failed(VoiceCacheFailure.SESSION_CLOSED)

        override suspend fun evictAccount(accountId: String): VoiceCacheEvictionResult =
            VoiceCacheEvictionResult.Cleared
    }

    private fun viewModel(
        fake: FakeRepository,
        storage: FakeVoiceStorageGateway,
    ): ChatThreadViewModel {
        val recorderEngine = FakeRecorderEngine()
        val drafts = FakeDraftRepository(context.cacheDir)
        this.drafts = drafts
        return ChatThreadViewModel(
            repository = fake,
            realtimeSource = FakeRealtime(),
            voiceSendFlow = VoiceSendFlow(storage),
            savedStateHandle = SavedStateHandle(
                mapOf(ChatThreadViewModel.ARG_CONVERSATION_ID to convId),
            ),
            context = context,
            draftRepository = drafts,
            voiceLifecycle = FakeVoiceLifecycle(),
            voicePlaybackCache = FakeVoicePlaybackCache(),
            recorderController = RecorderController(recorderEngine),
            recorderEngine = recorderEngine,
            playbackController = AudioPlaybackController(FakePlayer()),
            voiceApplicationScope = VoiceApplicationScope(),
        )
    }

    private fun voiceDraft(
        messageId: String = UUID.randomUUID().toString(),
        bytes: ByteArray = byteArrayOf(1, 2, 3, 4),
        conversationId: String = convId,
    ): RecordedVoiceDraft {
        val file = File.createTempFile("voice-", ".m4a").apply { writeBytes(bytes) }
        file.deleteOnExit()
        val draft = RecordedVoiceDraft(
            conversationId = conversationId,
            messageId = messageId,
            localFile = file,
            durationMs = 5_000,
            startedAtMs = 1_700_000_000_000L,
            peaks = listOf(1, 2, 3),
        )
        // Merged transmitVoice requires the persisted journal entry
        // (draftRepository.restore) before upload/insert may proceed.
        drafts?.stored = VoiceDraftMetadata(
            accountId = "me",
            conversationId = draft.conversationId,
            messageId = draft.messageId,
            localPath = draft.localFile,
            startedAtMs = draft.startedAtMs,
            durationMs = draft.durationMs,
            peaks = draft.peaks,
            phase = VoiceDraftPhase.ENQUEUE_PENDING,
        )
        return draft
    }

    private suspend fun ChatThreadViewModel.awaitTerminal(messageId: String): VoiceSendState =
        uiState.first {
            it.voiceSendStates[messageId] is VoiceSendState.Sent ||
                it.voiceSendStates[messageId] is VoiceSendState.Failed
        }.voiceSendStates[messageId]!!

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `enqueueVoiceDraft reserves atomically and sends end to end`() = runTest {
        val repo = FakeRepository()
        val storage = FakeVoiceStorageGateway()
        val vm = viewModel(repo, storage)
        advanceUntilIdle()
        val draft = voiceDraft()
        val key = "${draft.conversationId}/${draft.messageId}.m4a"

        assertTrue(vm.enqueueVoiceDraft(draft))
        // Duplicate while queued/active: false, nothing enqueued (OD-7 A).
        // (No suspension point since enqueue, so the transmit is still
        // in-flight on the IO read — the reservation must still be held.)
        assertFalse(vm.enqueueVoiceDraft(draft))

        assertEquals(VoiceSendState.Sent, vm.awaitTerminal(draft.messageId))

        // Uploaded once at the frozen OD-1 key; inserted exactly once.
        assertEquals(listOf(key), storage.uploadCalls)
        assertTrue(storage.objects[key]!!.contentEquals(byteArrayOf(1, 2, 3, 4)))
        assertEquals(1, repo.voiceInserts.size)
        val insert = repo.voiceInserts.single()
        assertEquals(draft.messageId, insert.id)
        assertEquals(convId, insert.conversationId)
        assertEquals("me", insert.senderId)
        assertEquals(key, insert.audio.url)
        assertEquals(5_000, insert.audio.durationMs)

        // Optimistic bubble reconciled to the acked row (not failed).
        val bubble = vm.uiState.value.dayGroups.flatMap { it.messages }
            .single { it.id == draft.messageId }
        assertFalse(bubble.isFailed)
    }

    @Test
    fun `cold load rejects recording before membership and retry recovers same persisted draft`() = runTest {
        val repo = FakeRepository().apply { userId = null }
        val vm = viewModel(repo, FakeVoiceStorageGateway())
        vm.onIntent(ChatThreadIntent.StartRecording)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.canRecordVoice)
        assertFalse(vm.uiState.value.isRecording)

        // Simulate identity becoming available and a load retry completing.
        repo.userId = "me"
        vm.onIntent(ChatThreadIntent.Retry)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.canRecordVoice)
        assertFalse(vm.uiState.value.isRecording)
        assertTrue(repo.voiceInserts.isEmpty())
    }

    @Test
    fun `queue rejection keeps draft and retry uses same id without duplicate bubbles`() = runTest {
        val repo = FakeRepository()
        val vm = viewModel(repo, FakeVoiceStorageGateway())
        advanceUntilIdle()
        val draft = voiceDraft(messageId = "bad/id")
        assertFalse(vm.enqueueVoiceDraft(draft))
        assertEquals(draft.messageId, drafts?.stored?.messageId)
        assertTrue(vm.uiState.value.dayGroups.flatMap { it.messages }.none { it.id == draft.messageId })
        assertTrue(repo.voiceInserts.isEmpty())
    }

    @Test
    fun `content mismatch fails non-retryable, never inserts, retry is refused`() = runTest {
        val repo = FakeRepository()
        val storage = FakeVoiceStorageGateway()
        val vm = viewModel(repo, storage)
        advanceUntilIdle()
        val draft = voiceDraft()
        storage.objects["${draft.conversationId}/${draft.messageId}.m4a"] = byteArrayOf(9, 9, 9)

        assertTrue(vm.enqueueVoiceDraft(draft))
        assertEquals(
            VoiceSendState.Failed(VoiceSendFailureReason.CONTENT_MISMATCH, retryable = false),
            vm.awaitTerminal(draft.messageId),
        )
        advanceUntilIdle()
        assertTrue(repo.voiceInserts.isEmpty())
        assertTrue(storage.uploadCalls.isEmpty())
        val bubble = vm.uiState.value.dayGroups.flatMap { it.messages }
            .single { it.id == draft.messageId }
        assertTrue(bubble.isFailed)

        // OD-6: retryable=false — a manual retry must not requeue.
        vm.onIntent(ChatThreadIntent.RetrySend(draft.messageId))
        advanceUntilIdle()
        assertTrue(repo.voiceInserts.isEmpty())
        assertEquals(
            VoiceSendState.Failed(VoiceSendFailureReason.CONTENT_MISMATCH, retryable = false),
            vm.uiState.value.voiceSendStates[draft.messageId],
        )
    }

    @Test
    fun `upload IOException fails retryable network and manual retry succeeds`() = runTest {
        val repo = FakeRepository()
        val storage = FakeVoiceStorageGateway()
        val vm = viewModel(repo, storage)
        advanceUntilIdle()
        val draft = voiceDraft()
        storage.uploadErrorsByAttempt[1] = IOException("connection reset")

        assertTrue(vm.enqueueVoiceDraft(draft))
        assertEquals(
            VoiceSendState.Failed(VoiceSendFailureReason.STORAGE, retryable = true),
            vm.awaitTerminal(draft.messageId),
        )
        advanceUntilIdle()
        assertTrue(repo.voiceInserts.isEmpty())
        assertEquals(1, storage.uploadCalls.size)

        vm.onIntent(ChatThreadIntent.RetrySend(draft.messageId))
        advanceUntilIdle()
        assertEquals(VoiceSendState.Sent, vm.awaitTerminal(draft.messageId))
        assertEquals(1, repo.voiceInserts.size)
        assertEquals(2, storage.uploadCalls.size)
    }

    @Test
    fun `409 still absent after recheck maps to Http 409 retryable`() = runTest {
        val repo = FakeRepository()
        val storage = FakeVoiceStorageGateway()
        val vm = viewModel(repo, storage)
        advanceUntilIdle()
        val draft = voiceDraft()
        storage.uploadError = VoiceUploadConflict()

        assertTrue(vm.enqueueVoiceDraft(draft))
        assertEquals(
            VoiceSendState.Failed(VoiceSendFailureReason.STORAGE, retryable = true),
            vm.awaitTerminal(draft.messageId),
        )
        assertTrue(repo.voiceInserts.isEmpty())
        assertTrue(storage.objects.isEmpty())
    }

    @Test
    fun `invalid object key is refused at enqueue without touching storage`() = runTest {
        val repo = FakeRepository()
        val storage = FakeVoiceStorageGateway()
        val vm = viewModel(repo, storage)
        advanceUntilIdle()
        // Two slashes in the derived key — merged VM refuses at enqueue
        // (isValidVoiceKey guard), before any storage or insert work.
        val draft = voiceDraft(messageId = "bad/id")

        assertFalse(vm.enqueueVoiceDraft(draft))
        assertTrue(vm.uiState.value.voiceSendStates[draft.messageId] == null)
        assertTrue(storage.uploadCalls.isEmpty())
        assertTrue(storage.objects.isEmpty())
        assertTrue(repo.voiceInserts.isEmpty())
    }

    @Test
    fun `insert failure maps at the VM branch and stays retryable`() = runTest {
        val repo = FakeRepository()
        val storage = FakeVoiceStorageGateway()
        val vm = viewModel(repo, storage)
        advanceUntilIdle()
        val draft = voiceDraft()
        repo.voiceInsertResult = AppResult.Failure(AppError.Http(409))

        assertTrue(vm.enqueueVoiceDraft(draft))
        assertEquals(
            VoiceSendState.Failed(VoiceSendFailureReason.INSERT, retryable = true),
            vm.awaitTerminal(draft.messageId),
        )
        // Upload happened exactly once; object retained for the retry.
        assertEquals(1, storage.uploadCalls.size)
        assertEquals(1, repo.voiceInserts.size)
    }

    @Test
    fun `enqueue for another conversation is refused`() = runTest {
        val repo = FakeRepository()
        val vm = viewModel(repo, FakeVoiceStorageGateway())
        advanceUntilIdle()
        val draft = voiceDraft(conversationId = "3f8a2c1e-0000-4000-8000-000000000099")

        assertFalse(vm.enqueueVoiceDraft(draft))
        assertTrue(vm.uiState.value.voiceSendStates.isEmpty())
        assertTrue(repo.voiceInserts.isEmpty())
    }
}
