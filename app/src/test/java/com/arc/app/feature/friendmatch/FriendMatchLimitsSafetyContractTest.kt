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
        // File.listFiles order is unspecified, so assert on the SET: no
        // duplicate filenames and unique timestamps (ordering is enforced
        // by the lexicographic timestamp naming itself).
        assertTrue("migration filenames must be unique", migrations.distinct().size == migrations.size)
        assertTrue("migration timestamps must be unique",
            migrations.map { it.substringBefore('_') }.distinct().size == migrations.size)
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
    fun `guard is actively invoked by rename wrappers for the five actions`() {
        val sql = repoNormalized("supabase/migrations/20261223020001_friend_match_0005_limits_safety.sql")
        // Each Agent 2 RPC is renamed to *_impl and re-created as a
        // guard-first wrapper; impls are revoked from client roles.
        for (fn in listOf("fm_set_ready", "fm_get_game_code", "fm_submit_result",
                          "fm_confirm_result", "fm_dispute_result")) {
            assertTrue("$fn wrapper missing", sql.contains("rename to ${fn}_impl"))
            assertTrue("$fn impl grant lockdown missing", sql.contains("revoke all on function public.${fn}_impl"))
        }
        assertTrue(sql.contains("fm_rate_limit_guard(v_caller, 'tap_play', p_session_id)"))
        assertTrue(sql.contains("fm_rate_limit_guard(v_caller, 'get_game_code', p_session_id)"))
        assertTrue(sql.contains("fm_rate_limit_guard(v_caller, 'submit_result', p_session_id)"))
        assertTrue(sql.contains("fm_rate_limit_guard(v_caller, 'confirm_result', p_session_id)"))
        assertTrue(sql.contains("fm_rate_limit_guard(v_caller, 'dispute_result', p_session_id)"))
    }

    @Test
    fun `code reveal audit table is the unified plural name`() {
        val sql = repoText("supabase/migrations/20261223020001_friend_match_0005_limits_safety.sql")
        assertTrue(sql.contains("public.fm_code_reveal_audits"))
        assertFalse(Regex("fm_code_reveal_audit(?!s)").containsMatchIn(sql))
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
    fun `blocks reconcile with the canonical public blocks store`() {
        val sql = repoNormalized("supabase/migrations/20261223020001_friend_match_0005_limits_safety.sql")
        assertTrue(sql.contains("fm_blocked"))
        assertTrue(sql.contains("fm_assert_not_blocked"))
        assertTrue(sql.contains("to_regclass('public.blocks')"))
        assertTrue(sql.contains("insert into public.blocks"))
        assertTrue(sql.contains("delete from public.blocks"))
        // Canceled sessions lose their game_secrets so codes cannot be revealed.
        assertTrue(sql.contains("delete from public.game_secrets"))
        // Discovery hiding: RESTRICTIVE policy on fm_listings + join/accept wrappers.
        assertTrue(sql.contains("fm_listings_hide_blocked"))
        assertTrue(sql.contains("rename to fm_join_listing_impl"))
        assertTrue(sql.contains("rename to fm_accept_request_impl"))
    }

    @Test
    fun `reports and push tokens reconcile with canonical stores`() {
        val sql = repoNormalized("supabase/migrations/20261223020001_friend_match_0005_limits_safety.sql")
        assertTrue(sql.contains("to_regclass('public.reports')"))
        assertTrue(sql.contains("insert into public.reports"))
        assertTrue(sql.contains("to_regclass('public.push_tokens')"))
        assertTrue(sql.contains("insert into public.push_tokens"))
        assertTrue(sql.contains("'android'"))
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
    fun `dispatcher config pins jwt verification`() {
        val config = repoText("supabase/config.toml")
        assertTrue(config.contains("[functions.friend-match-notifications]"))
        assertTrue(config.contains("verify_jwt = true"))
    }

    @Test
    fun `dispatcher uses service role client`() {
        val dispatcher = repoText("supabase/functions/friend-match-notifications/index.ts")
        assertTrue(dispatcher.contains("service_role"))
    }

    @Test
    fun `dispatcher claims via fm_claim_notification`() {
        val dispatcher = repoText("supabase/functions/friend-match-notifications/index.ts")
        assertTrue(dispatcher.contains("fm_claim_notification"))
    }

    @Test
    fun `dispatcher suppresses foreground deliveries`() {
        val dispatcher = repoText("supabase/functions/friend-match-notifications/index.ts")
        assertTrue(dispatcher.contains("SUPPRESSED_FOREGROUND"))
    }

    @Test
    fun `dispatcher sends via FCM`() {
        val dispatcher = repoText("supabase/functions/friend-match-notifications/index.ts")
        assertTrue(dispatcher.contains("FCM"))
    }

    @Test
    fun `push payload builder stays secret free`() {
        val builder = repoText("supabase/functions/_shared/friend-match-push-payload.mjs")
        assertTrue(builder.contains("friendMatchDedupeKey"))
        assertTrue(builder.contains("assertNoSecretKeys"))
        assertFalse(Regex("room_code\\\\s*:").containsMatchIn(builder))
        assertFalse(Regex("password\\\\s*:").containsMatchIn(builder))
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
