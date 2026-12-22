package com.arc.app.security

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.arc.app.core.domain.AppError
import com.arc.app.core.domain.AppResult
import com.arc.app.feature.chat.ChatThreadIntent
import com.arc.app.feature.chat.ChatThreadViewModel
import com.arc.app.feature.chat.FakeVoiceStorageGateway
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
import com.arc.app.feature.chat.domain.RecordedVoiceDraft
import com.arc.app.feature.chat.VoiceSendState
import com.arc.app.feature.chat.domain.isValidVoiceKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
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

/**
 * ARC-9 — adversarial security penetration suite (Agent 7).
 *
 * Layer 1 (static contract): the in-repo migration 005 is parsed and every
 * authorization-relevant statement is pinned — SECURITY DEFINER search_path
 * pinning, auth.uid()-derived RPC identity, REVOKE/GRANT shape, private
 * voice-bucket policies, payload-exclusivity constraints. Live rival-token
 * runtime denial tests are NOT possible from this sandbox (no authorized
 * non-prod env / test users; the Supabase connector runs as postgres and
 * cannot impersonate anon/authenticated) — see evidence doc. The live ACL
 * drift found under ARC-4/ARC-5 (anon EXECUTE surviving in the real DB) is a
 * known residual risk: these tests pin the *file* intent; runtime proof
 * remains an open item, not claimed here.
 *
 * Layer 2 (client spoofing): the ViewModel must stamp senderId from the
 * session account — never from peer/intent input — must refuse sends while
 * signed out, and must reject crafted voice storage keys (path traversal)
 * before any upload/insert.
 */
class ChatSecurityPenetrationTest {

    // ── SQL file access (Gradle test working dir = app module) ─────────────

    private fun repoFile(relativePath: String): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            val candidate = File(dir, relativePath)
            if (candidate.exists()) return candidate
            dir = dir?.parentFile
        }
        error("repo file not found walking up from ${System.getProperty("user.dir")}: $relativePath")
    }

    private fun normalized(relativePath: String): String =
        repoFile(relativePath).readText()
            .lowercase()
            .replace(Regex("\\s+"), " ")

    private val migration005: String
        get() = normalized("supabase/migrations/20261218000001_005_chat_v1.sql")

    /** Normalized body of one `CREATE OR REPLACE FUNCTION public.<name>` block. */
    private fun functionBlock(sql: String, name: String): String {
        val marker = "create or replace function public.$name"
        val start = sql.indexOf(marker)
        assertTrue("function $name missing from migration 005", start >= 0)
        val next = sql.indexOf("create or replace function", start + marker.length)
        return if (next >= 0) sql.substring(start, next) else sql.substring(start)
    }

    // ── Layer 1: migration 005 contract ────────────────────────────────────

    @Test
    fun `every security definer function pins search_path to public`() {
        val sql = migration005
        val definerCount = Regex("security definer").findAll(sql).count()
        val pinnedCount = Regex("set search_path = public").findAll(sql).count()
        assertTrue("expected >=3 SECURITY DEFINER functions, found $definerCount", definerCount >= 3)
        assertEquals(definerCount, pinnedCount)
    }

    @Test
    fun `rate-limit trigger function cannot be invoked directly by clients`() {
        val sql = migration005
        val block = functionBlock(sql, "enforce_send_rate")
        assertTrue(block.contains("revoke all on function public.enforce_send_rate() from public"))
        assertFalse(
            "trigger function must never be granted to a login role",
            sql.contains("grant execute on function public.enforce_send_rate"),
        )
        assertTrue(sql.contains("before insert on public.messages"))
        assertTrue(block.contains("raise exception 'rate_limit_exceeded'"))
        assertTrue(block.contains("interval '60 seconds'"))
    }

    @Test
    fun `mark_conversation_read derives identity from auth_uid and rejects non-members`() {
        val block = functionBlock(migration005, "mark_conversation_read")
        // Signature takes only the conversation — no caller-supplied user id to spoof.
        val signature = block.substringBefore("returns void")
        assertTrue(signature.contains("p_conversation uuid"))
        assertFalse("RPC must not accept a user id parameter", signature.contains("user uuid"))
        assertFalse(signature.contains("p_user"))
        // Membership enforced against auth.uid(); non-members fail closed.
        assertTrue(block.contains("(user_a = auth.uid() or user_b = auth.uid())"))
        assertTrue(block.contains("raise exception 'not_a_member'"))
        // Only the caller's own side is advanced.
        assertTrue(block.contains("case when user_a = auth.uid() then now()"))
        assertTrue(block.contains("case when user_b = auth.uid() then now()"))
    }

    @Test
    fun `chat_inbox returns only the caller's conversations`() {
        val block = functionBlock(migration005, "chat_inbox")
        assertTrue(block.contains("me uuid := auth.uid()"))
        assertTrue(block.contains("where (c.user_a = me or c.user_b = me)"))
        // Preview + unread probes stay inside the caller's conversation rows.
        assertTrue(block.contains("where m.conversation_id = c.id"))
        assertTrue(block.contains("m.sender_id <> me"))
        assertTrue(block.contains("not exists"))
        assertTrue(block.contains("public.blocks"))
    }

    @Test
    fun `chat rpc execute grants exclude anon in migration intent`() {
        val sql = migration005
        assertTrue(sql.contains("revoke all on function public.mark_conversation_read(uuid) from public"))
        assertTrue(sql.contains("revoke all on function public.chat_inbox() from public"))
        assertTrue(sql.contains("grant execute on function public.mark_conversation_read(uuid) to authenticated"))
        assertTrue(sql.contains("grant execute on function public.chat_inbox() to authenticated"))
        assertFalse("migration 005 must not grant anon anything", sql.contains("to anon"))
    }

    @Test
    fun `voice bucket is private with member-read and owner-write only`() {
        val sql = migration005
        assertTrue(sql.contains("('chat-audio', 'chat-audio', false)"))
        assertEquals("exactly two storage policies expected", 2, Regex("create policy").findAll(sql).count())
        // Read: authenticated members only, folder segment must be their conversation.
        assertTrue(sql.contains("storage.foldername(name))[1] in ("))
        assertTrue(sql.contains("user_a = auth.uid() or user_b = auth.uid()"))
        // Write: object owner must be the caller.
        assertTrue(sql.contains("owner = auth.uid()"))
        // No UPDATE/DELETE storage policies — destructive verbs denied by absence.
        assertFalse(sql.contains("for update"))
        assertFalse(sql.contains("for delete"))
    }

    @Test
    fun `no permissive true policies and payload exclusivity constraints hold`() {
        val sql = migration005
        assertFalse(sql.contains("using (true)"))
        assertFalse(sql.contains("with check (true)"))
        assertTrue(sql.contains("messages_body_audio_exclusive"))
        assertTrue(sql.contains("messages_audio_duration_check"))
        assertTrue(sql.contains("between 1000 and 60000"))
    }

    @Test
    fun `arc hardening draft migration stays marked not applied`() {
        val draft = repoFile("supabase/migrations/20261222000001_arc4_arc5_acl_hardening.sql").readText()
        assertTrue(draft.contains("NOT APPLIED"))
    }

    // ── Layer 2: voice key adversarial matrix (pure validator) ─────────────

    @Test
    fun `voice key validator accepts only canonical conversation-scoped keys`() {
        assertTrue(isValidVoiceKey("3f8a2c1e-0000-4000-8000-000000000001/9b1d4c2e-1111-4111-8111-222222222222.m4a"))
        assertTrue(isValidVoiceKey("3F8A2C1E-0000-4000-8000-000000000001/9B1D4C2E-1111-4111-8111-222222222222.m4a"))
    }

    @Test
    fun `voice key validator rejects traversal and shape attacks`() {
        val attacks = listOf(
            "c-ab/msg-1.m4a",     // right shape, non-UUID segments
            "../secret.m4a",
            "c-ab/../../secret.m4a",
            "c-ab/../msg.m4a",
            "/c-ab/msg.m4a",
            "c-ab/msg",            // no suffix
            "c-ab/msg.mp3",        // wrong suffix
            "c-ab/msg.m4a/extra",  // trailing segment
            "c-ab//msg.m4a",       // empty segment
            "msg.m4a",             // no folder
            "/msg.m4a",
            "c-ab/.m4a",           // empty message id
            "",
        )
        for (attack in attacks) {
            assertFalse("must reject: '$attack'", isValidVoiceKey(attack))
        }
    }
}

/**
 * Client-side spoofing: sender identity always comes from the session.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class ChatSenderSpoofingTest {

    private class SpyRepository(var userId: String?) : ChatRepository {
        val textDrafts = mutableListOf<MessageDraft>()
        val voiceInserts = mutableListOf<VoiceMessageInsert>()

        override fun currentUserId(): String? = userId

        override suspend fun getInbox(): AppResult<List<Conversation>> =
            AppResult.Failure(AppError.Unknown)

        override suspend fun getConversation(conversationId: String): AppResult<Conversation> =
            AppResult.Success(
                Conversation(
                    id = conversationId,
                    peerId = "peer-victim",
                    peerName = "Peer",
                    peerUsername = "peer",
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
            getConversation("c-spoof")

        override suspend fun sendMessage(draft: MessageDraft): AppResult<Message> {
            textDrafts += draft
            return AppResult.Success(
                Message(
                    id = draft.id,
                    conversationId = draft.conversationId,
                    senderId = draft.senderId,
                    body = draft.body,
                    createdAt = System.currentTimeMillis(),
                    status = MessageStatus.SENT,
                ),
            )
        }

        override suspend fun insertVoiceMessage(message: VoiceMessageInsert): AppResult<Message> {
            voiceInserts += message
            return AppResult.Success(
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

    private class SpyRealtime : ChatRealtimeSource {
        private val events = MutableSharedFlow<ChatRealtimeEvent>(extraBufferCapacity = 16)

        override fun observeConversation(conversationId: String): Flow<ChatRealtimeEvent> = events

        override suspend fun kickConnection() = Unit

        override suspend fun publish(event: ChatOutboundEvent) = Unit

        override fun observeInboxUpdates(): Flow<Unit> = emptyFlow()
    }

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

    private class FakeDraftRepository(private val root: File) : VoiceDraftRepository {
        var stored: VoiceDraftMetadata? = null

        override fun createRecordingFile(
            accountId: String,
            conversationId: String,
            messageId: String,
        ): File =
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
            }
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

    private class FakeVoicePlaybackCache : VoicePlaybackCache {
        override suspend fun resolve(accountId: String, objectKey: String): VoiceCacheResult =
            VoiceCacheResult.Failed(VoiceCacheFailure.SESSION_CLOSED)

        override suspend fun evictAccount(accountId: String): VoiceCacheEvictionResult =
            VoiceCacheEvictionResult.Cleared
    }

    private val convId = "3f8a2c1e-0000-4000-8000-000000000001"
    private val msgId = "9b1d4c2e-1111-4111-8111-222222222222"
    private var drafts: FakeDraftRepository? = null

    private fun vm(repo: SpyRepository, gateway: FakeVoiceStorageGateway): ChatThreadViewModel {
        val recorderEngine = FakeRecorderEngine()
        val drafts = FakeDraftRepository(context.cacheDir)
        this.drafts = drafts
        return ChatThreadViewModel(
            repository = repo,
            realtimeSource = SpyRealtime(),
            voiceSendFlow = VoiceSendFlow(gateway),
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

    private fun tempDraft(messageId: String): RecordedVoiceDraft {
        val file = File.createTempFile("voice-spoof-", ".m4a")
        file.writeBytes(byteArrayOf(1, 2, 3))
        file.deleteOnExit()
        val draft = RecordedVoiceDraft(
            conversationId = convId,
            messageId = messageId,
            localFile = file,
            durationMs = 5_000,
            startedAtMs = 1_700_000_000_000L,
            peaks = listOf(1, 2, 3),
        )
        // Merged transmitVoice requires the persisted journal entry first.
        drafts?.stored = VoiceDraftMetadata(
            accountId = "me-session",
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

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `text send stamps sender from session never from peer`() = runTest {
        val repo = SpyRepository("me-session")
        val viewModel = vm(repo, FakeVoiceStorageGateway())
        advanceUntilIdle()

        viewModel.onIntent(ChatThreadIntent.InputChanged("forged sender attempt"))
        viewModel.onIntent(ChatThreadIntent.Send)
        advanceUntilIdle()

        assertEquals(1, repo.textDrafts.size)
        assertEquals("me-session", repo.textDrafts.single().senderId)
    }

    @Test
    fun `voice insert stamps sender from session and scopes storage key to conversation`() = runTest {
        val repo = SpyRepository("me-session")
        val gateway = FakeVoiceStorageGateway()
        val viewModel = vm(repo, gateway)
        advanceUntilIdle()

        val accepted = viewModel.enqueueVoiceDraft(tempDraft("msg-1"))
        assertTrue(accepted)
        viewModel.uiState.first { it.voiceSendStates["msg-1"] is VoiceSendState.Sent }

        assertEquals(1, repo.voiceInserts.size)
        assertEquals("me-session", repo.voiceInserts.single().senderId)
        // foldername(name)[1] == conversationId is what the member-read policy checks.
        assertEquals(listOf("c-spoof/msg-1.m4a"), gateway.uploadCalls)
    }

    @Test
    fun `signed out voice enqueue is refused before upload or insert`() = runTest {
        val repo = SpyRepository(null)
        val gateway = FakeVoiceStorageGateway()
        val viewModel = vm(repo, gateway)
        advanceUntilIdle()

        assertFalse(viewModel.enqueueVoiceDraft(tempDraft("msg-1")))
        advanceUntilIdle()
        assertTrue(repo.voiceInserts.isEmpty())
        assertTrue(gateway.uploadCalls.isEmpty())
    }

    @Test
    fun `crafted traversal voice draft is refused before upload or insert`() = runTest {
        val repo = SpyRepository("me-session")
        val gateway = FakeVoiceStorageGateway()
        val viewModel = vm(repo, gateway)
        advanceUntilIdle()

        assertFalse(viewModel.enqueueVoiceDraft(tempDraft("../escape")))
        advanceUntilIdle()
        assertTrue(repo.voiceInserts.isEmpty())
        assertTrue(gateway.uploadCalls.isEmpty())
    }
}
