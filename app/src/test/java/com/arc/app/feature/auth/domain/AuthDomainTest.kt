package com.arc.app.feature.auth.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Auth interlude validation contract (SCR-03/04 inline rules): email format,
 * 6-char minimum (server parity), confirm match, ToS acceptance.
 */
class AuthDomainTest {

    // --- email ---------------------------------------------------------------

    @Test
    fun `blank email is EMPTY`() {
        assertEquals(FieldIssue.EMPTY, AuthValidation.email("   "))
    }

    @Test
    fun `email without at-sign is BAD_EMAIL`() {
        assertEquals(FieldIssue.BAD_EMAIL, AuthValidation.email("not-an-email"))
    }

    @Test
    fun `email without domain dot is BAD_EMAIL`() {
        assertEquals(FieldIssue.BAD_EMAIL, AuthValidation.email("a@b"))
    }

    @Test
    fun `well-formed email passes with trim`() {
        assertNull(AuthValidation.email("  player@example.com "))
    }

    // --- password ------------------------------------------------------------

    @Test
    fun `blank password is EMPTY`() {
        assertEquals(FieldIssue.EMPTY, AuthValidation.password(""))
    }

    @Test
    fun `five-char password is SHORT_PASSWORD`() {
        assertEquals(FieldIssue.SHORT_PASSWORD, AuthValidation.password("12345"))
    }

    @Test
    fun `six-char password passes server minimum`() {
        assertNull(AuthValidation.password("123456"))
    }

    // --- confirm -------------------------------------------------------------

    @Test
    fun `blank confirm is EMPTY`() {
        assertEquals(FieldIssue.EMPTY, AuthValidation.confirm("123456", ""))
    }

    @Test
    fun `differing confirm is MISMATCH`() {
        assertEquals(FieldIssue.MISMATCH, AuthValidation.confirm("123456", "123457"))
    }

    @Test
    fun `matching confirm passes`() {
        assertNull(AuthValidation.confirm("123456", "123456"))
    }

    // --- terms ---------------------------------------------------------------

    @Test
    fun `unchecked terms is TOS_REQUIRED`() {
        assertEquals(FieldIssue.TOS_REQUIRED, AuthValidation.acceptedTerms(false))
    }

    @Test
    fun `checked terms passes`() {
        assertNull(AuthValidation.acceptedTerms(true))
    }
}
