package com.arc.app.e2e

import com.arc.app.feature.chat.ChatRoutes
import com.arc.app.feature.chat.ChatThreadViewModel
import com.arc.app.feature.chat.domain.Message
import com.arc.app.feature.chat.domain.MessageStatus
import com.arc.app.feature.chat.domain.mergeMessages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * ARC-12 — push notification deduplication & deep-link routing matrix (Agent 7).
 *
 * FINDING (2026-12-22): the push stack is **planned but not implemented** in
 * this codebase — no FCM dependency, no `FirebaseMessagingService`, no
 * `notification/` package, no deep-link intent-filter in the manifest, and
 * `MainActivity` does not consume intent data (see docs/02, docs/06 §push,
 * docs/09 item 7 for the plan). Real-device foreground/background/killed
 * runs are therefore blocked on implementation, not just on devices.
 *
 * This matrix pins the contract that implementation must satisfy, using the
 * pieces that exist today:
 *  1. The in-app thread route contract (pattern ↔ builder ↔ ViewModel arg),
 *     including degenerate/injection inputs a push payload must survive.
 *  2. The dedup foundation: [mergeMessages] unions by client uuid, so the
 *     same message delivered via foreground realtime, background catch-up,
 *     or a duplicated push tap can only ever render once.
 *  3. A tripwire that fails when the FCM stack lands, forcing this matrix
 *     to be extended with true device-state cases at that point.
 */
class PushRoutingMatrixTest {

    private fun msg(id: String, createdAt: Long, status: MessageStatus = MessageStatus.SENT) =
        Message(
            id = id,
            conversationId = "c-1",
            senderId = "peer",
            body = "body-$id",
            createdAt = createdAt,
            status = status,
        )

    private fun repoFile(relativePath: String): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            val candidate = File(dir, relativePath)
            if (candidate.exists()) return candidate
            dir = dir?.parentFile
        }
        error("repo file not found walking up from ${System.getProperty("user.dir")}: $relativePath")
    }

    // ── 1. Route contract (the deep-link target a push tap must hit) ───────

    @Test
    fun `thread pattern argument is the viewmodel conversation argument`() {
        assertEquals(
            "chat/{${ChatThreadViewModel.ARG_CONVERSATION_ID}}",
            ChatRoutes.THREAD_PATTERN,
        )
    }

    @Test
    fun `route builder round-trips a conversation id`() {
        val id = "3f8a2c1e-0000-4000-8000-000000000001"
        val route = ChatRoutes.thread(id)
        assertEquals("chat/$id", route)
        // NavHost extracts exactly the segment after "chat/".
        assertEquals(id, route.removePrefix("chat/"))
    }

    @Test
    fun `routing matrix - valid, degenerate and injection shaped ids`() {
        // Valid: bare uuid -> exactly one thread route.
        val uuid = "c-123"
        assertEquals("chat/c-123", ChatRoutes.thread(uuid))

        // Degenerate blank: builds "chat/" which matches NO pattern argument;
        // a push handler MUST guard blank/missing ids before navigating.
        assertEquals("chat/", ChatRoutes.thread(""))

        // Characterization (future handler contract): ids carrying path or
        // query debris would corrupt the single-segment pattern. Push
        // payloads must carry bare conversation ids; anything else must be
        // rejected/sanitized by the not-yet-written notification layer.
        assertEquals("chat/a/b", ChatRoutes.thread("a/b"))
        assertEquals("chat/a?x=1", ChatRoutes.thread("a?x=1"))
        assertEquals("chat/a b", ChatRoutes.thread("a b"))
    }

    // ── 2. Dedup matrix across delivery states ─────────────────────────────

    @Test
    fun `foreground - repeated realtime delivery renders once`() {
        val m = msg("m1", 100)
        var thread = mergeMessages(emptyList(), listOf(m))
        repeat(3) { thread = mergeMessages(thread, listOf(m)) }
        assertEquals(listOf("m1"), thread.map { it.id })
    }

    @Test
    fun `background catch-up - history reload after unseen messages does not duplicate`() {
        val seen = listOf(msg("m1", 100))
        // Killed/background: on return the client refetches including the
        // already-rendered m1 plus unseen m2/m3.
        val refetched = listOf(msg("m1", 100), msg("m2", 200), msg("m3", 300))
        val thread = mergeMessages(seen, refetched)
        assertEquals(listOf("m1", "m2", "m3"), thread.map { it.id })
    }

    @Test
    fun `double tap - same thread reopened with echoed rows stays single`() {
        val rows = listOf(msg("m1", 100), msg("m2", 200))
        val firstOpen = mergeMessages(emptyList(), rows)
        val secondOpen = mergeMessages(emptyList(), rows)
        assertEquals(firstOpen.map { it.id }, secondOpen.map { it.id })
        assertEquals(2, mergeMessages(firstOpen, secondOpen).size)
    }

    @Test
    fun `duplicate delivery cannot resurrect a failed bubble over the confirmed row`() {
        val optimistic = msg("m1", 100, MessageStatus.FAILED)
        val confirmed = msg("m1", 100, MessageStatus.SENT)
        val thread = mergeMessages(listOf(optimistic), listOf(confirmed))
        assertEquals(1, thread.size)
        assertEquals(MessageStatus.SENT, thread.single().status)
    }

    @Test
    fun `out of order duplicate echoes keep canonical order`() {
        val m1 = msg("m1", 100); val m2 = msg("m2", 200); val m3 = msg("m3", 300)
        var thread = mergeMessages(emptyList(), listOf(m3))
        thread = mergeMessages(thread, listOf(m1))
        thread = mergeMessages(thread, listOf(m2, m1, m3))
        assertEquals(listOf("m1", "m2", "m3"), thread.map { it.id })
    }

    // ── 3. Tripwire: extend this matrix when FCM lands ─────────────────────

    @Test
    fun `push stack absence tripwire - update matrix when FCM is implemented`() {
        val manifest = repoFile("app/src/main/AndroidManifest.xml").readText()
        assertFalse(
            "FCM service appeared in manifest — extend PushRoutingMatrixTest " +
                "with foreground/background/killed device-state cases",
            manifest.contains("FirebaseMessagingService") || manifest.contains("MESSAGING_EVENT"),
        )
        assertFalse(
            "Deep-link intent-filter appeared — extend matrix with VIEW/BROWSABLE cases",
            manifest.contains("android.intent.action.VIEW"),
        )
    }
}
