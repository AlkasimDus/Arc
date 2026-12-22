package com.arc.app.feature.auth

import com.arc.app.feature.auth.data.AuthRepository
import com.arc.app.feature.auth.domain.AuthError
import com.arc.app.feature.auth.domain.AuthResult
import com.arc.app.feature.auth.domain.FieldIssue
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Sign-up VM contract (SCR-03 + pending confirmation): field validation gates
 * the repo call, success moves to pendingEmail, "I've confirmed" signs in,
 * resend failures surface the shared banner.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class SignUpViewModelTest {

    private class FakeAuthRepository : AuthRepository {
        override val sessionStatus: StateFlow<SessionStatus> =
            MutableStateFlow(SessionStatus.NotAuthenticated())

        var signUpResult: AuthResult<Unit> = AuthResult.Success(Unit)
        var signInResult: AuthResult<Unit> = AuthResult.Success(Unit)
        var resendResult: AuthResult<Unit> = AuthResult.Success(Unit)
        val signUpCalls = mutableListOf<Pair<String, String>>()
        val signInCalls = mutableListOf<String>()
        val resendCalls = mutableListOf<String>()

        override suspend fun signUp(email: String, password: String): AuthResult<Unit> {
            signUpCalls += email to password
            return signUpResult
        }

        override suspend fun signIn(email: String, password: String): AuthResult<Unit> {
            signInCalls += email
            return signInResult
        }

        override suspend fun resendConfirmation(email: String): AuthResult<Unit> {
            resendCalls += email
            return resendResult
        }

        override suspend fun signOut(): AuthResult<Unit> = AuthResult.Success(Unit)
    }

    private lateinit var repository: FakeAuthRepository
    private lateinit var viewModel: SignUpViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        repository = FakeAuthRepository()
        viewModel = SignUpViewModel(repository)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun fillValidForm() {
        viewModel.onIntent(SignUpIntent.EmailChanged("new.player@earna.test"))
        viewModel.onIntent(SignUpIntent.PasswordChanged("hunter2x"))
        viewModel.onIntent(SignUpIntent.ConfirmChanged("hunter2x"))
        viewModel.onIntent(SignUpIntent.TosToggled)
    }

    @Test
    fun `invalid email blocks submit`() = runTest {
        viewModel.onIntent(SignUpIntent.EmailChanged("bad"))
        viewModel.onIntent(SignUpIntent.PasswordChanged("hunter2x"))
        viewModel.onIntent(SignUpIntent.ConfirmChanged("hunter2x"))
        viewModel.onIntent(SignUpIntent.TosToggled)
        viewModel.onIntent(SignUpIntent.Submit)

        assertEquals(FieldIssue.BAD_EMAIL, viewModel.uiState.value.emailError)
        assertTrue(repository.signUpCalls.isEmpty())
    }

    @Test
    fun `short password flags SHORT_PASSWORD`() = runTest {
        viewModel.onIntent(SignUpIntent.EmailChanged("new.player@earna.test"))
        viewModel.onIntent(SignUpIntent.PasswordChanged("12345"))
        viewModel.onIntent(SignUpIntent.ConfirmChanged("12345"))
        viewModel.onIntent(SignUpIntent.TosToggled)
        viewModel.onIntent(SignUpIntent.Submit)

        assertEquals(FieldIssue.SHORT_PASSWORD, viewModel.uiState.value.passwordError)
        assertTrue(repository.signUpCalls.isEmpty())
    }

    @Test
    fun `confirm mismatch flags MISMATCH`() = runTest {
        viewModel.onIntent(SignUpIntent.EmailChanged("new.player@earna.test"))
        viewModel.onIntent(SignUpIntent.PasswordChanged("hunter2x"))
        viewModel.onIntent(SignUpIntent.ConfirmChanged("hunter2y"))
        viewModel.onIntent(SignUpIntent.TosToggled)
        viewModel.onIntent(SignUpIntent.Submit)

        assertEquals(FieldIssue.MISMATCH, viewModel.uiState.value.confirmError)
        assertTrue(repository.signUpCalls.isEmpty())
    }

    @Test
    fun `unchecked terms flags TOS_REQUIRED`() = runTest {
        viewModel.onIntent(SignUpIntent.EmailChanged("new.player@earna.test"))
        viewModel.onIntent(SignUpIntent.PasswordChanged("hunter2x"))
        viewModel.onIntent(SignUpIntent.ConfirmChanged("hunter2x"))
        viewModel.onIntent(SignUpIntent.Submit)

        assertEquals(FieldIssue.TOS_REQUIRED, viewModel.uiState.value.tosError)
        assertTrue(repository.signUpCalls.isEmpty())
    }

    @Test
    fun `valid submit reaches pending confirmation`() = runTest {
        fillValidForm()
        viewModel.onIntent(SignUpIntent.Submit)

        val state = viewModel.uiState.value
        assertEquals("new.player@earna.test", state.pendingEmail)
        assertEquals(false, state.isLoading)
        assertNull(state.banner)
        assertEquals(1, repository.signUpCalls.size)
    }

    @Test
    fun `existing email surfaces EmailExists banner without pending`() = runTest {
        repository.signUpResult = AuthResult.Failure(AuthError.EmailExists)
        fillValidForm()
        viewModel.onIntent(SignUpIntent.Submit)

        val state = viewModel.uiState.value
        assertEquals(AuthError.EmailExists, state.banner)
        assertNull(state.pendingEmail)
    }

    @Test
    fun `continue signs in with pending email`() = runTest {
        fillValidForm()
        viewModel.onIntent(SignUpIntent.Submit)
        viewModel.onIntent(SignUpIntent.Continue)

        assertEquals(listOf("new.player@earna.test"), repository.signInCalls)
        assertNull(viewModel.uiState.value.banner)
    }

    @Test
    fun `continue before confirming surfaces EmailNotConfirmed`() = runTest {
        repository.signInResult = AuthResult.Failure(AuthError.EmailNotConfirmed)
        fillValidForm()
        viewModel.onIntent(SignUpIntent.Submit)
        viewModel.onIntent(SignUpIntent.Continue)

        assertEquals(AuthError.EmailNotConfirmed, viewModel.uiState.value.banner)
        assertEquals(false, viewModel.uiState.value.isLoading)
    }

    @Test
    fun `resend failure surfaces banner and success stays quiet`() = runTest {
        fillValidForm()
        viewModel.onIntent(SignUpIntent.Submit)

        repository.resendResult = AuthResult.Failure(AuthError.RateLimited)
        viewModel.onIntent(SignUpIntent.Resend)
        assertEquals(AuthError.RateLimited, viewModel.uiState.value.banner)
        assertEquals(listOf("new.player@earna.test"), repository.resendCalls)

        repository.resendResult = AuthResult.Success(Unit)
        viewModel.onIntent(SignUpIntent.Resend)
        assertNull(viewModel.uiState.value.banner)
        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals(2, repository.resendCalls.size)
    }
}
