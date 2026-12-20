package com.arc.app.feature.auth.data

import com.arc.app.feature.auth.domain.AuthResult
import kotlinx.coroutines.flow.StateFlow

/**
 * Auth interlude repository contract (SCR-03/04/05 + session restore).
 * The live implementation wraps supabase-kt Auth; tests fake this interface.
 */
interface AuthRepository {
    /** Session lifecycle: Initializing → Authenticated / NotAuthenticated (/ RefreshFailure). */
    val sessionStatus: StateFlow<io.github.jan.supabase.auth.status.SessionStatus>

    /** Sign up with email+password. Success = confirmation email sent (no session yet). */
    suspend fun signUp(email: String, password: String): AuthResult<Unit>

    /** Sign in. Success flips [sessionStatus] to Authenticated → the gate re-renders. */
    suspend fun signIn(email: String, password: String): AuthResult<Unit>

    /** Re-send the confirmation email (server rate-limited: rate_limit_email_sent). */
    suspend fun resendConfirmation(email: String): AuthResult<Unit>

    /** Best-effort sign-out: GLOBAL revoke, LOCAL fallback so the gate always flips. */
    suspend fun signOut(): AuthResult<Unit>
}
