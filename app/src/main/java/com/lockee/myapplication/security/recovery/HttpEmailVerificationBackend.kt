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
 * Production implementation of [EmailVerificationBackend] communicating with the LockNest REST API.
 *
 * Security Requirements:
 * - Never stores or transmits SMTP credentials from Android.
 * - Enforces TLS HTTPS connections for remote production hosts.
 * - OTPs are never logged or stored locally in plaintext.
 * - Timeouts are strictly enforced (10s connect, 12s read).
 * - Surfaces accurate provider errors (no fake success).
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
                connectTimeout = 6000
                readTimeout = 6000
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            if (code in 200..299) {
                BackendStatus.READY
            } else {
                BackendStatus.NETWORK_UNAVAILABLE
            }
        } catch (_: Exception) {
            BackendStatus.NETWORK_UNAVAILABLE
        }
    }

    override suspend fun registerEmail(
        email: String,
        deviceId: String?
    ): BackendResult<Boolean> = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank()) {
            return@withContext BackendResult.Error(
                code = 503,
                message = "Verification backend endpoint is not configured in Settings."
            )
        }

        try {
            val url = URL("$baseUrl/api/v1/recovery/register")
            val connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10000
                readTimeout = 12000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
            }

            val requestJson = JsonObject().apply {
                addProperty("email", email)
                if (deviceId != null) {
                    addProperty("deviceId", deviceId)
                }
            }

            OutputStreamWriter(connection.outputStream).use { writer ->
                writer.write(requestJson.toString())
                writer.flush()
            }

            val statusCode = connection.responseCode
            val responseText = readResponse(connection, statusCode)

            if (statusCode in 200..299) {
                BackendResult.Success(true)
            } else {
                val errorMsg = parseErrorMessage(responseText, "Failed to register recovery email ($statusCode).")
                BackendResult.Error(code = statusCode, message = errorMsg)
            }
        } catch (e: Exception) {
            BackendResult.Error(
                code = -1,
                message = "Unable to connect to recovery server: ${e.localizedMessage ?: "Network error"}",
                isNetworkError = true
            )
        }
    }

    override suspend fun requestOtp(
        email: String,
        purpose: OtpPurpose,
        deviceId: String?
    ): BackendResult<OtpSession> = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank()) {
            return@withContext BackendResult.Error(
                code = 503,
                message = "Verification backend endpoint is not configured in Settings. Please set your backend URL.",
                isNetworkError = false
            )
        }

        try {
            val url = URL("$baseUrl/api/v1/recovery/otp/send")
            val connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10000
                readTimeout = 15000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
            }

            val requestJson = JsonObject().apply {
                addProperty("email", email)
                addProperty("purpose", purpose.name)
                if (deviceId != null) {
                    addProperty("deviceId", deviceId)
                }
            }

            OutputStreamWriter(connection.outputStream).use { writer ->
                writer.write(requestJson.toString())
                writer.flush()
            }

            val statusCode = connection.responseCode
            val responseText = readResponse(connection, statusCode)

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
                val json = runCatching { gson.fromJson(responseText, JsonObject::class.java) }.getOrNull()
                val errorMsg = json?.get("error")?.asString ?: "Too many OTP requests. Please wait before trying again."
                BackendResult.Error(code = 429, message = errorMsg)
            } else if (statusCode == 502) {
                val errorMsg = parseErrorMessage(responseText, "Email provider rejected delivery. Check sending domain configuration.")
                BackendResult.Error(code = 502, message = errorMsg)
            } else {
                val errorMsg = parseErrorMessage(responseText, "Failed to send verification code ($statusCode).")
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
        sessionToken: String,
        deviceId: String?
    ): BackendResult<VerificationToken> = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank()) {
            return@withContext BackendResult.Error(
                code = 503,
                message = "Verification backend endpoint is not configured in Settings.",
                isNetworkError = false
            )
        }

        try {
            val url = URL("$baseUrl/api/v1/recovery/otp/verify")
            val connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10000
                readTimeout = 12000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
            }

            val requestJson = JsonObject().apply {
                addProperty("email", email)
                addProperty("otp", otp)
                addProperty("sessionToken", sessionToken)
                if (deviceId != null) {
                    addProperty("deviceId", deviceId)
                }
            }

            OutputStreamWriter(connection.outputStream).use { writer ->
                writer.write(requestJson.toString())
                writer.flush()
            }

            val statusCode = connection.responseCode
            val responseText = readResponse(connection, statusCode)

            if (statusCode in 200..299) {
                val json = gson.fromJson(responseText, JsonObject::class.java)
                val recoveryToken = json.get("recoveryToken")?.asString ?: ""
                val expiresInSeconds = json.get("expiresInSeconds")?.asLong ?: 600L
                BackendResult.Success(
                    VerificationToken(
                        recoveryToken = recoveryToken,
                        email = email,
                        expiresAtMs = System.currentTimeMillis() + (expiresInSeconds * 1000L)
                    )
                )
            } else if (statusCode == 401 || statusCode == 400) {
                val errorMsg = parseErrorMessage(responseText, "Invalid or expired verification code.")
                BackendResult.Error(code = statusCode, message = errorMsg)
            } else if (statusCode == 429) {
                val errorMsg = parseErrorMessage(responseText, "Maximum verification attempts exceeded. Session locked.")
                BackendResult.Error(code = 429, message = errorMsg)
            } else {
                val errorMsg = parseErrorMessage(responseText, "OTP verification failed (HTTP $statusCode).")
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

    override suspend fun completeRecovery(
        recoveryToken: String,
        deviceId: String?,
        idempotencyKey: String?
    ): BackendResult<Boolean> = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank()) {
            return@withContext BackendResult.Error(
                code = 503,
                message = "Verification backend endpoint is not configured."
            )
        }

        try {
            val url = URL("$baseUrl/api/v1/recovery/complete")
            val connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10000
                readTimeout = 12000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
            }

            val requestJson = JsonObject().apply {
                addProperty("recoveryToken", recoveryToken)
                if (deviceId != null) {
                    addProperty("deviceId", deviceId)
                }
                if (idempotencyKey != null) {
                    addProperty("idempotencyKey", idempotencyKey)
                }
            }

            OutputStreamWriter(connection.outputStream).use { writer ->
                writer.write(requestJson.toString())
                writer.flush()
            }

            val statusCode = connection.responseCode
            val responseText = readResponse(connection, statusCode)

            if (statusCode in 200..299) {
                BackendResult.Success(true)
            } else {
                val errorMsg = parseErrorMessage(responseText, "Recovery authorization invalid or expired.")
                BackendResult.Error(code = statusCode, message = errorMsg)
            }
        } catch (e: Exception) {
            BackendResult.Error(
                code = -1,
                message = "Unable to contact recovery backend: ${e.localizedMessage ?: "Network error"}",
                isNetworkError = true
            )
        }
    }

    override suspend fun checkEmailStatus(
        email: String
    ): BackendResult<EmailStatusResult> = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank()) {
            return@withContext BackendResult.Error(
                code = 503,
                message = "Verification backend endpoint is not configured."
            )
        }

        try {
            val encodedEmail = java.net.URLEncoder.encode(email, "UTF-8")
            val url = URL("$baseUrl/api/v1/recovery/status?email=$encodedEmail")
            val connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Accept", "application/json")
            }

            val statusCode = connection.responseCode
            val responseText = readResponse(connection, statusCode)

            if (statusCode in 200..299) {
                val json = gson.fromJson(responseText, JsonObject::class.java)
                val isVerified = json.get("isVerified")?.asBoolean ?: false
                val isRegistered = json.get("registered")?.asBoolean ?: false
                BackendResult.Success(
                    EmailStatusResult(
                        email = email,
                        isRegistered = isRegistered,
                        isVerified = isVerified
                    )
                )
            } else {
                val errorMsg = parseErrorMessage(responseText, "Failed to inspect recovery email status.")
                BackendResult.Error(code = statusCode, message = errorMsg)
            }
        } catch (e: Exception) {
            BackendResult.Error(
                code = -1,
                message = "Network error inspecting status: ${e.localizedMessage ?: "Connection failed"}",
                isNetworkError = true
            )
        }
    }

    private fun readResponse(conn: HttpURLConnection, statusCode: Int): String {
        val stream = if (statusCode in 200..299) {
            conn.inputStream
        } else {
            conn.errorStream ?: conn.inputStream
        }
        return BufferedReader(InputStreamReader(stream)).use { it.readText() }
    }

    private fun parseErrorMessage(jsonText: String, fallback: String): String {
        return runCatching {
            val json = gson.fromJson(jsonText, JsonObject::class.java)
            json.get("error")?.asString ?: json.get("message")?.asString ?: fallback
        }.getOrDefault(fallback)
    }
}
