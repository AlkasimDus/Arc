package com.arc.app.feature.friendmatch.data

import java.util.UUID

/**
 * ARC-21 (Agent 3): offline-safe push-token unlink queue.
 *
 * Kotlin mirror of `supabase/functions/_shared/token-unlink-queue.mjs`.
 * Logout must make local state unusable immediately, even offline, so
 * deactivation requests are queued locally (never in a URL) and flushed
 * against `fm_deactivate_push_token` when connectivity/auth returns.
 * Entries are deduplicated per (user, token) and only the current
 * owner's entries are flushed -- RLS/RPC ownership is enforced server-side.
 */

data class PushTokenUnlinkEntry(val userId: UUID, val token: String)

class PushTokenUnlinkQueue {

    private val entries = mutableListOf<PushTokenUnlinkEntry>()

    fun enqueue(userId: UUID, token: String) {
        require(userId != null && token.isNotBlank()) { "user and token required" }
        if (entries.none { it.userId == userId && it.token == token }) {
            entries += PushTokenUnlinkEntry(userId, token)
        }
    }

    fun snapshot(): List<PushTokenUnlinkEntry> = entries.toList()

    /**
     * Attempts to deactivate each entry owned by [currentUserId] via
     * [deactivate]. Successfully deactivated entries are dropped;
     * failures stay queued. Returns the number removed.
     */
    suspend fun flush(currentUserId: UUID, deactivate: suspend (String) -> Unit): Int {
        val remaining = mutableListOf<PushTokenUnlinkEntry>()
        var removed = 0
        for (entry in entries) {
            if (entry.userId != currentUserId) {
                remaining += entry
                continue
            }
            try {
                deactivate(entry.token)
                removed++
            } catch (_: Exception) {
                remaining += entry
            }
        }
        entries.clear()
        entries.addAll(remaining)
        return removed
    }
}
