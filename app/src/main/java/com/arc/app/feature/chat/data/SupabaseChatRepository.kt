package com.arc.app.feature.chat.data

import com.arc.app.core.domain.AppError
import com.arc.app.core.domain.AppResult
import com.arc.app.core.domain.toAppError
import com.arc.app.feature.chat.domain.Conversation
import com.arc.app.feature.chat.domain.Message
import com.arc.app.feature.chat.domain.MessageDraft
import com.arc.app.feature.chat.domain.MessageStatus
import com.arc.app.feature.chat.domain.VoiceAudio
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.rpc
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** `chat_inbox()` row (D7). */
@Serializable
private data class InboxRow(
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("peer_id") val peerId: String,
    @SerialName("peer_name") val peerName: String,
    @SerialName("peer_username") val peerUsername: String,
    @SerialName("preview") val preview: String? = null,
    @SerialName("last_message_at") val lastMessageAt: String? = null,
    @SerialName("unread_count") val unreadCount: Long = 0,
)

@Serializable
private data class ConversationRow(
    @SerialName("id") val id: String,
    @SerialName("user_a") val userA: String,
    @SerialName("user_b") val userB: String,
    @SerialName("user_a_last_read_at") val userALastReadAt: String? = null,
    @SerialName("user_b_last_read_at") val userBLastReadAt: String? = null,
)

/** Insert payload — client supplies the uuid (works with or without default). */
@Serializable
private data class ConversationInsert(
    @SerialName("id") val id: String,
    @SerialName("user_a") val userA: String,
    @SerialName("user_b") val userB: String,
)

@Serializable
internal data class MessageRow(
    @SerialName("id") val id: String,
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("sender_id") val senderId: String,
    @SerialName("body") val body: String?,
    @SerialName("created_at") val createdAt: String,
    @SerialName("audio_url") val audioUrl: String? = null,
    @SerialName("audio_duration_ms") val audioDurationMs: Int? = null,
    @SerialName("audio_peaks") val audioPeaks: List<Int>? = null,
)

/** Insert payload — `created_at` comes from the server default (docs/09 §4). */
@Serializable
private data class MessageInsert(
    @SerialName("id") val id: String,
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("sender_id") val senderId: String,
    @SerialName("body") val body: String,
)

@Serializable
internal data class VoiceMessageInsertRow(
    @SerialName("id") val id: String,
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("sender_id") val senderId: String,
    @SerialName("body") val body: String?,
    @SerialName("audio_url") val audioUrl: String,
    @SerialName("audio_duration_ms") val audioDurationMs: Int,
    @SerialName("audio_peaks") val audioPeaks: List<Int>,
)

/** Explicit voice-only insert projection; text rows continue to use [MessageInsert]. */
internal fun VoiceMessageInsert.toInsertRow(): VoiceMessageInsertRow = VoiceMessageInsertRow(
    id = id,
    conversationId = conversationId,
    senderId = senderId,
    body = null,
    audioUrl = audio.url,
    audioDurationMs = audio.durationMs,
    audioPeaks = audio.peaks,
)

/** Retry-safe conflict resolution: only an observed existing row counts as success. */
internal suspend fun reconcileVoiceInsertConflict(
    fetchById: suspend () -> AppResult<Message>,
): AppResult<Message> = when (val existing = fetchById()) {
    is AppResult.Success -> existing
    is AppResult.Failure -> if (existing.error == AppError.Unknown) {
        AppResult.Failure(AppError.Http(409))
    } else existing
}

@Serializable
private data class ProfileRow(
    @SerialName("display_name") val displayName: String,
    @SerialName("username") val username: String,
)

@Serializable
private data class BlockRow(
    @SerialName("blocker_id") val blockerId: String,
    @SerialName("blocked_id") val blockedId: String,
)

@Serializable
private data class ReportRow(
    @SerialName("reporter_id") val reporterId: String,
    @SerialName("reported_id") val reportedId: String,
    @SerialName("reason") val reason: String,
    @SerialName("context_type") val contextType: String,
    @SerialName("context_id") val contextId: String? = null,
)

/**
 * Live Supabase implementation (docs/06 A4, docs/09 §6). RLS is the security
 * boundary; every call maps throwables to [AppError] at this edge.
 */
@Singleton
class SupabaseChatRepository @Inject constructor(
    private val supabase: SupabaseClient,
) : ChatRepository {

    override fun currentUserId(): String? = supabase.auth.currentUserOrNull()?.id

    override suspend fun getConversation(conversationId: String): AppResult<Conversation> =
        try {
            val row = supabase.from("conversations").select {
                filter { eq("id", conversationId) }
            }.decodeSingleOrNull<ConversationRow>()
                ?: return AppResult.Failure(AppError.Unknown)
            val me = currentUserId() ?: return AppResult.Failure(AppError.Unknown)
            val peerId = if (row.userA == me) row.userB else row.userA
            conversationWithProfile(row, peerId)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            AppResult.Failure(t.toAppError())
        }

    override suspend fun getInbox(): AppResult<List<Conversation>> = try {
        val result = supabase.postgrest.rpc(
            function = "chat_inbox",
            parameters = kotlinx.serialization.json.JsonObject(emptyMap()),
        )
        val rows = result.decodeList<InboxRow>()
        AppResult.Success(rows.map { it.toDomain() })
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        AppResult.Failure(t.toAppError())
    }

    override suspend fun getMessages(
        conversationId: String,
        beforeCreatedAt: Long?,
        afterCreatedAt: Long?,
        limit: Int,
    ): AppResult<List<Message>> = try {
        val rows = supabase.from("messages").select(columns = MESSAGE_COLUMNS) {
            filter {
                eq("conversation_id", conversationId)
                if (beforeCreatedAt != null) {
                    lt("created_at", isoFormat.format(Date(beforeCreatedAt)))
                }
                if (afterCreatedAt != null) {
                    gt("created_at", isoFormat.format(Date(afterCreatedAt)))
                }
            }
            // Backfill pages walk forward (keyset ASC); history walks back.
            order(
                "created_at",
                if (afterCreatedAt != null) Order.ASCENDING else Order.DESCENDING,
            )
            limit(limit.toLong())
        }.decodeList<MessageRow>()
        AppResult.Success(rows.map { it.toDomain() })
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        AppResult.Failure(t.toAppError())
    }

    override suspend fun ensureConversation(peerId: String): AppResult<Conversation> {
        val me = supabase.auth.currentUserOrNull()?.id
            ?: return AppResult.Failure(AppError.Unknown)
        val a = minOf(me, peerId)
        val b = maxOf(me, peerId)
        return try {
            val inserted = supabase.from("conversations")
                .insert(
                    ConversationInsert(
                        id = java.util.UUID.randomUUID().toString(),
                        userA = a,
                        userB = b,
                    ),
                ) { select() }
                .decodeSingleOrNull<ConversationRow>()
            val row = inserted ?: return existingOrFailed(a, b, peerId)
            conversationWithProfile(row, peerId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Unique violation (canonical pair) or race → read the existing row.
            existingOrFailed(a, b, peerId)
        }
    }

    private suspend fun existingOrFailed(
        a: String,
        b: String,
        peerId: String,
    ): AppResult<Conversation> = try {
        val existing = supabase.from("conversations").select {
            filter {
                eq("user_a", a)
                eq("user_b", b)
            }
        }.decodeSingleOrNull<ConversationRow>()
        if (existing == null) {
            AppResult.Failure(AppError.Unknown)
        } else {
            conversationWithProfile(existing, peerId)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        AppResult.Failure(t.toAppError())
    }

    private suspend fun conversationWithProfile(
        row: ConversationRow,
        peerId: String,
    ): AppResult<Conversation> = try {
        val profile = supabase.from("profiles").select {
            filter { eq("id", peerId) }
        }.decodeSingleOrNull<ProfileRow>()
        // Step 6: peer's last-read column seeds READ receipts on open.
        val peerLastReadAt = (if (row.userA == peerId) row.userALastReadAt else row.userBLastReadAt)
            ?.let(::parseIso8601)
        AppResult.Success(
            Conversation(
                id = row.id,
                peerId = peerId,
                peerName = profile?.displayName.orEmpty(),
                peerUsername = profile?.username.orEmpty(),
                preview = null,
                lastMessageAt = null,
                unreadCount = 0,
                peerLastReadAt = peerLastReadAt,
            ),
        )
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        AppResult.Failure(t.toAppError())
    }

    override suspend fun sendMessage(draft: MessageDraft): AppResult<Message> = try {
        val row = supabase.from("messages")
            .insert(
                MessageInsert(
                    id = draft.id,
                    conversationId = draft.conversationId,
                    senderId = draft.senderId,
                    body = draft.body,
                ),
            ) { select() }
            .decodeSingleOrNull<MessageRow>()
            ?: return AppResult.Failure(AppError.Unknown)
        AppResult.Success(row.toDomain())
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        // D5 trigger raises `rate_limit_exceeded` (P0001) — surfaced as 429
        // for the inline snackbar (FR-CH-06), everything else maps normally.
        when {
            t.message?.contains("rate_limit_exceeded") == true ->
                AppResult.Failure(AppError.Http(429))
            // Unique-id conflict: the row already exists (a retry after a
            // lost ack) — treat as idempotent success (Phase 5 Step 3).
            (t as? RestException)?.statusCode == 409 -> fetchMessageById(draft.id)
            else -> AppResult.Failure(t.toAppError())
        }
    }

    override suspend fun insertVoiceMessage(message: VoiceMessageInsert): AppResult<Message> = try {
        val row = supabase.from("messages").insert(message.toInsertRow()) { select() }
            .decodeSingleOrNull<MessageRow>()
            ?: return AppResult.Failure(AppError.Unknown)
        AppResult.Success(row.toDomain())
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        when {
            t.message?.contains("rate_limit_exceeded") == true -> AppResult.Failure(AppError.Http(429))
            (t as? RestException)?.statusCode == 409 ->
                reconcileVoiceInsertConflict { fetchMessageById(message.id) }
            else -> AppResult.Failure(t.toAppError())
        }
    }

    private suspend fun fetchMessageById(id: String): AppResult<Message> = try {
        val row = supabase.from("messages")
            .select(columns = MESSAGE_COLUMNS) { filter { eq("id", id) } }
            .decodeSingleOrNull<MessageRow>()
        if (row != null) AppResult.Success(row.toDomain())
        else AppResult.Failure(AppError.Unknown)
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        AppResult.Failure(t.toAppError())
    }

    override suspend fun markRead(conversationId: String): AppResult<Unit> = try {
        supabase.postgrest.rpc(
            function = "mark_conversation_read",
            parameters = mapOf("p_conversation" to conversationId),
        )
        AppResult.Success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        AppResult.Failure(t.toAppError())
    }

    override suspend fun blockUser(peerId: String): AppResult<Unit> = try {
        val me = supabase.auth.currentUserOrNull()?.id
            ?: return AppResult.Failure(AppError.Unknown)
        supabase.from("blocks").insert(BlockRow(blockerId = me, blockedId = peerId))
        AppResult.Success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        AppResult.Failure(t.toAppError())
    }

    override suspend fun report(
        reportedId: String,
        contextType: String,
        contextId: String?,
    ): AppResult<Unit> = try {
        val me = supabase.auth.currentUserOrNull()?.id
            ?: return AppResult.Failure(AppError.Unknown)
        supabase.from("reports").insert(
            ReportRow(
                reporterId = me,
                reportedId = reportedId,
                reason = "other",
                contextType = contextType,
                contextId = contextId,
            ),
        )
        AppResult.Success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        AppResult.Failure(t.toAppError())
    }

    private fun InboxRow.toDomain(): Conversation = Conversation(
        id = conversationId,
        peerId = peerId,
        peerName = peerName,
        peerUsername = peerUsername,
        preview = preview,
        lastMessageAt = lastMessageAt?.let { parseIso8601(it) },
        unreadCount = unreadCount.toInt(),
    )

}

internal fun MessageRow.toDomain(): Message = Message(
    id = id,
    conversationId = conversationId,
    senderId = senderId,
    body = body,
    createdAt = parseIso8601(createdAt) ?: 0L,
    status = MessageStatus.SENT, // row exists → delivered; READ derived in mapper
    audio = audioUrl?.let { key ->
        VoiceAudio(
            url = key,
            durationMs = requireNotNull(audioDurationMs) { "voice row missing audio_duration_ms" },
            peaks = requireNotNull(audioPeaks) { "voice row missing audio_peaks" },
        )
    },
)

/** Explicit selection for history/backfill and retry-by-id; includes all voice columns. */
internal val MESSAGE_COLUMN_NAMES = listOf(
    "id", "conversation_id", "sender_id", "body", "created_at",
    "audio_url", "audio_duration_ms", "audio_peaks",
)
private val MESSAGE_COLUMNS = Columns.list(*MESSAGE_COLUMN_NAMES.toTypedArray())

/** ISO-8601 with zone — tolerant of sub-second precision (pure, tested). */
internal fun parseIso8601(raw: String): Long? {
    if (raw.isEmpty()) return null
    // Normalize >3 fraction digits so SSS matches; require FULL consumption
    // (SDF would otherwise accept a prefix in the local zone) + strict mode.
    val normalized = raw.replace(Regex("(\\.\\d{3})\\d+"), "$1")
    val patterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
    )
    for (pattern in patterns) {
        val sdf = SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }
        val position = java.text.ParsePosition(0)
        val parsed = sdf.parse(normalized, position)
        if (parsed != null && position.index == normalized.length) return parsed.time
    }
    return null
}

private val isoFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", Locale.US)
