package com.arc.app.feature.chat.data

import com.arc.app.feature.chat.domain.Message
import com.arc.app.feature.chat.domain.MessageStatus
import com.arc.app.feature.chat.domain.VoiceAudio
import com.arc.app.feature.chat.domain.validateVoice
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.broadcast
import io.github.jan.supabase.realtime.broadcastFlow
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonPrimitive
import javax.inject.Inject
import javax.inject.Singleton

// ── Phase 5 Step 2 — reliable realtime subscriptions (docs/09 §5) ───────────

/** Connection state of the conversation channel, surfaced for the thread UI. */
enum class ChatSyncState { CONNECTING, LIVE, OFFLINE }

/** Events pushed by [ChatRealtimeSource] for one conversation. */
sealed interface ChatRealtimeEvent {
    /** A row landed in `messages` (insert echo or peer send). */
    data class MessageUpsert(val message: Message) : ChatRealtimeEvent

    /** A row left `messages` (moderation delete — old PK only). */
    data class MessageDeleted(val messageId: String) : ChatRealtimeEvent

    /** Channel subscription state changed. */
    data class Connection(val state: ChatSyncState) : ChatRealtimeEvent

    /** Step 6: peer marked the conversation read on one of their devices. */
    data class PeerRead(val userId: String, val at: Long) : ChatRealtimeEvent

    /** Step 6: peer is composing (docs/09 §5 — never persisted). */
    data class PeerTyping(val userId: String) : ChatRealtimeEvent
}

/** Outbound same-channel broadcasts (Step 6 — docs/09 §5 mechanisms). */
sealed interface ChatOutboundEvent {
    /** Peer should flip my bubbles to READ at [at] (their device clock). */
    data class Read(val at: Long) : ChatOutboundEvent

    /** I am composing — peer shows the typing indicator ~3 s. */
    data object Typing : ChatOutboundEvent
}

/** Wire payloads for the channel's public `read`/`typing` broadcasts. */
@Serializable
internal data class ReadBroadcast(val userId: String, val at: Long)

@Serializable
internal data class TypingBroadcast(val userId: String)

/**
 * Live-update seam for [com.arc.app.feature.chat.ChatThreadViewModel] —
 * fakeable in JVM tests (Phase 5 Step 2). One instance per conversation
 * observation; the flow subscribes on collection and cleans up on cancel.
 */
interface ChatRealtimeSource {
    fun observeConversation(conversationId: String): Flow<ChatRealtimeEvent>

    /**
     * Step 6 — resume kick: run one reconnect check immediately instead of
     * waiting for the supervisor's next poll (app foreground / screen return).
     */
    suspend fun kickConnection()

    /** Step 6 — best-effort outbound broadcast; no-op without a live channel. */
    suspend fun publish(event: ChatOutboundEvent)

    /**
     * Step 7 (scope 3): inbox-wide change signal — emits once per `messages`
     * INSERT the signed-in user can read (RLS-scoped server-side; payload is
     * a bare Unit — no rows, no ids). The inbox coalesces these into a
     * `chat_inbox()` refetch. Subscribes on collection, cleans up on cancel.
     */
    fun observeInboxUpdates(): Flow<Unit>
}

/**
 * Supabase realtime implementation (docs/09 §5): topic
 * `realtime:conversation-{id}` (the realtime lib prefixes `realtime:`),
 * `postgres_changes` INSERT/DELETE on `messages` filtered by conversation,
 * socket + channel status mapped to [ChatSyncState] (Step 4), supervised
 * auto-reconnect while the screen holds the subscription.
 *
 * Lifecycle: collecting subscribes the channel; cancelling the collector
 * unsubscribes and removes it under [NonCancellable] so a leaving screen
 * always tears the subscription down (safe cleanup, even mid-cancel).
 */
@Singleton
class SupabaseRealtimeChatSource @Inject constructor(
    private val supabase: SupabaseClient,
) : ChatRealtimeSource {

    /** Active channel while a collector holds it (Step 6 kick/publish seam). */
    @Volatile
    private var activeChannel: RealtimeChannel? = null

    override suspend fun kickConnection() {
        val channel = activeChannel ?: return
        val action = nextReconnectAction(supabase.realtime.status.value, channel.status.value)
        runCatching {
            when (action) {
                ReconnectAction.CONNECT -> supabase.realtime.connect()
                ReconnectAction.RESUBSCRIBE -> channel.subscribe()
                ReconnectAction.NONE -> Unit
            }
        }
    }

    override suspend fun publish(event: ChatOutboundEvent) {
        val channel = activeChannel ?: return
        val me = supabase.auth.currentUserOrNull()?.id ?: return
        runCatching {
            when (event) {
                is ChatOutboundEvent.Read ->
                    channel.broadcast("read", ReadBroadcast(userId = me, at = event.at))
                ChatOutboundEvent.Typing ->
                    channel.broadcast("typing", TypingBroadcast(userId = me))
            }
        }
    }

    override fun observeInboxUpdates(): Flow<Unit> = channelFlow {
        val me = supabase.auth.currentUserOrNull()?.id ?: return@channelFlow
        val channel = supabase.channel(inboxChannelId(me))
        launch {
            // No table filter: RLS delivers only rows this user can SELECT —
            // conversation isolation is enforced server-side, never here.
            channel.postgresChangeFlow<PostgresAction.Insert>(schema = "public") {
                table = TABLE_MESSAGES
            }.collect { send(Unit) }
        }
        try {
            channel.subscribe()
            awaitClose { /* cancelled by collector — finally cleans up */ }
        } finally {
            withContext(NonCancellable) {
                runCatching { channel.unsubscribe() }
                runCatching { supabase.realtime.removeChannel(channel) }
            }
        }
    }

    override fun observeConversation(conversationId: String): Flow<ChatRealtimeEvent> =
        channelFlow {
            val channel = supabase.channel(realtimeChannelId(conversationId))
            activeChannel = channel
            val filter = "conversation_id=eq.$conversationId"

            launch {
                channel.postgresChangeFlow<PostgresAction.Insert>(schema = "public") {
                    table = TABLE_MESSAGES
                    this.filter = filter
                }.collect { action ->
                    val message = insertToMessage(action.record) ?: return@collect
                    send(ChatRealtimeEvent.MessageUpsert(message))
                }
            }
            launch {
                channel.postgresChangeFlow<PostgresAction.Delete>(schema = "public") {
                    table = TABLE_MESSAGES
                    this.filter = filter
                }.collect { action ->
                    val id = action.oldRecord.string("id") ?: return@collect
                    send(ChatRealtimeEvent.MessageDeleted(id))
                }
            }
            // Step 4: socket + channel combined — a dead socket never reads LIVE.
            launch {
                combine(channel.status, supabase.realtime.status) { channelState, socketState ->
                    mapSyncState(socketState, channelState)
                }.distinctUntilChanged().collect { state ->
                    send(ChatRealtimeEvent.Connection(state))
                }
            }
            // Step 6: same-channel broadcasts (docs/09 §5) — read receipts +
            // typing across the peer's devices. Public payloads only (ids +
            // timestamps), never message content.
            launch {
                channel.broadcastFlow<ReadBroadcast>(BROADCAST_READ).collect { payload ->
                    send(ChatRealtimeEvent.PeerRead(payload.userId, payload.at))
                }
            }
            launch {
                channel.broadcastFlow<TypingBroadcast>(BROADCAST_TYPING).collect { payload ->
                    send(ChatRealtimeEvent.PeerTyping(payload.userId))
                }
            }
            // Step 4: supervised auto-reconnect (library + capped kicks).
            launch { superviseReconnect(channel) }

            try {
                channel.subscribe()
                awaitClose { /* cancelled by collector — finally cleans up */ }
            } finally {
                withContext(NonCancellable) {
                    runCatching { channel.unsubscribe() }
                    runCatching { supabase.realtime.removeChannel(channel) }
                    if (activeChannel === channel) activeChannel = null
                }
            }
        }

    /**
     * Step 4 — disconnection recovery. The realtime library already
     * reconnects on heartbeat/socket errors (mutex-guarded `connect()`),
     * but it can stall (loop dead after session loss) or exhaust channel
     * rejoin attempts (`maxAttempts`). This supervisor polls at
     * [RECONNECT_POLL_MS] and kicks `connect()`/`subscribe()` with the
     * capped-then-cooled-down cadence of [shouldReconnectKick] — controlled
     * retry that never spins and never gives up while the screen is open.
     */
    private suspend fun superviseReconnect(channel: RealtimeChannel) {
        var consecutive = 0
        while (true) {
            delay(RECONNECT_POLL_MS)
            val action = nextReconnectAction(supabase.realtime.status.value, channel.status.value)
            if (action == ReconnectAction.NONE) {
                consecutive = 0
                continue
            }
            if (shouldReconnectKick(consecutive)) {
                runCatching {
                    when (action) {
                        ReconnectAction.CONNECT -> supabase.realtime.connect()
                        ReconnectAction.RESUBSCRIBE -> channel.subscribe()
                        ReconnectAction.NONE -> Unit
                    }
                }
            }
            consecutive++
        }
    }
}

private const val TABLE_MESSAGES = "messages"

/** Step 6: broadcast event types on the conversation channel. */
internal const val BROADCAST_READ = "read"
internal const val BROADCAST_TYPING = "typing"

/** Channel id passed to `supabase.channel` (lib adds the `realtime:` prefix). */
internal fun realtimeChannelId(conversationId: String): String =
    "conversation-$conversationId"

/** Step 7: per-user inbox change channel (unique topic per signed-in user). */
internal fun inboxChannelId(userId: String): String = "inbox-$userId"

// ── Phase 5 Step 4 — disconnection detection + auto-reconnect (pure) ────────

/** Socket + channel status → connection state (pure, unit-tested). */
internal fun mapSyncState(socket: Realtime.Status, channel: RealtimeChannel.Status): ChatSyncState =
    when (socket) {
        // A dead socket never reads LIVE, even if the channel status is stale.
        Realtime.Status.DISCONNECTED -> ChatSyncState.OFFLINE
        Realtime.Status.CONNECTING -> ChatSyncState.CONNECTING
        Realtime.Status.CONNECTED ->
            if (channel == RealtimeChannel.Status.SUBSCRIBED) {
                ChatSyncState.LIVE
            } else {
                ChatSyncState.CONNECTING
            }
    }

/** Recovery move for one supervisor tick (pure, unit-tested). */
internal enum class ReconnectAction { NONE, CONNECT, RESUBSCRIBE }

internal fun nextReconnectAction(
    socket: Realtime.Status,
    channel: RealtimeChannel.Status,
): ReconnectAction = when {
    socket == Realtime.Status.DISCONNECTED -> ReconnectAction.CONNECT
    socket == Realtime.Status.CONNECTING -> ReconnectAction.NONE
    channel == RealtimeChannel.Status.UNSUBSCRIBED -> ReconnectAction.RESUBSCRIBE
    else -> ReconnectAction.NONE
}

internal const val RECONNECT_POLL_MS = 5_000L
internal const val RECONNECT_ATTEMPT_CAP = 6
internal const val RECONNECT_COOLDOWN_POLLS = 6

/**
 * Controlled retry: kick every poll for the first [RECONNECT_ATTEMPT_CAP]
 * consecutive unhealthy ticks, then only once per [RECONNECT_COOLDOWN_POLLS]
 * ticks (30 s) — recovery continues indefinitely without spinning.
 */
internal fun shouldReconnectKick(consecutive: Int): Boolean =
    consecutive < RECONNECT_ATTEMPT_CAP ||
        (consecutive - RECONNECT_ATTEMPT_CAP) % RECONNECT_COOLDOWN_POLLS == 0

/**
 * `postgres_changes` INSERT record → domain [Message]. Returns null when the
 * payload is incomplete (poison rows are skipped, never crash the stream).
 */
internal fun insertToMessage(record: JsonObject): Message? {
    val id = record.string("id") ?: return null
    val conversationId = record.string("conversation_id") ?: return null
    val senderId = record.string("sender_id") ?: return null
    val body = record.string("body")
    val audioUrl = record.string("audio_url")
    val audio = if (audioUrl != null) {
        val durationMs = record.string("audio_duration_ms")?.toIntOrNull() ?: return null
        val peaks = record.intList("audio_peaks") ?: return null
        if (audioUrl != "$conversationId/$id.m4a") return null
        if (validateVoice(durationMs, 0L, peaks, audioUrl) != null) return null
        VoiceAudio(url = audioUrl, durationMs = durationMs, peaks = peaks)
    } else {
        null
    }
    // Preserve XOR semantics: text rows need a body; voice rows have NULL body
    // plus complete audio metadata. Malformed/ambiguous rows remain poison-skipped.
    if ((body == null) == (audio == null)) return null
    val createdAt = record.string("created_at")?.let(::parseIso8601) ?: return null
    return Message(
        id = id,
        conversationId = conversationId,
        senderId = senderId,
        body = body,
        createdAt = createdAt,
        status = MessageStatus.SENT,
        audio = audio,
    )
}

private fun JsonObject.intList(key: String): List<Int>? {
    val elements = this[key] as? kotlinx.serialization.json.JsonArray ?: return null
    return elements.map { element ->
        runCatching { element.jsonPrimitive.content.toInt() }.getOrNull() ?: return null
    }
}

private fun JsonObject.string(key: String): String? {
    val element = this[key] ?: return null
    if (element is JsonNull) return null
    return runCatching { element.jsonPrimitive.content }.getOrNull()
}
