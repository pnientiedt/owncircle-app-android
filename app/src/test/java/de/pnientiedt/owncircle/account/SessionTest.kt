package de.pnientiedt.owncircle.account

import org.junit.Assert.assertEquals
import org.junit.Test

class SessionTest {
    @Test
    fun `a refusal of the pre sign up means not invited`() {
        assertEquals(
            NotInvited::class,
            signInError("invalid_request", "PreSignUp failed with error not_invited. ")::class,
        )
    }

    @Test
    fun `other errors are a failed sign in`() {
        assertEquals(SignInFailed::class, signInError("access_denied", null)::class)
        assertEquals(SignInFailed::class, signInError(null, null)::class)
    }
}
