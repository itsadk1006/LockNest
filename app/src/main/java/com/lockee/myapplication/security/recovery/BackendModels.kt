package com.lockee.myapplication.security.recovery

/**
 * Purpose of the OTP verification request.
 */
enum class OtpPurpose {
    REGISTRATION,
    PIN_RECOVERY
}

/**
 * Session metadata returned by the verification backend when an OTP is dispatched.
 *
 * @param sessionToken Unpredictable backend session reference
 * @param expiresAtMs Absolute timestamp (ms) when OTP expires
 * @param cooldownSeconds Seconds before a resend can be requested
 */
data class OtpSession(
    val sessionToken: String,
    val expiresAtMs: Long,
    val cooldownSeconds: Long = 60L
)

/**
 * Single-use cryptographically secure recovery token issued upon successful OTP verification.
 *
 * @param recoveryToken Unique authorization token required to execute PIN reset
 * @param email The verified email address
 * @param expiresAtMs Expiration timestamp of the recovery session
 */
data class VerificationToken(
    val recoveryToken: String,
    val email: String,
    val expiresAtMs: Long
)

/**
 * Result returned upon verifying a registration OTP.
 */
data class RegistrationVerifyResult(
    val verified: Boolean,
    val email: String,
    val message: String
)

/**
 * Result returned when querying recovery status from the backend.
 */
data class EmailStatusResult(
    val email: String,
    val isRegistered: Boolean,
    val isVerified: Boolean
)

/**
 * Explicit result wrapper representing backend operation status.
 */
sealed class BackendResult<out T> {
    data class Success<out T>(val data: T) : BackendResult<T>()
    data class Error(
        val code: Int,
        val message: String,
        val isNetworkError: Boolean = false
    ) : BackendResult<Nothing>()
}

/**
 * Operational status of the email verification backend.
 */
enum class BackendStatus {
    READY,
    NOT_CONFIGURED,
    NETWORK_UNAVAILABLE
}
