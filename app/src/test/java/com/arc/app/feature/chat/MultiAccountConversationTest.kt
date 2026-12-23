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
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

/**
 * ARC-6 — Simultaneous Multi-Account & Race Condition tests (Linear ARC-6):
 * three accounts sending into the same conversation at once render exactly
 * one bubble per message in canonical (createdAt, id) order even when the
 * realtime stream redelivers rows, read receipts flip exactly the owner's
 * bubbles and leave other accounts untouched, and concurrent voice drafts
 * from three accounts never collide or leak across account keys.
 *
 * Scope note: voice message row ingestion (audio upload → messages row) is
 * the C3 integration leg (fail-closed handoff at HEAD) — the durable
 * multi-account voice draft layer is verified here.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class MultiAccountConversationTest {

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
    fun `three accounts bursting simultaneously render every message once in canonical order`() =
        runTest {
            val fake = FakeRepository()
            val realtime = FakeRealtime()
            val vm = viewModel(fake, realtime)

            val base = 1_700_000_000_000L
            val senders = listOf("acc-a", "acc-b", "acc-c")
            // Contiguous per-account timestamps: canonical order groups each
            // account's rows together, while the yield-interleaved producers
            // below deliver them round-robin — arrival order ≠ render order.
            val burst = buildList {
                senders.forEachIndexed { index, sender ->
                    repeat(3) { n ->
                        add(
                            serverMessage(
                                id = "$sender-$n",
                                sender = sender,
                                body = "$sender msg $n",
                                createdAt = base + index * 3 + n,
                            ),
                        )
                    }
                }
            }

            // Three producers delivering "at the same time" — each account's
            // rows race round-robin into the shared stream, then redeliver
            // their first row (realtime redelivery is a duplicate event).
            senders.forEach { sender ->
                launch {
                    burst.filter { it.senderId == sender }.forEach { message ->
                        realtime.push(ChatRealtimeEvent.MessageUpsert(message))
                        yield()
                    }
                    realtime.push(
                        ChatRealtimeEvent.MessageUpsert(
                            burst.first { it.senderId == sender },
                        ),
                    )
                }
            }
            advanceUntilIdle()

            val rendered = vm.uiState.value.dayGroups.flatMap { it.messages }
            // Zero duplicates despite the redelivered events.
            assertEquals(9, rendered.size)
            assertEquals(9, rendered.map { it.id }.toSet().size)
            // Canonical order (createdAt, id) regardless of arrival interleaving.
            val expectedIds = burst
                .sortedWith(compareBy({ it.createdAt }, { it.id }))
                .map { it.id }
            assertEquals(expectedIds, rendered.map { it.id })
            // All three accounts are represented, none treated as outgoing.
            assertTrue(rendered.none { it.isOutgoing })
            assertTrue(rendered.any { it.id.startsWith("acc-a") })
            assertTrue(rendered.any { it.id.startsWith("acc-b") })
            assertTrue(rendered.any { it.id.startsWith("acc-c") })
            // Incoming bubbles never render a receipt tick.
            assertTrue(rendered.all { it.status == StatusGlyph.NONE })
        }

    @Test
    fun `read receipt after a three-account burst flips exactly the owner's bubbles`() = runTest {
        val fake = FakeRepository()
        val realtime = FakeRealtime()
        val vm = viewModel(fake, realtime)

        // Interleaved: me, acc-a, me, acc-b — alternating senders keep every
        // bubble group-last so its receipt glyph is visible.
        listOf(
            serverMessage(id = "mine-0", sender = "me", body = "mine zero", createdAt = 1_700_000_000_100L),
            serverMessage(id = "acc-a", sender = "acc-a", body = "a says", createdAt = 1_700_000_000_101L),
            serverMessage(id = "mine-1", sender = "me", body = "mine one", createdAt = 1_700_000_000_102L),
            serverMessage(id = "acc-b", sender = "acc-b", body = "b says", createdAt = 1_700_000_000_103L),
        ).forEach { realtime.push(ChatRealtimeEvent.MessageUpsert(it)) }
        advanceUntilIdle()

        fun statusOf(id: String): StatusGlyph =
            vm.uiState.value.dayGroups.flatMap { it.messages }.first { it.id == id }.status

        // Peer reads up to 1001: my first bubble flips, the later one waits.
        realtime.push(ChatRealtimeEvent.PeerRead(userId = "peer-1", at = 1_700_000_000_101L))
        advanceUntilIdle()
        assertEquals(StatusGlyph.READ, statusOf("mine-0"))
        assertEquals(StatusGlyph.SENT, statusOf("mine-1"))
        // Other accounts' bubbles never gain my receipt tick.
        assertEquals(StatusGlyph.NONE, statusOf("acc-a"))
        assertEquals(StatusGlyph.NONE, statusOf("acc-b"))

        // A later receipt covers the rest of my messages.
        realtime.push(ChatRealtimeEvent.PeerRead(userId = "peer-1", at = 1_700_000_000_104L))
        advanceUntilIdle()
        assertEquals(StatusGlyph.READ, statusOf("mine-0"))
        assertEquals(StatusGlyph.READ, statusOf("mine-1"))
        assertEquals(StatusGlyph.NONE, statusOf("acc-a"))
        assertEquals(StatusGlyph.NONE, statusOf("acc-b"))

        // A receipt from anyone other than the conversation peer is ignored.
        realtime.push(ChatRealtimeEvent.PeerRead(userId = "intruder", at = 1_700_000_000_999L))
        advanceUntilIdle()
        assertEquals(StatusGlyph.READ, statusOf("mine-0"))
        assertEquals(StatusGlyph.READ, statusOf("mine-1"))
        assertTrue(
            vm.uiState.value.dayGroups.flatMap { it.messages }.none { it.isOutgoing && it.status == StatusGlyph.SENT },
        )
    }

    @Test
    fun `concurrent voice drafts from three accounts never collide or leak across keys`() =
        runTest {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val storeFile =
                context.preferencesDataStoreFile("arc6-accounts-${System.nanoTime()}")
            val preferences = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { storeFile },
            )
            val dir = File(context.cacheDir, "voice-drafts-arc6-${System.nanoTime()}")
                .apply { mkdirs() }
            val thread = "33333333-3333-4333-8333-333333333333"
            val store = VoiceDraftStore(
                preferences,
                dir,
                VoiceKeyValidatorModule.provideVoiceKeyValidator(),
            ) { 1_500L }

            val accounts = listOf(
                "aaaaaaaa-1111-4111-8111-111111111111",
                "bbbbbbbb-2222-4222-8222-222222222222",
                "cccccccc-3333-4333-8333-333333333333",
            )
            val messages = listOf(
                "11111111-aaaa-4aaa-8aaa-aaaaaaaaaaaa",
                "22222222-bbbb-4bbb-8bbb-bbbbbbbbbbbb",
                "33333333-cccc-4ccc-8ccc-cccccccccccc",
            )
            val files = accounts.mapIndexed { index, account ->
                File(File(File(dir, account), thread), "${messages[index]}.m4a")
                    .apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(1, 2, 3)) }
            }
            val drafts = accounts.mapIndexed { index, account ->
                VoiceDraftMetadata(
                    accountId = account,
                    conversationId = thread,
                    messageId = messages[index],
                    localPath = files[index],
                    startedAtMs = 123456L,
                    durationMs = 1500,
                    peaks = listOf(2, 1000),
                    phase = VoiceDraftPhase.ENQUEUE_PENDING,
                )
            }
            try {
                // Three accounts saving "at the same time" into the shared
                // store — join (not advanceUntilIdle) so the waits span the
                // real Dispatchers.IO hops inside DataStore while the three
                // saves still run concurrently.
                drafts.map { draft -> launch { store.save(draft) } }.joinAll()

                // Each account recovers exactly its own draft — no cross-talk.
                accounts.forEachIndexed { index, account ->
                    val restored = store.restore(account, thread)
                    assertNotNull(restored)
                    assertEquals(account, restored!!.accountId)
                    assertEquals(messages[index], restored.messageId)
                    assertEquals(
                        files[index].canonicalFile,
                        restored.localPath.canonicalFile,
                    )
                }

                // A duplicate save of one account's draft (redelivered capture
                // outcome) keeps the single-slot guarantee: still one entry.
                launch { store.save(drafts[0]) }.join()
                val again = store.restore(accounts[0], thread)
                assertNotNull(again)
                assertEquals(messages[0], again!!.messageId)
                // The other accounts' entries are untouched by it.
                assertEquals(messages[1], store.restore(accounts[1], thread)!!.messageId)
                assertEquals(messages[2], store.restore(accounts[2], thread)!!.messageId)
            } finally {
                scope.cancel()
                files.forEach { it.delete() }
                dir.deleteRecursively()
                storeFile.delete()
            }
        }
}
