package com.arc.app.feature.friendmatch

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ARC-35 (#23) — push deduplication & deep-link routing matrix.
 *
 * No push dispatcher or deep-link handling is implemented yet (contract §3
 * PushData and §7 routes are frozen; implementation = ARC-21/ARC-30). This
 * test pins the frozen matrix in executable form: every external/internal
 * route template, the secret-free payload/link invariants, dedupe_key
 * semantics, foreground suppression, and the guard-state fallbacks. When
 * the notification layer lands, extend with runtime dispatch tests and
 * remove the tripwire framing.
 */
class PushRoutingContractTest {

    private val rawContract: String
        get() = FriendMatchRepoFiles.file("docs/contracts/friend-match.md").readText()

    private val normalizedContract: String
        get() = FriendMatchRepoFiles.normalized("docs/contracts/friend-match.md")

    @Test
    fun `external deep link templates are exactly the contracted set`() {
        val found = Regex("arc://friend-match/[^\\s`]+").findAll(rawContract)
            .map { it.value.trimEnd('.', ',', ')') }
            .toSet()
        val expected = setOf(
            "arc://friend-match/rooms",
            "arc://friend-match/listings/{listing_id}",
            "arc://friend-match/requests/{request_id}",
            "arc://friend-match/sessions/{session_id}",
            "arc://friend-match/history",
            "arc://friend-match/stats",
            "arc://friend-match/friends/{user_id}",
        )
        assertTrue("missing templates: ${expected - found}", found.containsAll(expected))
    }

    @Test
    fun `no deep link template carries secret-bearing segments`() {
        val templates = Regex("arc://friend-match/[^\\s`]+").findAll(rawContract)
            .map { it.value.trimEnd('.', ',', ')') }
            .toSet()
        for (template in templates) {
            val lower = template.lowercase()
            assertFalse("secret segment in $template", lower.contains("code"))
            assertFalse("secret segment in $template", lower.contains("password"))
            assertFalse("secret segment in $template", lower.contains("token"))
            assertFalse("secret segment in $template", lower.contains("secret"))
            // ID placeholders are bare *_id path segments only.
            Regex("\\{([^}]+)}").findAll(template).forEach { match ->
                assertTrue(
                    "placeholder ${match.groupValues[1]} in $template is not an *_id segment",
                    match.groupValues[1].endsWith("_id"),
                )
            }
        }
    }

    @Test
    fun `internal navigation routes are all contracted`() {
        val routes = listOf(
            "friend-match/home",
            "friend-match/rooms",
            "friend-match/rooms/{listing_id}",
            "friend-match/create-room",
            "friend-match/requests",
            "friend-match/requests/{request_id}",
            "friend-match/lobby/{session_id}",
            "friend-match/history",
            "friend-match/stats",
            "friend-match/friends/{user_id}",
            "friend-match/settings",
        )
        for (route in routes) {
            assertTrue("missing internal route $route", rawContract.contains(route))
        }
    }

    @Test
    fun `push payload shape is secret free and deduped by contract`() {
        val start = rawContract.indexOf("### `PushData`")
        assertTrue("PushData section missing", start >= 0)
        val end = rawContract.indexOf("\n### ", start + 1)
        val segment = rawContract.substring(start, if (end >= 0) end else rawContract.length)
        val lower = segment.lowercase().replace(Regex("\\s+"), " ")

        // Exact field set of the frozen payload example.
        for (field in listOf("notification_id", "dedupe_key", "entity_type", "entity_id", "deep_link")) {
            assertTrue("PushData missing field $field", segment.contains("\"$field\""))
        }
        assertFalse("PushData must never carry room_code", lower.contains("room_code"))
        assertFalse("PushData must never carry a password field", lower.contains("\"password\""))

        // Dedupe + suppression + no-secret-generation invariants (§3).
        assertTrue(lower.contains("dedupe_key` is stable for the same `(recipient, type, entity, state transition)`"))
        assertTrue(lower.contains("dispatcher records it before send and suppresses retries/foreground duplicates"))
        assertTrue(lower.contains("suppress while the recipient is foregrounded on the entity"))
        assertTrue(lower.contains("push title/body is generic and generated without secret data"))
        assertTrue(lower.contains("no remote push may launch efootball or auto-start an overlay service"))
    }

    @Test
    fun `every frozen notification type is accounted for`() {
        val types = listOf(
            "MATCH_REQUEST", "REQUEST_ACCEPTED", "ROOM_JOINED", "READY_REMINDER",
            "IN_GAME_REMINDER", "RESULT_NEEDS_CONFIRMATION", "RESULT_DISPUTED",
            "NEXT_GAME_READY", "SERIES_COMPLETE", "FRIEND_REQUEST", "FRIEND_ACCEPTED",
        )
        for (type in types) {
            assertTrue("missing NotificationType $type", rawContract.contains(type))
        }
    }

    @Test
    fun `deep link guard states fall back safely`() {
        val contract = normalizedContract
        assertTrue(contract.contains("every session link re-checks authentication and current membership"))
        assertTrue(contract.contains("logged-out users return to the route after login"))
        assertTrue(contract.contains("nonparticipants, blocked users, expired links, and closed sessions get the same generic unavailable screen"))
        assertTrue(contract.contains("notification links route through these same guards"))
        assertTrue(contract.contains("never put a room code, password, push token, auth token, or private payload in a path/query"))
    }

    @Test
    fun `notification entity types and secret-free log hygiene stay frozen`() {
        val contract = normalizedContract
        // Frozen PushEntityType discriminator set (§2) — every notification
        // matrix row must route through one of these four entity kinds.
        assertTrue(contract.contains("`listing`, `request`, `session`, `friend_request`"))
        // §10 abuse/privacy invariant: room secrets are banned from push,
        // deep links AND logs — not just the payload shape.
        assertTrue(contract.contains("room secret in push/deep link/log"))
        assertTrue(contract.contains("push tokens are private device data"))
    }
}
