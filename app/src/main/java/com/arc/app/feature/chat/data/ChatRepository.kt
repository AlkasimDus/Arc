package com.arc.app.feature.chat.data

import com.arc.app.core.domain.AppResult
import com.arc.app.feature.chat.domain.Conversation
import com.arc.app.feature.chat.domain.Message
import com.arc.app.feature.chat.domain.MessageDraft
import com.arc.app.feature.chat.domain.VoiceAudio

/**
 * Voice-row insert payload (freeze §2 — signature frozen exactly; canonical
 * implementation owned by C1 completion, PENDING-04).
 */
data class VoiceMessageInsert(
    val id: String,
    val conversationId: String,
    val senderId: String,
    val audio: VoiceAudio,
)

/**
 * Chat data boundary (docs/09 §6, Phase 4). Live implementation talks to
 * Supabase (`chat_inbox`, `mark_conversation_read`, `conversations`,
 * `messages`, `blocks`, `reports`); tests substitute fakes.
 */
interface ChatRepository {

    /** Signed-in user id for senders/status — null when signed out. */
    fun currentUserId(): String?

    /** Inbox projection: peer profile + preview + unread, blocked excluded. */
    suspend fun getInbox(): AppResult<List<Conversation>>

    /** Header data for one thread: peer profile + ids (docs/04 SCR-17). */
    suspend fun getConversation(conversationId: String): AppResult<Conversation>

    /**
     * One page of thread history, newest-first from the server.
     * @param beforeCreatedAt epoch-ms cursor — null = newest page (open).
     * @param afterCreatedAt epoch-ms cursor — non-null = only rows strictly
     *   newer, oldest-first (Step 5 keyset backfill); null = no lower bound.
     */
    suspend fun getMessages(
        conversationId: String,
        beforeCreatedAt: Long?,
        afterCreatedAt: Long? = null,
        limit: Int = PAGE_SIZE,
    ): AppResult<List<Message>>

    /**
     * Ensure the canonical pair conversation exists (FR-CH-01 create-on-first
     * message): INSERT ordered pair, unique-violation → SELECT existing.
     */
    suspend fun ensureConversation(peerId: String): AppResult<Conversation>

    /** Insert [draft] with its client UUID — idempotent retry on failure. */
    suspend fun sendMessage(draft: MessageDraft): AppResult<Message>

    /**
     * Voice branch (freeze §2, OD-4 B): insert the voice row only — the
     * object upload/verify half is `VoiceSendFlow`'s job, the caller here
     * exposes exactly this one insert. [VoiceMessageInsert.id] is the stable
     * client UUID allocated at recording start (idempotent retry).
     */
    suspend fun insertVoiceMessage(message: VoiceMessageInsert): AppResult<Message>

    /** `mark_conversation_read` RPC — clears the inbox unread badge (§6). */
    suspend fun markRead(conversationId: String): AppResult<Unit>

    /** Insert a `blocks` row (FR-CH-04) — server hides the pair both ways. */
    suspend fun blockUser(peerId: String): AppResult<Unit>

    /**
     * Insert a `reports` row (FR-CH-05). V1 confirm-only dialog submits the
     * neutral reason `other`; reason picker lands with the moderation step.
     */
    suspend fun report(
        reportedId: String,
        contextType: String,
        contextId: String?,
    ): AppResult<Unit>

    companion object {
        const val PAGE_SIZE = 50
    }
}
