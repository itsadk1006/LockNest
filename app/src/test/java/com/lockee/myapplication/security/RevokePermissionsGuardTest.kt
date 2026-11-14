package com.lockee.myapplication.security

import org.junit.Assert.*
import org.junit.Test

class RevokePermissionsGuardTest {

    @Test
    fun `initial state is EXPLANATION and cannot execute without auth`() {
        val guard = RevokePermissionsGuard()
        assertEquals(RevokePermissionsStage.EXPLANATION, guard.stage)
        assertFalse(guard.isAuthorizedToRevoke())

        var executed = false
        val attempt = guard.executeAuthorizedRevocation {
            executed = true
            RevokeResult.Success(1, 1)
        }
        assertTrue(attempt is RevokeResult.Failure)
        assertFalse(executed)
    }

    @Test
    fun `confirmExplanation transitions to MASTER_PIN`() {
        val guard = RevokePermissionsGuard()
        assertTrue(guard.confirmExplanation())
        assertEquals(RevokePermissionsStage.MASTER_PIN, guard.stage)
        // Cannot confirm again
        assertFalse(guard.confirmExplanation())
    }

    @Test
    fun `wrong PIN keeps stage at MASTER_PIN and rejects`() {
        val guard = RevokePermissionsGuard()
        guard.confirmExplanation()

        val outcome = guard.submitPinVerificationResult(pinMatches = false, isLockedOut = false)
        assertEquals(PinVerificationStepOutcome.RejectedWrongPin, outcome)
        assertEquals(RevokePermissionsStage.MASTER_PIN, guard.stage)
        assertFalse(guard.isAuthorizedToRevoke())
    }

    @Test
    fun `lockout blocks progression to biometric stage`() {
        val guard = RevokePermissionsGuard()
        guard.confirmExplanation()

        val outcome = guard.submitPinVerificationResult(pinMatches = true, isLockedOut = true)
        assertEquals(PinVerificationStepOutcome.BlockedByLockout, outcome)
        assertEquals(RevokePermissionsStage.MASTER_PIN, guard.stage)
        assertFalse(guard.isAuthorizedToRevoke())
    }

    @Test
    fun `correct PIN transitions to BIOMETRIC_AUTH`() {
        val guard = RevokePermissionsGuard()
        guard.confirmExplanation()

        val outcome = guard.submitPinVerificationResult(pinMatches = true, isLockedOut = false)
        assertEquals(PinVerificationStepOutcome.AdvancedToBiometric, outcome)
        assertEquals(RevokePermissionsStage.BIOMETRIC_AUTH, guard.stage)
    }

    @Test
    fun `cannot mark second factor without completing PIN stage`() {
        val guard = RevokePermissionsGuard()
        // Still at EXPLANATION
        assertFalse(guard.markSecondFactorVerified(SecondFactorMethod.BIOMETRIC_STRONG))

        guard.confirmExplanation()
        // At MASTER_PIN without submit
        assertFalse(guard.markSecondFactorVerified(SecondFactorMethod.BIOMETRIC_STRONG))
    }

    @Test
    fun `marking second factor moves to READY_TO_REVOKE`() {
        val guard = RevokePermissionsGuard()
        guard.confirmExplanation()
        guard.submitPinVerificationResult(pinMatches = true, isLockedOut = false)

        assertTrue(guard.markSecondFactorVerified(SecondFactorMethod.BIOMETRIC_STRONG))
        assertEquals(RevokePermissionsStage.READY_TO_REVOKE, guard.stage)
        assertEquals(SecondFactorMethod.BIOMETRIC_STRONG, guard.secondFactorUsed)
        assertTrue(guard.isAuthorizedToRevoke())
    }

    @Test
    fun `device credential recovery is accepted as valid second factor`() {
        val guard = RevokePermissionsGuard()
        guard.confirmExplanation()
        guard.submitPinVerificationResult(pinMatches = true, isLockedOut = false)

        assertTrue(guard.markSecondFactorVerified(SecondFactorMethod.DEVICE_CREDENTIAL_RECOVERY))
        assertEquals(RevokePermissionsStage.READY_TO_REVOKE, guard.stage)
        assertEquals(SecondFactorMethod.DEVICE_CREDENTIAL_RECOVERY, guard.secondFactorUsed)
        assertTrue(guard.isAuthorizedToRevoke())
    }

    @Test
    fun `authorized revocation succeeds and prevents duplicate double-tap execution`() {
        val guard = RevokePermissionsGuard()
        guard.confirmExplanation()
        guard.submitPinVerificationResult(pinMatches = true, isLockedOut = false)
        guard.markSecondFactorVerified(SecondFactorMethod.BIOMETRIC_STRONG)

        var invocationCount = 0
        val firstResult = guard.executeAuthorizedRevocation {
            invocationCount += 1
            RevokeResult.Success(profilesUpdatedCount = 3, globalAppsRemovedCount = 5)
        }

        assertTrue(firstResult is RevokeResult.Success)
        val success = firstResult as RevokeResult.Success
        assertEquals(3, success.profilesUpdatedCount)
        assertEquals(5, success.globalAppsRemovedCount)
        assertEquals(RevokePermissionsStage.COMPLETED, guard.stage)
        assertFalse(guard.isAuthorizedToRevoke())

        // Duplicate second tap
        val secondTapResult = guard.executeAuthorizedRevocation {
            invocationCount += 1
            RevokeResult.Success(profilesUpdatedCount = 0, globalAppsRemovedCount = 0)
        }
        assertTrue(secondTapResult is RevokeResult.Failure)
        assertEquals(1, invocationCount)
    }

    @Test
    fun `failed transactional cleanup marks guard as FAILED and not COMPLETED`() {
        val guard = RevokePermissionsGuard()
        guard.confirmExplanation()
        guard.submitPinVerificationResult(pinMatches = true, isLockedOut = false)
        guard.markSecondFactorVerified(SecondFactorMethod.BIOMETRIC_STRONG)

        val result = guard.executeAuthorizedRevocation {
            RevokeResult.Failure("Storage persistence failed")
        }

        assertTrue(result is RevokeResult.Failure)
        assertEquals(RevokePermissionsStage.FAILED, guard.stage)
        assertEquals("Storage persistence failed", guard.failureReason)
        assertFalse(guard.isAuthorizedToRevoke())
    }

    @Test
    fun `cancel wipes proof tokens and resets to EXPLANATION`() {
        val guard = RevokePermissionsGuard()
        guard.confirmExplanation()
        guard.submitPinVerificationResult(pinMatches = true, isLockedOut = false)
        guard.cancel()

        assertEquals(RevokePermissionsStage.EXPLANATION, guard.stage)
        assertFalse(guard.markSecondFactorVerified(SecondFactorMethod.BIOMETRIC_STRONG))
        assertFalse(guard.isAuthorizedToRevoke())
    }
}
