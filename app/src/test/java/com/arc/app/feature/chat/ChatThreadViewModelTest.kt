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
import com.arc.app.feature.chat.domain.Conversation
import com.arc.app.feature.chat.domain.Message
import com.arc.app.feature.chat.domain.MessageDraft
import com.arc.app.feature.chat.domain.MessageStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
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

        /** Real backend keeps the client uuid — echo the draft as the acked row. */
        var echoOnSend = false
        var markReadResult: AppResult<Unit> = AppResult.Success(Unit)
        var blockResult: AppResult<Unit> = AppResult.Success(Unit)
        var reportResult: AppResult<Unit> = AppResult.Success(Unit)
        val calls = mutableListOf<String>()
        val sentDrafts = mutableListOf<MessageDraft>()

        /** C3: voice inserts recorded; null result = echo success. */
        var voiceInsertResult: AppResult<Message>? = null
        val voiceInserts = mutableListOf<com.arc.app.feature.chat.data.VoiceMessageInsert>()

        /** Step 7: first send blocks on [sendRelease] — exposes queue ordering. */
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

        override suspend fun insertVoiceMessage(
            message: com.arc.app.feature.chat.data.VoiceMessageInsert,
        ): AppResult<Message> {
            calls += "voiceInsert:${message.id}"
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

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun viewModel(
        fake: FakeRepository,
        realtime: ChatRealtimeSource = FakeRealtime(),
    ) = ChatThreadViewModel(
        repository = fake,
        realtimeSource = realtime,
        savedStateHandle = SavedStateHandle(
            mapOf(ChatThreadViewModel.ARG_CONVERSATION_ID to "c1"),
        ),
        context = context,
        voiceSendFlow = com.arc.app.feature.chat.data.VoiceSendFlow(FakeVoiceStorageGateway()),
    )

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
