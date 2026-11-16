package com.lockee.myapplication.security.recovery

/**
 * Interface contract for external email verification and OTP recovery backend.
 *
 * Security Requirements:
 * - OTPs must be generated and verified exclusively on the backend server.
 * - Local generation of OTPs as proof of email ownership is strictly prohibited.
 * - API secrets, SMTP credentials, and private keys must never reside in the mobile client.
 * - Real emails are dispatched through the configured transactional email provider.
 * - Recovery completion atomically consumes the single-use recovery authorization.
 */
interface EmailVerificationBackend {

    /**
     * Inspects connectivity and configuration of the backend service.
     */
    suspend fun checkStatus(): BackendStatus

    /**
     * Registers a recovery email address with the backend in pending verification state.
     */
    suspend fun registerEmail(
        email: String,
        deviceId: String? = null
    ): BackendResult<Boolean>

    /**
     * Requests dispatch of a cryptographically secure 6-digit OTP to [email].
     */
    suspend fun requestOtp(
        email: String,
        purpose: OtpPurpose,
        deviceId: String? = null
    ): BackendResult<OtpSession>

    /**
     * Submits an OTP for server-side verification against the active session.
     */
    suspend fun verifyOtp(
        email: String,
        otp: String,
        sessionToken: String,
        deviceId: String? = null
    ): BackendResult<VerificationToken>

    /**
     * Atomically consumes the single-use recovery authorization token on the backend
     * when the Master PIN reset is finalized on the device.
     * Supports idempotent retries via [idempotencyKey].
     */
    suspend fun completeRecovery(
        recoveryToken: String,
        deviceId: String? = null,
        idempotencyKey: String? = null
    ): BackendResult<Boolean>

    /**
     * Checks the verification status of an email address on the backend.
     */
    suspend fun checkEmailStatus(
        email: String
    ): BackendResult<EmailStatusResult>
}
