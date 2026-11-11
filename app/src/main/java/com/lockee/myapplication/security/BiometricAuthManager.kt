package com.lockee.myapplication.security

import android.app.KeyguardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

enum class BiometricHardwareStatus {
    AVAILABLE_ENROLLED,
    NONE_ENROLLED,
    NO_HARDWARE,
    HW_UNAVAILABLE,
    SECURITY_UPDATE_REQUIRED,
    UNAVAILABLE_OTHER
}

data class BiometricStateSummary(
    val strongStatus: BiometricHardwareStatus,
    val isStrongReady: Boolean,
    val isDeviceCredentialReady: Boolean,
    val isLockNestBiometricEnabled: Boolean,
    val hasFingerprintFeature: Boolean,
    val hasFaceFeature: Boolean,
    val hasIrisFeature: Boolean,
    val statusHeadline: String,
    val statusDetail: String,
    val promptSubtitle: String,
    val needsOsEnrollment: Boolean
)

object BiometricStatusEvaluator {

    fun mapBiometricManagerCode(code: Int): BiometricHardwareStatus {
        return when (code) {
            BiometricManager.BIOMETRIC_SUCCESS -> BiometricHardwareStatus.AVAILABLE_ENROLLED
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricHardwareStatus.NONE_ENROLLED
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> BiometricHardwareStatus.NO_HARDWARE
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> BiometricHardwareStatus.HW_UNAVAILABLE
            BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED -> BiometricHardwareStatus.SECURITY_UPDATE_REQUIRED
            else -> BiometricHardwareStatus.UNAVAILABLE_OTHER
        }
    }

    fun evaluate(
        strongCode: Int,
        deviceCredentialReady: Boolean,
        isLockNestEnabled: Boolean,
        hasFingerprint: Boolean,
        hasFace: Boolean,
        hasIris: Boolean
    ): BiometricStateSummary {
        val status = mapBiometricManagerCode(strongCode)
        val isStrongReady = status == BiometricHardwareStatus.AVAILABLE_ENROLLED

        val modalityLabel = when {
            hasFingerprint && hasFace -> "fingerprint or face biometric"
            hasFingerprint -> "fingerprint"
            hasFace -> "face biometric"
            hasIris -> "iris biometric"
            else -> "enrolled biometric"
        }

        val hardwareNote = when {
            hasFingerprint && !hasFace ->
                "Fingerprint sensor detected on this device (face authentication hardware is not present)."
            hasFingerprint && hasFace ->
                "Fingerprint and face biometric hardware detected."
            hasFace ->
                "Face biometric hardware detected."
            else ->
                "No dedicated strong biometric sensor detected."
        }

        val (headline, detail, needsEnroll) = when (status) {
            BiometricHardwareStatus.AVAILABLE_ENROLLED -> Triple(
                "Biometrics Enrolled & Ready",
                "$hardwareNote LockNest uses Android BiometricPrompt (BIOMETRIC_STRONG) and never stores biometric templates.",
                false
            )
            BiometricHardwareStatus.NONE_ENROLLED -> Triple(
                "No Biometrics Enrolled",
                "$hardwareNote Enroll a fingerprint or biometric in Android Security Settings, then return here to refresh status.",
                true
            )
            BiometricHardwareStatus.NO_HARDWARE -> Triple(
                "Biometric Hardware Unavailable",
                "This device or emulator does not expose strong biometric hardware. Android OS manages biometric sensors; Master PIN remains active.",
                false
            )
            BiometricHardwareStatus.HW_UNAVAILABLE -> Triple(
                "Biometric Sensor Busy or Unavailable",
                "The biometric sensor is temporarily unavailable. Check Android Security Settings or try again shortly.",
                false
            )
            BiometricHardwareStatus.SECURITY_UPDATE_REQUIRED -> Triple(
                "Security Update Required",
                "Android requires a security update before strong biometric authentication can be used.",
                false
            )
            BiometricHardwareStatus.UNAVAILABLE_OTHER -> Triple(
                "Biometrics Unsupported",
                "Strong biometric authentication is not available on this Android configuration.",
                false
            )
        }

        return BiometricStateSummary(
            strongStatus = status,
            isStrongReady = isStrongReady,
            isDeviceCredentialReady = deviceCredentialReady,
            isLockNestBiometricEnabled = isLockNestEnabled,
            hasFingerprintFeature = hasFingerprint,
            hasFaceFeature = hasFace,
            hasIrisFeature = hasIris,
            statusHeadline = headline,
            statusDetail = detail,
            promptSubtitle = "Verify your $modalityLabel to continue",
            needsOsEnrollment = needsEnroll
        )
    }
}

object BiometricAuthManager {

    private const val PREFS_NAME = "lockee_prefs"
    private const val KEY_BIOMETRIC_ENABLED = "biometric_unlock_enabled"
    private const val KEY_BIOMETRIC_UPDATED_AT = "biometric_updated_at"

    fun isBiometricEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_BIOMETRIC_ENABLED, true)
    }

    fun setBiometricEnabled(context: Context, enabled: Boolean): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.edit()
            .putBoolean(KEY_BIOMETRIC_ENABLED, enabled)
            .putLong(KEY_BIOMETRIC_UPDATED_AT, System.currentTimeMillis())
            .commit()
    }

    fun getLastUpdatedTimestamp(context: Context): Long {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getLong(KEY_BIOMETRIC_UPDATED_AT, 0L)
    }

    fun inspectAvailability(context: Context): BiometricStateSummary {
        val biometricManager = BiometricManager.from(context)
        val strongCode = biometricManager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)

        val keyguardManager = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val deviceCredentialReady = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            biometricManager.canAuthenticate(BiometricManager.Authenticators.DEVICE_CREDENTIAL) ==
                BiometricManager.BIOMETRIC_SUCCESS || (keyguardManager?.isDeviceSecure == true)
        } else {
            keyguardManager?.isDeviceSecure == true
        }

        val pm = context.packageManager
        val hasFingerprint = pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)
        val hasFace = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            pm.hasSystemFeature(PackageManager.FEATURE_FACE)
        } else {
            false
        }
        val hasIris = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            pm.hasSystemFeature(PackageManager.FEATURE_IRIS)
        } else {
            false
        }

        return BiometricStatusEvaluator.evaluate(
            strongCode = strongCode,
            deviceCredentialReady = deviceCredentialReady,
            isLockNestEnabled = isBiometricEnabled(context),
            hasFingerprint = hasFingerprint,
            hasFace = hasFace,
            hasIris = hasIris
        )
    }

    fun authenticateStrongBiometric(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        negativeButtonText: String = "Cancel",
        onSuccess: () -> Unit,
        onAuthenticationFailedAttempt: (String) -> Unit = {},
        onCancelled: (String) -> Unit = {},
        onUnavailable: (BiometricHardwareStatus, String) -> Unit = { _, _ -> },
        onError: (Int, String) -> Unit = { _, _ -> }
    ) {
        val summary = inspectAvailability(activity)
        if (!summary.isStrongReady) {
            onUnavailable(summary.strongStatus, summary.statusDetail)
            return
        }

        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    onSuccess()
                }

                override fun onAuthenticationFailed() {
                    super.onAuthenticationFailed()
                    onAuthenticationFailedAttempt("Biometric not recognized. Please try again.")
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    when (errorCode) {
                        BiometricPrompt.ERROR_USER_CANCELED,
                        BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                        BiometricPrompt.ERROR_CANCELED -> {
                            onCancelled("Biometric verification cancelled.")
                        }
                        BiometricPrompt.ERROR_LOCKOUT -> {
                            onError(
                                errorCode,
                                "Too many failed biometric attempts. Biometric sensor is temporarily locked out."
                            )
                        }
                        BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> {
                            onError(
                                errorCode,
                                "Biometrics permanently locked until device screen lock is entered."
                            )
                        }
                        BiometricPrompt.ERROR_NO_BIOMETRICS -> {
                            onUnavailable(
                                BiometricHardwareStatus.NONE_ENROLLED,
                                "No biometrics enrolled in Android Settings."
                            )
                        }
                        BiometricPrompt.ERROR_HW_NOT_PRESENT -> {
                            onUnavailable(
                                BiometricHardwareStatus.NO_HARDWARE,
                                "No biometric hardware detected on this device."
                            )
                        }
                        BiometricPrompt.ERROR_HW_UNAVAILABLE -> {
                            onUnavailable(
                                BiometricHardwareStatus.HW_UNAVAILABLE,
                                "Biometric hardware is currently unavailable."
                            )
                        }
                        else -> {
                            onError(errorCode, errString.toString().ifBlank { "Biometric error ($errorCode)." })
                        }
                    }
                }
            }
        )

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButtonText(negativeButtonText)
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .build()

        try {
            prompt.authenticate(promptInfo)
        } catch (e: Exception) {
            onError(BiometricPrompt.ERROR_HW_UNAVAILABLE, "Unable to launch biometric prompt: ${e.localizedMessage}")
        }
    }

    fun authenticateDeviceCredentialOrBiometric(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        allowBiometricStrong: Boolean = true,
        onSuccess: () -> Unit,
        onAuthenticationFailedAttempt: (String) -> Unit = {},
        onCancelled: (String) -> Unit = {},
        onNotConfigured: (String) -> Unit = {},
        onError: (Int, String) -> Unit = { _, _ -> }
    ) {
        val biometricManager = BiometricManager.from(activity)
        val authenticators = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (allowBiometricStrong) {
                BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
            } else {
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
            }
        } else {
            @Suppress("DEPRECATION")
            BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        }

        val canAuth = biometricManager.canAuthenticate(authenticators)
        if (canAuth != BiometricManager.BIOMETRIC_SUCCESS) {
            val message = when (canAuth) {
                BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ->
                    "No screen lock credential (PIN, pattern, or password) or biometric is configured in Android Settings."
                BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE ->
                    "Device credential or biometric hardware is not available on this device."
                BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE ->
                    "Authentication hardware is currently unavailable."
                else ->
                    "Device credential authentication is not ready on this device."
            }
            onNotConfigured(message)
            return
        }

        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    onSuccess()
                }

                override fun onAuthenticationFailed() {
                    super.onAuthenticationFailed()
                    onAuthenticationFailedAttempt("Authentication not recognized. Please try again.")
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    when (errorCode) {
                        BiometricPrompt.ERROR_USER_CANCELED,
                        BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                        BiometricPrompt.ERROR_CANCELED -> {
                            onCancelled("Verification cancelled.")
                        }
                        BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL,
                        BiometricPrompt.ERROR_NO_BIOMETRICS -> {
                            onNotConfigured("No device lock screen credential is configured in Android Settings.")
                        }
                        else -> {
                            onError(errorCode, errString.toString().ifBlank { "Authentication error ($errorCode)." })
                        }
                    }
                }
            }
        )

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(authenticators)
            .build()

        try {
            prompt.authenticate(promptInfo)
        } catch (e: Exception) {
            onError(BiometricPrompt.ERROR_HW_UNAVAILABLE, "Unable to launch verification prompt: ${e.localizedMessage}")
        }
    }

    fun openBiometricEnrollmentSettings(context: Context) {
        val enrollIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_BIOMETRIC_ENROLL).apply {
                putExtra(
                    Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED,
                    BiometricManager.Authenticators.BIOMETRIC_STRONG
                )
            }
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }

        try {
            context.startActivity(enrollIntent)
        } catch (_: Exception) {
            try {
                context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
            } catch (_: Exception) {
                context.startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }
    }
}

tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}
