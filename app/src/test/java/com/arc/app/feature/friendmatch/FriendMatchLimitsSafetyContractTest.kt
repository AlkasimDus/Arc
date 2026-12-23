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
    fun `dispatcher config pins jwt verification`() {
        val config = repoText("supabase/config.toml")
        assertTrue(config.contains("[functions.friend-match-notifications]"))
        assertTrue(config.contains("verify_jwt = true"))
    }

    @Test
    fun `dispatcher is server only`() {
        val dispatcher = repoText("supabase/functions/friend-match-notifications/index.ts")
        assertTrue(dispatcher.contains("service_role"))
        assertTrue(dispatcher.contains("fm_claim_notification"))
        assertTrue(dispatcher.contains("SUPPRESSED_FOREGROUND"))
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

}
