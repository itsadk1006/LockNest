package com.lockee.myapplication.security.recovery

import android.content.Context

/**
 * Configuration and operational status inspector for the LockNest Backend Integration Layer.
 */
object BackendConfig {

    private const val PREFS_NAME = "locknest_backend_prefs"
    private const val KEY_BASE_URL = "backend_base_url"
    private const val KEY_WORKER_BASE_URL = "worker_recovery_base_url"

    // Default placeholder URL representing an unconfigured backend deployment
    const val DEFAULT_UNCONFIGURED_URL = ""

    // Deployed Cloudflare Worker production base URL
    const val PRODUCTION_WORKER_BASE_URL = "https://locknest-recovery-worker.itsadk1006.workers.dev"

    fun getBaseUrl(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_BASE_URL, null)
        if (!saved.isNullOrBlank()) {
            return saved
        }
        return PRODUCTION_WORKER_BASE_URL
    }

    fun setBaseUrl(context: Context, url: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_BASE_URL, url.trim()).commit()
    }

    fun getWorkerBaseUrl(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val workerUrl = prefs.getString(KEY_WORKER_BASE_URL, null)
        if (!workerUrl.isNullOrBlank()) {
            return workerUrl
        }
        val baseUrl = prefs.getString(KEY_BASE_URL, null)
        if (!baseUrl.isNullOrBlank()) {
            return baseUrl
        }
        return PRODUCTION_WORKER_BASE_URL
    }

    fun setWorkerBaseUrl(context: Context, url: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_WORKER_BASE_URL, url.trim()).commit()
    }

    fun isConfigured(context: Context): Boolean {
        val url = getBaseUrl(context)
        return url.isNotBlank() && (url.startsWith("http://") || url.startsWith("https://"))
    }

    fun isWorkerConfigured(context: Context): Boolean {
        val url = getWorkerBaseUrl(context)
        return url.isNotBlank() && (url.startsWith("http://") || url.startsWith("https://"))
    }

    fun clearConfiguration(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(KEY_BASE_URL).remove(KEY_WORKER_BASE_URL).commit()
    }

    /**
     * Comprehensive deployment and credential guide for backend integration.
     */
    fun getBackendDeploymentGuide(): String {
        return """
            LockNest Email Verification Backend Deployment Specification:
            
            1. Required REST API Endpoints:
               - POST /api/v1/auth/otp/send
                 Payload: { "email": "user@example.com", "purpose": "REGISTRATION" | "PIN_RECOVERY" }
                 Response 200: { "success": true, "sessionToken": "<uuid>", "expiresInSeconds": 300, "cooldownSeconds": 60 }
                 Response 429: { "success": false, "error": "Rate limit exceeded. Try again in 60s" }
               
               - POST /api/v1/auth/otp/verify
                 Payload: { "email": "user@example.com", "otp": "123456", "sessionToken": "<uuid>" }
                 Response 200: { "success": true, "recoveryToken": "<single-use-uuid>", "expiresInSeconds": 600 }
                 Response 401: { "success": false, "error": "Invalid or expired OTP code" }

            2. Provider Integration Recommendations:
               - Transactional Email: SendGrid, Amazon SES, Postmark, Mailgun, or Resend.
               - Server Framework: Cloudflare Workers, AWS Lambda / API Gateway, Google Cloud Run, or Spring Boot.
               - Storage: Redis or PostgreSQL for session token and OTP hashing (bcrypt / SHA-256).

            3. Client Security Guarantees:
               - Android app holds zero SMTP passwords, API keys, or private tokens.
               - OTPs are generated on the server using cryptographically secure RNG.
               - All communication occurs over TLS 1.3 HTTPS.
        """.trimIndent()
    }
}

