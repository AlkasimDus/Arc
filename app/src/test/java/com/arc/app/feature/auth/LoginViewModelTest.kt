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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Login VM contract (SCR-04): inline validation blocks the repo call, submit
 * drives loading → success (gate flips via sessionStatus) or banner mapping.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class LoginViewModelTest {

    private class FakeAuthRepository : AuthRepository {
        override val sessionStatus: StateFlow<SessionStatus> =
            MutableStateFlow(SessionStatus.NotAuthenticated())

        var signInResult: AuthResult<Unit> = AuthResult.Success(Unit)
        val signInCalls = mutableListOf<Pair<String, String>>()

        override suspend fun signUp(email: String, password: String): AuthResult<Unit> =
            AuthResult.Success(Unit)

        override suspend fun signIn(email: String, password: String): AuthResult<Unit> {
            signInCalls += email to password
            return signInResult
        }

        override suspend fun resendConfirmation(email: String): AuthResult<Unit> =
            AuthResult.Success(Unit)

        override suspend fun signOut(): AuthResult<Unit> = AuthResult.Success(Unit)
    }

    private lateinit var repository: FakeAuthRepository
    private lateinit var viewModel: LoginViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        repository = FakeAuthRepository()
        viewModel = LoginViewModel(repository)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `blank submit flags both fields and never calls signIn`() = runTest {
        viewModel.onIntent(LoginIntent.Submit)

        val state = viewModel.uiState.value
        assertEquals(FieldIssue.EMPTY, state.emailError)
        assertEquals(FieldIssue.EMPTY, state.passwordError)
        assertTrue(repository.signInCalls.isEmpty())
    }

    @Test
    fun `invalid email format blocks submit`() = runTest {
        viewModel.onIntent(LoginIntent.EmailChanged("nope"))
        viewModel.onIntent(LoginIntent.PasswordChanged("secret1"))
        viewModel.onIntent(LoginIntent.Submit)

        assertEquals(FieldIssue.BAD_EMAIL, viewModel.uiState.value.emailError)
        assertTrue(repository.signInCalls.isEmpty())
    }

    @Test
    fun `valid submit trims email and clears loading on success`() = runTest {
        viewModel.onIntent(LoginIntent.EmailChanged("  alice.dev@earna.test "))
        viewModel.onIntent(LoginIntent.PasswordChanged("FixturePass1!"))
        viewModel.onIntent(LoginIntent.Submit)

        val state = viewModel.uiState.value
        assertEquals(
            listOf("alice.dev@earna.test" to "FixturePass1!"),
            repository.signInCalls,
        )
        assertEquals(false, state.isLoading)
        assertNull(state.banner)
        assertNull(state.emailError)
    }

    @Test
    fun `invalid credentials surface as banner`() = runTest {
        repository.signInResult = AuthResult.Failure(AuthError.InvalidCredentials)
        viewModel.onIntent(LoginIntent.EmailChanged("alice.dev@earna.test"))
        viewModel.onIntent(LoginIntent.PasswordChanged("wrongpass1"))
        viewModel.onIntent(LoginIntent.Submit)

        assertEquals(AuthError.InvalidCredentials, viewModel.uiState.value.banner)
        assertEquals(false, viewModel.uiState.value.isLoading)
    }

    @Test
    fun `network failure surfaces as banner`() = runTest {
        repository.signInResult = AuthResult.Failure(AuthError.Network)
        viewModel.onIntent(LoginIntent.EmailChanged("alice.dev@earna.test"))
        viewModel.onIntent(LoginIntent.PasswordChanged("FixturePass1!"))
        viewModel.onIntent(LoginIntent.Submit)

        assertEquals(AuthError.Network, viewModel.uiState.value.banner)
    }

    @Test
    fun `typing clears previous banner and field errors`() = runTest {
        repository.signInResult = AuthResult.Failure(AuthError.InvalidCredentials)
        viewModel.onIntent(LoginIntent.EmailChanged("a@b.com"))
        viewModel.onIntent(LoginIntent.PasswordChanged("secret1"))
        viewModel.onIntent(LoginIntent.Submit)
        assertEquals(AuthError.InvalidCredentials, viewModel.uiState.value.banner)

        viewModel.onIntent(LoginIntent.EmailChanged("a@b.com"))
        assertNull(viewModel.uiState.value.banner)

        viewModel.onIntent(LoginIntent.EmailChanged("bad-email"))
        viewModel.onIntent(LoginIntent.Submit)
        assertEquals(FieldIssue.BAD_EMAIL, viewModel.uiState.value.emailError)
        assertNull(viewModel.uiState.value.banner)
    }
}
