package com.arc.app.feature.auth

import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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

/**
 * SCR-03 Sign Up + SCR-05-lite pending confirmation (link flow: the approved
 * default email template is a link, not a 6-digit code — docs/08 §4.1).
 */
data class SignUpUiState(
    val email: String = "",
    val password: String = "",
    val confirm: String = "",
    val acceptedTerms: Boolean = false,
    val emailError: FieldIssue? = null,
    val passwordError: FieldIssue? = null,
    val confirmError: FieldIssue? = null,
    val tosError: FieldIssue? = null,
    val banner: AuthError? = null,
    val isLoading: Boolean = false,
    /** Non-null once sign-up succeeded → pending-confirmation UI for this email. */
    val pendingEmail: String? = null,
)

sealed interface SignUpIntent {
    data class EmailChanged(val value: String) : SignUpIntent
    data class PasswordChanged(val value: String) : SignUpIntent
    data class ConfirmChanged(val value: String) : SignUpIntent
    data object TosToggled : SignUpIntent
    data object Submit : SignUpIntent
    data object Resend : SignUpIntent
    data object Continue : SignUpIntent
    data object DismissBanner : SignUpIntent
}

@HiltViewModel
class SignUpViewModel @Inject constructor(
    private val repository: AuthRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SignUpUiState())
    val uiState: StateFlow<SignUpUiState> = _uiState.asStateFlow()

    fun onIntent(intent: SignUpIntent) {
        when (intent) {
            is SignUpIntent.EmailChanged -> _uiState.update {
                it.copy(email = intent.value, emailError = null, banner = null)
            }

            is SignUpIntent.PasswordChanged -> _uiState.update {
                it.copy(password = intent.value, passwordError = null, banner = null)
            }

            is SignUpIntent.ConfirmChanged -> _uiState.update {
                it.copy(confirm = intent.value, confirmError = null, banner = null)
            }

            SignUpIntent.TosToggled -> _uiState.update {
                it.copy(acceptedTerms = !it.acceptedTerms, tosError = null, banner = null)
            }

            SignUpIntent.DismissBanner -> _uiState.update { it.copy(banner = null) }
            SignUpIntent.Submit -> submit()
            SignUpIntent.Resend -> resend()
            SignUpIntent.Continue -> continueConfirmed()
        }
    }

    private fun submit() {
        val state = _uiState.value
        val emailIssue = AuthValidation.email(state.email)
        val passwordIssue = AuthValidation.password(state.password)
        val confirmIssue = AuthValidation.confirm(state.password, state.confirm)
        val tosIssue = AuthValidation.acceptedTerms(state.acceptedTerms)
        if (emailIssue != null || passwordIssue != null || confirmIssue != null || tosIssue != null) {
            _uiState.update {
                it.copy(
                    emailError = emailIssue,
                    passwordError = passwordIssue,
                    confirmError = confirmIssue,
                    tosError = tosIssue,
                    banner = null,
                )
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, banner = null) }
            when (val result = repository.signUp(state.email.trim(), state.password)) {
                is AuthResult.Success -> _uiState.update {
                    it.copy(isLoading = false, pendingEmail = state.email.trim())
                }

                is AuthResult.Failure -> _uiState.update {
                    it.copy(isLoading = false, banner = result.error)
                }
            }
        }
    }

    private fun resend() {
        val email = _uiState.value.pendingEmail ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, banner = null) }
            when (val result = repository.resendConfirmation(email)) {
                // Quiet success (emails are rate-limited server-side: 2/hour-ish);
                // failures surface as the shared banner (incl. rate-limit copy).
                is AuthResult.Success -> _uiState.update { it.copy(isLoading = false) }
                is AuthResult.Failure -> _uiState.update {
                    it.copy(isLoading = false, banner = result.error)
                }
            }
        }
    }

    private fun continueConfirmed() {
        val state = _uiState.value
        val email = state.pendingEmail ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, banner = null) }
            when (val result = repository.signIn(email, state.password)) {
                // Confirmed → session flips → gate shows the shell.
                is AuthResult.Success -> _uiState.update { it.copy(isLoading = false) }
                is AuthResult.Failure -> _uiState.update {
                    it.copy(isLoading = false, banner = result.error)
                }
            }
        }
    }
}

@Composable
fun SignUpScreen(
    onGoToLogin: () -> Unit,
    viewModel: SignUpViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    SignUpContent(
        state = state,
        onIntent = viewModel::onIntent,
        onGoToLogin = onGoToLogin,
        onOpenEmail = {
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_APP_EMAIL)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        },
    )
}

@Composable
fun SignUpContent(
    state: SignUpUiState,
    onIntent: (SignUpIntent) -> Unit,
    onGoToLogin: () -> Unit,
    onOpenEmail: () -> Unit,
) {
    if (state.pendingEmail != null) {
        PendingConfirmation(
            state = state,
            onIntent = onIntent,
            onGoToLogin = onGoToLogin,
            onOpenEmail = onOpenEmail,
        )
        return
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        androidx.compose.foundation.layout.Spacer(
            modifier = Modifier.fillMaxWidth().padding(top = 72.dp),
        )
        Text(
            text = stringResource(R.string.auth_signup_title),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(bottom = 20.dp),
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
            onValueChange = { onIntent(SignUpIntent.EmailChanged(it)) },
            label = { Text(stringResource(R.string.auth_email)) },
            singleLine = true,
            isError = state.emailError != null,
            supportingText = state.emailError?.let { { Text(it.message()) } },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = state.password,
            onValueChange = { onIntent(SignUpIntent.PasswordChanged(it)) },
            label = { Text(stringResource(R.string.auth_password)) },
            singleLine = true,
            isError = state.passwordError != null,
            supportingText = state.passwordError?.let { { Text(it.passwordMessage()) } },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
        )
        OutlinedTextField(
            value = state.confirm,
            onValueChange = { onIntent(SignUpIntent.ConfirmChanged(it)) },
            label = { Text(stringResource(R.string.auth_confirm_password)) },
            singleLine = true,
            isError = state.confirmError != null,
            supportingText = state.confirmError?.let { { Text(it.confirmMessage()) } },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
        ) {
            Checkbox(
                checked = state.acceptedTerms,
                onCheckedChange = { onIntent(SignUpIntent.TosToggled) },
            )
            Text(
                text = stringResource(R.string.auth_terms),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
        state.tosError?.let {
            Text(
                text = it.message(),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Button(
            onClick = { onIntent(SignUpIntent.Submit) },
            enabled = !state.isLoading,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
        ) {
            if (state.isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )
            } else {
                Text(stringResource(R.string.auth_sign_up))
            }
        }
        TextButton(onClick = onGoToLogin) {
            Text(stringResource(R.string.auth_login_link))
        }
    }
}

@Composable
private fun PendingConfirmation(
    state: SignUpUiState,
    onIntent: (SignUpIntent) -> Unit,
    onGoToLogin: () -> Unit,
    onOpenEmail: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        Text(
            text = stringResource(R.string.auth_verify_title),
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(
            text = stringResource(R.string.auth_verify_body, state.pendingEmail.orEmpty()),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 12.dp, bottom = 20.dp),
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
        Button(
            onClick = { onIntent(SignUpIntent.Continue) },
            enabled = !state.isLoading,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.auth_continue_confirmed))
        }
        OutlinedButton(
            onClick = onOpenEmail,
            enabled = !state.isLoading,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
        ) {
            Text(stringResource(R.string.auth_open_email))
        }
        TextButton(
            onClick = { onIntent(SignUpIntent.Resend) },
            enabled = !state.isLoading,
        ) {
            Text(stringResource(R.string.auth_resend))
        }
        TextButton(onClick = onGoToLogin) {
            Text(stringResource(R.string.auth_login_link))
        }
    }
}
