package com.arc.app.feature.friendmatch

import com.arc.app.core.config.FriendMatchFlags
import com.arc.app.feature.friendmatch.overlay.onboarding.OverlayRemoteConfigSnapshot
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.File

/**
 * ARC-38 (#22) — cross-user JWT/RLS/RPC/secret penetration invariants.
 *
 * Friend Match is at contract-freeze stage (docs/contracts/friend-match.md):
 * no schema, RPC, or secret-table implementation exists in any branch yet.
 * These tests pin the frozen security invariants in the contract text so the
 * forthcoming implementation (ARC-26 schema, ARC-19 RPCs, ARC-22 lockdown)
 * cannot silently weaken them, and fail loudly if the contract itself is
 * edited to drop a protection. Runtime role impersonation runs live in
 * supabase/tests/security/friend_match_penetration.sql (authored, not yet
 * executable — see its header). Tripwire: when the implementation lands,
 * extend this file with catalog assertions over the real migrations.
 */
internal object FriendMatchRepoFiles {
    fun file(relativePath: String): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            val candidate = File(dir, relativePath)
            if (candidate.exists()) return candidate
            dir = dir?.parentFile
        }
        error("repo file not found walking up from ${System.getProperty("user.dir")}: $relativePath")
    }

    fun normalized(relativePath: String): String =
        file(relativePath).readText()
            .lowercase()
            .replace(Regex("\\s+"), " ")
}

class FriendMatchContractInvariantTest {

    private val contract: String
        get() = FriendMatchRepoFiles.normalized("docs/contracts/friend-match.md")

    @Test
    fun `rpc security baseline stays frozen`() {
        // SECURITY DEFINER + pinned search_path + auth.uid() authorization (§1).
        assertTrue(contract.contains("all mutating rpcs are `security definer`"))
        assertTrue(contract.contains("set search_path = ''"))
        assertTrue(contract.contains("revoke execution from `public` and `anon`"))
        assertTrue(contract.contains("grant only intended client functions to `authenticated`"))
        assertTrue(contract.contains("authorize with `auth.uid()`"))
    }

    @Test
    fun `secret tables have zero client access by contract`() {
        assertTrue(contract.contains("secret tables have no client policies and no client table grants"))
        assertTrue(contract.contains("`game_secrets` is not directly selectable by client roles"))
        assertTrue(contract.contains("atomically transfers it to `game_secrets(session_id, game_no=1)` and deletes the staging row"))
        assertTrue(contract.contains("`fm_get_game_code` is the only rpc response permitted to return a room code or password"))
    }

    @Test
    fun `game code reveal is participant-only explicit and rate limited`() {
        assertTrue(contract.contains("requires an explicit reveal action, current participant membership"))
        assertTrue(contract.contains("every distinct `p_reveal_attempt_id` is audited/rate-limited"))
        assertTrue(contract.contains("a repeated id is idempotent for that same caller"))
        assertTrue(contract.contains("the host owns code set/correction"))
        assertTrue(contract.contains("current game has no host-set code"))
        assertTrue(contract.contains("codes are never copied forward to the next game"))
        assertTrue(contract.contains("no code is sent by realtime or fetched automatically on route entry/resume"))
        assertTrue(contract.contains("the optional password is never returned unless the host set one"))
    }

    @Test
    fun `public surfaces stay secret free`() {
        assertTrue(contract.contains("all ordinary listing/session/history/realtime dtos are secret-free"))
        assertTrue(contract.contains("`room_code` and `room_password` are forbidden in this dto, list/search rpcs, realtime events, analytics, logs, and notification payloads"))
        assertTrue(contract.contains("session reads and realtime subscriptions require current participant membership"))
    }

    @Test
    fun `error surface avoids enumeration and role leakage`() {
        assertTrue(contract.contains("avoid enumeration"))
        assertTrue(contract.contains("role failures use `not_participant`"))
        assertTrue(contract.contains("never expose which side blocked"))
        assertTrue(contract.contains("never include sql, secret values, block state, or internal identifiers"))
    }

    @Test
    fun `idempotency scoping blocks replay confusion`() {
        assertTrue(contract.contains("scopes idempotency to `(auth.uid(), rpc name, key)`"))
        assertTrue(contract.contains("replaying the same key is safe"))
        assertTrue(contract.contains("a new key is a new attempt and is subject to rate limits"))
    }

    @Test
    fun `remote config enables overlay setup and series without disabling the safety switch`() {
        assertTrue(contract.contains("`friend_match_series_enabled` | boolean | `true`"))
        assertTrue(contract.contains("`friend_match_overlay_enabled` | boolean | `true`"))
        assertTrue(contract.contains("friend_match_overlay_kill_switch` remains `true`"))

        val json = FriendMatchRepoFiles.file(
            "app/src/main/res/raw/friend_match_remote_config_defaults.json",
        ).readText()
        assertTrue(json.contains("\"friend_match_overlay_kill_switch\": true"))
        assertTrue(json.contains("\"friend_match_overlay_enabled\": true"))
        assertTrue(json.contains("\"friend_match_series_enabled\": true"))
        assertTrue(json.contains("\"friend_match_efootball_android_package_id\": \"\""))

        val keys = FriendMatchRepoFiles.file(
            "app/src/main/java/com/arc/app/core/config/FriendMatchRemoteConfigKeys.kt",
        ).readText()
        for (name in listOf("OVERLAY_KILL_SWITCH", "OVERLAY_ENABLED", "SERIES_ENABLED", "EFOOTBALL_ANDROID_PACKAGE_ID")) {
            assertTrue("missing remote-config key $name", keys.contains(name))
        }
        assertFalse("kill switch must fail closed", keys.contains("DEFAULT_OVERLAY_KILL_SWITCH = false"))
        assertTrue(keys.contains("DEFAULT_OVERLAY_ENABLED = true"))
        assertTrue(keys.contains("DEFAULT_SERIES_ENABLED = true"))
        assertTrue(FriendMatchFlags().overlayEnabled)

        val config = OverlayRemoteConfigSnapshot()
        assertTrue(config.overlayEnabled)
        assertTrue(config.seriesEnabled)
        assertTrue("the safety switch remains independently fail-closed", config.killSwitch)
    }

    @Test
    fun `realtime and caller scoped surfaces stay isolated`() {
        // Zero realtime secret leaks (§6) and per-caller privacy of
        // history/stats/friends/reports (§3) — cross-user isolation for the
        // games/stats/blocks/notifications surfaces, pinned at contract level
        // until runtime probes land with the schema (ARC-26/19/22).
        assertTrue(contract.contains("realtime updates communicate state and timestamps only"))
        assertTrue(contract.contains("history is private to the caller"))
        assertTrue(contract.contains("push tokens are private device data"))
        assertTrue(contract.contains("`fm_register_push_token` never echoes the token"))
        assertTrue(contract.contains("visible only to the other participant and moderators"))
        assertTrue(contract.contains("friend dtos never reveal a block or report record"))
        assertTrue(contract.contains("the caller receives only friend requests addressed to them and their own sent requests"))
    }
}
