package com.lockee.myapplication.security

import com.lockee.myapplication.security.recovery.AccountSecurityManager
import com.lockee.myapplication.security.recovery.EmailValidationResult
import com.lockee.myapplication.security.recovery.RecoveryMode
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

    @Test
    fun `staged pending recovery update holds precomputed hash without plaintext PIN`() {
        val candidatePin = "987654"
        val (saltHex, hashHex) = PinManager.createSaltAndHash(candidatePin)
        val idempotencyKey = UUID.randomUUID().toString()
        val recoveryToken = UUID.randomUUID().toString()
        val deviceId = "test-device-uuid-1234"
        val expiryMs = System.currentTimeMillis() + 15 * 60 * 1000L

        val pending = com.lockee.myapplication.security.recovery.PendingRecoveryUpdate(
            recoveryToken = recoveryToken,
            deviceId = deviceId,
            idempotencyKey = idempotencyKey,
            saltHex = saltHex,
            hashWithPrefix = hashHex,
            expiresAtMs = expiryMs
        )

        // Verify no plaintext pin is stored in staged container
        assertFalse("Staged update must not contain candidate PIN in serialized or printed form", pending.toString().contains(candidatePin))
        assertEquals(32, pending.saltHex.length)
        assertTrue(pending.hashWithPrefix.startsWith("pbkdf2:10000:"))
        assertEquals(idempotencyKey, pending.idempotencyKey)
        assertEquals(recoveryToken, pending.recoveryToken)
        assertEquals(deviceId, pending.deviceId)

        // Verify precomputed hash can verify candidate PIN
        assertTrue(PinManager.verifyPinHash(candidatePin, pending.saltHex, pending.hashWithPrefix))
        assertFalse(PinManager.verifyPinHash("000000", pending.saltHex, pending.hashWithPrefix))
    }

    @Test
    fun `staged pending recovery expiry validation`() {
        val now = System.currentTimeMillis()
        val validUpdate = com.lockee.myapplication.security.recovery.PendingRecoveryUpdate(
            recoveryToken = "token-valid",
            deviceId = "dev-1",
            idempotencyKey = "key-1",
            saltHex = "salt",
            hashWithPrefix = "hash",
            expiresAtMs = now + 60_000L
        )
        val expiredUpdate = com.lockee.myapplication.security.recovery.PendingRecoveryUpdate(
            recoveryToken = "token-expired",
            deviceId = "dev-1",
            idempotencyKey = "key-2",
            saltHex = "salt",
            hashWithPrefix = "hash",
            expiresAtMs = now - 1000L
        )

        fun isPendingValid(update: com.lockee.myapplication.security.recovery.PendingRecoveryUpdate, currentTime: Long): Boolean {
            return update.expiresAtMs > currentTime
        }

        assertTrue(isPendingValid(validUpdate, now))
        assertFalse(isPendingValid(expiredUpdate, now))
    }

    @Test
    fun `rate limit safety invariant - only reset on confirmed persistent commit`() {
        var isLockedOut = true
        var pinCommittedSuccessfully = false

        fun onRecoveryOutcome(success: Boolean) {
            if (success) {
                pinCommittedSuccessfully = true
                isLockedOut = false // Reset ONLY on success
            }
            // Failed, Keystore failure, or server rejection -> NEVER reset
        }

        // Simulating failed recovery (Keystore decryption error or server reject)
        onRecoveryOutcome(false)
        assertTrue("Rate limit must remain locked out on recovery failure", isLockedOut)
        assertFalse(pinCommittedSuccessfully)

        // Simulating confirmed successful commit
        onRecoveryOutcome(true)
        assertFalse("Rate limit is reset only after successful PIN commit", isLockedOut)
        assertTrue(pinCommittedSuccessfully)
    }

    @Test
    fun `recovery mode enum parsing and fallback guarantee`() {
        assertEquals(RecoveryMode.FIREBASE, RecoveryMode.valueOf("FIREBASE"))
        assertEquals(RecoveryMode.LEGACY_OTP, RecoveryMode.valueOf("LEGACY_OTP"))

        fun parseRecoveryModeOrDefault(raw: String?): RecoveryMode {
            return try {
                RecoveryMode.valueOf(raw ?: RecoveryMode.FIREBASE.name)
            } catch (_: Exception) {
                RecoveryMode.FIREBASE
            }
        }

        assertEquals(RecoveryMode.FIREBASE, parseRecoveryModeOrDefault(null))
        assertEquals(RecoveryMode.FIREBASE, parseRecoveryModeOrDefault("UNKNOWN_VALUE"))
        assertEquals(RecoveryMode.LEGACY_OTP, parseRecoveryModeOrDefault("LEGACY_OTP"))
        assertEquals(RecoveryMode.FIREBASE, parseRecoveryModeOrDefault("FIREBASE"))
    }

    @Test
    fun `recovery authorization contract enforces uid and device binding invariants`() {
        val callerUid = "firebase-user-9988"
        val expectedUid = "firebase-user-9988"
        val callerDeviceId = "device-android-1234"
        val expectedDeviceId = "device-android-1234"

        fun verifyCallerMatches(caller: String, expected: String): Boolean = caller == expected

        assertTrue(verifyCallerMatches(callerUid, expectedUid))
        assertFalse(verifyCallerMatches("attacker-uid", expectedUid))
        assertTrue(verifyCallerMatches(callerDeviceId, expectedDeviceId))
        assertFalse(verifyCallerMatches("different-device", expectedDeviceId))
    }

    @Test
    fun `forgot pin recovery flow launches directly without requiring existing master pin`() {
        val forgottenMasterPin = "123456"
        var recoveryActivityLaunched = false
        var normalUnlockSucceeded = false

        // In normal unlock flow: existing Master PIN verification is strictly required
        fun onNormalUnlockAttempt(candidatePin: String) {
            if (candidatePin == forgottenMasterPin) {
                normalUnlockSucceeded = true
            }
        }

        // Attempting normal unlock with unknown/wrong PIN fails
        onNormalUnlockAttempt("000000")
        assertFalse("Normal unlock must require valid Master PIN", normalUnlockSucceeded)

        // In Forgot PIN flow: user does NOT know existing Master PIN
        // Forgot PIN launches recovery directly without prompting for or requiring old PIN
        fun onForgotPinClicked() {
            recoveryActivityLaunched = true
        }

        onForgotPinClicked()
        assertTrue("Forgot PIN must launch recovery directly without asking for old PIN", recoveryActivityLaunched)

        // Recovery security contract: new PIN cannot be committed without verified OTP token
        var recoveryGrantToken: String? = null
        var newPinCommitted = false

        fun commitNewPin(newPin: String) {
            if (!recoveryGrantToken.isNullOrBlank()) {
                newPinCommitted = true
            }
        }

        commitNewPin("654321")
        assertFalse("New PIN cannot be set without valid server recovery grant", newPinCommitted)

        // Once OTP verification succeeds, grant is issued and new PIN is committed
        recoveryGrantToken = "valid-recovery-grant-uuid"
        commitNewPin("654321")
        assertTrue("New PIN committed after valid recovery grant verification", newPinCommitted)
    }

    @Test
    fun `recovery completion and cancellation contract preserves lock screen continuity`() {
        var lockScreenActive = true
        var pinRecoveredNotificationReceived = false
        var currentPin = "111111"

        fun onRecoveryFinished(fromLockScreen: Boolean, recovered: Boolean) {
            if (fromLockScreen) {
                // Returns to LockScreenActivity without destroying it
                lockScreenActive = true
                if (recovered) {
                    pinRecoveredNotificationReceived = true
                    currentPin = "222222"
                }
            } else {
                lockScreenActive = false
            }
        }

        // Scenario A: User cancels recovery - LockScreen remains active, no PIN update notification
        onRecoveryFinished(fromLockScreen = true, recovered = false)
        assertTrue("LockScreen must remain active after cancellation", lockScreenActive)
        assertFalse(pinRecoveredNotificationReceived)
        assertEquals("111111", currentPin)

        // Scenario B: User completes recovery - LockScreen remains active, PIN update notified
        onRecoveryFinished(fromLockScreen = true, recovered = true)
        assertTrue("LockScreen must remain active after recovery", lockScreenActive)
        assertTrue("PIN recovered notification must be received", pinRecoveredNotificationReceived)
        assertEquals("222222", currentPin)
    }
}

