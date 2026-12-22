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
import com.arc.app.feature.chat.data.ChatSyncState
import com.arc.app.feature.chat.data.VoiceMessageInsert
import com.arc.app.feature.chat.data.VoiceSendFlow
import com.arc.app.feature.chat.domain.Conversation
import com.arc.app.feature.chat.domain.Message
import com.arc.app.feature.chat.domain.MessageDraft
import com.arc.app.feature.chat.domain.MessageStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import com.arc.app.feature.chat.voice.AudioPlaybackController
import com.arc.app.feature.chat.voice.AudioPlayerEngine
import com.arc.app.feature.chat.voice.CapturedRecording
import com.arc.app.feature.chat.voice.RecorderController
import com.arc.app.feature.chat.voice.VoiceApplicationScope
import com.arc.app.feature.chat.voice.VoiceCacheEvictionResult
import com.arc.app.feature.chat.voice.VoiceCacheFailure
import com.arc.app.feature.chat.voice.VoiceCacheResult
import com.arc.app.feature.chat.voice.VoiceDraftMetadata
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
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ARC-2 / ARC-6 (Phase 9 QA) — chaos scenarios at the ViewModel level with a
 * shared in-memory backend: simultaneous multi-account sends converge with
 * zero duplicates (ARC-6), and offline-queued sends flush in order when the
 * connection returns LIVE (ARC-2). No network, no production DB.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class ChatThreadChaosQaTest {

    /** Thread-safe fake server: assigns epoch-based timestamps in arrival order. */
    private class SharedBackend {
        private val lock = Any()
        private var seq = 0L
        private val base = System.currentTimeMillis()
        val rows = mutableListOf<Message>()
        val insertLog = mutableListOf<String>()
        var online = true
        var insertGate: CompletableDeferred<Unit>? = null
        var entered = 0
        var expectedEntries = Int.MAX_VALUE
        var allEntered: CompletableDeferred<Unit>? = null

        suspend fun insert(draft: MessageDraft): AppResult<Message> {
            synchronized(lock) {
                entered++
                if (entered == expectedEntries) allEntered?.complete(Unit)
            }
            insertGate?.await()
            return synchronized(lock) {
                if (!online) {
                    AppResult.Failure(AppError.Network)
                } else {
                    insertLog += draft.id
                    val row = Message(
                        id = draft.id,
                        conversationId = draft.conversationId,
                        senderId = draft.senderId,
                        body = draft.body,
                        createdAt = base + ++seq,
                        status = MessageStatus.SENT,
                    )
                    rows += row
                    AppResult.Success(row)
                }
            }
        }
    }

    private class ChaosRepository(
        private val userId: String,
        private val backend: SharedBackend,
        private val peerId: String,
        private val peerName: String,
    ) : ChatRepository {
        val markReadCalls = mutableListOf<String>()

        override fun currentUserId(): String? = userId

        override suspend fun getInbox(): AppResult<List<Conversation>> =
            AppResult.Failure(AppError.Unknown)

        override suspend fun getConversation(conversationId: String): AppResult<Conversation> =
            AppResult.Success(
                Conversation(
                    id = conversationId,
                    peerId = peerId,
                    peerName = peerName,
                    peerUsername = peerId,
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
        ): AppResult<List<Message>> {
            val all = synchronized(backend) { backend.rows.toList() }
                .filter { it.conversationId == conversationId }
            val page = when {
                afterCreatedAt != null -> all.filter { it.createdAt > afterCreatedAt }
                    .sortedBy { it.createdAt }
                beforeCreatedAt != null -> all.filter { it.createdAt < beforeCreatedAt }
                    .sortedByDescending { it.createdAt }
                else -> all.sortedByDescending { it.createdAt }
            }
            return AppResult.Success(page.take(limit))
        }

        override suspend fun ensureConversation(peerId: String): AppResult<Conversation> =
            AppResult.Success(
                Conversation(
                    id = "c-$userId-$peerId",
                    peerId = peerId,
                    peerName = peerName,
                    peerUsername = peerId,
                    preview = null,
                    lastMessageAt = null,
                    unreadCount = 0,
                ),
            )

        override suspend fun sendMessage(draft: MessageDraft): AppResult<Message> =
            backend.insert(draft)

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
            markReadCalls += conversationId
            return AppResult.Success(Unit)
        }

        override suspend fun blockUser(peerId: String): AppResult<Unit> =
            AppResult.Success(Unit)

        override suspend fun report(
            reportedId: String,
            contextType: String,
            contextId: String?,
        ): AppResult<Unit> = AppResult.Success(Unit)
    }

    private class ChaosRealtime : ChatRealtimeSource {
        private val _events = MutableSharedFlow<ChatRealtimeEvent>(extraBufferCapacity = 64)
        val published = mutableListOf<ChatOutboundEvent>()

        suspend fun push(event: ChatRealtimeEvent) = _events.emit(event)

        override fun observeConversation(conversationId: String): Flow<ChatRealtimeEvent> = _events

        override suspend fun kickConnection() = Unit

        override suspend fun publish(event: ChatOutboundEvent) {
            published += event
        }

        override fun observeInboxUpdates(): Flow<Unit> = emptyFlow()
    }

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    // Minimal collaborators mirroring ChatThreadViewModelTest's fakes — the
    // merged ViewModel constructor requires the voice stack even for text tests.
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

    private fun vm(
        repo: ChaosRepository,
        rt: ChaosRealtime,
        convId: String,
    ): ChatThreadViewModel {
        val recorderEngine = FakeRecorderEngine()
        return ChatThreadViewModel(
            repository = repo,
            realtimeSource = rt,
            voiceSendFlow = VoiceSendFlow(FakeVoiceStorageGateway()),
            savedStateHandle = SavedStateHandle(
                mapOf(ChatThreadViewModel.ARG_CONVERSATION_ID to convId),
            ),
            context = context,
            draftRepository = FakeDraftRepository(context.cacheDir),
            voiceLifecycle = FakeVoiceLifecycle(),
            voicePlaybackCache = FakeVoicePlaybackCache(),
            recorderController = RecorderController(recorderEngine),
            recorderEngine = recorderEngine,
            playbackController = AudioPlaybackController(FakePlayer()),
            voiceApplicationScope = VoiceApplicationScope(),
        )
    }

    private fun ChatThreadViewModel.bubbles(): List<ChatMessageUi> =
        uiState.value.dayGroups.flatMap { it.messages }

    private fun ChatThreadViewModel.typeAndSend(text: String) {
        onIntent(ChatThreadIntent.InputChanged(text))
        onIntent(ChatThreadIntent.Send)
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // ── ARC-6: simultaneous multi-account sends ─────────────────────────────

    @Test
    fun `three accounts sending simultaneously converge without duplicates`() = runTest {
        val backend = SharedBackend()
        val rtA = ChaosRealtime(); val rtB = ChaosRealtime(); val rtC = ChaosRealtime()
        val vmA = vm(ChaosRepository("user-a", backend, "user-b", "Bee"), rtA, "c-ab")
        val vmB = vm(ChaosRepository("user-b", backend, "user-a", "Ay"), rtB, "c-ab")
        val vmC = vm(ChaosRepository("user-c", backend, "user-a", "Ay"), rtC, "c-ac")
        advanceUntilIdle()

        backend.insertGate = CompletableDeferred()
        backend.expectedEntries = 3
        backend.allEntered = CompletableDeferred()
        repeat(4) { vmA.typeAndSend("a$it") }
        repeat(4) { vmB.typeAndSend("b$it") }
        vmC.typeAndSend("c0"); vmC.typeAndSend("c1")
        advanceUntilIdle()

        // One in-flight server insert per account — the sends truly overlap.
        assertEquals(3, backend.entered)
        backend.insertGate!!.complete(Unit)
        advanceUntilIdle()

        assertEquals(10, backend.insertLog.size)
        assertEquals(10, backend.insertLog.toSet().size)

        // Realtime echo storm: every c-ab row delivered twice, reversed order.
        val rowsAB = backend.rows.filter { it.conversationId == "c-ab" }
            .sortedBy { it.createdAt }
        for (row in rowsAB.reversed() + rowsAB) {
            rtA.push(ChatRealtimeEvent.MessageUpsert(row))
            rtB.push(ChatRealtimeEvent.MessageUpsert(row))
        }
        advanceUntilIdle()

        val expected = rowsAB.map { it.id }
        assertEquals(expected, vmA.bubbles().map { it.id })
        assertEquals(expected, vmB.bubbles().map { it.id })
        assertEquals(2, vmC.bubbles().size)
    }

    @Test
    fun `out of order duplicate echoes never duplicate or reorder bubbles`() = runTest {
        val backend = SharedBackend()
        val rt = ChaosRealtime()
        val vm = vm(ChaosRepository("user-a", backend, "user-b", "Bee"), rt, "c-ab")
        advanceUntilIdle()

        val base = System.currentTimeMillis()
        fun row(id: String, seq: Long) = Message(
            id = id, conversationId = "c-ab", senderId = "user-b",
            body = "body-$id", createdAt = base + seq, status = MessageStatus.SENT,
        )
        val m1 = row("m1", 1); val m2 = row("m2", 2); val m3 = row("m3", 3)
        for (r in listOf(m3, m1, m2, m1, m3)) {
            rt.push(ChatRealtimeEvent.MessageUpsert(r))
        }
        advanceUntilIdle()

        assertEquals(listOf("m1", "m2", "m3"), vm.bubbles().map { it.id })
    }

    @Test
    fun `read receipts flip only from peer and mark-read is per account`() = runTest {
        val backend = SharedBackend()
        val rt = ChaosRealtime()
        val repoA = ChaosRepository("user-a", backend, "user-b", "Bee")
        val vmA = vm(repoA, rt, "c-ab")
        advanceUntilIdle()
        assertEquals(listOf("c-ab"), repoA.markReadCalls)

        vmA.typeAndSend("hello")
        advanceUntilIdle()
        val sent = vmA.bubbles().single()
        assertEquals(StatusGlyph.SENT, sent.status)
        val createdAt = backend.rows.single().createdAt

        // A third party's read broadcast must not flip our ticks.
        rt.push(ChatRealtimeEvent.PeerRead("user-c", createdAt + 60_000))
        advanceUntilIdle()
        assertEquals(StatusGlyph.SENT, vmA.bubbles().single().status)

        // The actual peer's read receipt flips SENT -> READ.
        rt.push(ChatRealtimeEvent.PeerRead("user-b", createdAt + 60_000))
        advanceUntilIdle()
        assertEquals(StatusGlyph.READ, vmA.bubbles().single().status)
    }

    // ── ARC-2: offline queue + reconnect flush ──────────────────────────────

    @Test
    fun `offline sends are retained and flush in order on reconnect`() = runTest {
        val backend = SharedBackend().apply { online = false }
        val rt = ChaosRealtime()
        val vmA = vm(ChaosRepository("user-a", backend, "user-b", "Bee"), rt, "c-ab")
        advanceUntilIdle()
        rt.push(ChatRealtimeEvent.Connection(ChatSyncState.OFFLINE))
        advanceUntilIdle()
        assertEquals(ChatSyncState.OFFLINE, vmA.syncState.value)

        vmA.typeAndSend("one"); vmA.typeAndSend("two"); vmA.typeAndSend("three")
        advanceUntilIdle()

        val queued = vmA.bubbles()
        assertEquals(3, queued.size)
        assertTrue(queued.all { it.isFailed })
        val queuedIds = queued.map { it.id }
        assertTrue(backend.insertLog.isEmpty())

        // Reconnect: sync flips LIVE -> the VM sweeps network-failed rows.
        backend.online = true
        rt.push(ChatRealtimeEvent.Connection(ChatSyncState.LIVE))
        advanceUntilIdle()

        assertEquals(ChatSyncState.LIVE, vmA.syncState.value)
        assertEquals(queuedIds, backend.insertLog)
        val flushed = vmA.bubbles()
        assertEquals(queuedIds, flushed.map { it.id })
        assertTrue(flushed.none { it.isFailed })
        assertFalse(flushed.any { it.status == StatusGlyph.NONE && it.isFailed })

        // Server echoes after the flush must not duplicate the retried rows.
        for (row in backend.rows.toList()) {
            rt.push(ChatRealtimeEvent.MessageUpsert(row))
        }
        advanceUntilIdle()
        assertEquals(queuedIds, vmA.bubbles().map { it.id })
    }
}
