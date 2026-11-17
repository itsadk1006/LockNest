package com.lockee.myapplication.security.recovery

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class WorkerRecoveryBackendTest {

    @Before
    fun setUp() {
        WorkerRecoveryBackend.testBaseUrl = null
        WorkerRecoveryBackend.testTokenProvider = null
    }

    @After
    fun tearDown() {
        WorkerRecoveryBackend.testBaseUrl = null
        WorkerRecoveryBackend.testTokenProvider = null
    }

    @Test
    fun `getBaseUrl returns configured production worker URL by default`() {
        val url = WorkerRecoveryBackend.getBaseUrl(null)
        assertEquals("https://locknest-recovery-worker.itsadk1006.workers.dev", url)
        assertTrue("Worker URL must use HTTPS", url.startsWith("https://"))
    }

    @Test
    fun `getBaseUrl respects configured testBaseUrl and trims trailing slashes`() {
        WorkerRecoveryBackend.testBaseUrl = "https://custom-test-url.workers.dev///"
        assertEquals("https://custom-test-url.workers.dev", WorkerRecoveryBackend.getBaseUrl(null))
    }

    @Test
    fun `requestOtp fails with 503 when base URL is unconfigured`() = runBlocking {
        WorkerRecoveryBackend.testBaseUrl = "" // Explicitly unconfigured
        WorkerRecoveryBackend.testTokenProvider = { "mock-id-token" }
        val result = WorkerRecoveryBackend.requestOtp(context = null, deviceId = "test-device-id")

        assertTrue("Expected BackendResult.Error", result is BackendResult.Error)
        val error = result as BackendResult.Error
        assertEquals(503, error.code)
        assertTrue(error.message.contains("not configured"))
    }

    @Test
    fun `requestOtp fails with 400 when insecure HTTP URL is provided`() = runBlocking {
        WorkerRecoveryBackend.testBaseUrl = "http://insecure-domain.workers.dev"
        WorkerRecoveryBackend.testTokenProvider = { "mock-id-token" }
        val result = WorkerRecoveryBackend.requestOtp(context = null, deviceId = "test-device-id")

        assertTrue("Expected BackendResult.Error", result is BackendResult.Error)
        val error = result as BackendResult.Error
        assertEquals(400, error.code)
        assertTrue(error.message.contains("must use HTTPS"))
    }

    @Test
    fun `requestOtp fails with 401 when Firebase user is not authenticated`() = runBlocking {
        WorkerRecoveryBackend.testBaseUrl = "https://mock-worker.workers.dev"
        WorkerRecoveryBackend.testTokenProvider = { null } // No token

        val result = WorkerRecoveryBackend.requestOtp(context = null, deviceId = "test-device-id")
        assertTrue("Expected BackendResult.Error", result is BackendResult.Error)
        val error = result as BackendResult.Error
        assertEquals(401, error.code)
        assertTrue(error.message.contains("authentication required"))
    }

    @Test
    fun `verifyOtp fails with 503 when base URL is unconfigured`() = runBlocking {
        WorkerRecoveryBackend.testBaseUrl = ""
        WorkerRecoveryBackend.testTokenProvider = { "mock-id-token" }
        val result = WorkerRecoveryBackend.verifyOtp(context = null, sessionToken = "session-1", otp = "123456", deviceId = "dev-1")

        assertTrue("Expected BackendResult.Error", result is BackendResult.Error)
        val error = result as BackendResult.Error
        assertEquals(503, error.code)
        assertTrue(error.message.contains("not configured"))
    }

    @Test
    fun `completeRecovery fails with 503 when base URL is unconfigured`() = runBlocking {
        WorkerRecoveryBackend.testBaseUrl = ""
        WorkerRecoveryBackend.testTokenProvider = { "mock-id-token" }
        val result = WorkerRecoveryBackend.completeRecovery(context = null, recoveryToken = "token-1", deviceId = "dev-1", idempotencyKey = "idemp-1")

        assertTrue("Expected BackendResult.Error", result is BackendResult.Error)
        val error = result as BackendResult.Error
        assertEquals(503, error.code)
        assertTrue(error.message.contains("not configured"))
    }

    @Test
    fun `WorkerOtpRequestResult data integrity`() {
        val result = WorkerOtpRequestResult(
            sessionToken = "session-uuid-1234",
            expiresInSeconds = 300,
            cooldownSeconds = 60L
        )

        assertEquals("session-uuid-1234", result.sessionToken)
        assertEquals(300, result.expiresInSeconds)
        assertEquals(60L, result.cooldownSeconds)
    }

    @Test
    fun `WorkerOtpVerifyResult data integrity`() {
        val result = WorkerOtpVerifyResult(
            recoveryToken = "grant-token-5678",
            expiresInSeconds = 900
        )

        assertEquals("grant-token-5678", result.recoveryToken)
        assertEquals(900, result.expiresInSeconds)
    }

    @Test
    fun `WorkerCompleteRecoveryResult data integrity`() {
        val result = WorkerCompleteRecoveryResult(
            success = true,
            message = "Master PIN recovery finalized successfully."
        )

        assertTrue(result.success)
        assertEquals("Master PIN recovery finalized successfully.", result.message)
    }
}
