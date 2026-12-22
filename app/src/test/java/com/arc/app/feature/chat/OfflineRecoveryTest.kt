package com.arc.app.feature.chat

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.arc.app.core.domain.AppError
import com.arc.app.core.domain.AppResult
import com.arc.app.feature.chat.data.ChatOutboundEvent
import com.arc.app.feature.chat.data.ChatRealtimeEvent
import com.arc.app.feature.chat.data.ChatRealtimeSource
import com.arc.app.feature.chat.data.ChatRepository
import com.arc.app.feature.chat.data.ChatSyncState
import com.arc.app.feature.chat.data.VoiceMessageInsert
import com.arc.app.feature.chat.data.VoiceSendFlow
import com.arc.app.feature.chat.domain.Conversation
import com.arc.app.feature.chat.domain.Message
import com.arc.app.feature.chat.domain.MessageDraft
import com.arc.app.feature.chat.domain.MessageStatus
import com.arc.app.feature.chat.voice.AudioPlaybackController
import com.arc.app.feature.chat.voice.AudioPlayerEngine
import com.arc.app.feature.chat.voice.CapturedRecording
import com.arc.app.feature.chat.voice.RecorderController
import com.arc.app.feature.chat.voice.VoiceApplicationScope
import com.arc.app.feature.chat.voice.VoiceCacheEvictionResult
import com.arc.app.feature.chat.voice.VoiceCacheFailure
import com.arc.app.feature.chat.voice.VoiceCacheResult
import com.arc.app.feature.chat.voice.VoiceCleanupResult
import com.arc.app.feature.chat.voice.VoiceDraftMetadata
import com.arc.app.feature.chat.voice.VoiceDraftPhase
import com.arc.app.feature.chat.voice.VoiceDraftRepository
import com.arc.app.feature.chat.voice.VoiceDraftStore
import com.arc.app.feature.chat.voice.VoiceKeyValidatorModule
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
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
import java.io.File
import java.util.UUID

/**
 * ARC-2 — Offline, Slow 3G & Reconnection Recovery tests (Linear ARC-2):
 * text sends queued while the network is down drain FIFO on the next LIVE
 * transition with the same client uuids (no duplicates), the realtime
 * listener keeps delivering after a drop/recover cycle without re-delivering
 * rows, and a voice draft queued offline is restored exactly once per
 * recovery check and consumed exactly once after delivery.
 *
 * Scope note: the voice upload leg of reconnection recovery is owned by the
 * C3 queue integration (fail-closed handoff on this branch) — this file
 * verifies the durable local queue + idempotent recovery contract at HEAD.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class OfflineRecoveryTest {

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
        val backfillQueue = ArrayDeque<AppResult<List<Message>>>()
        var sendResult: AppResult<Message> = AppResult.Failure(AppError.Network)
        var echoOnSend = false
        var markReadResult: AppResult<Unit> = AppResult.Success(Unit)
        var blockResult: AppResult<Unit> = AppResult.Success(Unit)
        var reportResult: AppResult<Unit> = AppResult.Success(Unit)
        val calls = mutableListOf<String>()
        val sentDrafts = mutableListOf<MessageDraft>()
        var sendEntered = 0
        var sendRelease: CompletableDeferred<Unit>? = null

        override fun currentUserId(): String? = "me"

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

        override suspend fun insertVoiceMessage(message: VoiceMessageInsert): AppResult<Message> =
            AppResult.Success(
                Message(
                    id = message.id,
                    conversationId = message.conversationId,
                    senderId = message.senderId,
                    body = null,
                    createdAt = System.currentTimeMillis(),
                    status = MessageStatus.SENT,
                    audio = message.audio,
                ),
            )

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

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    // ── Voice dependency fakes for the merged12-parameter VM constructor ──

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
        override fun createRecordingFile(
            accountId: String,
            conversationId: String,
            messageId: String,
        ): File = File(File(File(root, "voice-drafts"), accountId), "$conversationId/$messageId.m4a")
            .apply { parentFile?.mkdirs() }
        override suspend fun save(draft: VoiceDraftMetadata) { stored = draft }
        override suspend fun restore(accountId: String, conversationId: String): VoiceDraftMetadata? =
            stored?.takeIf { it.accountId == accountId && it.conversationId == conversationId }
        override suspend fun clear(accountId: String, conversationId: String) {
            if (stored?.accountId == accountId && stored?.conversationId == conversationId) stored = null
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

    private class TestPlaybackCache : VoicePlaybackCache {
        override suspend fun resolve(accountId: String, objectKey: String): VoiceCacheResult =
            VoiceCacheResult.Failed(VoiceCacheFailure.SESSION_CLOSED)
        override suspend fun evictAccount(accountId: String): VoiceCacheEvictionResult =
            VoiceCacheEvictionResult.Cleared
    }

    private fun viewModel(
        fake: FakeRepository,
        realtime: ChatRealtimeSource = FakeRealtime(),
    ): ChatThreadViewModel {
        val recorderEngine = TestRecorderEngine()
        return ChatThreadViewModel(
            repository = fake,
            realtimeSource = realtime,
            voiceSendFlow = VoiceSendFlow(FakeVoiceStorageGateway()),
            savedStateHandle = SavedStateHandle(
                mapOf(ChatThreadViewModel.ARG_CONVERSATION_ID to "c1"),
            ),
            context = context,
            draftRepository = TestDraftRepository(context.cacheDir),
            voiceLifecycle = TestVoiceLifecycle(),
            voicePlaybackCache = TestPlaybackCache(),
            recorderController = RecorderController(recorderEngine),
            recorderEngine = recorderEngine,
            playbackController = AudioPlaybackController(TestPlayer()),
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

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `offline queue drains in order on reconnect without duplicate delivery`() = runTest {
        val fake = FakeRepository().apply {
            echoOnSend = false
            sendResult = AppResult.Failure(AppError.Network)
        }
        val realtime = FakeRealtime()
        val vm = viewModel(fake, realtime)

        // Airplane mode: every send fails with a network error and stays FAILED.
        listOf("one", "two", "three").forEach { body ->
            vm.onIntent(ChatThreadIntent.InputChanged(body))
            vm.onIntent(ChatThreadIntent.Send)
        }
        advanceUntilIdle()
        assertEquals(3, fake.sendEntered)
        val queued = vm.uiState.value.dayGroups.flatMap { it.messages }
        assertEquals(3, queued.size)
        assertTrue(queued.all { it.isFailed })

        // Network back — the LIVE transition drains the queue FIFO.
        fake.echoOnSend = true
        realtime.push(ChatRealtimeEvent.Connection(ChatSyncState.LIVE))
        advanceUntilIdle()

        assertEquals(6, fake.sendEntered) // every queued send retried exactly once
        assertEquals(
            listOf("one", "two", "three", "one", "two", "three"),
            fake.sentDrafts.map { it.body },
        )
        // Idempotency keys are preserved across the retry (same client uuid).
        assertEquals(
            fake.sentDrafts.take(3).map { it.id },
            fake.sentDrafts.drop(3).map { it.id },
        )
        val drained = vm.uiState.value.dayGroups.flatMap { it.messages }
        assertEquals(3, drained.size) // zero duplicate bubbles after redelivery
        assertTrue(drained.none { it.isFailed })
        assertEquals(com.arc.app.feature.chat.StatusGlyph.SENT, drained.last().status)

        // Further reconnect cycles find nothing left to re-send.
        realtime.push(ChatRealtimeEvent.Connection(ChatSyncState.OFFLINE))
        realtime.push(ChatRealtimeEvent.Connection(ChatSyncState.LIVE))
        advanceUntilIdle()
        assertEquals(6, fake.sendEntered)
        assertEquals(3, vm.uiState.value.dayGroups.flatMap { it.messages }.size)
    }

    @Test
    fun `a network drop and automatic recovery keeps realtime delivering without duplicates`() =
        runTest {
            val fake = FakeRepository()
            val realtime = FakeRealtime()
            val vm = viewModel(fake, realtime)

            realtime.push(ChatRealtimeEvent.Connection(ChatSyncState.LIVE))
            advanceUntilIdle()
            assertEquals(ChatSyncState.LIVE, vm.syncState.value)

            // The drop: socket-level OFFLINE is surfaced immediately.
            realtime.push(ChatRealtimeEvent.Connection(ChatSyncState.OFFLINE))
            advanceUntilIdle()
            assertEquals(ChatSyncState.OFFLINE, vm.syncState.value)

            // Automatic recovery: the supervisor's reconnect lands us LIVE again.
            realtime.push(ChatRealtimeEvent.Connection(ChatSyncState.LIVE))
            advanceUntilIdle()
            assertEquals(ChatSyncState.LIVE, vm.syncState.value)

            // The listener is alive after the drop: live rows keep flowing…
            val afterDrop = serverMessage(
                id = "after-drop-1",
                sender = "peer",
                body = "after the drop",
                createdAt = 1_700_000_000_100L,
            )
            realtime.push(ChatRealtimeEvent.MessageUpsert(afterDrop))
            // …and a redelivered copy of the same row never duplicates a bubble.
            realtime.push(ChatRealtimeEvent.MessageUpsert(afterDrop))
            advanceUntilIdle()

            val rendered = vm.uiState.value.dayGroups.flatMap { it.messages }
            assertEquals(1, rendered.size)
            assertEquals("after-drop-1", rendered.single().id)

            // A second account's row arrives too — full listener health.
            realtime.push(
                ChatRealtimeEvent.MessageUpsert(
                    serverMessage(
                        id = "after-drop-2",
                        sender = "other-account",
                        body = "from elsewhere",
                        createdAt = 1_700_000_000_200L,
                    ),
                ),
            )
            advanceUntilIdle()
            val all = vm.uiState.value.dayGroups.flatMap { it.messages }
            assertEquals(2, all.size)
            assertEquals(listOf("after-drop-1", "after-drop-2"), all.map { it.id })
        }

    @Test
    fun `voice draft queued offline is restored exactly once per recovery check and consumed once`() =
        runTest {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val storeFile =
                context.preferencesDataStoreFile("arc2-recovery-${System.nanoTime()}")
            val preferences = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { storeFile },
            )
            val dir = File(context.cacheDir, "voice-drafts-arc2-${System.nanoTime()}")
                .apply { mkdirs() }
            val account = "11111111-1111-4111-8111-111111111111"
            val thread = "33333333-3333-4333-8333-333333333333"
            val message = "44444444-4444-4444-8444-444444444444"
            val file = File(File(File(dir, account), thread), "$message.m4a")
                .apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(1, 2, 3)) }
            val store = VoiceDraftStore(
                preferences,
                dir,
                VoiceKeyValidatorModule.provideVoiceKeyValidator(),
            ) { 1_500L }
            try {
                // Captured while offline: the draft is persisted as a pending
                // queue entry (the upload itself is the C3 integration leg).
                store.save(
                    VoiceDraftMetadata(
                        accountId = account,
                        conversationId = thread,
                        messageId = message,
                        localPath = file,
                        startedAtMs = 123456L,
                        durationMs = 1500,
                        peaks = listOf(2, 1000),
                        phase = VoiceDraftPhase.ENQUEUE_PENDING,
                    ),
                )

                // Every reconnect check sees the SAME single pending draft —
                // repeated recovery never yields a second queue entry.
                repeat(3) {
                    val restored = store.restore(account, thread)
                    assertNotNull(restored)
                    assertEquals(message, restored!!.messageId)
                    assertEquals(VoiceDraftPhase.ENQUEUE_PENDING, restored.phase)
                    assertEquals(file.canonicalFile, restored.localPath.canonicalFile)
                }

                // Delivery consumes the entry: the next recovery finds nothing
                // left to send, so a reconnect can never double-deliver it.
                store.clear(account, thread)
                assertNull(store.restore(account, thread))
            } finally {
                scope.cancel()
                file.delete()
                dir.deleteRecursively()
                storeFile.delete()
            }
        }
}
