package com.lockee.myapplication.security

import java.util.UUID

enum class RevokePermissionsStage {
    EXPLANATION,
    MASTER_PIN,
    BIOMETRIC_AUTH,
    READY_TO_REVOKE,
    COMPLETED,
    FAILED
}

sealed class RevokeResult {
    data class Success(val profilesUpdatedCount: Int, val globalAppsRemovedCount: Int) : RevokeResult()
    data class Failure(val errorMessage: String) : RevokeResult()
}

/**
 * Stateful, non-bypassable authorization guard for Revoke Permissions.
 *
 * Security guarantees:
 * - Enforces sequential execution: EXPLANATION -> MASTER_PIN -> BIOMETRIC_AUTH -> READY_TO_REVOKE.
 * - Never stores or logs plaintext PIN, biometric data, or recovery secrets.
 * - Issues cryptographically random in-memory single-use tokens upon successful PIN & biometric verification.
 * - Blocks duplicate or concurrent execution attempts.
 * - Wipes tokens on cancellation or completion.
 */
class RevokePermissionsGuard {

    var stage: RevokePermissionsStage = RevokePermissionsStage.EXPLANATION
        private set

    var secondFactorUsed: SecondFactorMethod? = null
        private set

    var failureReason: String? = null
        private set

    private var pinProofToken: String? = null
    private var biometricProofToken: String? = null
    private var isExecuting: Boolean = false
    private var hasCompleted: Boolean = false

    fun confirmExplanation(): Boolean {
        if (stage != RevokePermissionsStage.EXPLANATION || hasCompleted) return false
        stage = RevokePermissionsStage.MASTER_PIN
        return true
    }

    fun submitPinVerificationResult(pinMatches: Boolean, isLockedOut: Boolean): PinVerificationStepOutcome {
        if (stage != RevokePermissionsStage.MASTER_PIN || hasCompleted) {
            return PinVerificationStepOutcome.InvalidState
        }
        if (isLockedOut) {
            return PinVerificationStepOutcome.BlockedByLockout
        }
        if (!pinMatches) {
            return PinVerificationStepOutcome.RejectedWrongPin
        }
        pinProofToken = UUID.randomUUID().toString()
        stage = RevokePermissionsStage.BIOMETRIC_AUTH
        return PinVerificationStepOutcome.AdvancedToBiometric
    }

    fun markSecondFactorVerified(method: SecondFactorMethod): Boolean {
        if (stage != RevokePermissionsStage.BIOMETRIC_AUTH || pinProofToken == null || hasCompleted) {
            return false
        }
        biometricProofToken = UUID.randomUUID().toString()
        secondFactorUsed = method
        stage = RevokePermissionsStage.READY_TO_REVOKE
        return true
    }

    fun isAuthorizedToRevoke(): Boolean {
        return stage == RevokePermissionsStage.READY_TO_REVOKE &&
            pinProofToken != null &&
            biometricProofToken != null &&
            !isExecuting &&
            !hasCompleted
    }

    fun executeAuthorizedRevocation(
        performRevocation: () -> RevokeResult
    ): RevokeResult {
        if (!isAuthorizedToRevoke()) {
            return RevokeResult.Failure(
                "Revocation blocked: Master PIN and biometric verification are required."
            )
        }
        isExecuting = true
        return try {
            val result = performRevocation()
            when (result) {
                is RevokeResult.Success -> {
                    hasCompleted = true
                    pinProofToken = null
                    biometricProofToken = null
                    stage = RevokePermissionsStage.COMPLETED
                }
                is RevokeResult.Failure -> {
                    failureReason = result.errorMessage
                    stage = RevokePermissionsStage.FAILED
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
            stage = RevokePermissionsStage.EXPLANATION
        }
    }
}
