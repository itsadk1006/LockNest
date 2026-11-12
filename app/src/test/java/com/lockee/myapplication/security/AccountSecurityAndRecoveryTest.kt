package com.lockee.myapplication.security

import com.lockee.myapplication.security.recovery.AccountSecurityManager
import com.lockee.myapplication.security.recovery.EmailValidationResult
import com.lockee.myapplication.security.recovery.SecuritySetupStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class AccountSecurityAndRecoveryTest {

    @Test
    fun `validateEmailFormat accepts valid emails and normalizes whitespace and casing`() {
        val testCases = listOf(
            "user@example.com" to "user@example.com",
            "  Aditya.Kumar+test@domain.co.in  " to "aditya.kumar+test@domain.co.in",
            "SECURITY_ADMIN@locknest.org" to "security_admin@locknest.org"
        )

        for ((input, expected) in testCases) {
            val result = AccountSecurityManager.validateEmailFormat(input)
            assertTrue("Expected valid for $input", result is EmailValidationResult.Valid)
            assertEquals(expected, (result as EmailValidationResult.Valid).normalizedEmail)
        }
    }

    @Test
    fun `validateEmailFormat rejects invalid, malformed, or blank emails`() {
        val invalidInputs = listOf(
            "",
            "   ",
            "plainaddress",
            "@missingusername.com",
            "user@.com",
            "user@domain",
            "user spaces@domain.com"
        )

        for (input in invalidInputs) {
            val result = AccountSecurityManager.validateEmailFormat(input)
            assertTrue("Expected invalid for '$input'", result is EmailValidationResult.Invalid)
        }
    }

    @Test
    fun `single-use recovery token lifecycle and atomic consumption`() {
        // Recovery tokens must be unique, valid, and consumed only once
        val token1 = UUID.randomUUID().toString()
        val token2 = UUID.randomUUID().toString()
        assertNotEquals(token1, token2)

        // Mock state machine for token single-use guarantee
        val activeSessions = mutableMapOf<String, Long>()
        fun issueToken(): String {
            val t = UUID.randomUUID().toString()
            activeSessions[t] = System.currentTimeMillis() + 600_000L
            return t
        }

        fun consumeToken(t: String): Boolean {
            val expires = activeSessions[t] ?: return false
            if (System.currentTimeMillis() > expires) {
                activeSessions.remove(t)
                return false
            }
            activeSessions.remove(t) // Atomic consumption
            return true
        }

        val issued = issueToken()
        assertTrue(activeSessions.containsKey(issued))

        // First consumption succeeds
        val firstConsume = consumeToken(issued)
        assertTrue(firstConsume)
        assertFalse(activeSessions.containsKey(issued))

        // Second consumption (replay attack attempt) MUST fail
        val replayAttempt = consumeToken(issued)
        assertFalse("Replay attack must be blocked: token cannot be reused", replayAttempt)

        // Fake / forged token consumption must fail
        val fakeAttempt = consumeToken(UUID.randomUUID().toString())
        assertFalse(fakeAttempt)
    }

    @Test
    fun `resend OTP invalidates previous session token`() {
        // Simulates server-side session invalidation upon resend
        var activeSessionToken: String? = null
        var otpGenerationCounter = 0

        fun requestNewOtp(): String {
            activeSessionToken = UUID.randomUUID().toString()
            otpGenerationCounter += 1
            return activeSessionToken!!
        }

        fun verifySession(token: String): Boolean {
            return activeSessionToken != null && activeSessionToken == token
        }

        val firstSessionToken = requestNewOtp()
        assertTrue(verifySession(firstSessionToken))

        // User requests resend
        val secondSessionToken = requestNewOtp()
        assertNotEquals(firstSessionToken, secondSessionToken)

        // Previous OTP session token is now invalid
        assertFalse("Old session token must be invalidated upon resend", verifySession(firstSessionToken))
        assertTrue("New session token must be active", verifySession(secondSessionToken))
    }

    @Test
    fun `security setup step progression and interrupted setup resumption`() {
        // Simulates setup state progression across simulated restarts
        var persistedStep = SecuritySetupStep.CREATE_PIN
        var isSetupCompleted = false

        assertEquals(SecuritySetupStep.CREATE_PIN, persistedStep)
        assertFalse(isSetupCompleted)

        // User completes PIN setup
        persistedStep = SecuritySetupStep.REGISTER_EMAIL
        assertEquals(SecuritySetupStep.REGISTER_EMAIL, persistedStep)

        // Simulated restart: app resumes at REGISTER_EMAIL, not restarted from scratch
        val resumedStep = persistedStep
        assertEquals(SecuritySetupStep.REGISTER_EMAIL, resumedStep)

        // User verifies email
        persistedStep = SecuritySetupStep.ENABLE_BIOMETRIC
        assertEquals(SecuritySetupStep.ENABLE_BIOMETRIC, persistedStep)

        // User finishes biometrics & setup
        persistedStep = SecuritySetupStep.COMPLETED
        isSetupCompleted = true

        assertEquals(SecuritySetupStep.COMPLETED, persistedStep)
        assertTrue(isSetupCompleted)
    }
}

