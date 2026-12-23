package com.arc.app.feature.friendmatch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ARC-39 (#24) — overlay permission & privacy adversarial audit (static layer).
 *
 * No overlay code exists yet (contract §8 frozen; implementation = ARC-28/
 * ARC-32/ARC-33). These tests pin the CURRENT manifest/source posture and act
 * as tripwires: adding SYSTEM_ALERT_WINDOW, an accessibility service,
 * MediaProjection, or overlay window flags must force an update here and in
 * docs/security/overlay-audit.md before the change can land green. Runtime
 * permission-lifecycle tests (denied/revoked/restart/rapid-toggle) require
 * the implementation and a device/emulator — see the audit doc.
 */
class ManifestPrivacyAuditTest {

    private val manifest: String
        get() = FriendMatchRepoFiles.file("app/src/main/AndroidManifest.xml").readText()

    @Test
    fun `manifest permissions stay within the audited allowlist`() {
        val permissions = Regex("android\\.permission\\.([A-Z_]+)")
            .findAll(manifest)
            .map { it.groupValues[1] }
            .toSet()
        // Tripwire: overlay work must deliberately extend this allowlist
        // (expect SYSTEM_ALERT_WINDOW + POST_NOTIFICATIONS) together with
        // docs/security/overlay-audit.md — never silently.
        assertEquals(
            setOf("RECORD_AUDIO", "INTERNET", "ACCESS_NETWORK_STATE"),
            permissions,
        )
    }

    @Test
    fun `no accessibility media-projection or overlay surfaces are declared`() {
        for (forbidden in listOf(
            "SYSTEM_ALERT_WINDOW",
            "AccessibilityService",
            "BIND_ACCESSIBILITY_SERVICE",
            "MediaProjection",
            "mediaProjection",
            "FOREGROUND_SERVICE",
            "POST_NOTIFICATIONS",
        )) {
            assertFalse("manifest must not declare $forbidden yet", manifest.contains(forbidden))
        }
    }

    @Test
    fun `no overlay window or capture APIs exist in main sources yet`() {
        val mainRoot = FriendMatchRepoFiles.file("app/src/main/java")
        val offenders = mutableListOf<String>()
        mainRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val text = file.readText()
                for (marker in listOf(
                    "TYPE_APPLICATION_OVERLAY",
                    "MediaProjection",
                    "AccessibilityService",
                    "FLAG_SECURE",
                    "filterTouchesWhenObscured",
                )) {
                    if (text.contains(marker)) {
                        offenders += "${file.path} contains $marker"
                    }
                }
            }
        assertTrue(
            "overlay/capture surface appeared — update overlay-audit.md and add runtime tests: $offenders",
            offenders.isEmpty(),
        )
    }

    @Test
    fun `overlay audit doc pins window flags and revocation fallback`() {
        // Runtime lifecycle tests are blocked on ARC-28/32/33, so pin the
        // audit doc itself: the tripwire above forces whoever adds overlay
        // code to keep these requirements (and this test) in sync.
        val audit = FriendMatchRepoFiles.file("docs/security/overlay-audit.md").readText()
        assertTrue(audit.contains("FLAG_SECURE is not absolute"))
        assertTrue(audit.contains("defense-in-depth"))
        assertTrue(audit.contains("filterTouchesWhenObscured = true"))
        assertTrue(audit.contains("Permission revoked mid-session"))
    }
}
