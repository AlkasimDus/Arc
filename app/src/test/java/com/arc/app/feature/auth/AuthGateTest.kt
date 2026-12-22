package com.arc.app.feature.auth

import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.arc.app.core.designsystem.ArcTheme
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.auth.user.UserSession
import kotlinx.serialization.json.Json
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Gate routing contract (SCR-01 core): Initializing → Splash, unauthenticated
 * → Log In flow, Authenticated → shell with a live sign-out callback.
 * [authFlow]/[content] seams keep the test free of Hilt graphs.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AuthGateTest {

    @get:Rule
    val compose = createComposeRule()

    private fun authedSession(): SessionStatus {
        val session = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }.decodeFromString(
            UserSession.serializer(),
            """{"access_token":"at","token_type":"bearer","expires_in":3600,"refresh_token":"rt"}""",
        )
        return SessionStatus.Authenticated(session)
    }

    @Test
    fun initializingShowsSplashNotTheApp() {
        compose.setContent {
            ArcTheme {
                AuthGate(
                    status = SessionStatus.Initializing,
                    onSignOut = {},
                    authFlow = { Text("stub-auth") },
                    content = { Text("stub-shell") },
                )
            }
        }
        compose.onNodeWithText("Arc").assertIsDisplayed()
        compose.onNodeWithText("stub-auth").assertDoesNotExist()
        compose.onNodeWithText("stub-shell").assertDoesNotExist()
    }

    @Test
    fun notAuthenticatedShowsAuthFlow() {
        compose.setContent {
            ArcTheme {
                AuthGate(
                    status = SessionStatus.NotAuthenticated(),
                    onSignOut = {},
                    authFlow = { Text("stub-auth") },
                    content = { Text("stub-shell") },
                )
            }
        }
        compose.onNodeWithText("stub-auth").assertIsDisplayed()
        compose.onNodeWithText("stub-shell").assertDoesNotExist()
    }

    @Test
    fun authenticatedShowsShellAndSignOutCallbackIsLive() {
        val signedOut = AtomicBoolean(false)
        compose.setContent {
            ArcTheme {
                AuthGate(
                    status = authedSession(),
                    onSignOut = { signedOut.set(true) },
                    authFlow = { Text("stub-auth") },
                    content = { onSignOut ->
                        Button(onClick = onSignOut) { Text("stub-shell") }
                    },
                )
            }
        }
        compose.onNodeWithText("stub-shell").assertIsDisplayed()
        compose.onNodeWithText("stub-auth").assertDoesNotExist()
        compose.onNodeWithText("stub-shell").performClick()
        assertTrue(signedOut.get())
    }
}
