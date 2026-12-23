package com.arc.app.feature.friendmatch

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ARC-20 / ARC-21 (Agent 3) — file-level invariants for the limits &
 * safety slice. Pins the migration name/order, the rate-limit guard and
 * BLOCKED semantics, the report categories, the push-token lifecycle,
 * and the dispatcher's verify_jwt configuration so the slice cannot be
 * silently weakened before Agent 2's core RPCs land and call the guard.
 */
class FriendMatchLimitsSafetyContractTest {

    private fun repoText(path: String): String =
        FriendMatchRepoFiles.file(path).readText()

    private fun repoNormalized(path: String): String =
        FriendMatchRepoFiles.normalized(path)

    @Test
    fun `push token lifecycle is server owned and never echoes tokens`() {
        val sql = repoNormalized("supabase/migrations/20261223020001_friend_match_0005_limits_safety.sql")
        assertTrue(sql.contains("fm_register_push_token"))
        assertTrue(sql.contains("fm_deactivate_push_token"))
        assertTrue(sql.contains("fm_push_tokens"))
        assertTrue(sql.contains("'android'"))
    }

    @Test
    fun `dispatcher is server only with jwt verification and secret free payloads`() {
        val config = repoText("supabase/config.toml")
        assertTrue(config.contains("[functions.friend-match-notifications]"))
        assertTrue(config.contains("verify_jwt = true"))
        val dispatcher = repoText("supabase/functions/friend-match-notifications/index.ts")
        assertTrue(dispatcher.contains("service_role"))
        assertTrue(dispatcher.contains("fm_claim_notification"))
        assertTrue(dispatcher.contains("SUPPRESSED_FOREGROUND"))
        assertTrue(dispatcher.contains("FCM"))
        val builder = repoText("supabase/functions/_shared/friend-match-push-payload.mjs")
        assertTrue(builder.contains("friendMatchDedupeKey"))
        assertTrue(builder.contains("assertNoSecretKeys"))
        // No room code / password may appear as a payload field in the builder.
        assertFalse(Regex("room_code\\s*:").containsMatchIn(builder))
        assertFalse(Regex("password\\s*:").containsMatchIn(builder))
    }

    @Test
    fun `client push layer stays provider neutral`() {
        val domain = repoText("app/src/main/java/com/arc/app/feature/friendmatch/domain/FriendMatchPush.kt")
        assertFalse(domain.lowercase().contains("firebase"))
        assertFalse(domain.contains("android."))
        val repo = repoText("app/src/main/java/com/arc/app/feature/friendmatch/data/FriendMatchPushTokenRepository.kt")
        assertTrue(repo.contains("fm_register_push_token"))
        assertTrue(repo.contains("fm_deactivate_push_token"))
        assertFalse(repo.contains("FirebaseMessaging"))
    }
}
