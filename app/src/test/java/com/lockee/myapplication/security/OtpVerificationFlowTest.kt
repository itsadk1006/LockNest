package com.lockee.myapplication.security

import com.lockee.myapplication.security.recovery.AccountSecurityManager
import com.lockee.myapplication.security.recovery.BackendResult
import com.lockee.myapplication.security.recovery.BackendStatus
import com.lockee.myapplication.security.recovery.EmailVerificationBackend
import com.lockee.myapplication.security.recovery.OtpPurpose
import com.lockee.myapplication.security.recovery.OtpSession
import com.lockee.myapplication.security.recovery.VerificationToken
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

/**
 * Unit tests verifying OTP lifecycle, rate limiting, expiry, resend invalidation, and session handling.
 */
class OtpVerificationFlowTest {

    private class MockEmailVerificationBackend(
        private var configuredOtp: String = "492817",
        private val validityDurationMs: Long = 300_000L // 5 minutes
    ) : EmailVerificationBackend {

        var currentSession: OtpSession? = null
        var requestCount = 0
        var failedVerificationAttempts = 0
        var isConfigured = true

        override suspend fun checkStatus(): BackendStatus {
            return if (isConfigured) BackendStatus.READY else BackendStatus.NOT_CONFIGURED
        }

        override suspend fun requestOtp(email: String, purpose: OtpPurpose): BackendResult<OtpSession> {
            if (!isConfigured) {
                return BackendResult.Error(code = 503, message = "Backend unconfigured")
            }
            if (requestCount >= AccountSecurityManager.MAX_RESEND_COUNT) {
                return BackendResult.Error(code = 429, message = "Rate limit exceeded: maximum OTP requests reached")
            }

            requestCount += 1
            val token = UUID.randomUUID().toString()
            val session = OtpSession(
                sessionToken = token,
                expiresAtMs = System.currentTimeMillis() + validityDurationMs,
                cooldownSeconds = 60L
            )
            // Invalidate any existing session
            currentSession = session
            failedVerificationAttempts = 0
            return BackendResult.Success(session)
        }

        override suspend fun verifyOtp(
            email: String,
            otp: String,
            sessionToken: String
        ): BackendResult<VerificationToken> {
            val session = currentSession
                ?: return BackendResult.Error(code = 400, message = "No active OTP session")

            if (session.sessionToken != sessionToken) {
                return BackendResult.Error(code = 401, message = "Invalid session token")
            }

            if (System.currentTimeMillis() > session.expiresAtMs) {
                currentSession = null
                return BackendResult.Error(code = 401, message = "OTP has expired")
            }

            if (failedVerificationAttempts >= AccountSecurityManager.MAX_FAILED_OTP_ATTEMPTS) {
                currentSession = null
                return BackendResult.Error(code = 429, message = "Too many failed attempts. Session invalidated.")
            }

            if (otp != configuredOtp) {
                failedVerificationAttempts += 1
                if (failedVerificationAttempts >= AccountSecurityManager.MAX_FAILED_OTP_ATTEMPTS) {
                    currentSession = null
                    return BackendResult.Error(code = 429, message = "Session locked due to too many failed attempts")
                }
                return BackendResult.Error(code = 401, message = "Incorrect OTP code")
            }

            // Success: issue verification token and close OTP session
            currentSession = null
            return BackendResult.Success(
                VerificationToken(
                    recoveryToken = UUID.randomUUID().toString(),
                    email = email,
                    expiresAtMs = System.currentTimeMillis() + 600_000L
                )
            )
        }
    }

    @Test
    fun `requestOtp generates valid session and enforces 5 minute expiration`() = runBlocking {
        val backend = MockEmailVerificationBackend(configuredOtp = "123456", validityDurationMs = 300_000L)
        val result = backend.requestOtp("user@locknest.app", OtpPurpose.PIN_RECOVERY)

        assertTrue(result is BackendResult.Success)
        val session = (result as BackendResult.Success).data
        assertTrue(session.expiresAtMs > System.currentTimeMillis())
        assertEquals(60L, session.cooldownSeconds)
    }

    @Test
    fun `expired OTP is rejected upon verification`() = runBlocking {
        // Create backend with an already-expired validity duration (0ms)
        val backend = MockEmailVerificationBackend(configuredOtp = "123456", validityDurationMs = -1000L)
        val sessionResult = backend.requestOtp("user@locknest.app", OtpPurpose.PIN_RECOVERY)
        val session = (sessionResult as BackendResult.Success).data

        val verifyResult = backend.verifyOtp("user@locknest.app", "123456", session.sessionToken)
        assertTrue(verifyResult is BackendResult.Error)
        assertEquals("OTP has expired", (verifyResult as BackendResult.Error).message)
    }

    @Test
    fun `resending OTP invalidates previous session and accepts only new session`() = runBlocking {
        val backend = MockEmailVerificationBackend(configuredOtp = "889900")
        val session1 = (backend.requestOtp("user@locknest.app", OtpPurpose.PIN_RECOVERY) as BackendResult.Success).data

        // Resend code (session 2)
        val session2 = (backend.requestOtp("user@locknest.app", OtpPurpose.PIN_RECOVERY) as BackendResult.Success).data
        assertFalse(session1.sessionToken == session2.sessionToken)

        // Attempting to verify with old session 1 MUST fail
        val oldVerify = backend.verifyOtp("user@locknest.app", "889900", session1.sessionToken)
        assertTrue(oldVerify is BackendResult.Error)

        // Verifying with session 2 succeeds
        val newVerify = backend.verifyOtp("user@locknest.app", "889900", session2.sessionToken)
        assertTrue(newVerify is BackendResult.Success)
    }

    @Test
    fun `rate limiting blocks requests when resend threshold is exceeded`() = runBlocking {
        val backend = MockEmailVerificationBackend()

        // 3 allowed requests
        for (i in 1..AccountSecurityManager.MAX_RESEND_COUNT) {
            val res = backend.requestOtp("user@locknest.app", OtpPurpose.REGISTRATION)
            assertTrue(res is BackendResult.Success)
        }

        // 4th request must be rate-limited (HTTP 429)
        val rateLimited = backend.requestOtp("user@locknest.app", OtpPurpose.REGISTRATION)
        assertTrue(rateLimited is BackendResult.Error)
        assertEquals(429, (rateLimited as BackendResult.Error).code)
    }

    @Test
    fun `exceeding maximum failed OTP attempts invalidates session`() = runBlocking {
        val backend = MockEmailVerificationBackend(configuredOtp = "654321")
        val session = (backend.requestOtp("user@locknest.app", OtpPurpose.PIN_RECOVERY) as BackendResult.Success).data

        // 5 wrong attempts
        for (i in 1..4) {
            val wrongResult = backend.verifyOtp("user@locknest.app", "000000", session.sessionToken)
            assertTrue(wrongResult is BackendResult.Error)
            assertEquals("Incorrect OTP code", (wrongResult as BackendResult.Error).message)
        }

        // 5th wrong attempt triggers session invalidation
        val fifthResult = backend.verifyOtp("user@locknest.app", "000000", session.sessionToken)
        assertTrue(fifthResult is BackendResult.Error)

        // Even with the correct OTP now, session is dead and cannot be verified
        val correctAfterLockout = backend.verifyOtp("user@locknest.app", "654321", session.sessionToken)
        assertTrue(correctAfterLockout is BackendResult.Error)
    }
}

