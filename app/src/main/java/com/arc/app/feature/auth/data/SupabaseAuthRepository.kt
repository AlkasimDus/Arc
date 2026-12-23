package com.arc.app.feature.auth.data

import com.arc.app.feature.auth.domain.AuthError
import com.arc.app.feature.auth.domain.AuthResult
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.OtpType
import io.github.jan.supabase.auth.SignOutScope
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.exception.AuthErrorCode
import io.github.jan.supabase.auth.exception.AuthRestException
import io.github.jan.supabase.auth.exception.AuthWeakPasswordException
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.flow.StateFlow
import java.io.IOException

/**
 * Live auth implementation (auth-kt 3.9.0). Confirmation uses the default
 * email LINK template (user decision 2026-12-17: keep default template) —
 * so sign-up sends a link, and the app only needs resend + "I've confirmed".
 */
class SupabaseAuthRepository(
    private val supabase: SupabaseClient,
) : AuthRepository {

    override val sessionStatus: StateFlow<SessionStatus> = supabase.auth.sessionStatus

    override suspend fun signUp(email: String, password: String): AuthResult<Unit> =
        guard {
            supabase.auth.signUpWith(Email) {
                this.email = email
                this.password = password
            }
        }

    override suspend fun signIn(email: String, password: String): AuthResult<Unit> =
        guard {
            supabase.auth.signInWith(Email) {
                this.email = email
                this.password = password
            }
        }

    override suspend fun resendConfirmation(email: String): AuthResult<Unit> =
        guard {
            supabase.auth.resendEmail(OtpType.Email.SIGNUP, email, null, null)
        }

    override suspend fun signOut(): AuthResult<Unit> {
        // Best-effort unlink before clearing the session: push_tokens RLS
        // permits deletion of the caller's rows only. Local sign-out always
        // follows, even when the device is offline.
        runCatching {
            val userId = supabase.auth.currentUserOrNull()?.id
            if (userId != null) {
                supabase.from("push_tokens").delete {
                    filter { eq("user_id", userId) }
                }
            }
        }
        return when (val result = guard { supabase.auth.signOut(SignOutScope.GLOBAL) }) {
            is AuthResult.Success -> result
            // Network/HTTP failure must not strand the user inside the app:
            // clear the local session so the gate falls back to Log in.
            is AuthResult.Failure -> guard { supabase.auth.signOut(SignOutScope.LOCAL) }
        }
    }

    private inline fun guard(block: () -> Unit): AuthResult<Unit> = try {
        block()
        AuthResult.Success(Unit)
    } catch (t: Throwable) {
        AuthResult.Failure(t.toAuthError())
    }
}

/** Maps auth-kt exceptions onto the [AuthError] model (docs/06 §7 boundary rule). */
fun Throwable.toAuthError(): AuthError = when (this) {
    is AuthWeakPasswordException -> AuthError.WeakPassword
    is AuthRestException -> when (errorCode) {
        AuthErrorCode.EmailExists -> AuthError.EmailExists
        AuthErrorCode.EmailNotConfirmed -> AuthError.EmailNotConfirmed
        AuthErrorCode.InvalidCredentials,
        AuthErrorCode.UserNotFound,
        -> AuthError.InvalidCredentials

        AuthErrorCode.WeakPassword -> AuthError.WeakPassword
        AuthErrorCode.OverEmailSendRateLimit,
        AuthErrorCode.OverRequestRateLimit,
        -> AuthError.RateLimited

        AuthErrorCode.EmailAddressInvalid -> AuthError.Unknown
        else ->
            if (statusCode == 429) AuthError.RateLimited else AuthError.Unknown
    }

    is IOException -> AuthError.Network
    else -> AuthError.Unknown
}
