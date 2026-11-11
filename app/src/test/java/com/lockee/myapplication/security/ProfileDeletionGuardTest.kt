package com.lockee.myapplication.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileDeletionGuardTest {

    @Test
    fun `cannot execute deletion without completing PIN and biometric stages`() {
        val guard = ProfileDeletionGuard("Work")
        var deleteInvoked = false

        val initialAttempt = guard.executeAuthorizedDeletion {
            deleteInvoked = true
            DeleteProfileResult.Success("Work", 0)
        }
        assertTrue(initialAttempt is DeleteProfileResult.Failure)
        assertFalse(deleteInvoked)

        // Confirm intent only moves to MASTER_PIN
        assertTrue(guard.confirmIntent())
        assertEquals(ProfileDeletionStage.MASTER_PIN, guard.stage)
        assertFalse(guard.markSecondFactorVerified(SecondFactorMethod.BIOMETRIC_STRONG))

        // After PIN succeeds, must STILL require biometric second factor
        val pinStep = guard.submitPinVerificationResult(pinMatches = true, isLockedOut = false)
        assertEquals(PinVerificationStepOutcome.AdvancedToBiometric, pinStep)
        val missingBioAttempt = guard.executeAuthorizedDeletion {
            deleteInvoked = true
            DeleteProfileResult.Success("Work", 0)
        }
        assertTrue(missingBioAttempt is DeleteProfileResult.Failure)
        assertFalse(deleteInvoked)
    }

    @Test
    fun `wrong PIN and lockout block progression to biometric stage`() {
        val guard = ProfileDeletionGuard("Work")
        guard.confirmIntent()

        val wrongOutcome = guard.submitPinVerificationResult(pinMatches = false, isLockedOut = false)
        assertEquals(PinVerificationStepOutcome.RejectedWrongPin, wrongOutcome)
        assertEquals(ProfileDeletionStage.MASTER_PIN, guard.stage)

        val lockedOutcome = guard.submitPinVerificationResult(pinMatches = true, isLockedOut = true)
        assertEquals(PinVerificationStepOutcome.BlockedByLockout, lockedOutcome)
        assertEquals(ProfileDeletionStage.MASTER_PIN, guard.stage)
    }

    @Test
    fun `authorized deletion succeeds once and prevents double-tap duplicate execution`() {
        val guard = ProfileDeletionGuard("Travel")
        var invocationCount = 0

        assertTrue(guard.confirmIntent())
        assertEquals(
            PinVerificationStepOutcome.AdvancedToBiometric,
            guard.submitPinVerificationResult(pinMatches = true, isLockedOut = false)
        )
        assertTrue(guard.markSecondFactorVerified(SecondFactorMethod.BIOMETRIC_STRONG))
        assertTrue(guard.isAuthorizedToDelete())

        val firstResult = guard.executeAuthorizedDeletion { target ->
            invocationCount += 1
            assertEquals("Travel", target)
            DeleteProfileResult.Success(target, 2)
        }
        assertTrue(firstResult is DeleteProfileResult.Success)
        assertEquals(ProfileDeletionStage.COMPLETED, guard.stage)
        assertFalse(guard.isAuthorizedToDelete())

        val secondTapResult = guard.executeAuthorizedDeletion { target ->
            invocationCount += 1
            DeleteProfileResult.Success(target, 2)
        }
        assertTrue(secondTapResult is DeleteProfileResult.Failure)
        assertEquals(1, invocationCount)
    }

    @Test
    fun `failed transactional deletion marks guard as FAILED and not COMPLETED`() {
        val guard = ProfileDeletionGuard("Travel")
        guard.confirmIntent()
        guard.submitPinVerificationResult(pinMatches = true, isLockedOut = false)
        guard.markSecondFactorVerified(SecondFactorMethod.BIOMETRIC_STRONG)

        val result = guard.executeAuthorizedDeletion {
            DeleteProfileResult.Failure("Disk write failed")
        }

        assertTrue(result is DeleteProfileResult.Failure)
        assertEquals(ProfileDeletionStage.FAILED, guard.stage)
        assertEquals("Disk write failed", guard.failureReason)
        assertFalse(guard.isAuthorizedToDelete())
    }

    @Test
    fun `cancel wipes proof tokens and returns guard to CONFIRMATION`() {
        val guard = ProfileDeletionGuard("Gaming")
        guard.confirmIntent()
        guard.submitPinVerificationResult(pinMatches = true, isLockedOut = false)
        guard.cancel()

        assertEquals(ProfileDeletionStage.CONFIRMATION, guard.stage)
        assertFalse(guard.markSecondFactorVerified(SecondFactorMethod.BIOMETRIC_STRONG))
        assertFalse(guard.isAuthorizedToDelete())
    }
}
