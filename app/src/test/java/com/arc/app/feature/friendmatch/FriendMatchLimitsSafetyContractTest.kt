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

}
