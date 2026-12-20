package com.arc.app.feature.chat

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.arc.app.core.domain.AppError
import com.arc.app.core.domain.AppResult
import com.arc.app.core.domain.ScreenEvent
import com.arc.app.feature.chat.data.ChatOutboundEvent
import com.arc.app.feature.chat.data.ChatRealtimeEvent
import com.arc.app.feature.chat.data.ChatRealtimeSource
import com.arc.app.feature.chat.data.ChatRepository
import com.arc.app.feature.chat.domain.Conversation
import com.arc.app.feature.chat.domain.Message
import com.arc.app.feature.chat.domain.MessageDraft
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
 * SCR-16 ViewModel contract (docs/04 §E, FR-CH-03): inbox load/error/retry,
 * V1-lite query + unread filter, row navigation to `chat/{id}`, silent
 * refresh on re-entry. Robolectric — the VM resolves strings.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class ChatInboxViewModelTest {

    private class FakeRepository : ChatRepository {
        var inboxResult: AppResult<List<Conversation>> = AppResult.Success(emptyList())
        val calls = mutableListOf<String>()

        override fun currentUserId(): String? = "me"

        /** Step 7: parks the fetch until the test releases it (coalescing). */
        var inboxGate: CompletableDeferred<Unit>? = null

        override suspend fun getInbox(): AppResult<List<Conversation>> {
            calls += "inbox"
            val gate = inboxGate
            if (gate != null) {
                inboxGate = null
                gate.await()
            }
            return inboxResult
        }

        override suspend fun getConversation(conversationId: String): AppResult<Conversation> =
            AppResult.Failure(AppError.Unknown)

        override suspend fun getMessages(
            conversationId: String,
            beforeCreatedAt: Long?,
            afterCreatedAt: Long?,
            limit: Int,
        ): AppResult<List<Message>> = AppResult.Failure(AppError.Unknown)

        override suspend fun ensureConversation(peerId: String): AppResult<Conversation> =
            AppResult.Failure(AppError.Unknown)

        override suspend fun sendMessage(draft: MessageDraft): AppResult<Message> =
            AppResult.Failure(AppError.Unknown)

        override suspend fun insertVoiceMessage(
            message: com.arc.app.feature.chat.data.VoiceMessageInsert,
        ): AppResult<Message> = AppResult.Failure(AppError.Unknown)

        override suspend fun markRead(conversationId: String): AppResult<Unit> =
            AppResult.Failure(AppError.Unknown)

        override suspend fun blockUser(peerId: String): AppResult<Unit> =
            AppResult.Failure(AppError.Unknown)

        override suspend fun report(
            reportedId: String,
            contextType: String,
            contextId: String?,
        ): AppResult<Unit> = AppResult.Failure(AppError.Unknown)
    }

    private fun conversation(
        id: String = "c1",
        name: String = "Adam",
        username: String = "adam.dev",
        unread: Int = 0,
        preview: String = "See you at the match",
    ) = Conversation(
        id = id,
        peerId = "u-$id",
        peerName = name,
        peerUsername = username,
        preview = preview,
        lastMessageAt = System.currentTimeMillis(),
        unreadCount = unread,
    )

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    /** Step 7 fake: records the inbox subscription, pushes change signals. */
    private class FakeRealtime : ChatRealtimeSource {
        var observeCount = 0
        var cleanedUp = false
        private val _events = MutableSharedFlow<Unit>(extraBufferCapacity = 8)

        suspend fun push() {
            _events.emit(Unit)
        }

        override fun observeConversation(conversationId: String): Flow<ChatRealtimeEvent> =
            emptyFlow()

        override suspend fun kickConnection() = Unit

        override suspend fun publish(event: ChatOutboundEvent) = Unit

        override fun observeInboxUpdates(): Flow<Unit> {
            observeCount += 1
            return flow {
                try {
                    _events.collect { emit(it) }
                } finally {
                    cleanedUp = true
                }
            }
        }
    }

    private fun viewModel(
        fake: FakeRepository,
        realtime: ChatRealtimeSource = FakeRealtime(),
    ) = ChatInboxViewModel(
        repository = fake,
        realtimeSource = realtime,
        context = context,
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
    fun `initial load maps inbox rows into ui state`() = runTest {
        val fake = FakeRepository().apply {
            inboxResult = AppResult.Success(listOf(conversation(unread = 2)))
        }
        val state = viewModel(fake).uiState.value

        assertFalse(state.isLoading)
        assertNull(state.error)
        assertEquals(1, state.conversations.size)
        assertEquals("Adam", state.conversations[0].name)
        assertEquals(2, state.conversations[0].unreadCount)
        assertEquals(listOf("inbox"), fake.calls)
    }

    @Test
    fun `load failure surfaces error and retry recovers`() = runTest {
        val fake = FakeRepository().apply {
            inboxResult = AppResult.Failure(AppError.Network)
        }
        val vm = viewModel(fake)
        assertEquals(AppError.Network, vm.uiState.value.error)

        fake.inboxResult = AppResult.Success(listOf(conversation()))
        vm.onIntent(ChatInboxIntent.Retry)

        val state = vm.uiState.value
        assertNull(state.error)
        assertEquals(1, state.conversations.size)
        assertEquals(2, fake.calls.size)
    }

    @Test
    fun `open conversation navigates to the thread route`() = runTest {
        val fake = FakeRepository()
        val vm = viewModel(fake)
        val received = mutableListOf<ScreenEvent>()
        backgroundScope.launch(Dispatchers.Unconfined) { vm.events.collect { received += it } }

        vm.onIntent(ChatInboxIntent.OpenConversation("c1"))

        assertEquals(listOf(ScreenEvent.Navigate("chat/c1")), received)
    }

    @Test
    fun `query filter matches name and username case-insensitively`() = runTest {
        val fake = FakeRepository().apply {
            inboxResult = AppResult.Success(
                listOf(
                    conversation(id = "c1", name = "Adam", username = "adam.dev"),
                    conversation(id = "c2", name = "Momi", username = "momi.k"),
                ),
            )
        }
        val vm = viewModel(fake)

        vm.onIntent(ChatInboxIntent.QueryChanged("ADAM"))
        assertEquals(listOf("c1"), vm.uiState.value.conversations.map { it.id })

        vm.onIntent(ChatInboxIntent.QueryChanged("momi"))
        assertEquals(listOf("c2"), vm.uiState.value.conversations.map { it.id })

        vm.onIntent(ChatInboxIntent.ClearSearch)
        assertEquals(2, vm.uiState.value.conversations.size)
    }

    @Test
    fun `unread filter keeps only rows with a badge`() = runTest {
        val fake = FakeRepository().apply {
            inboxResult = AppResult.Success(
                listOf(
                    conversation(id = "c1", unread = 3),
                    conversation(id = "c2", unread = 0),
                ),
            )
        }
        val vm = viewModel(fake)

        vm.onIntent(ChatInboxIntent.FilterChanged(ChatInboxFilter.UNREAD))
        assertEquals(listOf("c1"), vm.uiState.value.conversations.map { it.id })

        vm.onIntent(ChatInboxIntent.FilterChanged(ChatInboxFilter.ALL))
        assertEquals(2, vm.uiState.value.conversations.size)
    }

    @Test
    fun `silent refresh reloads without flashing the loading state`() = runTest {
        val fake = FakeRepository().apply {
            inboxResult = AppResult.Success(listOf(conversation()))
        }
        val vm = viewModel(fake)

        vm.onIntent(ChatInboxIntent.Refresh)

        assertFalse(vm.uiState.value.isLoading)
        assertEquals(listOf("inbox", "inbox"), fake.calls)
    }

    @Test
    fun `app resume silently refreshes the inbox`() = runTest {
        val fake = FakeRepository().apply {
            inboxResult = AppResult.Success(listOf(conversation(unread = 5)))
        }
        val vm = viewModel(fake)

        vm.onResumed() // Step 6: background→foreground hook (docs/09 §5a)

        assertEquals(listOf("inbox", "inbox"), fake.calls)
        assertFalse(vm.uiState.value.isLoading)
        assertEquals(1, vm.uiState.value.conversations.size)
    }

    // ── Phase 5 Step 7 — live updates + single-flight loads (scope 3) ───────

    @Test
    fun `live message events coalesce into one trailing refresh`() = runTest {
        val fake = FakeRepository().apply {
            inboxResult = AppResult.Success(listOf(conversation()))
        }
        val realtime = FakeRealtime()
        val vm = viewModel(fake, realtime)

        assertEquals(1, fake.calls.size) // initial load

        val gate = CompletableDeferred<Unit>()
        fake.inboxGate = gate
        realtime.push() // fetch #2 starts and parks on the gate
        realtime.push() // coalesced → one pending run
        realtime.push()
        assertEquals(2, fake.calls.size)

        gate.complete(Unit)
        advanceUntilIdle()

        // init + gated fetch + exactly ONE trailing run (not one per event)
        assertEquals(3, fake.calls.size)
        assertFalse(vm.uiState.value.isLoading)
    }

    @Test
    fun `inbox subscription starts once and cleans up when the viewmodel clears`() = runTest {
        val realtime = FakeRealtime()
        val vm = viewModel(FakeRepository(), realtime)

        assertEquals(1, realtime.observeCount)
        assertFalse(realtime.cleanedUp)

        vm.viewModelScope.cancel()
        assertTrue(realtime.cleanedUp)
    }
}
