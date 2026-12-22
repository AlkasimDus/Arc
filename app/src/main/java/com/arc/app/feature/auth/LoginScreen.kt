package com.arc.app.feature.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.arc.app.R
import com.arc.app.feature.auth.data.AuthRepository
import com.arc.app.feature.auth.domain.AuthError
import com.arc.app.feature.auth.domain.AuthResult
import com.arc.app.feature.auth.domain.AuthValidation
import com.arc.app.feature.auth.domain.FieldIssue
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** SCR-04 Log In (minimal interlude): email + password → session flips the gate. */
data class LoginUiState(
    val email: String = "",
    val password: String = "",
    val emailError: FieldIssue? = null,
    val passwordError: FieldIssue? = null,
    val banner: AuthError? = null,
    val isLoading: Boolean = false,
)

sealed interface LoginIntent {
    data class EmailChanged(val value: String) : LoginIntent
    data class PasswordChanged(val value: String) : LoginIntent
    data object Submit : LoginIntent
    data object DismissBanner : LoginIntent
}

@HiltViewModel
class LoginViewModel @Inject constructor(
    private val repository: AuthRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LoginUiState())
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    fun onIntent(intent: LoginIntent) {
        when (intent) {
            is LoginIntent.EmailChanged -> _uiState.update {
                it.copy(email = intent.value, emailError = null, banner = null)
            }

            is LoginIntent.PasswordChanged -> _uiState.update {
                it.copy(password = intent.value, passwordError = null, banner = null)
            }

            LoginIntent.DismissBanner -> _uiState.update { it.copy(banner = null) }

            LoginIntent.Submit -> submit()
        }
    }

    private fun submit() {
        val state = _uiState.value
        val emailIssue = AuthValidation.email(state.email)
        val passwordIssue = AuthValidation.password(state.password)
        if (emailIssue != null || passwordIssue != null) {
            _uiState.update {
                it.copy(emailError = emailIssue, passwordError = passwordIssue, banner = null)
            }
            return
        }
        signIn(state.email.trim(), state.password)
    }

    private fun signIn(email: String, password: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, banner = null) }
            when (val result = repository.signIn(email, password)) {
                is AuthResult.Success ->
                    // SessionStatus flips to Authenticated → ArcAuthGate re-renders the shell.
                    _uiState.update { it.copy(isLoading = false) }

                is AuthResult.Failure ->
                    _uiState.update { it.copy(isLoading = false, banner = result.error) }
            }
        }
    }
}

/**
 * Screen + stateless content (Phase-3 pattern: content lives beside the screen
 * so Robolectric fixtures compose it directly without Hilt).
 */
@Composable
fun LoginScreen(
    onGoToSignUp: () -> Unit,
    viewModel: LoginViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LoginContent(
        state = state,
        onIntent = viewModel::onIntent,
        onGoToSignUp = onGoToSignUp,
    )
}

@Composable
fun LoginContent(
    state: LoginUiState,
    onIntent: (LoginIntent) -> Unit,
    onGoToSignUp: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = stringResource(R.string.auth_login_title),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(top = 8.dp, bottom = 24.dp),
        )
        state.banner?.let { banner ->
            Text(
                text = banner.bannerMessage(),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
            )
        }
        OutlinedTextField(
            value = state.email,
            onValueChange = { onIntent(LoginIntent.EmailChanged(it)) },
            label = { Text(stringResource(R.string.auth_email)) },
            singleLine = true,
            isError = state.emailError != null,
            supportingText = state.emailError?.let {
                { Text(it.message()) }
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = state.password,
            onValueChange = { onIntent(LoginIntent.PasswordChanged(it)) },
            label = { Text(stringResource(R.string.auth_password)) },
            singleLine = true,
            isError = state.passwordError != null,
            supportingText = state.passwordError?.let {
                { Text(it.passwordMessage()) }
            },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
        )
        Button(
            onClick = { onIntent(LoginIntent.Submit) },
            enabled = !state.isLoading,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 20.dp),
        ) {
            if (state.isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )
            } else {
                Text(stringResource(R.string.auth_sign_in))
            }
        }
        TextButton(
            onClick = onGoToSignUp,
            modifier = Modifier.padding(top = 4.dp),
        ) {
            Text(stringResource(R.string.auth_create_account_link))
        }
    }
}
