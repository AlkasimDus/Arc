package com.arc.app.feature.friendmatch.data.session

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

sealed interface SessionSignal {
    /** The channel is live; anything that happened before this point must be refetched. */
    data object Subscribed : SessionSignal

    /** The session row changed. Carries only the write's `updated_at`, or null if it was unreadable. */
    data class Changed(val updatedAtMicros: Long?) : SessionSignal
}

class SessionRealtimeDropped : Exception("Session channel is no longer live")

/** One connection attempt per collection. The flow always ends by throwing when the channel drops. */
fun interface SessionRealtimeSource {
    fun signals(sessionId: String): Flow<SessionSignal>
}

/**
 * `postgres_changes` on the caller's `fm_sessions` row. RLS decides whether anything arrives.
 *
 * Events are only a prompt to refetch, so no row data is kept and the response DTO stays the single
 * source of truth. The socket is shared with chat: this class only ever touches its own channel.
 */
class SupabaseSessionRealtimeSource(
    private val supabase: SupabaseClient,
) : SessionRealtimeSource {

    override fun signals(sessionId: String): Flow<SessionSignal> = channelFlow {
        val channel = supabase.channel("fm-session-$sessionId")
        try {
            val changes = channel.postgresChangeFlow<PostgresAction.Update>(schema = "public") {
                table = "fm_sessions"
                filter = "session_id=eq.$sessionId"
            }
            launch {
                changes.collect { action ->
                    val updatedAt = (action.record["updated_at"] as? JsonPrimitive)?.contentOrNull
                    send(SessionSignal.Changed(updatedAt?.let(::parseTimestampMicros)))
                }
            }
            launch {
                // The server can refuse the subscription after the channel itself has joined.
                channel.systemFlow().first { it.status == "error" }
                throw SessionRealtimeDropped()
            }
            withTimeoutOrNull(SUBSCRIBE_TIMEOUT_MS) { channel.subscribe(blockUntilSubscribed = true) }
                ?: throw SessionRealtimeDropped()
            send(SessionSignal.Subscribed)
            combine(supabase.realtime.status, channel.status) { socket, joined ->
                socket == Realtime.Status.CONNECTED && joined == RealtimeChannel.Status.SUBSCRIBED
            }.first { live -> !live }
            throw SessionRealtimeDropped()
        } finally {
            withContext(NonCancellable) {
                withTimeoutOrNull(CLEANUP_TIMEOUT_MS) { runCatching { channel.unsubscribe() } }
                withTimeoutOrNull(CLEANUP_TIMEOUT_MS) { runCatching { supabase.realtime.removeChannel(channel) } }
            }
        }
    }

    private companion object {
        const val SUBSCRIBE_TIMEOUT_MS = 15_000L
        const val CLEANUP_TIMEOUT_MS = 3_000L
    }
}
