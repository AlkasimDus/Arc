package com.arc.app.feature.chat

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
import com.arc.app.feature.chat.data.ChatSyncState
import com.arc.app.feature.chat.data.VoiceMessageInsert
import com.arc.app.feature.chat.data.VoiceSendFlow
import com.arc.app.feature.chat.data.VoiceStorageGateway
import com.arc.app.feature.chat.domain.Conversation
import com.arc.app.feature.chat.domain.RecordedVoiceDraft
import com.arc.app.feature.chat.domain.VoiceAudio
import com.arc.app.feature.chat.voice.AudioPlaybackController
import com.arc.app.feature.chat.voice.AudioPlayerEngine
import com.arc.app.feature.chat.voice.CapturedRecording
import com.arc.app.feature.chat.voice.PlaybackFileLease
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import com.arc.app.feature.chat.domain.Message
import com.arc.app.feature.chat.domain.MessageDraft
import com.arc.app.feature.chat.domain.MessageStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SCR-17 ViewModel contract (docs/04 §E, FR-CH-01/02/06): history load +
 * mark-read on open, optimistic send → ack/fail, idempotent retry (same
 * client uuid), older-page pagination, block/report confirm flows.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class ChatThreadViewModelTest {

    private class FakeRepository : ChatRepository {
        var conversationResult: AppResult<Conversation> = AppResult.Success(
            Conversation(
                id = "c1",
                peerId = "peer-1",
                peerName = "Sathiya",
                peerUsername = "sathiya",
                preview = null,
                lastMessageAt = null,
                unreadCount = 0,
            ),
        )
        var pageResult: AppResult<List<Message>> = AppResult.Success(emptyList())
        var olderResult: AppResult<List<Message>> = AppResult.Success(emptyList())
        var backfillResult: AppResult<List<Message>> = AppResult.Success(emptyList())

        /** Step 8: per-call backfill pages (drains first; falls back to backfillResult). */
        val backfillQueue = ArrayDeque<AppResult<List<Message>>>()
        var sendResult: AppResult<Message> = AppResult.Failure(AppError.Network)
        var voiceInsertResult: (VoiceMessageInsert) -> AppResult<Message> = {
            AppResult.Failure(AppError.Unknown)
        }
        val insertedVoiceMessages = mutableListOf<VoiceMessageInsert>()
        var voiceInsertStarted: CompletableDeferred<Unit>? = null
        var voiceInsertGate: CompletableDeferred<Unit>? = null

        /** Real backend keeps the client uuid — echo the draft as the acked row. */
        var echoOnSend = false
        var markReadResult: AppResult<Unit> = AppResult.Success(Unit)
        var blockResult: AppResult<Unit> = AppResult.Success(Unit)
        var reportResult: AppResult<Unit> = AppResult.Success(Unit)
        var userId: String? = "me"
        val calls = mutableListOf<String>()
        val sentDrafts = mutableListOf<MessageDraft>()

        /** Step 7: first send blocks on [sendRelease] — exposes queue ordering. */
        var sendEntered = 0
        var sendRelease: CompletableDeferred<Unit>? = null
        var secondSendStarted: CompletableDeferred<Unit>? = null

        override fun currentUserId(): String? = userId

        override suspend fun getInbox(): AppResult<List<Conversation>> =
            AppResult.Failure(AppError.Unknown)

        override suspend fun getConversation(conversationId: String): AppResult<Conversation> {
            calls += "conversation:$conversationId"
            return conversationResult
        }

        override suspend fun getMessages(
            conversationId: String,
            beforeCreatedAt: Long?,
            afterCreatedAt: Long?,
            limit: Int,
        ): AppResult<List<Message>> {
            return when {
                afterCreatedAt != null -> {
                    calls += "backfill:$afterCreatedAt"
                    if (backfillQueue.isNotEmpty()) backfillQueue.removeFirst()
                    else backfillResult
                }
                beforeCreatedAt == null -> {
                    calls += "page"
                    pageResult
                }
                else -> {
                    calls += "older:$beforeCreatedAt"
                    olderResult
                }
            }
        }

        override suspend fun ensureConversation(peerId: String): AppResult<Conversation> =
            AppResult.Failure(AppError.Unknown)

        override suspend fun sendMessage(draft: MessageDraft): AppResult<Message> {
            calls += "send:${draft.id}"
            sentDrafts += draft
            val entered = ++sendEntered
            if (entered == 2) secondSendStarted?.complete(Unit)
            if (entered == 1) sendRelease?.await()
            return if (echoOnSend) {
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
            } else {
                sendResult
            }
        }

        override suspend fun insertVoiceMessage(message: VoiceMessageInsert): AppResult<Message> {
            calls += "insertVoice:${message.id}"
            insertedVoiceMessages += message
            val gate = voiceInsertGate
            if (gate != null) {
                voiceInsertGate = null
                voiceInsertStarted?.complete(Unit)
                gate.await()
            }
            return voiceInsertResult(message)
        }

        override suspend fun markRead(conversationId: String): AppResult<Unit> {
            calls += "markRead:$conversationId"
            return markReadResult
        }

        override suspend fun blockUser(peerId: String): AppResult<Unit> {
            calls += "block:$peerId"
            return blockResult
        }

        override suspend fun report(
            reportedId: String,
            contextType: String,
            contextId: String?,
        ): AppResult<Unit> {
            calls += "report:$reportedId:$contextType:$contextId"
            return reportResult
        }
    }

    /** Phase 5 Step 2 fake: records subscription lifecycle, pushes events. */
    private class FakeRealtime : ChatRealtimeSource {
        var observeCount = 0
        var lastConversation: String? = null
        var cleanedUp = false
        var kickCount = 0
        val published = mutableListOf<ChatOutboundEvent>()
        private val _events = MutableSharedFlow<ChatRealtimeEvent>(extraBufferCapacity = 16)

        suspend fun push(event: ChatRealtimeEvent) {
            _events.emit(event)
        }

        override fun observeConversation(conversationId: String): Flow<ChatRealtimeEvent> {
            observeCount += 1
            lastConversation = conversationId
            return flow {
                try {
                    _events.collect { emit(it) }
                } finally {
                    cleanedUp = true
                }
            }
        }

        override suspend fun kickConnection() {
            kickCount += 1
        }

        override suspend fun publish(event: ChatOutboundEvent) {
            published += event
        }

        override fun observeInboxUpdates(): Flow<Unit> = emptyFlow()
    }

    private class FakeVoiceLifecycle : VoiceLifecycleCoordinator {
        private val mutableState = MutableStateFlow<VoiceSessionState>(VoiceSessionState.Closed)
        override val state = mutableState
        override suspend fun prepareStartup() = com.arc.app.feature.chat.voice.VoiceStartupResult.Ready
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
        override suspend fun closeForLogout(accountId: String, timeoutMs: Long) = VoiceLogoutBarrierResult.SafeToClean
        override suspend fun cleanupAndClose(accountId: String) = com.arc.app.feature.chat.voice.VoiceCleanupResult.Cleared
    }

    private class FakeDraftRepository(private val root: File) : VoiceDraftRepository {
        var stored: VoiceDraftMetadata? = null
        val cleared = CompletableDeferred<Unit>()

        override fun createRecordingFile(accountId: String, conversationId: String, messageId: String): File =
            File(File(File(root, "voice-drafts"), accountId), "$conversationId/$messageId.m4a").apply {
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
                cleared.complete(Unit)
            }
        }
    }

    private class FakeVoiceStorage : VoiceStorageGateway {
        val objects = LinkedHashMap<String, ByteArray>()
        var existingBytesForAnyPath: ByteArray? = null
        var uploads = 0
        var downloads = 0
        var downloadStarted: CompletableDeferred<Unit>? = null
        var downloadGate: CompletableDeferred<Unit>? = null

        override suspend fun exists(path: String): Boolean =
            objects.containsKey(path) || existingBytesForAnyPath != null

        override suspend fun upload(path: String, bytes: ByteArray) {
            uploads++
            objects[path] = bytes.copyOf()
        }

        override suspend fun download(path: String): ByteArray {
            downloads++
            downloadStarted?.complete(Unit)
            downloadGate?.await()
            return objects[path]?.copyOf() ?: checkNotNull(existingBytesForAnyPath).copyOf()
        }

        override suspend fun cleanupUncommitted(path: String) {
            objects.remove(path)
        }
    }

    private class FakeRecorderEngine : VoiceRecorderEngine {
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

    private class FakePlayer : AudioPlayerEngine {
        override var onInterruption: (() -> Unit)? = null
        override fun play(file: File, onComplete: () -> Unit, onError: () -> Unit) = Unit
        override fun stop() = Unit
        override fun pause() = Unit
        override fun resume() = Unit
        override fun seekTo(positionMs: Int) = Unit
        override fun release() = Unit
    }

    private class FakePlaybackLease(override val file: File) : PlaybackFileLease {
        var closed = false
        override fun close() { closed = true }
    }

    private class FakeVoicePlaybackCache : VoicePlaybackCache {
        var result: VoiceCacheResult = VoiceCacheResult.Failed(VoiceCacheFailure.SESSION_CLOSED)
        var resolveCalls = 0

        override suspend fun resolve(accountId: String, objectKey: String): VoiceCacheResult {
            resolveCalls++
            return result
        }
        override suspend fun evictAccount(accountId: String) = VoiceCacheEvictionResult.Cleared
    }

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun viewModel(
        fake: FakeRepository,
        realtime: ChatRealtimeSource = FakeRealtime(),
        conversationId: String = "c1",
        draftRepository: FakeDraftRepository = FakeDraftRepository(context.cacheDir),
        voiceStorage: FakeVoiceStorage = FakeVoiceStorage(),
        voicePlaybackCache: FakeVoicePlaybackCache = FakeVoicePlaybackCache(),
    ): ChatThreadViewModel {
        val recorderEngine = FakeRecorderEngine()
        return ChatThreadViewModel(
            repository = fake,
            realtimeSource = realtime,
            voiceSendFlow = VoiceSendFlow(voiceStorage),
            savedStateHandle = SavedStateHandle(
                mapOf(ChatThreadViewModel.ARG_CONVERSATION_ID to conversationId),
            ),
            context = context,
            draftRepository = draftRepository,
            voiceLifecycle = FakeVoiceLifecycle(),
            voicePlaybackCache = voicePlaybackCache,
            recorderController = RecorderController(recorderEngine),
            recorderEngine = recorderEngine,
            playbackController = AudioPlaybackController(FakePlayer()),
            voiceApplicationScope = VoiceApplicationScope(),
        )
    }

    private fun serverMessage(
        id: String = "m1",
        sender: String = "peer",
        body: String = "hello there",
        createdAt: Long = System.currentTimeMillis() - 60_000,
    ) = Message(
        id = id,
        conversationId = "c1",
        senderId = sender,
        body = body,
        createdAt = createdAt,
        status = MessageStatus.SENT,
    )

    private fun persistedVoiceDraft(
        repository: FakeDraftRepository,
        conversationId: String,
        messageId: String = "22222222-2222-4222-8222-222222222222",
    ): RecordedVoiceDraft {
        val accountId = "me"
        val localFile = repository.createRecordingFile(accountId, conversationId, messageId)
            .apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val peaks = listOf(0, 500, 1_000)
        val startedAtMs = 10_000L
        val durationMs = 1_500
        repository.stored = VoiceDraftMetadata(
            accountId = accountId,
            conversationId = conversationId,
            messageId = messageId,
            localPath = localFile,
            startedAtMs = startedAtMs,
            durationMs = durationMs,
            peaks = peaks,
            phase = VoiceDraftPhase.ENQUEUE_PENDING,
        )
        return RecordedVoiceDraft(
            conversationId = conversationId,
            messageId = messageId,
            localFile = localFile,
            durationMs = durationMs,
            startedAtMs = startedAtMs,
            peaks = peaks,
        )
    }

    private suspend fun awaitVoiceState(
        vm: ChatThreadViewModel,
        messageId: String,
        predicate: (VoiceSendState?) -> Boolean,
    ): VoiceSendState = checkNotNull(
        vm.uiState.first { predicate(it.voiceSendStates[messageId]) }
            .voiceSendStates[messageId],
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `missing session blocks thread data requests`() = runTest {
        val fake = FakeRepository().apply { userId = null }

        val state = viewModel(fake).uiState.value

        assertEquals(AppError.Unknown, state.error)
        assertFalse(state.isLoading)
        assertTrue(fake.calls.isEmpty())
    }

    @Test
    fun `open loads header history and marks the conversation read`() = runTest {
        val fake = FakeRepository().apply {
            pageResult = AppResult.Success(listOf(serverMessage()))
        }
        val state = viewModel(fake).uiState.value

        assertFalse(state.isLoading)
        assertNull(state.error)
        assertEquals("Sathiya", state.peerName)
        assertEquals("peer-1", state.peerId)
        assertEquals(1, state.dayGroups.size)
        assertEquals("hello there", state.dayGroups[0].messages[0].body)
        assertTrue(fake.calls.contains("markRead:c1"))
    }

    @Test
    fun `voice rows map persisted duration and peaks into the playback bubble`() = runTest {
        val voiceMessage = serverMessage().copy(
            body = null,
            audio = VoiceAudio(
                url = "33333333-3333-4333-8333-333333333333/44444444-4444-4444-8444-444444444444.m4a",
                durationMs = 1_500,
                peaks = listOf(0, 500, 1_000),
            ),
        )
        val state = viewModel(FakeRepository().apply {
            pageResult = AppResult.Success(listOf(voiceMessage))
        }).uiState.value
        val bubble = state.dayGroups.single().messages.single()
        assertEquals("0:02", bubble.voice?.durationLabel)
        assertEquals(listOf(0f, 0.5f, 1f), bubble.voice?.peaks)
        assertFalse(bubble.voice?.isPlaying ?: true)
    }

    @Test
    fun `realtime voice insert is deduped and rendered as a playback bubble`() = runTest {
        val conversationId = "11111111-1111-4111-8111-111111111111"
        val key = "$conversationId/22222222-2222-4222-8222-222222222222.m4a"
        val voiceMessage = Message(
            id = "22222222-2222-4222-8222-222222222222",
            conversationId = conversationId,
            senderId = "peer-1",
            body = null,
            createdAt = 100_000L,
            status = MessageStatus.SENT,
            audio = VoiceAudio(key, 1_500, listOf(0, 500, 1_000)),
        )
        val realtime = FakeRealtime()
        val vm = viewModel(FakeRepository(), realtime, conversationId = conversationId)

        realtime.push(ChatRealtimeEvent.MessageUpsert(voiceMessage))
        realtime.push(ChatRealtimeEvent.MessageUpsert(voiceMessage))

        val rendered = vm.uiState.value.dayGroups.flatMap { it.messages }
        assertEquals(1, rendered.count { it.id == voiceMessage.id })
        assertEquals("0:02", rendered.single().voice?.durationLabel)
        assertEquals(listOf(0f, 0.5f, 1f), rendered.single().voice?.peaks)
    }

    @Test
    fun `playback download failure stays inline and the same control retries playback`() = runTest {
        val conversationId = "11111111-1111-4111-8111-111111111111"
        val messageId = "22222222-2222-4222-8222-222222222222"
        val message = serverMessage(id = messageId).copy(
            conversationId = conversationId,
            body = null,
            audio = VoiceAudio(
                url = "$conversationId/$messageId.m4a",
                durationMs = 1_500,
                peaks = listOf(0, 500, 1_000),
            ),
        )
        val fake = FakeRepository().apply { pageResult = AppResult.Success(listOf(message)) }
        val cache = FakeVoicePlaybackCache().apply {
            result = VoiceCacheResult.Failed(VoiceCacheFailure.DOWNLOAD_FAILED)
        }
        val vm = viewModel(fake, conversationId = conversationId, voicePlaybackCache = cache)

        vm.onIntent(ChatThreadIntent.ToggleVoicePlayback(message.id))

        val failedVoice = vm.uiState.value.dayGroups.single().messages.single().voice
        assertTrue(failedVoice?.playbackFailed == true)
        assertFalse(failedVoice?.isPlaying ?: true)
        assertEquals(1, cache.resolveCalls)

        val localPlaybackFile = File(context.cacheDir, "playback-retry.m4a")
        cache.result = VoiceCacheResult.Ready(FakePlaybackLease(localPlaybackFile))
        vm.onIntent(ChatThreadIntent.ToggleVoicePlayback(message.id))

        val retriedVoice = vm.uiState.value.dayGroups.single().messages.single().voice
        assertFalse(retriedVoice?.playbackFailed ?: true)
        assertTrue(retriedVoice?.isPlaying == true)
        assertEquals(2, cache.resolveCalls)
    }

    @Test
    fun `restored voice draft uploads inserts one row and clears local recovery data`() = runTest {
        val conversationId = "11111111-1111-4111-8111-111111111111"
        val drafts = FakeDraftRepository(context.cacheDir)
        val storage = FakeVoiceStorage()
        val fake = FakeRepository()
        val draft = persistedVoiceDraft(drafts, conversationId)
        fake.voiceInsertResult = { insert ->
            AppResult.Success(
                Message(
                    id = insert.id,
                    conversationId = insert.conversationId,
                    senderId = insert.senderId,
                    body = null,
                    createdAt = 100_000L,
                    status = MessageStatus.SENT,
                    audio = insert.audio,
                ),
            )
        }

        val vm = viewModel(
            fake,
            conversationId = conversationId,
            draftRepository = drafts,
            voiceStorage = storage,
        )
        assertEquals(
            VoiceSendState.Sent,
            awaitVoiceState(vm, draft.messageId) { it == VoiceSendState.Sent },
        )
        drafts.cleared.await()

        val key = "$conversationId/${draft.messageId}.m4a"
        assertEquals(1, storage.uploads)
        assertTrue(storage.objects.containsKey(key))
        assertEquals(1, fake.insertedVoiceMessages.size)
        assertEquals(key, fake.insertedVoiceMessages.single().audio.url)
        assertEquals(VoiceSendState.Sent, vm.uiState.value.voiceSendStates[draft.messageId])
        val bubble = vm.uiState.value.dayGroups.flatMap { it.messages }.single { it.id == draft.messageId }
        assertEquals("0:02", bubble.voice?.durationLabel)
        assertEquals(com.arc.app.feature.chat.StatusGlyph.SENT, bubble.status)
        assertNull(drafts.stored)
        assertFalse(draft.localFile.exists())
    }

    @Test
    fun `existing voice object displays verifying before row insertion`() = runTest {
        val conversationId = "11111111-1111-4111-8111-111111111111"
        val drafts = FakeDraftRepository(context.cacheDir)
        val draft = persistedVoiceDraft(drafts, conversationId)
        val key = "$conversationId/${draft.messageId}.m4a"
        val storage = FakeVoiceStorage().apply {
            objects[key] = draft.localFile.readBytes()
            downloadStarted = CompletableDeferred()
            downloadGate = CompletableDeferred()
        }
        val fake = FakeRepository().apply {
            voiceInsertResult = { insert ->
                AppResult.Success(
                    Message(
                        id = insert.id,
                        conversationId = insert.conversationId,
                        senderId = insert.senderId,
                        body = null,
                        createdAt = 100_000L,
                        status = MessageStatus.SENT,
                        audio = insert.audio,
                    ),
                )
            }
        }

        val vm = viewModel(
            fake,
            conversationId = conversationId,
            draftRepository = drafts,
            voiceStorage = storage,
        )
        storage.downloadStarted!!.await()
        assertEquals(VoiceSendState.Verifying, vm.uiState.value.voiceSendStates[draft.messageId])
        assertTrue(fake.insertedVoiceMessages.isEmpty())

        storage.downloadGate!!.complete(Unit)
        assertEquals(
            VoiceSendState.Sent,
            awaitVoiceState(vm, draft.messageId) { it == VoiceSendState.Sent },
        )
        drafts.cleared.await()
        assertEquals(0, storage.uploads)
        assertEquals(1, storage.downloads)
        assertEquals(1, fake.insertedVoiceMessages.size)
    }

    @Test
    fun `uncertain restored draft reconciles only an exact sent server row`() = runTest {
        val conversationId = "11111111-1111-4111-8111-111111111111"
        val drafts = FakeDraftRepository(context.cacheDir)
        val storage = FakeVoiceStorage()
        val draft = persistedVoiceDraft(drafts, conversationId).also {
            drafts.stored = checkNotNull(drafts.stored).copy(phase = VoiceDraftPhase.OUTCOME_UNCERTAIN)
        }
        val key = "$conversationId/${draft.messageId}.m4a"
        val fake = FakeRepository().apply {
            pageResult = AppResult.Success(
                listOf(
                    Message(
                        id = draft.messageId,
                        conversationId = conversationId,
                        senderId = "me",
                        body = null,
                        createdAt = 100_000L,
                        status = MessageStatus.SENT,
                        audio = VoiceAudio(key, draft.durationMs, draft.peaks),
                    ),
                ),
            )
        }

        val vm = viewModel(
            fake,
            conversationId = conversationId,
            draftRepository = drafts,
            voiceStorage = storage,
        )
        drafts.cleared.await()

        assertEquals(VoiceSendState.Sent, vm.uiState.value.voiceSendStates[draft.messageId])
        assertTrue(fake.insertedVoiceMessages.isEmpty())
        assertEquals(0, storage.uploads)
        assertNull(drafts.stored)
        assertFalse(draft.localFile.exists())
    }

    @Test
    fun `duplicate voice enqueue is ignored while upload and insert are active`() = runTest {
        val conversationId = "11111111-1111-4111-8111-111111111111"
        val drafts = FakeDraftRepository(context.cacheDir)
        val draft = persistedVoiceDraft(drafts, conversationId)
        val insertGate = CompletableDeferred<Unit>()
        val fake = FakeRepository().apply {
            voiceInsertStarted = CompletableDeferred()
            voiceInsertGate = insertGate
            voiceInsertResult = { insert ->
                AppResult.Success(
                    Message(
                        id = insert.id,
                        conversationId = insert.conversationId,
                        senderId = insert.senderId,
                        body = null,
                        createdAt = 100_000L,
                        status = MessageStatus.SENT,
                        audio = insert.audio,
                    ),
                )
            }
        }
        val vm = viewModel(fake, conversationId = conversationId, draftRepository = drafts)
        fake.voiceInsertStarted!!.await()
        val stateBeforeDuplicate = vm.uiState.value.voiceSendStates[draft.messageId]
        assertEquals(VoiceSendState.Inserting, stateBeforeDuplicate)
        assertNotNull(drafts.stored)
        assertTrue(draft.localFile.exists())
        assertFalse(drafts.cleared.isCompleted)

        assertFalse(vm.enqueueVoiceDraft(draft))
        assertEquals(stateBeforeDuplicate, vm.uiState.value.voiceSendStates[draft.messageId])

        insertGate.complete(Unit)
        assertEquals(
            VoiceSendState.Sent,
            awaitVoiceState(vm, draft.messageId) { it == VoiceSendState.Sent },
        )
        drafts.cleared.await()
        assertEquals(1, fake.insertedVoiceMessages.size)
    }

    @Test
    fun `voice retry reuses the same message ID object key and local recording`() = runTest {
        val conversationId = "11111111-1111-4111-8111-111111111111"
        val drafts = FakeDraftRepository(context.cacheDir)
        val storage = FakeVoiceStorage()
        val fake = FakeRepository()
        val draft = persistedVoiceDraft(drafts, conversationId)
        fake.voiceInsertResult = { AppResult.Failure(AppError.Network) }
        val vm = viewModel(
            fake,
            conversationId = conversationId,
            draftRepository = drafts,
            voiceStorage = storage,
        )
        assertEquals(
            VoiceSendState.Failed(VoiceSendFailureReason.INSERT, retryable = true),
            awaitVoiceState(vm, draft.messageId) { it is VoiceSendState.Failed },
        )
        assertEquals(1, storage.uploads)
        assertTrue(draft.localFile.exists())
        assertEquals(draft.messageId, drafts.stored?.messageId)
        assertEquals(VoiceDraftPhase.OUTCOME_UNCERTAIN, drafts.stored?.phase)

        fake.voiceInsertResult = { insert ->
            AppResult.Success(
                Message(
                    id = insert.id,
                    conversationId = insert.conversationId,
                    senderId = insert.senderId,
                    body = null,
                    createdAt = 100_000L,
                    status = MessageStatus.SENT,
                    audio = insert.audio,
                ),
            )
        }
        vm.onIntent(ChatThreadIntent.RetrySend(draft.messageId))
        assertEquals(
            VoiceSendState.Sent,
            awaitVoiceState(vm, draft.messageId) { it == VoiceSendState.Sent },
        )
        drafts.cleared.await()

        assertEquals(listOf(draft.messageId, draft.messageId), fake.insertedVoiceMessages.map { it.id })
        assertEquals(2, fake.insertedVoiceMessages.size)
        assertEquals(
            listOf("$conversationId/${draft.messageId}.m4a", "$conversationId/${draft.messageId}.m4a"),
            fake.insertedVoiceMessages.map { it.audio.url },
        )
        assertEquals(1, storage.uploads)
        assertEquals(1, storage.downloads)
        assertEquals(VoiceSendState.Sent, vm.uiState.value.voiceSendStates[draft.messageId])
        assertFalse(draft.localFile.exists())
        assertNull(drafts.stored)
    }

    @Test
    fun `uncertain insert serialization failure can retry with the same ID`() = runTest {
        val conversationId = "11111111-1111-4111-8111-111111111111"
        val drafts = FakeDraftRepository(context.cacheDir)
        val storage = FakeVoiceStorage()
        val fake = FakeRepository()
        val draft = persistedVoiceDraft(drafts, conversationId)
        var insertAttempts = 0
        fake.voiceInsertResult = { insert ->
            if (++insertAttempts == 1) {
                AppResult.Failure(AppError.Serialization)
            } else {
                AppResult.Success(
                    Message(
                        id = insert.id,
                        conversationId = insert.conversationId,
                        senderId = insert.senderId,
                        body = null,
                        createdAt = 100_000L,
                        status = MessageStatus.SENT,
                        audio = insert.audio,
                    ),
                )
            }
        }
        val vm = viewModel(
            fake,
            conversationId = conversationId,
            draftRepository = drafts,
            voiceStorage = storage,
        )

        assertEquals(
            VoiceSendState.Failed(VoiceSendFailureReason.INSERT, retryable = true),
            awaitVoiceState(vm, draft.messageId) { it is VoiceSendState.Failed },
        )
        assertEquals(VoiceDraftPhase.OUTCOME_UNCERTAIN, drafts.stored?.phase)
        assertTrue(draft.localFile.exists())

        vm.onIntent(ChatThreadIntent.RetrySend(draft.messageId))
        assertEquals(
            VoiceSendState.Sent,
            awaitVoiceState(vm, draft.messageId) { it == VoiceSendState.Sent },
        )
        drafts.cleared.await()

        assertEquals(2, insertAttempts)
        assertEquals(listOf(draft.messageId, draft.messageId), fake.insertedVoiceMessages.map { it.id })
        assertEquals(1, storage.uploads)
        assertEquals(1, storage.downloads)
        assertNull(drafts.stored)
        assertFalse(draft.localFile.exists())
    }

    @Test
    fun `content mismatch fails without retry and retains the local draft`() = runTest {
        val conversationId = "11111111-1111-4111-8111-111111111111"
        val drafts = FakeDraftRepository(context.cacheDir)
        val storage = FakeVoiceStorage().apply { existingBytesForAnyPath = byteArrayOf(9, 9, 9) }
        val fake = FakeRepository()
        val vm = viewModel(
            fake,
            conversationId = conversationId,
            draftRepository = drafts,
            voiceStorage = storage,
        )
        val events = mutableListOf<ScreenEvent>()
        val failureEvent = CompletableDeferred<ScreenEvent>()
        backgroundScope.launch(Dispatchers.Unconfined) {
            vm.events.collect {
                events += it
                failureEvent.complete(it)
            }
        }
        val draft = persistedVoiceDraft(drafts, conversationId)
        assertTrue(vm.enqueueVoiceDraft(draft))

        assertEquals(
            VoiceSendState.Failed(VoiceSendFailureReason.CONTENT_MISMATCH, retryable = false),
            awaitVoiceState(vm, draft.messageId) { it is VoiceSendState.Failed },
        )
        val bubble = vm.uiState.value.dayGroups.flatMap { it.messages }.single { it.id == draft.messageId }
        assertTrue(bubble.isFailed)
        assertFalse(bubble.canRetry)
        assertEquals(
            ScreenEvent.ShowMessage(context.getString(R.string.chat_voice_content_mismatch)),
            failureEvent.await(),
        )
        assertEquals(
            listOf(ScreenEvent.ShowMessage(context.getString(R.string.chat_voice_content_mismatch))),
            events,
        )
        vm.onIntent(ChatThreadIntent.RetrySend(draft.messageId))
        advanceUntilIdle()
        assertTrue(fake.insertedVoiceMessages.isEmpty())
        assertTrue(draft.localFile.exists())
        assertEquals(draft.messageId, drafts.stored?.messageId)
    }

    @Test
    fun `conversation failure surfaces error and retry recovers`() = runTest {
        val fake = FakeRepository().apply {
            conversationResult = AppResult.Failure(AppError.Network)
        }
        val vm = viewModel(fake)
        assertEquals(AppError.Network, vm.uiState.value.error)

        fake.conversationResult = AppResult.Success(
            Conversation("c1", "peer-1", "Sathiya", "s", null, null, 0),
        )
        fake.pageResult = AppResult.Success(listOf(serverMessage()))
        vm.onIntent(ChatThreadIntent.Retry)
        assertNull(vm.uiState.value.error)
        assertEquals(1, vm.uiState.value.dayGroups.size)
    }

    @Test
    fun `send flows optimistic bubble to acked SENT and clears input`() = runTest {
        val fake = FakeRepository().apply { echoOnSend = true }
        val vm = viewModel(fake)
        val received = mutableListOf<ScreenEvent>()
        backgroundScope.launch(Dispatchers.Unconfined) { vm.events.collect { received += it } }

        vm.onIntent(ChatThreadIntent.InputChanged("hi"))
        vm.onIntent(ChatThreadIntent.Send)

        val state = vm.uiState.value
        assertEquals("", state.inputText)
        val sent = state.dayGroups.single().messages.single()
        assertEquals("hi", sent.body)
        assertTrue(sent.isOutgoing)
        // ack reconciled the optimistic row in place (same client uuid) + SENT tick
        assertEquals(fake.sentDrafts.single().id, sent.id)
        assertEquals(com.arc.app.feature.chat.StatusGlyph.SENT, sent.status)
        assertTrue(received.isEmpty())
    }

    @Test
    fun `whitespace-only draft never reaches the repository`() = runTest {
        val fake = FakeRepository()
        val vm = viewModel(fake)
        vm.onIntent(ChatThreadIntent.InputChanged("   "))
        vm.onIntent(ChatThreadIntent.Send)
        assertTrue(fake.sentDrafts.isEmpty())
    }

    @Test
    fun `over-cap draft is rejected with inline feedback`() = runTest {
        val fake = FakeRepository()
        val vm = viewModel(fake)
        val received = mutableListOf<ScreenEvent>()
        backgroundScope.launch(Dispatchers.Unconfined) { vm.events.collect { received += it } }

        vm.onIntent(ChatThreadIntent.InputChanged("x".repeat(1001)))
        vm.onIntent(ChatThreadIntent.Send)

        assertTrue(fake.sentDrafts.isEmpty())
        assertEquals(
            listOf(ScreenEvent.ShowMessage(context.getString(R.string.chat_too_long))),
            received,
        )
    }

    @Test
    fun `failed send keeps a failed bubble and rate limit maps to snackbar`() = runTest {
        val fake = FakeRepository().apply {
            sendResult = AppResult.Failure(AppError.Http(429))
        }
        val vm = viewModel(fake)
        val received = mutableListOf<ScreenEvent>()
        backgroundScope.launch(Dispatchers.Unconfined) { vm.events.collect { received += it } }

        vm.onIntent(ChatThreadIntent.InputChanged("spam"))
        vm.onIntent(ChatThreadIntent.Send)

        val sent = vm.uiState.value.dayGroups.single().messages.single()
        assertTrue(sent.isFailed)
        assertEquals(
            listOf(ScreenEvent.ShowMessage(context.getString(R.string.chat_rate_limited))),
            received,
        )

        // Retry reuses the SAME client uuid (docs/09 §4 idempotency) — the
        // backend echoes that uuid, so the upsert reconciles in place.
        fake.echoOnSend = true
        vm.onIntent(ChatThreadIntent.RetrySend(sent.id))

        assertEquals(sent.id, fake.sentDrafts.last().id)
        val after = vm.uiState.value.dayGroups.single().messages.single()
        assertFalse(after.isFailed)
        assertEquals(com.arc.app.feature.chat.StatusGlyph.SENT, after.status)
    }

    @Test
    fun `loadOlder prepends the previous page and flips hasMore when short`() = runTest {
        val now = System.currentTimeMillis()
        val fake = FakeRepository().apply {
            // Full first page keeps hasMore true until the older fetch returns short.
            pageResult = AppResult.Success(
                (1..ChatRepository.PAGE_SIZE).map { offset ->
                    serverMessage(id = "p$offset", createdAt = now - offset * 1_000L)
                },
            )
            olderResult = AppResult.Success(
                listOf(serverMessage(id = "old", createdAt = now - 7_200_000L)),
            )
        }
        val vm = viewModel(fake)
        assertTrue(vm.uiState.value.hasMore)

        vm.onIntent(ChatThreadIntent.LoadOlder)

        val state = vm.uiState.value
        val ids = state.dayGroups.flatMap { g -> g.messages.map { it.id } }
        assertEquals(ChatRepository.PAGE_SIZE + 1, ids.size)
        assertEquals("old", ids.first())
        assertFalse(state.isLoadingMore)
        assertFalse(state.hasMore) // older page < PAGE_SIZE → no more history
        assertTrue(fake.calls.any { it.startsWith("older:") })
    }

    @Test
    fun `long press opens the action sheet and dismiss clears it`() = runTest {
        val fake = FakeRepository()
        val vm = viewModel(fake)

        vm.onIntent(ChatThreadIntent.LongPress("m9"))
        assertTrue(vm.uiState.value.showActions)
        assertEquals("m9", vm.uiState.value.selectedMessageId)

        vm.onIntent(ChatThreadIntent.DismissActions)
        assertFalse(vm.uiState.value.showActions)
        assertNull(vm.uiState.value.selectedMessageId)
    }

    @Test
    fun `block confirm succeeds and exits the thread`() = runTest {
        val fake = FakeRepository()
        val vm = viewModel(fake)

        vm.onIntent(ChatThreadIntent.RequestBlock)
        assertTrue(vm.uiState.value.showBlockDialog)
        assertFalse(vm.uiState.value.showMenu)

        vm.onIntent(ChatThreadIntent.ConfirmBlock)

        val state = vm.uiState.value
        assertTrue(state.exitThread)
        assertFalse(state.showBlockDialog)
        assertTrue(fake.calls.contains("block:peer-1"))
    }

    @Test
    fun `block failure keeps the thread and surfaces a message`() = runTest {
        val fake = FakeRepository().apply {
            blockResult = AppResult.Failure(AppError.Network)
        }
        val vm = viewModel(fake)
        val received = mutableListOf<ScreenEvent>()
        backgroundScope.launch(Dispatchers.Unconfined) { vm.events.collect { received += it } }

        vm.onIntent(ChatThreadIntent.RequestBlock)
        vm.onIntent(ChatThreadIntent.ConfirmBlock)

        assertFalse(vm.uiState.value.exitThread)
        assertFalse(vm.uiState.value.showBlockDialog)
        assertEquals(1, received.size)
        assertTrue(received[0] is ScreenEvent.ShowMessage)
    }

    @Test
    fun `report message passes message context and confirms`() = runTest {
        val fake = FakeRepository()
        val vm = viewModel(fake)
        val received = mutableListOf<ScreenEvent>()
        backgroundScope.launch(Dispatchers.Unconfined) { vm.events.collect { received += it } }

        vm.onIntent(ChatThreadIntent.ReportMessage("msg-9"))
        assertTrue(vm.uiState.value.showReportDialog)
        assertEquals("msg-9", vm.uiState.value.reportMessageId)

        vm.onIntent(ChatThreadIntent.ConfirmReport)

        val state = vm.uiState.value
        assertFalse(state.showReportDialog)
        assertNull(state.reportMessageId)
        assertTrue(fake.calls.contains("report:peer-1:message:msg-9"))
        assertTrue(received.any { it is ScreenEvent.ShowMessage })
    }

    @Test
    fun `header overflow menu opens and request report targets the user context`() = runTest {
        val fake = FakeRepository()
        val vm = viewModel(fake)

        vm.onIntent(ChatThreadIntent.OpenHeaderMenu)
        assertTrue(vm.uiState.value.showMenu)

        vm.onIntent(ChatThreadIntent.RequestReportUser)
        assertTrue(vm.uiState.value.showReportDialog)
        assertNull(vm.uiState.value.reportMessageId)

        vm.onIntent(ChatThreadIntent.ConfirmReport)
        assertTrue(fake.calls.contains("report:peer-1:user:null"))
    }

    // ── Phase 5 Step 2 — realtime subscriptions ──────────────────────────────

    @Test
    fun `successful load subscribes realtime for this conversation only`() = runTest {
        val fake = FakeRepository()
        val realtime = FakeRealtime()
        viewModel(fake, realtime)

        assertEquals(1, realtime.observeCount)
        assertEquals("c1", realtime.lastConversation)
    }

    @Test
    fun `failed load never opens a subscription`() = runTest {
        val fake = FakeRepository().apply {
            conversationResult = AppResult.Failure(AppError.Network)
        }
        val realtime = FakeRealtime()
        viewModel(fake, realtime)

        assertEquals(0, realtime.observeCount)
    }

    @Test
    fun `connection events surface as sync state`() = runTest {
        val fake = FakeRepository()
        val realtime = FakeRealtime()
        val vm = viewModel(fake, realtime)

        realtime.push(ChatRealtimeEvent.Connection(ChatSyncState.LIVE))
        assertEquals(ChatSyncState.LIVE, vm.syncState.value)

        realtime.push(ChatRealtimeEvent.Connection(ChatSyncState.OFFLINE))
        assertEquals(ChatSyncState.OFFLINE, vm.syncState.value)
    }

    @Test
    fun `remote insert appends once and duplicate uuids are ignored`() = runTest {
        val fake = FakeRepository()
        val realtime = FakeRealtime()
        val vm = viewModel(fake, realtime)
        val remote = serverMessage(id = "m-remote", body = "from the wire")

        realtime.push(ChatRealtimeEvent.MessageUpsert(remote))
        realtime.push(ChatRealtimeEvent.MessageUpsert(remote))

        val state = vm.uiState.value
        val ids = state.dayGroups.flatMap { it.messages.map { it.id } }
        assertEquals(listOf("m-remote"), ids)
        assertEquals("from the wire", state.dayGroups[0].messages[0].body)
    }

    @Test
    fun `remote echo reconciles a failed optimistic send`() = runTest {
        val fake = FakeRepository().apply {
            sendResult = AppResult.Failure(AppError.Network)
        }
        val realtime = FakeRealtime()
        val vm = viewModel(fake, realtime)

        vm.onIntent(ChatThreadIntent.InputChanged("hi"))
        vm.onIntent(ChatThreadIntent.Send)
        val draftId = fake.sentDrafts.single().id
        assertTrue(vm.uiState.value.dayGroups.single().messages.single().isFailed)

        // Server echo of the SAME client uuid (docs/09 §4 idempotent ingest).
        realtime.push(
            ChatRealtimeEvent.MessageUpsert(
                serverMessage(id = draftId, body = "hi", sender = "me"),
            ),
        )

        val after = vm.uiState.value.dayGroups.single().messages.single()
        assertFalse(after.isFailed)
        assertEquals(com.arc.app.feature.chat.StatusGlyph.SENT, after.status)
    }

    @Test
    fun `clearing the viewmodel tears the subscription down`() = runTest {
        val fake = FakeRepository()
        val realtime = FakeRealtime()
        val vm = viewModel(fake, realtime)
        assertFalse(realtime.cleanedUp)

        vm.viewModelScope.cancel()

        assertTrue(realtime.cleanedUp)
    }

    // ── Phase 5 Step 3 — unique ids / canonical order ────────────────────────

    @Test
    fun `out-of-order remote events render in canonical order`() = runTest {
        val fake = FakeRepository()
        val realtime = FakeRealtime()
        val vm = viewModel(fake, realtime)
        val now = System.currentTimeMillis()

        realtime.push(
            ChatRealtimeEvent.MessageUpsert(serverMessage(id = "m-new", createdAt = now)),
        )
        realtime.push(
            ChatRealtimeEvent.MessageUpsert(serverMessage(id = "m-old", createdAt = now - 60_000)),
        )

        val ids = vm.uiState.value.dayGroups.flatMap { it.messages.map { it.id } }
        assertEquals(listOf("m-old", "m-new"), ids)
    }

    @Test
    fun `overlapping older page renders each uuid once`() = runTest {
        val now = System.currentTimeMillis()
        val fake = FakeRepository().apply {
            pageResult = AppResult.Success(
                (1..ChatRepository.PAGE_SIZE).map { offset ->
                    serverMessage(id = "p$offset", createdAt = now - offset * 1_000L)
                },
            )
            // The oldest loaded row comes back in the older page + one new row.
            olderResult = AppResult.Success(
                listOf(
                    serverMessage(
                        id = "p${ChatRepository.PAGE_SIZE}",
                        createdAt = now - ChatRepository.PAGE_SIZE * 1_000L,
                    ),
                    serverMessage(id = "old", createdAt = now - 7_200_000L),
                ),
            )
        }
        val vm = viewModel(fake)

        vm.onIntent(ChatThreadIntent.LoadOlder)

        val ids = vm.uiState.value.dayGroups.flatMap { it.messages.map { it.id } }
        assertEquals(ChatRepository.PAGE_SIZE + 1, ids.size)
        assertEquals(ids.size, ids.distinct().size)
        assertTrue(ids.contains("old"))
    }

    // ── Phase 5 Step 5 — keyset backfill on (re)connect ──────────────────────

    @Test
    fun `LIVE transition backfills from the newest known row`() = runTest {
        val known = serverMessage(id = "m1", createdAt = 1_000L)
        val missed = serverMessage(id = "m2", createdAt = 2_000L)
        val fake = FakeRepository().apply {
            pageResult = AppResult.Success(listOf(known))
            backfillResult = AppResult.Success(listOf(missed))
        }
        val realtime = FakeRealtime()
        val vm = viewModel(fake, realtime)

        realtime.push(ChatRealtimeEvent.Connection(ChatSyncState.LIVE))

        assertTrue(fake.calls.contains("backfill:1000"))
        val ids = vm.uiState.value.dayGroups.flatMap { it.messages.map { it.id } }
        assertEquals(listOf("m1", "m2"), ids)
        assertEquals(ChatSyncState.LIVE, vm.syncState.value)
    }

    @Test
    fun `backfill failure is harmless and the next LIVE retries it`() = runTest {
        val known = serverMessage(id = "m1", createdAt = 1_000L)
        val fake = FakeRepository().apply {
            pageResult = AppResult.Success(listOf(known))
            backfillResult = AppResult.Failure(AppError.Network)
        }
        val realtime = FakeRealtime()
        val vm = viewModel(fake, realtime)

        realtime.push(ChatRealtimeEvent.Connection(ChatSyncState.LIVE))
        assertEquals(1, fake.calls.count { it.startsWith("backfill:") })
        assertEquals(1, vm.uiState.value.dayGroups.size) // thread intact
        assertEquals(ChatSyncState.LIVE, vm.syncState.value)

        realtime.push(ChatRealtimeEvent.Connection(ChatSyncState.OFFLINE))
        realtime.push(ChatRealtimeEvent.Connection(ChatSyncState.LIVE))
        assertEquals(2, fake.calls.count { it.startsWith("backfill:") })
    }

    @Test
    fun `duplicate backfill rows never double-render`() = runTest {
        val known = serverMessage(id = "m1", createdAt = 1_000L)
        val fake = FakeRepository().apply {
            pageResult = AppResult.Success(listOf(known))
            backfillResult = AppResult.Success(listOf(known)) // overlap with history
        }
        val realtime = FakeRealtime()
        val vm = viewModel(fake, realtime)

        realtime.push(ChatRealtimeEvent.Connection(ChatSyncState.LIVE))

        val ids = vm.uiState.value.dayGroups.flatMap { it.messages.map { it.id } }
        assertEquals(listOf("m1"), ids)
    }

    // ── Phase 5 Step 6 — resume, multi-device receipts, typing ──────────────

    @Test
    fun `resume kicks the connection and backfills from the newest row`() = runTest {
        val known = serverMessage(id = "m1", createdAt = 1_000L)
        val missed = serverMessage(id = "m2", createdAt = 2_000L)
        val fake = FakeRepository().apply {
            pageResult = AppResult.Success(listOf(known))
            backfillResult = AppResult.Success(listOf(missed))
        }
        val realtime = FakeRealtime()
        val vm = viewModel(fake, realtime)

        vm.onResumed()

        assertEquals(1, realtime.kickCount)
        assertTrue(fake.calls.contains("backfill:1000"))
        val ids = vm.uiState.value.dayGroups.flatMap { it.messages.map { it.id } }
        assertEquals(listOf("m1", "m2"), ids)
    }

    @Test
    fun `resume before a successful load is a no-op`() = runTest {
        val fake = FakeRepository().apply {
            conversationResult = AppResult.Failure(AppError.Network)
        }
        val realtime = FakeRealtime()
        val vm = viewModel(fake, realtime)
        val before = fake.calls.size

        vm.onResumed() // load failed → realtime never started

        assertEquals(0, realtime.kickCount)
        assertEquals(before, fake.calls.size)
        assertTrue(realtime.published.isEmpty())
    }

    @Test
    fun `mark read success publishes the read broadcast, failure stays silent`() = runTest {
        val realtimeOk = FakeRealtime()
        viewModel(FakeRepository(), realtimeOk)
        assertTrue(realtimeOk.published.any { it is ChatOutboundEvent.Read })

        val realtimeFail = FakeRealtime()
        val failing = FakeRepository().apply { markReadResult = AppResult.Failure(AppError.Network) }
        viewModel(failing, realtimeFail)
        assertTrue(realtimeFail.published.none { it is ChatOutboundEvent.Read })
    }

    @Test
    fun `peer read broadcast flips own messages to READ`() = runTest {
        val mine = serverMessage(id = "mine", sender = "me", createdAt = 5_000L)
        val fake = FakeRepository().apply {
            pageResult = AppResult.Success(listOf(mine))
        }
        val realtime = FakeRealtime()
        val vm = viewModel(fake, realtime)

        assertEquals(
            com.arc.app.feature.chat.StatusGlyph.SENT,
            vm.uiState.value.dayGroups.single().messages.single().status,
        )

        realtime.push(ChatRealtimeEvent.PeerRead("peer-1", 6_000L))

        assertEquals(
            com.arc.app.feature.chat.StatusGlyph.READ,
            vm.uiState.value.dayGroups.single().messages.single().status,
        )
    }

    @Test
    fun `unacked optimistic bubble survives a peer read event`() = runTest {
        val fake = FakeRepository().apply { echoOnSend = false } // send fails → FAILED
        val realtime = FakeRealtime()
        val vm = viewModel(fake, realtime)

        vm.onIntent(ChatThreadIntent.InputChanged("hi"))
        vm.onIntent(ChatThreadIntent.Send)
        val sent = vm.uiState.value.dayGroups.single().messages.single()
        assertTrue(sent.isFailed)

        realtime.push(ChatRealtimeEvent.PeerRead("peer-1", System.currentTimeMillis() + 60_000))

        val after = vm.uiState.value.dayGroups.single().messages.single()
        assertTrue(after.isFailed) // no server row — receipt must not flip it
    }

    @Test
    fun `peer typing shows the indicator and their message clears it`() = runTest {
        val fake = FakeRepository().apply {
            pageResult = AppResult.Success(listOf(serverMessage()))
        }
        val realtime = FakeRealtime()
        val vm = viewModel(fake, realtime)

        realtime.push(ChatRealtimeEvent.PeerTyping("someone-else")) // not the peer
        assertFalse(vm.uiState.value.isPeerTyping)

        realtime.push(ChatRealtimeEvent.PeerTyping("peer-1"))
        assertTrue(vm.uiState.value.isPeerTyping)

        realtime.push(
            ChatRealtimeEvent.MessageUpsert(
                serverMessage(id = "m2", sender = "peer-1", createdAt = System.currentTimeMillis()),
            ),
        )
        assertFalse(vm.uiState.value.isPeerTyping)
    }

    @Test
    fun `typing broadcasts are throttled to one per interval`() = runTest {
        val fake = FakeRepository()
        val realtime = FakeRealtime()
        val vm = viewModel(fake, realtime)

        vm.onIntent(ChatThreadIntent.InputChanged("h"))
        vm.onIntent(ChatThreadIntent.InputChanged("he"))
        vm.onIntent(ChatThreadIntent.InputChanged(""))

        assertEquals(1, realtime.published.count { it is ChatOutboundEvent.Typing })
    }

    // ── Phase 5 Step 7 — send pipeline hardening (scope 4) ──────────────────

    @Test
    fun `text and voice sends share one FIFO consumer`() = runTest {
        val conversationId = "11111111-1111-4111-8111-111111111111"
        val drafts = FakeDraftRepository(context.cacheDir)
        val fake = FakeRepository().apply {
            echoOnSend = true
            sendRelease = CompletableDeferred()
            secondSendStarted = CompletableDeferred()
            voiceInsertResult = { insert ->
                AppResult.Success(
                    Message(
                        id = insert.id,
                        conversationId = insert.conversationId,
                        senderId = insert.senderId,
                        body = null,
                        createdAt = 100_000L,
                        status = MessageStatus.SENT,
                        audio = insert.audio,
                    ),
                )
            }
        }
        val vm = viewModel(fake, conversationId = conversationId, draftRepository = drafts)
        vm.uiState.first { !it.isLoading }
        advanceUntilIdle() // let initial draft restoration finish before adding test work
        val voiceDraft = persistedVoiceDraft(drafts, conversationId)
        fake.calls.clear()

        vm.onIntent(ChatThreadIntent.InputChanged("first text"))
        vm.onIntent(ChatThreadIntent.Send)
        assertEquals(1, fake.sendEntered)

        assertTrue(vm.enqueueVoiceDraft(voiceDraft))
        vm.onIntent(ChatThreadIntent.InputChanged("second text"))
        vm.onIntent(ChatThreadIntent.Send)
        assertTrue(fake.insertedVoiceMessages.isEmpty())
        assertEquals(1, fake.sendEntered)

        fake.sendRelease!!.complete(Unit)
        drafts.cleared.await()
        fake.secondSendStarted!!.await()

        val sendOrder = fake.calls.filter {
            it.startsWith("send:") || it.startsWith("insertVoice:")
        }
        assertEquals(3, sendOrder.size)
        assertTrue(sendOrder[0].startsWith("send:"))
        assertTrue(sendOrder[1].startsWith("insertVoice:"))
        assertTrue(sendOrder[2].startsWith("send:"))
        assertEquals(listOf("first text", "second text"), fake.sentDrafts.map { it.body })
        assertEquals(listOf(voiceDraft.messageId), fake.insertedVoiceMessages.map { it.id })
    }

    @Test
    fun `rapid sends are serialized through the queue in order`() = runTest {
        val fake = FakeRepository().apply {
            echoOnSend = true
            sendRelease = CompletableDeferred()
        }
        val vm = viewModel(fake)

        vm.onIntent(ChatThreadIntent.InputChanged("first"))
        vm.onIntent(ChatThreadIntent.Send)
        vm.onIntent(ChatThreadIntent.InputChanged("second"))
        vm.onIntent(ChatThreadIntent.Send)

        // First transmit is blocked — the second must wait its turn (FIFO).
        assertEquals(1, fake.sendEntered)

        fake.sendRelease?.complete(Unit)
        advanceUntilIdle()

        assertEquals(2, fake.sendEntered)
        assertEquals(listOf("first", "second"), fake.sentDrafts.map { it.body })
        val texts = vm.uiState.value.dayGroups.flatMap { g -> g.messages.map { it.body } }
        assertTrue(texts.containsAll(listOf("first", "second")))
    }

    @Test
    fun `network-failed send auto-retries when the connection returns LIVE`() = runTest {
        val fake = FakeRepository().apply {
            echoOnSend = false
            sendResult = AppResult.Failure(AppError.Network)
        }
        val realtime = FakeRealtime()
        val vm = viewModel(fake, realtime)

        vm.onIntent(ChatThreadIntent.InputChanged("hi"))
        vm.onIntent(ChatThreadIntent.Send)
        val failed = vm.uiState.value.dayGroups.single().messages.single()
        assertTrue(failed.isFailed)
        assertEquals(1, fake.sendEntered)

        // Brief disconnect over; the server would accept the resend now.
        fake.echoOnSend = true
        realtime.push(ChatRealtimeEvent.Connection(ChatSyncState.LIVE))
        advanceUntilIdle()

        assertEquals(2, fake.sendEntered) // queued retry ran
        val after = vm.uiState.value.dayGroups.single().messages.single()
        assertFalse(after.isFailed)
    }

    @Test
    fun `server errors are not auto-retried on reconnect`() = runTest {
        val fake = FakeRepository().apply {
            echoOnSend = false
            sendResult = AppResult.Failure(AppError.Http(500))
        }
        val realtime = FakeRealtime()
        val vm = viewModel(fake, realtime)

        vm.onIntent(ChatThreadIntent.InputChanged("hi"))
        vm.onIntent(ChatThreadIntent.Send)
        assertTrue(
            vm.uiState.value.dayGroups.single().messages.single().isFailed,
        )

        fake.echoOnSend = true // would succeed — but must NOT be retried
        realtime.push(ChatRealtimeEvent.Connection(ChatSyncState.LIVE))
        advanceUntilIdle()

        assertEquals(1, fake.sendEntered)
        assertTrue(
            vm.uiState.value.dayGroups.single().messages.single().isFailed,
        )
    }

    // ── Phase 5 Step 8 — acceptance gap tests ────────────────────────────────

    @Test
    fun `backfill rearm drains a gap larger than one page`() = runTest {
        val known = serverMessage(id = "m1", createdAt = 1_000L)
        val fullPage = (1..ChatRepository.PAGE_SIZE).map { i ->
            serverMessage(id = "b$i", createdAt = 1_000L + i)
        }
        val rest = listOf(
            serverMessage(id = "b51", createdAt = 2_000L),
            serverMessage(id = "b52", createdAt = 2_001L),
        )
        val fake = FakeRepository().apply {
            pageResult = AppResult.Success(listOf(known))
            backfillQueue.add(AppResult.Success(fullPage)) // full → rearm
            backfillQueue.add(AppResult.Success(rest)) // short → stop
        }
        val realtime = FakeRealtime()
        val vm = viewModel(fake, realtime)

        realtime.push(ChatRealtimeEvent.Connection(ChatSyncState.LIVE))

        assertEquals(2, fake.calls.count { it.startsWith("backfill:") })
        val ids = vm.uiState.value.dayGroups.flatMap { it.messages.map { it.id } }
        assertEquals(1 + ChatRepository.PAGE_SIZE + 2, ids.size)
        assertEquals(ids.size, ids.distinct().size) // still no duplicates
        assertTrue(ids.containsAll(listOf("m1", "b1", "b50", "b51", "b52")))
    }

    @Test
    fun `messages from another conversation are ignored`() = runTest {
        val fake = FakeRepository().apply {
            pageResult = AppResult.Success(listOf(serverMessage()))
        }
        val realtime = FakeRealtime()
        val vm = viewModel(fake, realtime)
        val before = vm.uiState.value.dayGroups.flatMap { it.messages.map { it.id } }

        realtime.push(
            ChatRealtimeEvent.MessageUpsert(
                serverMessage(id = "foreign", createdAt = System.currentTimeMillis())
                    .copy(conversationId = "other-thread"),
            ),
        )
        realtime.push(
            ChatRealtimeEvent.MessageUpsert(
                serverMessage(id = "foreign2", sender = "peer-1", createdAt = System.currentTimeMillis())
                    .copy(conversationId = "other-thread"),
            ),
        )

        val after = vm.uiState.value.dayGroups.flatMap { it.messages.map { it.id } }
        assertEquals(before, after)
        assertFalse(after.contains("foreign"))
    }

    @Test
    fun `events after leaving the thread are harmless`() = runTest {
        val fake = FakeRepository().apply {
            pageResult = AppResult.Success(listOf(serverMessage()))
        }
        val realtime = FakeRealtime()
        val vm = viewModel(fake, realtime)
        val before = vm.uiState.value.dayGroups.flatMap { it.messages.map { it.id } }

        vm.viewModelScope.cancel() // screen left — collector gone

        realtime.push(ChatRealtimeEvent.MessageUpsert(serverMessage(id = "late")))
        realtime.push(ChatRealtimeEvent.Connection(ChatSyncState.OFFLINE))
        realtime.push(ChatRealtimeEvent.PeerTyping("peer-1"))

        val after = vm.uiState.value.dayGroups.flatMap { it.messages.map { it.id } }
        assertEquals(before, after)
        assertFalse(vm.uiState.value.isPeerTyping)
    }
}
