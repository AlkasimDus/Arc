package com.arc.app.feature.auth

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.arc.app.R
import com.arc.app.feature.auth.domain.AuthError
import com.arc.app.feature.auth.domain.FieldIssue

/** Composable copy mapping for auth validation + banner errors (shared by both screens). */
@Composable
fun FieldIssue.message(): String = when (this) {
    FieldIssue.EMPTY -> stringResource(R.string.auth_err_email_empty)
    FieldIssue.BAD_EMAIL -> stringResource(R.string.auth_err_email_invalid)
    FieldIssue.SHORT_PASSWORD -> stringResource(R.string.auth_err_password_min)
    FieldIssue.MISMATCH -> stringResource(R.string.auth_err_mismatch)
    FieldIssue.TOS_REQUIRED -> stringResource(R.string.auth_err_tos)
}

/** Password-specific EMPTY wording (email EMPTY uses the email copy above). */
@Composable
fun FieldIssue.passwordMessage(): String = when (this) {
    FieldIssue.EMPTY -> stringResource(R.string.auth_err_password_empty)
    else -> message()
}

/** Confirm-field EMPTY wording. */
@Composable
fun FieldIssue.confirmMessage(): String = when (this) {
    FieldIssue.EMPTY -> stringResource(R.string.auth_err_confirm_empty)
    else -> message()
}

@Composable
fun AuthError.bannerMessage(): String = when (this) {
    AuthError.InvalidCredentials -> stringResource(R.string.auth_error_credentials)
    AuthError.EmailExists -> stringResource(R.string.auth_error_exists)
    AuthError.EmailNotConfirmed -> stringResource(R.string.auth_error_unconfirmed)
    AuthError.WeakPassword -> stringResource(R.string.auth_error_weak)
    AuthError.RateLimited -> stringResource(R.string.auth_rate_limited)
    AuthError.Network -> stringResource(R.string.error_network)
    AuthError.Unknown -> stringResource(R.string.error_generic)
}
