package com.arc.app.core.designsystem

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.arc.app.feature.friendmatch.overlay.onboarding.OverlayOnboardingUiState
import com.arc.app.feature.friendmatch.overlay.onboarding.OverlayPermissionStatus
import com.arc.app.feature.friendmatch.overlay.ui.OverlayTheme
import com.arc.app.feature.friendmatch.ui.matchhub.FriendMatchSettingsContent
import com.arc.app.feature.profile.ProfileScreen
import com.arc.app.ui.theme.ArcColors
import com.arc.app.ui.theme.ArcLightScheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** ARC-46 / ARC-48 — persisted appearance selection and both Settings entry points. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppearanceSettingsTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Before
    fun clearStoredAppearance() {
        context.getSharedPreferences(ArcAppearanceStore.PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @After
    fun restoreDefaultAppearance() {
        context.getSharedPreferences(ArcAppearanceStore.PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun `fresh install defaults to light and dark selection updates the whole palette and persists`() {
        var observedScheme = ArcLightScheme
        var observedAppearance = ArcAppearance.LIGHT
        var observedOrange = ArcColors.Orange
        var observedOrangeInk = ArcColors.OrangeInk

        compose.setContent {
            ArcTheme {
                val currentScheme = MaterialTheme.colorScheme
                val currentAppearance = LocalArcAppearance.current.selected
                val currentOrange = ArcColors.Orange
                val currentOrangeInk = ArcColors.OrangeInk
                SideEffect {
                    observedScheme = currentScheme
                    observedAppearance = currentAppearance
                    observedOrange = currentOrange
                    observedOrangeInk = currentOrangeInk
                }
                ArcAppearanceSelector()
            }
        }
        compose.waitForIdle()

        assertEquals(ArcAppearance.LIGHT, observedAppearance)
        assertEquals(Color(0xFFF3F5F9), observedScheme.background)
        assertEquals(Color(0xFFFFFFFF), observedScheme.surface)
        assertEquals(Color(0xFF091326), observedScheme.onSurface)
        assertEquals(Color(0xFFFF6B00), observedScheme.primary)
        assertEquals(Color.White, observedScheme.onPrimary)
        assertEquals(Color(0xFFD95800), observedOrange)
        assertEquals(Color.White, observedOrangeInk)
        compose.onNodeWithTag("appearance_option_light").assertIsSelected()

        compose.onNodeWithTag("appearance_option_dark").performClick()
        compose.waitForIdle()

        assertEquals(ArcAppearance.DARK, observedAppearance)
        assertEquals(Color(0xFF060D1C), observedScheme.background)
        assertEquals(Color(0xFF0C1830), observedScheme.surface)
        assertEquals(Color(0xFFFF6B00), observedOrange)
        assertEquals(Color(0xFF060D1C), observedOrangeInk)
        assertEquals(
            ArcAppearance.DARK.name,
            context.getSharedPreferences(ArcAppearanceStore.PREFERENCES_NAME, Context.MODE_PRIVATE)
                .getString(ArcAppearanceStore.KEY_APPEARANCE, null),
        )
    }

    @Test
    fun `ui theme entry point defaults to the Light scheme`() {
        var observedBackground = Color.Transparent
        compose.setContent {
            com.arc.app.ui.theme.ArcTheme {
                val background = MaterialTheme.colorScheme.background
                SideEffect { observedBackground = background }
            }
        }
        compose.waitForIdle()

        assertEquals(Color(0xFFF3F5F9), observedBackground)
    }

    @Test
    fun `selecting System persists the preference`() {
        var observedAppearance = ArcAppearance.LIGHT
        compose.setContent {
            ArcTheme {
                val selected = LocalArcAppearance.current.selected
                SideEffect { observedAppearance = selected }
                ArcAppearanceSelector()
            }
        }

        compose.onNodeWithTag("appearance_option_system").performClick()
        compose.waitForIdle()

        assertEquals(ArcAppearance.SYSTEM, observedAppearance)
        assertEquals(
            ArcAppearance.SYSTEM.name,
            context.getSharedPreferences(ArcAppearanceStore.PREFERENCES_NAME, Context.MODE_PRIVATE)
                .getString(ArcAppearanceStore.KEY_APPEARANCE, null),
        )
    }

    @Test
    fun `system appearance follows the supplied system theme`() {
        assertEquals(false, ArcAppearance.SYSTEM.resolvesToDark(systemIsDark = false))
        assertEquals(true, ArcAppearance.SYSTEM.resolvesToDark(systemIsDark = true))
        assertEquals(false, ArcAppearance.LIGHT.resolvesToDark(systemIsDark = true))
        assertEquals(true, ArcAppearance.DARK.resolvesToDark(systemIsDark = false))
    }

    @Test
    fun `floating overlay stays dark when the app appearance changes`() {
        var overlaySurface = Color.Transparent
        var overlayBackground = Color.Transparent
        compose.setContent {
            ArcTheme {
                Column {
                    ArcAppearanceSelector()
                    OverlayTheme {
                        val currentSurface = MaterialTheme.colorScheme.surface
                        val currentBackground = MaterialTheme.colorScheme.background
                        SideEffect {
                            overlaySurface = currentSurface
                            overlayBackground = currentBackground
                        }
                    }
                }
            }
        }
        compose.waitForIdle()

        val expectedSurface = Color(0xFF0C1830)
        val expectedBackground = Color(0xFF060D1C)
        assertEquals(expectedSurface, overlaySurface)
        assertEquals(expectedBackground, overlayBackground)
        listOf("dark", "system", "light").forEach { choice ->
            compose.onNodeWithTag("appearance_option_$choice").performClick()
            compose.waitForIdle()
            assertEquals(expectedSurface, overlaySurface)
            assertEquals(expectedBackground, overlayBackground)
        }
    }

    @Test
    fun `profile Me entry point contains the appearance selector`() {
        compose.setContent {
            ArcTheme {
                ProfileScreen()
            }
        }
        compose.onNodeWithTag("appearance_option_light").assertExists()
        compose.onNodeWithTag("appearance_option_dark").assertExists()
        compose.onNodeWithTag("appearance_option_system").assertExists()
    }

    @Test
    fun `Friend Match settings entry point contains the appearance selector`() {
        compose.setContent {
            ArcTheme {
                FriendMatchSettingsContent(
                    onboardingState = OverlayOnboardingUiState(
                        permissionStatus = OverlayPermissionStatus.UNKNOWN,
                    ),
                    onIntent = {},
                    onOpenSettings = {},
                    onOpenStore = {},
                    onFallbackContinue = {},
                    onBack = {},
                )
            }
        }
        compose.onNodeWithTag("appearance_option_light").assertExists()
        compose.onNodeWithTag("appearance_option_dark").assertExists()
        compose.onNodeWithTag("appearance_option_system").assertExists()
    }
}
