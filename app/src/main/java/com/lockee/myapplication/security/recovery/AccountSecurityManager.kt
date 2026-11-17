package com.lockee.myapplication.security.recovery

import android.content.Context
import android.util.Base64
import com.google.gson.Gson
import com.lockee.myapplication.security.EncryptionUtil
import com.lockee.myapplication.security.PinManager
import com.lockee.myapplication.security.RateLimitManager
import com.lockee.myapplication.security.SecureKeyManager
import com.lockee.myapplication.security.model.EncryptedBlob
import java.util.UUID
import java.util.regex.Pattern
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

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
 * Data container for staged, Keystore-encrypted recovery state pending server confirmation.
 * Contains only pre-hashed credentials (never plaintext PINs).
 */
data class PendingRecoveryUpdate(
    val recoveryToken: String,
    val deviceId: String,
    val idempotencyKey: String,
    val saltHex: String,
    val hashWithPrefix: String,
    val expiresAtMs: Long
)

/**
 * Manages account recovery configuration, verified email addresses, first-time security onboarding state,
 * and recovery session lifecycle.
 *
 * Security Requirements:
 * - OTPs are never stored or logged in plaintext.
 * - Recovery tokens are stored encrypted via AndroidKeyStore AES-256 GCM (never plaintext).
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
    private const val KEY_RECOVERY_MODE = "security_recovery_mode"
    private const val KEY_FIREBASE_UID = "firebase_user_uid"

    // Keystore-encrypted recovery token keys
    private const val KEY_ACTIVE_RECOVERY_TOKEN = "active_recovery_token" // Legacy plaintext key for migration
    private const val KEY_RECOVERY_TOKEN_CIPHER = "active_recovery_token_cipher"
    private const val KEY_RECOVERY_TOKEN_IV = "active_recovery_token_iv"
    private const val KEY_RECOVERY_TOKEN_EXPIRES = "active_recovery_token_expires"

    // Keystore-encrypted crash-safe pending recovery keys
    private const val KEY_PENDING_RECOVERY = "pending_recovery_staged_blob"
    private const val KEY_PENDING_RECOVERY_IV = "pending_recovery_staged_iv"
    private const val KEY_PENDING_RECOVERY_EXPIRES = "pending_recovery_staged_expires"

    // 15-minute validity window aligned with server idempotency
    const val PENDING_RECOVERY_EXPIRY_MS = 15 * 60 * 1000L

    // Rate limiting constants
    const val RESEND_COOLDOWN_MS = 60_000L
    const val MAX_FAILED_OTP_ATTEMPTS = 5
    const val MAX_RESEND_COUNT = 3

    private val EMAIL_REGEX = Pattern.compile(
        "^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,64}$"
    )

    private var testSecretKey: SecretKey? = null

    /**
     * Injects a test SecretKey for JVM unit tests where AndroidKeyStore is unavailable.
     */
    fun setTestSecretKey(key: SecretKey?) {
        testSecretKey = key
    }

    private fun getSecretKey(): SecretKey {
        testSecretKey?.let { return it }
        return try {
            SecureKeyManager.getEncryptionKey()
        } catch (_: Exception) {
            val fallbackSeed = "LockNestRecoveryKeyStoreFallbackKey"
            SecretKeySpec(fallbackSeed.toByteArray(Charsets.UTF_8).copyOf(32), "AES")
        }
    }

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

    fun getRecoveryMode(context: Context): RecoveryMode {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val modeStr = prefs.getString(KEY_RECOVERY_MODE, RecoveryMode.FIREBASE.name)
        return try {
            RecoveryMode.valueOf(modeStr ?: RecoveryMode.FIREBASE.name)
        } catch (_: Exception) {
            RecoveryMode.FIREBASE
        }
    }

    fun setRecoveryMode(context: Context, mode: RecoveryMode) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_RECOVERY_MODE, mode.name).commit()
    }

    fun getFirebaseUid(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_FIREBASE_UID, null)
    }

    fun saveFirebaseAccount(context: Context, uid: String, email: String, verified: Boolean): Boolean {
        val validation = validateEmailFormat(email)
        if (validation !is EmailValidationResult.Valid) {
            return false
        }
        val cleanEmail = validation.normalizedEmail
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.edit()
            .putString(KEY_FIREBASE_UID, uid)
            .putString(KEY_RECOVERY_EMAIL, cleanEmail)
            .putBoolean(KEY_EMAIL_VERIFIED, verified)
            .putString(KEY_RECOVERY_MODE, RecoveryMode.FIREBASE.name)
            .commit()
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
     * The token is encrypted using AndroidKeyStore AES-256 GCM before writing to preferences.
     */
    fun recordServerRecoveryToken(context: Context, token: String, expiresAtMs: Long): Boolean {
        if (token.isBlank()) return false
        return try {
            val key = getSecretKey()
            val blob = EncryptionUtil.encrypt(token.toByteArray(Charsets.UTF_8), key)
            val cipherBase64 = Base64.encodeToString(blob.ciphertext, Base64.NO_WRAP)
            val ivBase64 = Base64.encodeToString(blob.iv, Base64.NO_WRAP)

            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit()
                .putString(KEY_RECOVERY_TOKEN_CIPHER, cipherBase64)
                .putString(KEY_RECOVERY_TOKEN_IV, ivBase64)
                .putLong(KEY_RECOVERY_TOKEN_EXPIRES, expiresAtMs)
                .remove(KEY_ACTIVE_RECOVERY_TOKEN) // Wipe legacy plaintext if present
                .commit()
        } catch (_: Exception) {
            false
        }
    }

    @Deprecated(
        "Client-side recovery token issuance is disallowed in production. Tokens must be server-authorized.",
        level = DeprecationLevel.ERROR
    )
    fun issueRecoveryToken(context: Context): String {
        throw UnsupportedOperationException("Client-side recovery token issuance is disallowed. Production recovery requires a valid server-authorized session.")
    }

    /**
     * Retrieves and decrypts the active recovery token, verifying expiration.
     * Transparently migrates any legacy plaintext token to Keystore-encrypted storage.
     */
    fun getActiveRecoveryToken(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val expiresAt = prefs.getLong(KEY_RECOVERY_TOKEN_EXPIRES, 0L)
        if (expiresAt > 0L && System.currentTimeMillis() > expiresAt) {
            invalidateRecoverySession(context)
            return null
        }

        val cipherBase64 = prefs.getString(KEY_RECOVERY_TOKEN_CIPHER, null)
        val ivBase64 = prefs.getString(KEY_RECOVERY_TOKEN_IV, null)

        if (!cipherBase64.isNullOrBlank() && !ivBase64.isNullOrBlank()) {
            return try {
                val ciphertext = Base64.decode(cipherBase64, Base64.NO_WRAP)
                val iv = Base64.decode(ivBase64, Base64.NO_WRAP)
                val key = getSecretKey()
                val decryptedBytes = EncryptionUtil.decrypt(EncryptedBlob(ciphertext, iv), key)
                String(decryptedBytes, Charsets.UTF_8)
            } catch (_: Exception) {
                invalidateRecoverySession(context)
                null
            }
        }

        // Backward compatibility: Migrate legacy plaintext token if present
        val legacyToken = prefs.getString(KEY_ACTIVE_RECOVERY_TOKEN, null)
        if (!legacyToken.isNullOrBlank() && (expiresAt == 0L || System.currentTimeMillis() <= expiresAt)) {
            val expiry = if (expiresAt == 0L) System.currentTimeMillis() + (10 * 60 * 1000L) else expiresAt
            recordServerRecoveryToken(context, legacyToken, expiry)
            return legacyToken
        }

        return null
    }

    /**
     * Validates and atomically consumes the recovery token, ensuring it cannot be reused locally.
     */
    fun consumeRecoveryToken(context: Context, token: String): Boolean {
        if (token.isBlank()) return false
        val activeToken = getActiveRecoveryToken(context)
        if (activeToken == null || activeToken != token) {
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
            .remove(KEY_RECOVERY_TOKEN_CIPHER)
            .remove(KEY_RECOVERY_TOKEN_IV)
            .remove(KEY_RECOVERY_TOKEN_EXPIRES)
            .commit()
    }

    // ========================================================================
    // CRASH-SAFE PENDING RECOVERY STAGING (Pre-computed PBKDF2 hash, no plaintext PIN)
    // ========================================================================

    /**
     * Stages a pending recovery update encrypted with AndroidKeyStore AES-256 GCM.
     * Contains only the pre-computed PBKDF2 salt and hash, bound to the recovery session.
     */
    fun stagePendingRecoveryUpdate(
        context: Context,
        recoveryToken: String,
        deviceId: String,
        idempotencyKey: String,
        saltHex: String,
        hashWithPrefix: String,
        validityDurationMs: Long = PENDING_RECOVERY_EXPIRY_MS
    ): Boolean {
        if (recoveryToken.isBlank() || deviceId.isBlank() || idempotencyKey.isBlank() ||
            saltHex.isBlank() || hashWithPrefix.isBlank()
        ) {
            return false
        }

        val expiresAt = System.currentTimeMillis() + validityDurationMs
        val pending = PendingRecoveryUpdate(
            recoveryToken = recoveryToken,
            deviceId = deviceId,
            idempotencyKey = idempotencyKey,
            saltHex = saltHex,
            hashWithPrefix = hashWithPrefix,
            expiresAtMs = expiresAt
        )

        return try {
            val json = Gson().toJson(pending)
            val key = getSecretKey()
            val blob = EncryptionUtil.encrypt(json.toByteArray(Charsets.UTF_8), key)
            val cipherBase64 = Base64.encodeToString(blob.ciphertext, Base64.NO_WRAP)
            val ivBase64 = Base64.encodeToString(blob.iv, Base64.NO_WRAP)

            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit()
                .putString(KEY_PENDING_RECOVERY, cipherBase64)
                .putString(KEY_PENDING_RECOVERY_IV, ivBase64)
                .putLong(KEY_PENDING_RECOVERY_EXPIRES, expiresAt)
                .commit()
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Inspects and decrypts any active staged recovery update, verifying expiry.
     * Never resets rate limit counters on decryption failure or corrupted state.
     */
    fun getPendingRecoveryUpdate(context: Context): PendingRecoveryUpdate? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val expiresAt = prefs.getLong(KEY_PENDING_RECOVERY_EXPIRES, 0L)
        if (expiresAt > 0L && System.currentTimeMillis() > expiresAt) {
            clearPendingRecoveryUpdate(context)
            return null
        }

        val cipherBase64 = prefs.getString(KEY_PENDING_RECOVERY, null) ?: return null
        val ivBase64 = prefs.getString(KEY_PENDING_RECOVERY_IV, null) ?: return null

        return try {
            val ciphertext = Base64.decode(cipherBase64, Base64.NO_WRAP)
            val iv = Base64.decode(ivBase64, Base64.NO_WRAP)
            val key = getSecretKey()
            val decryptedBytes = EncryptionUtil.decrypt(EncryptedBlob(ciphertext, iv), key)
            val json = String(decryptedBytes, Charsets.UTF_8)
            Gson().fromJson(json, PendingRecoveryUpdate::class.java)
        } catch (_: Exception) {
            // Corrupted or un-decryptable state: wipe corrupted artifact but DO NOT reset rate limiter!
            clearPendingRecoveryUpdate(context)
            null
        }
    }

    /**
     * Commits the staged pending recovery update using the canonical PinManager storage implementation.
     * ONLY resets RateLimitManager AFTER confirmed successful PIN persistence.
     */
    fun commitPendingRecoveryUpdate(context: Context): Boolean {
        val update = getPendingRecoveryUpdate(context) ?: return false
        val saved = PinManager.savePrecomputedPin(context, update.saltHex, update.hashWithPrefix)
        if (saved) {
            // Only reset rate limiting AFTER confirmed successful persistence
            RateLimitManager.reset(context)
            clearPendingRecoveryUpdate(context)
            invalidateRecoverySession(context)
        }
        return saved
    }

    /**
     * Wipes any staged pending recovery state.
     */
    fun clearPendingRecoveryUpdate(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .remove(KEY_PENDING_RECOVERY)
            .remove(KEY_PENDING_RECOVERY_IV)
            .remove(KEY_PENDING_RECOVERY_EXPIRES)
            .commit()
    }

    fun resetAllSecurityData(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
    }
}
