package com.lockee.myapplication.security.recovery

import android.content.Context
import com.lockee.myapplication.security.PinManager
import java.util.UUID
import java.util.regex.Pattern

enum class SecuritySetupStep {
    CREATE_PIN,
    REGISTER_EMAIL,
    ENABLE_BIOMETRIC,
    COMPLETED
}

sealed class EmailValidationResult {
    data class Valid(val normalizedEmail: String) : EmailValidationResult()
    data class Invalid(val reason: String) : EmailValidationResult()
}

/**
 * Manages account recovery configuration, verified email addresses, first-time security onboarding state,
 * and recovery session lifecycle.
 *
 * Security Requirements:
 * - OTPs are never stored or logged in plaintext.
 * - OTPs expire and resend requests invalidate previous sessions.
 * - Recovery tokens are single-use and invalidated immediately upon PIN update.
 * - Sensitive onboarding state survives app restarts and allows safe resumption.
 * - An email must NEVER be marked verified without successful real OTP verification.
 */
object AccountSecurityManager {

    private const val PREFS_NAME = "locknest_security_account_prefs"
    private const val KEY_RECOVERY_EMAIL = "recovery_email"
    private const val KEY_EMAIL_VERIFIED = "email_verified"
    private const val KEY_SETUP_COMPLETED = "security_setup_completed"
    private const val KEY_SETUP_STEP = "security_setup_current_step"
    private const val KEY_DEVICE_INSTALLATION_ID = "device_installation_id"

    // Session-level recovery token store (in-memory + secure short-lived pref)
    private const val KEY_ACTIVE_RECOVERY_TOKEN = "active_recovery_token"
    private const val KEY_RECOVERY_TOKEN_EXPIRES = "active_recovery_token_expires"

    // Rate limiting constants
    const val RESEND_COOLDOWN_MS = 60_000L
    const val MAX_FAILED_OTP_ATTEMPTS = 5
    const val MAX_RESEND_COUNT = 3

    private val EMAIL_REGEX = Pattern.compile(
        "^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,64}$"
    )

    fun validateEmailFormat(rawEmail: String): EmailValidationResult {
        val trimmed = rawEmail.trim().lowercase()
        if (trimmed.isEmpty()) {
            return EmailValidationResult.Invalid("Please enter your email address.")
        }
        if (!EMAIL_REGEX.matcher(trimmed).matches()) {
            return EmailValidationResult.Invalid("Please enter a valid email address (e.g., name@example.com).")
        }
        return EmailValidationResult.Valid(trimmed)
    }

    fun isSecuritySetupComplete(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val isMarkedComplete = prefs.getBoolean(KEY_SETUP_COMPLETED, false)
        // Setup is only genuinely complete if both PIN is set and onboarding is marked complete
        return isMarkedComplete && PinManager.isPinSet(context)
    }

    fun setSecuritySetupComplete(context: Context, complete: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(KEY_SETUP_COMPLETED, complete)
            .putString(KEY_SETUP_STEP, if (complete) SecuritySetupStep.COMPLETED.name else SecuritySetupStep.CREATE_PIN.name)
            .commit()
    }

    fun getSetupStep(context: Context): SecuritySetupStep {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val stepName = prefs.getString(KEY_SETUP_STEP, null)
        return if (stepName != null) {
            try {
                SecuritySetupStep.valueOf(stepName)
            } catch (_: Exception) {
                if (PinManager.isPinSet(context)) SecuritySetupStep.REGISTER_EMAIL else SecuritySetupStep.CREATE_PIN
            }
        } else {
            if (PinManager.isPinSet(context)) SecuritySetupStep.REGISTER_EMAIL else SecuritySetupStep.CREATE_PIN
        }
    }

    fun setSetupStep(context: Context, step: SecuritySetupStep) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_SETUP_STEP, step.name).commit()
    }

    fun getRegisteredEmail(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_RECOVERY_EMAIL, null)
    }

    fun isEmailVerified(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_EMAIL_VERIFIED, false)
    }

    /**
     * Determines whether a valid, verified recovery email exists.
     * Forgot Master PIN recovery is only offered if this returns true.
     */
    fun hasVerifiedEmail(context: Context): Boolean {
        val email = getRegisteredEmail(context)
        return !email.isNullOrBlank() && isEmailVerified(context)
    }

    /**
     * Formats an email for user-facing privacy display.
     * Example: "aditya.kumar@example.com" -> "a***r@e***e.com"
     */
    fun maskEmail(rawEmail: String): String {
        val clean = rawEmail.trim().lowercase()
        val parts = clean.split("@")
        if (parts.size != 2) return "***"
        val user = parts[0]
        val domain = parts[1]

        val maskedUser = when {
            user.length <= 2 -> user.first() + "***"
            else -> "${user.first()}***${user.last()}"
        }

        val domainParts = domain.split(".")
        val maskedDomain = if (domainParts.size >= 2) {
            val dName = domainParts[0]
            val dExt = domainParts.drop(1).joinToString(".")
            val maskedDName = if (dName.length <= 2) dName.first() + "***" else "${dName.first()}***${dName.last()}"
            "$maskedDName.$dExt"
        } else {
            domain.first() + "***"
        }

        return "$maskedUser@$maskedDomain"
    }

    fun getMaskedRegisteredEmail(context: Context): String? {
        val email = getRegisteredEmail(context) ?: return null
        return maskEmail(email)
    }

    /**
     * Persists the recovery email.
     * Note: In LockNest, an email is ONLY saved as an active recovery method if [verified] is true.
     */
    fun saveRegisteredEmail(context: Context, email: String, verified: Boolean): Boolean {
        val validation = validateEmailFormat(email)
        if (validation !is EmailValidationResult.Valid) {
            return false
        }
        val cleanEmail = validation.normalizedEmail
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.edit()
            .putString(KEY_RECOVERY_EMAIL, cleanEmail)
            .putBoolean(KEY_EMAIL_VERIFIED, verified)
            .commit()
    }

    fun clearRegisteredEmail(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .remove(KEY_RECOVERY_EMAIL)
            .remove(KEY_EMAIL_VERIFIED)
            .commit()
    }

    /**
     * Checks whether an entered email matches the registered recovery email for PIN reset.
     */
    fun matchesRegisteredEmail(context: Context, candidateEmail: String): Boolean {
        if (!hasVerifiedEmail(context)) return false
        val registered = getRegisteredEmail(context) ?: return false
        val validation = validateEmailFormat(candidateEmail)
        if (validation !is EmailValidationResult.Valid) return false
        return registered.equals(validation.normalizedEmail, ignoreCase = true)
    }

    /**
     * Returns a stable installation device ID bound to this app installation.
     */
    fun getOrCreateDeviceId(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        var deviceId = prefs.getString(KEY_DEVICE_INSTALLATION_ID, null)
        if (deviceId.isNullOrBlank()) {
            deviceId = "locknest-dev-" + UUID.randomUUID().toString()
            prefs.edit().putString(KEY_DEVICE_INSTALLATION_ID, deviceId).commit()
        }
        return deviceId
    }

    /**
     * Records an active recovery authorization token issued by the backend.
     */
    fun recordServerRecoveryToken(context: Context, token: String, expiresAtMs: Long) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_ACTIVE_RECOVERY_TOKEN, token)
            .putLong(KEY_RECOVERY_TOKEN_EXPIRES, expiresAtMs)
            .commit()
    }

    /**
     * Issues a local recovery token (if server token not directly passed).
     */
    fun issueRecoveryToken(context: Context): String {
        val token = UUID.randomUUID().toString()
        val expiresAt = System.currentTimeMillis() + (10 * 60 * 1000L) // 10 minutes validity
        recordServerRecoveryToken(context, token, expiresAt)
        return token
    }

    fun getActiveRecoveryToken(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val token = prefs.getString(KEY_ACTIVE_RECOVERY_TOKEN, null)
        val expiresAt = prefs.getLong(KEY_RECOVERY_TOKEN_EXPIRES, 0L)
        return if (token != null && System.currentTimeMillis() <= expiresAt) token else null
    }

    /**
     * Validates and atomically consumes the recovery token, ensuring it cannot be reused locally.
     */
    fun consumeRecoveryToken(context: Context, token: String): Boolean {
        if (token.isBlank()) return false
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val storedToken = prefs.getString(KEY_ACTIVE_RECOVERY_TOKEN, null)
        val expiresAt = prefs.getLong(KEY_RECOVERY_TOKEN_EXPIRES, 0L)

        if (storedToken == null || storedToken != token || System.currentTimeMillis() > expiresAt) {
            invalidateRecoverySession(context)
            return false
        }

        invalidateRecoverySession(context)
        return true
    }

    /**
     * Wipes any active recovery session token.
     */
    fun invalidateRecoverySession(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .remove(KEY_ACTIVE_RECOVERY_TOKEN)
            .remove(KEY_RECOVERY_TOKEN_EXPIRES)
            .commit()
    }

    fun resetAllSecurityData(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
    }
}
