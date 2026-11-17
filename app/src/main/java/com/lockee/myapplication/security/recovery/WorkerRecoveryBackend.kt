package com.lockee.myapplication.security.recovery

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.firebase.auth.FirebaseAuth
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

data class WorkerOtpRequestResult(
    val sessionToken: String,
    val expiresInSeconds: Int,
    val cooldownSeconds: Long
)

data class WorkerOtpVerifyResult(
    val recoveryToken: String,
    val expiresInSeconds: Int
)

data class WorkerCompleteRecoveryResult(
    val success: Boolean,
    val message: String
)

/**
 * Cloudflare Worker REST Client for LockNest Master PIN Recovery
 *
 * Communicates with Cloudflare Worker edge endpoints backed by Cloudflare D1 and Resend:
 * - POST /recovery/request-otp
 * - POST /recovery/verify-otp
 * - POST /recovery/complete
 *
 * Security Requirements:
 * - Sends Firebase ID Token in `Authorization: Bearer <token>` header for all operations.
 * - Master PIN is NEVER sent across the network.
 * - Base URL is strictly configured via BackendConfig (never hardcoded or invented).
 * - Enforces timeouts and handles network/HTTP errors cleanly.
 */
object WorkerRecoveryBackend {

    private val gson = Gson()

    // Test overrides for JVM unit testing without live network or Firebase
    internal var testBaseUrl: String? = null
    internal var testTokenProvider: (() -> String?)? = null

    private suspend fun <T> Task<T>.awaitTask(): T = suspendCoroutine { cont ->
        addOnSuccessListener { cont.resume(it) }
        addOnFailureListener { cont.resumeWithException(it) }
    }

    /**
     * Resolves the configured Cloudflare Worker base URL safely.
     */
    fun getBaseUrl(context: Context? = null): String {
        testBaseUrl?.let { return it.trim().trimEnd('/') }
        if (context != null) {
            return BackendConfig.getWorkerBaseUrl(context).trimEnd('/')
        }
        return BackendConfig.PRODUCTION_WORKER_BASE_URL
    }

    /**
     * Obtains the Firebase ID token for the currently authenticated user.
     */
    private suspend fun getFirebaseIdToken(forceRefresh: Boolean = false): String? {
        testTokenProvider?.let { return it() }
        val user = FirebaseAuth.getInstance().currentUser ?: return null
        return try {
            user.getIdToken(forceRefresh).awaitTask().token
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Requests a 6-digit OTP dispatched to the verified recovery email via Resend.
     * Endpoint: POST /recovery/request-otp
     */
    suspend fun requestOtp(
        context: Context? = null,
        deviceId: String
    ): BackendResult<WorkerOtpRequestResult> = withContext(Dispatchers.IO) {
        val baseUrl = getBaseUrl(context)
        if (baseUrl.isBlank()) {
            return@withContext BackendResult.Error(
                code = 503,
                message = "Cloudflare Worker recovery endpoint is not configured. Please set the Worker URL in Settings."
            )
        }
        if (!baseUrl.startsWith("https://", ignoreCase = true) && !baseUrl.startsWith("http://10.0.2.2") && !baseUrl.startsWith("http://localhost")) {
            return@withContext BackendResult.Error(
                code = 400,
                message = "Insecure connection rejected. Cloudflare Worker endpoints must use HTTPS."
            )
        }

        val idToken = getFirebaseIdToken(forceRefresh = true)
        if (idToken.isNullOrBlank()) {
            return@withContext BackendResult.Error(
                code = 401,
                message = "Firebase authentication required. Please re-enter your password to authorize recovery."
            )
        }

        try {
            val endpoint = "$baseUrl/recovery/request-otp"
            val body = JsonObject().apply {
                addProperty("deviceId", deviceId)
            }

            val response = executeHttpRequest(endpoint, "POST", idToken, body.toString())
            if (response.statusCode in 200..299) {
                val json = JsonParser.parseString(response.body).asJsonObject
                val sessionToken = json.get("sessionToken")?.asString
                    ?: return@withContext BackendResult.Error(500, "Missing sessionToken in response")
                val expiresIn = json.get("expiresInSeconds")?.asInt ?: 300
                val cooldown = json.get("cooldownSeconds")?.asLong ?: 60L

                BackendResult.Success(WorkerOtpRequestResult(sessionToken, expiresIn, cooldown))
            } else {
                val errorMsg = parseErrorMessage(response.body, "Failed to request recovery code (${response.statusCode})")
                BackendResult.Error(code = response.statusCode, message = errorMsg)
            }
        } catch (e: Exception) {
            BackendResult.Error(
                code = 0,
                message = e.localizedMessage ?: "Network connection failed. Please check your connection.",
                isNetworkError = true
            )
        }
    }

    /**
     * Verifies the 6-digit OTP entered by the user.
     * Endpoint: POST /recovery/verify-otp
     */
    suspend fun verifyOtp(
        context: Context? = null,
        sessionToken: String,
        otp: String,
        deviceId: String
    ): BackendResult<WorkerOtpVerifyResult> = withContext(Dispatchers.IO) {
        val baseUrl = getBaseUrl(context)
        if (baseUrl.isBlank()) {
            return@withContext BackendResult.Error(
                code = 503,
                message = "Cloudflare Worker recovery endpoint is not configured. Please set the Worker URL in Settings."
            )
        }
        if (!baseUrl.startsWith("https://", ignoreCase = true) && !baseUrl.startsWith("http://10.0.2.2") && !baseUrl.startsWith("http://localhost")) {
            return@withContext BackendResult.Error(
                code = 400,
                message = "Insecure connection rejected. Cloudflare Worker endpoints must use HTTPS."
            )
        }

        val idToken = getFirebaseIdToken(forceRefresh = false)
        if (idToken.isNullOrBlank()) {
            return@withContext BackendResult.Error(
                code = 401,
                message = "Firebase authentication session expired. Please sign in again."
            )
        }

        try {
            val endpoint = "$baseUrl/recovery/verify-otp"
            val body = JsonObject().apply {
                addProperty("sessionToken", sessionToken)
                addProperty("otp", otp)
                addProperty("deviceId", deviceId)
            }

            val response = executeHttpRequest(endpoint, "POST", idToken, body.toString())
            if (response.statusCode in 200..299) {
                val json = JsonParser.parseString(response.body).asJsonObject
                val recoveryToken = json.get("recoveryToken")?.asString
                    ?: return@withContext BackendResult.Error(500, "Missing recoveryToken in response")
                val expiresIn = json.get("expiresInSeconds")?.asInt ?: 900

                BackendResult.Success(WorkerOtpVerifyResult(recoveryToken, expiresIn))
            } else {
                val errorMsg = parseErrorMessage(response.body, "Failed to verify recovery code (${response.statusCode})")
                BackendResult.Error(code = response.statusCode, message = errorMsg)
            }
        } catch (e: Exception) {
            BackendResult.Error(
                code = 0,
                message = e.localizedMessage ?: "Network connection failed. Please check your connection.",
                isNetworkError = true
            )
        }
    }

    /**
     * Finalizes the single-use recovery grant on the server.
     * Endpoint: POST /recovery/complete
     */
    suspend fun completeRecovery(
        context: Context? = null,
        recoveryToken: String,
        deviceId: String,
        idempotencyKey: String
    ): BackendResult<WorkerCompleteRecoveryResult> = withContext(Dispatchers.IO) {
        val baseUrl = getBaseUrl(context)
        if (baseUrl.isBlank()) {
            return@withContext BackendResult.Error(
                code = 503,
                message = "Cloudflare Worker recovery endpoint is not configured. Please set the Worker URL in Settings."
            )
        }
        if (!baseUrl.startsWith("https://", ignoreCase = true) && !baseUrl.startsWith("http://10.0.2.2") && !baseUrl.startsWith("http://localhost")) {
            return@withContext BackendResult.Error(
                code = 400,
                message = "Insecure connection rejected. Cloudflare Worker endpoints must use HTTPS."
            )
        }

        val idToken = getFirebaseIdToken(forceRefresh = false)
        if (idToken.isNullOrBlank()) {
            return@withContext BackendResult.Error(
                code = 401,
                message = "Firebase authentication session expired. Please sign in again."
            )
        }

        try {
            val endpoint = "$baseUrl/recovery/complete"
            val body = JsonObject().apply {
                addProperty("recoveryToken", recoveryToken)
                addProperty("deviceId", deviceId)
                addProperty("idempotencyKey", idempotencyKey)
            }

            val response = executeHttpRequest(endpoint, "POST", idToken, body.toString())
            if (response.statusCode in 200..299) {
                val json = JsonParser.parseString(response.body).asJsonObject
                val success = json.get("success")?.asBoolean ?: true
                val message = json.get("message")?.asString ?: "Master PIN recovery finalized successfully."

                BackendResult.Success(WorkerCompleteRecoveryResult(success, message))
            } else {
                val errorMsg = parseErrorMessage(response.body, "Failed to finalize recovery (${response.statusCode})")
                BackendResult.Error(code = response.statusCode, message = errorMsg)
            }
        } catch (e: Exception) {
            BackendResult.Error(
                code = 0,
                message = e.localizedMessage ?: "Network connection failed. Please check your connection.",
                isNetworkError = true
            )
        }
    }

    private data class HttpResponse(val statusCode: Int, val body: String)

    private fun executeHttpRequest(
        urlStr: String,
        method: String,
        bearerToken: String?,
        jsonBody: String?
    ): HttpResponse {
        val url = URL(urlStr)
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10000
            readTimeout = 12000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
            if (!bearerToken.isNullOrBlank()) {
                setRequestProperty("Authorization", "Bearer $bearerToken")
            }
            if (jsonBody != null) {
                doOutput = true
            }
        }

        if (jsonBody != null) {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(jsonBody)
                writer.flush()
            }
        }

        val statusCode = conn.responseCode
        val stream = if (statusCode in 200..299) conn.inputStream else conn.errorStream
        val responseBody = if (stream != null) {
            BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
        } else {
            ""
        }

        return HttpResponse(statusCode, responseBody)
    }

    private fun parseErrorMessage(responseBody: String, fallback: String): String {
        return try {
            val json = JsonParser.parseString(responseBody).asJsonObject
            when {
                json.has("error") -> json.get("error").asString
                json.has("message") -> json.get("message").asString
                else -> fallback
            }
        } catch (_: Exception) {
            if (responseBody.isNotBlank()) responseBody.take(160) else fallback
        }
    }
}
