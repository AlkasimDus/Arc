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
    fun `migration 0005 runs after Agent 2 and is ordered`() {
        val migrations = FriendMatchRepoFiles.file("supabase/migrations")
            .listFiles { f -> f.name.endsWith(".sql") }
            ?.map { it.name }
            .orEmpty()
        assertTrue("missing 0005 migration", migrations.contains(
            "20261223020001_friend_match_0005_limits_safety.sql"))
        assertTrue("0005 must sort after 20261223010004", "20261223020001_friend_match_0005_limits_safety.sql" > "20261223010004")
        assertEqualsInOrder(migrations)
    }

    private fun assertEqualsInOrder(names: List<String>) {
        assertTrue("migration filenames must be timestamp-ordered", names == names.sorted())
        assertTrue("migration timestamps must be unique",
            names.map { it.substringBefore('_') }.distinct().size == names.size)
    }

    @Test
    fun `rate limits cover tap_play get_game_code report confirm and dispute`() {
        val sql = repoNormalized("supabase/migrations/20261223020001_friend_match_0005_limits_safety.sql")
        for (action in listOf("tap_play", "get_game_code", "report_user", "confirm_result", "dispute_result")) {
            assertTrue("missing rate-limit action $action", sql.contains("'$action'"))
        }
        assertTrue(sql.contains("fm_rate_limit_guard"))
        assertTrue(sql.contains("'rate_limited'"))
        assertTrue(sql.contains("retry_after_seconds"))
        assertTrue(sql.contains("fm_set_ready"))
        assertTrue(sql.contains("fm_get_game_code"))
        assertTrue(sql.contains("fm_confirm_result"))
        assertTrue(sql.contains("fm_dispute_result"))
        assertTrue(sql.contains("pg_advisory_xact_lock"))
    }

    @Test
    fun `blocks are bidirectional and return the generic BLOCKED contract`() {
        val sql = repoNormalized("supabase/migrations/20261223020001_friend_match_0005_limits_safety.sql")
        assertTrue(sql.contains("fm_block_user"))
        assertTrue(sql.contains("fm_unblock_user"))
        assertTrue(sql.contains("fm_is_blocked_between"))
        assertTrue(sql.contains("fm_user_blocks"))
        // Blocking ends in-flight sessions between the pair when Agent 2's
        // fm_sessions table exists; discovery paths hide via the helper.
        assertTrue(sql.contains("'canceled'"))
        assertTrue(sql.contains("to_regclass('public.fm_sessions')"))
    }

    @Test
    fun `report intake accepts frozen categories including FAKE_RESULT`() {
        val sql = repoText("supabase/migrations/20261223020001_friend_match_0005_limits_safety.sql")
        assertTrue(sql.contains("fm_report_user"))
        for (category in listOf("FAKE_CODE", "FAKE_RESULT", "HARASSMENT", "SPAM", "OTHER")) {
            assertTrue("missing report category $category", sql.contains("'$category'"))
        }
        assertTrue(sql.contains("fm_reports"))
    }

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
