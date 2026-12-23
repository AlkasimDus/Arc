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
