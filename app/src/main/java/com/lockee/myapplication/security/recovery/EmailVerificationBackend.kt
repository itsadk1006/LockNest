package com.lockee.myapplication.security.recovery

/**
 * Interface contract for external email verification and OTP providers.
 *
 * Security Requirements:
 * - OTPs must be generated and verified exclusively on the backend server.
 * - Local generation of OTPs as proof of email ownership is strictly prohibited.
 * - API secrets, SMTP credentials, and private keys must never reside in the mobile client.
 */
interface EmailVerificationBackend {

    /**
     * Inspects connectivity and configuration of the backend service.
     */
    suspend fun checkStatus(): BackendStatus

    /**
     * Requests dispatch of a cryptographically secure 6-digit OTP to [email].
     */
    suspend fun requestOtp(email: String, purpose: OtpPurpose): BackendResult<OtpSession>

    /**
     * Submits an OTP for server-side verification against the active session.
     */
    suspend fun verifyOtp(
        email: String,
        otp: String,
        sessionToken: String
    ): BackendResult<VerificationToken>
}

