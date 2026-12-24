package com.arc.app.feature.friendmatch.ui.common

import com.arc.app.feature.friendmatch.navigation.FriendMatchDeepLinks
import com.arc.app.feature.friendmatch.navigation.FriendMatchRoutes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * ARC-30 / ARC-32 / ARC-34 static accessibility and privacy checks over the
 * Contract-frozen Friend Match UI roots, mirroring the CI invariants locally.
 */
class FriendMatchSourceScannerTest {

    private fun mainRoot(): File {
        val candidates = listOf(
            File("app/src/main/java/com/arc/app/feature/friendmatch"),
            File("../app/src/main/java/com/arc/app/feature/friendmatch"),
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Friend Match UI root not found in ${candidates.map { it.absolutePath }}")
    }

    /**
     * Scoped strictly to this agent's UI, navigation, overlay UI and onboarding
     * packages. Data/domain (PR #32) and the overlay service host (PR #35) are
     * owned by other agents and legitimately use overlay window flags.
     */
    private val scopedPrefixes = listOf(
        "ui/",
        "navigation/",
        "overlay/ui/",
        "overlay/onboarding/",
    )

    private fun sourceFiles(): List<File> = mainRoot().walkTopDown().filter { file ->
        if (!file.isFile || file.extension != "kt") return@filter false
        val relative = file.absolutePath.substringAfter("com/arc/app/feature/friendmatch/")
        scopedPrefixes.any(relative::startsWith)
    }.toList()

    private fun sourceText(): String = sourceFiles().joinToString("\n") { it.readText() }

    @Test
    fun `only scoped UI and navigation package roots are scanned`() {
        sourceFiles().forEach { file ->
            val relative = file.absolutePath.substringAfter("com/arc/app/feature/friendmatch/")
            assertTrue("Unexpected source root: $relative", scopedPrefixes.any { relative.startsWith(it) })
        }
    }

    @Test
    fun `no secrets are logged or persisted in Friend Match UI sources`() {
        val forbidden = listOf(
            "TYPE_APPLICATION_OVERLAY",
            "FLAG_SECURE",
            "filterTouchesWhenObscured",
            "MediaProjection",
            "AccessibilityService",
            "android.util.Log",
            "SharedPreferences",
            "rememberSaveable",
        )
        val text = sourceText()
        forbidden.forEach { token ->
            assertEquals("Forbidden token in Friend Match UI: $token", 0, text.split(token).size - 1)
        }
    }

    @Test
    fun `accessibility coverage includes 48dp targets, live regions, non-color status and reduced motion`() {
        val components = File(mainRoot(), "ui/common/FriendMatchComponents.kt").readText()
        assertTrue(components.contains("val FmMinTouchTarget = 48.dp"))
        val text = sourceText()
        assertTrue(text.contains("ProvideFriendMatchAccessibility"))
        assertTrue(text.contains("LocalFmReducedMotion"))
        assertTrue(text.contains("LiveRegionMode.Polite"))
        assertTrue(text.contains("fmPoliteAnnouncement"))
    }

    @Test
    fun `all stable contract error codes have copy`() {
        FriendMatchErrorCode.entries.forEach { code ->
            val copy = FriendMatchRpcError(code, "internal detail", false).toErrorCopy()
            assertTrue("Missing copy title for $code", copy.title.isNotBlank())
            assertTrue("Missing copy body for $code", copy.body.isNotBlank())
            assertTrue("Copy leaked internal detail for $code", !copy.body.contains("internal detail"))
        }
    }

    @Test
    fun `forbidden public route constants are absent`() {
        val routes = FriendMatchRoutes.allInternalRoutes + FriendMatchDeepLinks.allTemplates
        routes.forEach { route ->
            listOf("code=", "password=", "token=", "secret=").forEach { forbidden ->
                assertTrue("Secret-bearing route: $route", !route.contains(forbidden))
            }
        }
    }
}
