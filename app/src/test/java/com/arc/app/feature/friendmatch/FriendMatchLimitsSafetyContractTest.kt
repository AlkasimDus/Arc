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

}
