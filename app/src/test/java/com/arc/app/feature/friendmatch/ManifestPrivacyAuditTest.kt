package com.arc.app.feature.friendmatch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ARC-39 (#24) — overlay permission & privacy adversarial audit (static layer).
 *
 * The overlay window and its service exist since ARC-33. These tests keep them where the audit
 * reviewed them: a new permission, a second overlay window or a new way to start the service or
 * the game has to change this file and docs/security/overlay-audit.md together. Runtime behavior
 * is covered by the tests in `service/`; what still needs a device is listed in the audit doc.
 */
class ManifestPrivacyAuditTest {

    private val manifest: String
        get() = FriendMatchRepoFiles.file("app/src/main/AndroidManifest.xml").readText()

    /** Path below `com/arc/app/` to text, for every main source file. */
    private val sources: Map<String, String> by lazy {
        val root = FriendMatchRepoFiles.file("app/src/main/java/com/arc/app")
        root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .associate { it.relativeTo(root).invariantSeparatorsPath to it.readText() }
    }

    private fun filesWith(marker: String) = sources.filterValues { marker in it }.keys

    @Test
    fun `manifest permissions stay within the audited allowlist`() {
        val permissions = Regex("android\\.permission\\.([A-Z_]+)")
            .findAll(manifest)
            .map { it.groupValues[1] }
            .toSet()
        assertEquals(
            setOf(
                "RECORD_AUDIO",
                "INTERNET",
                "ACCESS_NETWORK_STATE",
                "SYSTEM_ALERT_WINDOW",
                "FOREGROUND_SERVICE",
                "FOREGROUND_SERVICE_SPECIAL_USE",
                "POST_NOTIFICATIONS",
            ),
            permissions,
        )
    }

    @Test
    fun `accessibility, screen capture and full package visibility stay out`() {
        for (forbidden in listOf("AccessibilityService", "MediaProjection", "QUERY_ALL_PACKAGES")) {
            assertFalse("manifest must not declare $forbidden", manifest.contains(forbidden, ignoreCase = true))
            assertEquals("$forbidden in main sources", emptySet<String>(), filesWith(forbidden))
        }
        assertFalse(manifest.contains("BIND_ACCESSIBILITY_SERVICE"))
    }

    @Test
    fun `the overlay service is private and declares its special use`() {
        val service = manifest.substringAfter("<service").substringBefore("</service>")
        assertEquals("one service only", 2, manifest.split("<service").size)
        assertTrue(service.contains("""android:name=".feature.friendmatch.service.MatchOverlayService""""))
        assertTrue(service.contains("""android:exported="false""""))
        assertTrue(service.contains("""android:foregroundServiceType="specialUse""""))
        assertTrue(service.contains("android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE"))
        assertFalse("nothing outside Arc may start it", service.contains("intent-filter"))
    }

    @Test
    fun `there is one overlay window and it carries every protection`() {
        val window = setOf("$SERVICE/OverlayWindow.kt")
        for (marker in listOf("TYPE_APPLICATION_OVERLAY", "FLAG_SECURE", "filterTouchesWhenObscured = true")) {
            assertEquals(marker, window, filesWith(marker))
        }
    }

    @Test
    fun `nothing in the overlay opens a second, unprotected window`() {
        // Compose gives each of these a window of its own, without the flags of the first.
        val overlay = sources.filterKeys { it.startsWith("feature/friendmatch/overlay/ui/") }
        assertTrue(overlay.isNotEmpty())
        for (opener in listOf("Dialog(", "Popup(", "DropdownMenu(", "ModalBottomSheet(", "TooltipBox(")) {
            assertEquals(opener, emptySet<String>(), overlay.filterValues { opener in it }.keys)
        }
    }

    @Test
    fun `no push, realtime or data code can start the overlay or the game`() {
        assertEquals(setOf("$SERVICE/MatchOverlayService.kt"), filesWith("startForegroundService("))
        for (entryPoint in listOf("OverlayServiceStarter", "EfootballLauncher", "MatchOverlayService", "launchGame(")) {
            val callers = filesWith(entryPoint).filterNot { path ->
                USER_FACING.any { path.startsWith("feature/friendmatch/$it/") }
            }
            assertEquals("$entryPoint is reachable from", emptyList<String>(), callers)
        }
    }

    @Test
    fun `no eFootball package id is guessed`() {
        // Contract §9: it stays blank until the product owner has verified it.
        assertEquals(emptySet<String>(), filesWith("konami."))
        assertFalse(manifest.contains("konami", ignoreCase = true))
    }

    @Test
    fun `overlay audit doc pins window flags and revocation fallback`() {
        val audit = FriendMatchRepoFiles.file("docs/security/overlay-audit.md").readText()
        assertTrue(audit.contains("FLAG_SECURE is not absolute"))
        assertTrue(audit.contains("defense-in-depth"))
        assertTrue(audit.contains("filterTouchesWhenObscured = true"))
        assertTrue(audit.contains("Permission revoked mid-session"))
    }

    private companion object {
        const val SERVICE = "feature/friendmatch/service"

        /** Packages whose code runs from taps; `data/` and `domain/` are deliberately missing. */
        val USER_FACING = listOf("service", "ui", "overlay", "navigation")
    }
}
