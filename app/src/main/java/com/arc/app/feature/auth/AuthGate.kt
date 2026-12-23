package com.arc.app.feature.auth

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arc.app.R
import com.arc.app.feature.friendmatch.ui.common.FriendMatchUiControllerViewModel
import com.arc.app.navigation.ArcAppShell
import io.github.jan.supabase.auth.status.SessionStatus

/**
 * Session gate (SCR-01 routing core, docs/04 §1: Splash → session check →
 * Login / Home). [status] drives three branches:
 *  - Initializing           → Splash (session restore in progress)
 *  - Authenticated          → the full app shell
 *  - NotAuthenticated /
 *    RefreshFailure / other → Log In / Sign Up flow
 *
 * [authFlow] and [content] are Robolectric seams (same pattern as
 * ArcAppShell): tests substitute stubs so they never build Hilt graphs.
 */
@Composable
fun AuthGate(
    status: SessionStatus,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
    authFlow: @Composable () -> Unit = { AuthFlow() },
    content: @Composable (onSignOut: () -> Unit) -> Unit = { signOut -> ArcAppShell(onSignOut = signOut) },
) {
    when (status) {
        is SessionStatus.Authenticated -> content(onSignOut)
        is SessionStatus.Initializing -> SplashScreen(modifier)
        else -> authFlow()
    }
}

/** Production entry: observes the real session state (called from MainActivity). */
@Composable
fun ArcAuthGate() {
    val viewModel: AuthGateViewModel = hiltViewModel()
    val friendMatchViewModel: FriendMatchUiControllerViewModel = hiltViewModel()
    val status by viewModel.sessionStatus.collectAsStateWithLifecycle()
    AuthGate(
        status = status,
        onSignOut = viewModel::signOut,
        content = { signOut ->
            ArcAppShell(
                onSignOut = signOut,
                friendMatchController = friendMatchViewModel.controller,
            )
        },
    )
}

/** Login ↔ Sign Up step machine (sign-up's pending-confirm step lives inside SignUpScreen). */
@Composable
private fun AuthFlow() {
    var step by rememberSaveable { mutableIntStateOf(0) }
    when (step) {
        0 -> LoginScreen(onGoToSignUp = { step = 1 })
        else -> SignUpScreen(onGoToLogin = { step = 0 })
    }
}

/** SCR-01 minimal: brand mark + restore spinner while the session loads. */
@Composable
private fun SplashScreen(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.displayMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        CircularProgressIndicator(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 96.dp),
        )
    }
}
