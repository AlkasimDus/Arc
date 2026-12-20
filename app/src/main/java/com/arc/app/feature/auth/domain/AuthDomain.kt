package com.arc.app.feature.auth.domain

/**
 * Auth interlude (approved 2026-12-18) — pure domain pieces for the minimal
 * sign-in/sign-up flow: field validation plus the repository error model.
 * Keep this file free of Android/Supabase imports so it stays unit-testable.
 */

/** Minimum password length — matches the Supabase project config (docs/08). */
const val MIN_PASSWORD_LENGTH = 6

/** Per-field validation outcomes; the UI maps these to string resources. */
enum class FieldIssue {
    EMPTY,
    BAD_EMAIL,
    SHORT_PASSWORD,
    MISMATCH,
    TOS_REQUIRED,
}

object AuthValidation {
    // Deliberately simple: the server remains the final authority (docs/04 inline rules).
    private val emailPattern = Regex("""^[^@\s]+@[^@\s]+\.[^@\s]+$""")

    fun email(raw: String): FieldIssue? = when {
        raw.isBlank() -> FieldIssue.EMPTY
        !emailPattern.matches(raw.trim()) -> FieldIssue.BAD_EMAIL
        else -> null
    }

    fun password(raw: String): FieldIssue? = when {
        raw.isBlank() -> FieldIssue.EMPTY
        raw.length < MIN_PASSWORD_LENGTH -> FieldIssue.SHORT_PASSWORD
        else -> null
    }

    fun confirm(password: String, confirmation: String): FieldIssue? = when {
        confirmation.isBlank() -> FieldIssue.EMPTY
        confirmation != password -> FieldIssue.MISMATCH
        else -> null
    }

    fun acceptedTerms(accepted: Boolean): FieldIssue? =
        if (accepted) null else FieldIssue.TOS_REQUIRED
}

/**
 * Auth-layer failures. The core [com.arc.app.core.domain.AppError] stays
 * untouched (exhaustive `when`s elsewhere); auth carries richer semantics
 * the login/sign-up screens need for their banners.
 */
sealed interface AuthError {
    data object InvalidCredentials : AuthError
    data object EmailExists : AuthError
    data object EmailNotConfirmed : AuthError
    data object WeakPassword : AuthError
    data object RateLimited : AuthError
    data object Network : AuthError
    data object Unknown : AuthError
}

/** Repository result type for auth operations. */
sealed interface AuthResult<out T> {
    data class Success<T>(val data: T) : AuthResult<T>
    data class Failure(val error: AuthError) : AuthResult<Nothing>
}
