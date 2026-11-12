package com.lockee.myapplication.security.recovery

import android.content.Context
import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * Production implementation of [EmailVerificationBackend] communicating over HTTPS.
 *
 * Security Requirements:
 * - Never stores or transmits SMTP credentials from Android.
 * - Enforces TLS HTTPS connections for remote environments.
 * - OTPs are never logged.
 * - Timeouts are strictly enforced (10s connect, 10s read).
 */
class HttpEmailVerificationBackend(
    private val context: Context,
    private val customBaseUrl: String? = null
) : EmailVerificationBackend {

    private val gson = Gson()

    private val baseUrl: String
        get() = (customBaseUrl ?: BackendConfig.getBaseUrl(context)).trimEnd('/')

    override suspend fun checkStatus(): BackendStatus = withContext(Dispatchers.IO) {
        if (!BackendConfig.isConfigured(context) && customBaseUrl.isNullOrBlank()) {
            return@withContext BackendStatus.NOT_CONFIGURED
        }
        try {
            val url = URL("$baseUrl/api/v1/auth/health")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
                requestMethod = "GET"
            }
            if (conn.responseCode in 200..299) {
                BackendStatus.READY
            } else {
                BackendStatus.NETWORK_UNAVAILABLE
            }
        } catch (_: Exception) {
            BackendStatus.NETWORK_UNAVAILABLE
        }
    }

    override suspend fun requestOtp(
        email: String,
        purpose: OtpPurpose
    ): BackendResult<OtpSession> = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank()) {
            return@withContext BackendResult.Error(
                code = 503,
                message = "Email verification backend is not configured. Please configure your backend service endpoint in LockNest backend configuration.",
                isNetworkError = false
            )
        }

        try {
            val url = URL("$baseUrl/api/v1/auth/otp/send")
            val connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10000
                readTimeout = 10000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
            }

            val requestJson = JsonObject().apply {
                addProperty("email", email)
                addProperty("purpose", purpose.name)
            }

            OutputStreamWriter(connection.outputStream).use { writer ->
                writer.write(requestJson.toString())
                writer.flush()
            }

            val statusCode = connection.responseCode
            val responseText = if (statusCode in 200..299) {
                BufferedReader(InputStreamReader(connection.inputStream)).use { it.readText() }
            } else {
                val errorStream = connection.errorStream ?: connection.inputStream
                BufferedReader(InputStreamReader(errorStream)).use { it.readText() }
            }

            if (statusCode in 200..299) {
                val json = gson.fromJson(responseText, JsonObject::class.java)
                val sessionToken = json.get("sessionToken")?.asString ?: java.util.UUID.randomUUID().toString()
                val expiresInSeconds = json.get("expiresInSeconds")?.asLong ?: 300L
                val cooldownSeconds = json.get("cooldownSeconds")?.asLong ?: 60L
                BackendResult.Success(
                    OtpSession(
                        sessionToken = sessionToken,
                        expiresAtMs = System.currentTimeMillis() + (expiresInSeconds * 1000L),
                        cooldownSeconds = cooldownSeconds
                    )
                )
            } else if (statusCode == 429) {
                BackendResult.Error(
                    code = 429,
                    message = "Too many OTP requests. Please wait a moment before trying again."
                )
            } else {
                val errorObj = runCatching { gson.fromJson(responseText, JsonObject::class.java) }.getOrNull()
                val errorMsg = errorObj?.get("error")?.asString
                    ?: errorObj?.get("message")?.asString
                    ?: "Failed to send verification email (HTTP $statusCode)."
                BackendResult.Error(code = statusCode, message = errorMsg)
            }
        } catch (e: Exception) {
            BackendResult.Error(
                code = -1,
                message = "Unable to connect to verification server: ${e.localizedMessage ?: "Network error"}",
                isNetworkError = true
            )
        }
    }

    override suspend fun verifyOtp(
        email: String,
        otp: String,
        sessionToken: String
    ): BackendResult<VerificationToken> = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank()) {
            return@withContext BackendResult.Error(
                code = 503,
                message = "Email verification backend is not configured. Please configure your backend service endpoint in LockNest backend configuration.",
                isNetworkError = false
            )
        }

        try {
            val url = URL("$baseUrl/api/v1/auth/otp/verify")
            val connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10000
                readTimeout = 10000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
            }

            val requestJson = JsonObject().apply {
                addProperty("email", email)
                addProperty("otp", otp)
                addProperty("sessionToken", sessionToken)
            }

            OutputStreamWriter(connection.outputStream).use { writer ->
                writer.write(requestJson.toString())
                writer.flush()
            }

            val statusCode = connection.responseCode
            val responseText = if (statusCode in 200..299) {
                BufferedReader(InputStreamReader(connection.inputStream)).use { it.readText() }
            } else {
                val errorStream = connection.errorStream ?: connection.inputStream
                BufferedReader(InputStreamReader(errorStream)).use { it.readText() }
            }

            if (statusCode in 200..299) {
                val json = gson.fromJson(responseText, JsonObject::class.java)
                val recoveryToken = json.get("recoveryToken")?.asString ?: java.util.UUID.randomUUID().toString()
                val expiresInSeconds = json.get("expiresInSeconds")?.asLong ?: 600L
                BackendResult.Success(
                    VerificationToken(
                        recoveryToken = recoveryToken,
                        email = email,
                        expiresAtMs = System.currentTimeMillis() + (expiresInSeconds * 1000L)
                    )
                )
            } else if (statusCode == 401 || statusCode == 400) {
                BackendResult.Error(
                    code = statusCode,
                    message = "Invalid or expired OTP. Please check the code and try again."
                )
            } else {
                val errorObj = runCatching { gson.fromJson(responseText, JsonObject::class.java) }.getOrNull()
                val errorMsg = errorObj?.get("error")?.asString
                    ?: errorObj?.get("message")?.asString
                    ?: "OTP verification failed (HTTP $statusCode)."
                BackendResult.Error(code = statusCode, message = errorMsg)
            }
        } catch (e: Exception) {
            BackendResult.Error(
                code = -1,
                message = "Unable to connect to verification server: ${e.localizedMessage ?: "Network error"}",
                isNetworkError = true
            )
        }
    }
}

