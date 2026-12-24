package com.arc.app.feature.friendmatch.overlay.onboarding

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.arc.app.core.designsystem.ArcTheme
import com.arc.app.feature.friendmatch.ui.common.JoinMethodUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** ARC-28 — SYSTEM_ALERT_WINDOW rationale, enablement formula, in-app fallback. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OverlayOnboardingTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `default flags show overlay setup while safety switch keeps overlay inactive`() {
        val config = OverlayRemoteConfigSnapshot()
        assertTrue(config.overlayEnabled)
        assertTrue(config.seriesEnabled)
        assertTrue(config.killSwitch)
        assertFalse(isOverlayEffectivelyEnabled(config, permissionGranted = true, activeSession = true))

        compose.setContent {
            ArcTheme {
                OverlayOnboardingContent(
                    state = OverlayOnboardingUiState(config = config),
                    onIntent = {},
                    onOpenSettings = {},
                    onOpenStore = {},
                    onFallbackContinue = {},
                    onBack = {},
                )
            }
        }
        compose.onNodeWithText("Set up overlay").assertIsEnabled()
        compose.onNodeWithText("Overlay is paused by the safety switch").assertExists()
    }

    @Test
    fun `effective enablement fails closed on every term`() {
        val enabledConfig = OverlayRemoteConfigSnapshot(overlayEnabled = true, killSwitch = false)
        assertTrue(isOverlayEffectivelyEnabled(enabledConfig, permissionGranted = true, activeSession = true))
        assertFalse(isOverlayEffectivelyEnabled(enabledConfig, permissionGranted = false, activeSession = true))
        assertFalse(isOverlayEffectivelyEnabled(enabledConfig, permissionGranted = true, activeSession = false))
        assertFalse(isOverlayEffectivelyEnabled(
            OverlayRemoteConfigSnapshot(overlayEnabled = true, killSwitch = true),
            permissionGranted = true,
            activeSession = true,
        ))
        assertFalse(isOverlayEffectivelyEnabled(OverlayRemoteConfigSnapshot(), true, true))
    }

    @Test
    fun `rationale is shown before opening settings and denial falls back to manual`() {
        val initial = OverlayOnboardingUiState(activeSession = true)
        val rationale = reduceOverlayOnboarding(initial, OverlayOnboardingIntent.ShowRationale, false)
        assertTrue(rationale.rationaleShown)
        assertEquals(JoinMethodUi.MANUAL, rationale.joinMethod)
        val denied = reduceOverlayOnboarding(rationale, OverlayOnboardingIntent.RefreshPermission, false)
        assertEquals(OverlayPermissionStatus.DENIED, denied.permissionStatus)
        assertEquals(JoinMethodUi.MANUAL, denied.joinMethod)
        assertFalse(denied.rationaleShown)
    }

    @Test
    fun `revocation detected on settings return uses manual fallback`() {
        val previouslyGranted = OverlayOnboardingUiState(
            permissionStatus = OverlayPermissionStatus.GRANTED,
            permissionCheckedOnReturn = true,
        )
        val revoked = reduceOverlayOnboarding(previouslyGranted, OverlayOnboardingIntent.RefreshPermission, false)
        assertEquals(OverlayPermissionStatus.REVOKED, revoked.permissionStatus)
        assertEquals(JoinMethodUi.MANUAL, revoked.joinMethod)
    }

    @Test
    fun `notification denial never changes manual fallback`() {
        val state = OverlayOnboardingUiState(
            notificationGranted = false,
            joinMethod = JoinMethodUi.MANUAL,
        )
        val fallback = reduceOverlayOnboarding(state, OverlayOnboardingIntent.UseInAppFallback, false)
        assertEquals(JoinMethodUi.MANUAL, fallback.joinMethod)
        assertTrue(fallback.dismissed)
    }

    @Test
    fun `blank efootball package stays unconfigured and store intent is disabled`() {
        assertNull(gameStoreIntent(""))
        assertEquals(
            "market://details?id=jp.konami.efootball",
            gameStoreIntent("jp.konami.efootball")?.data.toString(),
        )
    }
}
