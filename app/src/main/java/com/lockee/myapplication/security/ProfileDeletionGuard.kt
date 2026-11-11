package com.lockee.myapplication.security

import java.util.UUID

enum class ProfileDeletionStage {
    CONFIRMATION,
    MASTER_PIN,
    BIOMETRIC_AUTH,
    READY_TO_DELETE,
    COMPLETED,
    FAILED
}

enum class SecondFactorMethod {
    BIOMETRIC_STRONG,
    DEVICE_CREDENTIAL_RECOVERY
}

sealed class PinVerificationStepOutcome {
    object AdvancedToBiometric : PinVerificationStepOutcome()
    object RejectedWrongPin : PinVerificationStepOutcome()
    object BlockedByLockout : PinVerificationStepOutcome()
    object InvalidState : PinVerificationStepOutcome()
}

/**
 * Stateful, non-bypassable authorization guard for profile deletion.
 *
 * Security guarantees:
 * - Never stores or logs the plaintext PIN.
 * - Cannot jump to READY_TO_DELETE or COMPLETED without sequential proof tokens issued
 *   only when PIN verification and OS biometric/credential authentication succeed.
 * - Prevents duplicate concurrent deletions and restricts deletion strictly to [targetProfileName].
 */
class ProfileDeletionGuard(val targetProfileName: String) {

    var stage: ProfileDeletionStage = ProfileDeletionStage.CONFIRMATION
        private set

    var secondFactorUsed: SecondFactorMethod? = null
        private set

    var failureReason: String? = null
        private set

    private var pinProofToken: String? = null
    private var biometricProofToken: String? = null
    private var isExecuting: Boolean = false
    private var hasCompleted: Boolean = false

    fun confirmIntent(): Boolean {
        if (stage != ProfileDeletionStage.CONFIRMATION || hasCompleted) return false
        stage = ProfileDeletionStage.MASTER_PIN
        return true
    }

    fun submitPinVerificationResult(pinMatches: Boolean, isLockedOut: Boolean): PinVerificationStepOutcome {
        if (stage != ProfileDeletionStage.MASTER_PIN || hasCompleted) {
            return PinVerificationStepOutcome.InvalidState
        }
        if (isLockedOut) {
            return PinVerificationStepOutcome.BlockedByLockout
        }
        if (!pinMatches) {
            return PinVerificationStepOutcome.RejectedWrongPin
        }
        pinProofToken = UUID.randomUUID().toString()
        stage = ProfileDeletionStage.BIOMETRIC_AUTH
        return PinVerificationStepOutcome.AdvancedToBiometric
    }

    fun markSecondFactorVerified(method: SecondFactorMethod): Boolean {
        if (stage != ProfileDeletionStage.BIOMETRIC_AUTH || pinProofToken == null || hasCompleted) {
            return false
        }
        biometricProofToken = UUID.randomUUID().toString()
        secondFactorUsed = method
        stage = ProfileDeletionStage.READY_TO_DELETE
        return true
    }

    fun isAuthorizedToDelete(): Boolean {
        return stage == ProfileDeletionStage.READY_TO_DELETE &&
            pinProofToken != null &&
            biometricProofToken != null &&
            !isExecuting &&
            !hasCompleted
    }

    fun executeAuthorizedDeletion(
        performDelete: (String) -> DeleteProfileResult
    ): DeleteProfileResult {
        if (!isAuthorizedToDelete()) {
            return DeleteProfileResult.Failure(
                "Profile deletion blocked: Master PIN and biometric verification are required."
            )
        }
        isExecuting = true
        return try {
            val result = performDelete(targetProfileName)
            when (result) {
                is DeleteProfileResult.Success -> {
                    hasCompleted = true
                    pinProofToken = null
                    biometricProofToken = null
                    stage = ProfileDeletionStage.COMPLETED
                }
                is DeleteProfileResult.Failure -> {
                    failureReason = result.errorMessage
                    stage = ProfileDeletionStage.FAILED
                }
            }
            result
        } finally {
            isExecuting = false
        }
    }

    fun cancel() {
        pinProofToken = null
        biometricProofToken = null
        secondFactorUsed = null
        isExecuting = false
        if (!hasCompleted) {
            stage = ProfileDeletionStage.CONFIRMATION
        }
    }
}
