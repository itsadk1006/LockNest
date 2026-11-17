package com.lockee.myapplication.ui.screens.resetpin

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockReset
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.google.android.gms.tasks.Task
import com.google.firebase.auth.FirebaseAuth
import com.lockee.myapplication.LockeeApp
import com.lockee.myapplication.security.recovery.WorkerRecoveryBackend
import com.lockee.myapplication.security.recovery.RecoveryMode
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine
import com.lockee.myapplication.LockScreenActivity
import com.lockee.myapplication.security.ActivityLogManager
import com.lockee.myapplication.security.BiometricAuthManager
import com.lockee.myapplication.security.PinManager
import com.lockee.myapplication.security.RateLimitManager
import com.lockee.myapplication.security.model.ActivityLogEntry
import com.lockee.myapplication.security.recovery.AccountSecurityManager
import com.lockee.myapplication.security.recovery.BackendConfig
import com.lockee.myapplication.security.recovery.BackendResult
import com.lockee.myapplication.security.recovery.BackendStatus
import com.lockee.myapplication.security.recovery.LockNestBackendProvider
import com.lockee.myapplication.security.recovery.OtpPurpose
import com.lockee.myapplication.security.recovery.OtpSession
import com.lockee.myapplication.security.recovery.VerificationToken
import com.lockee.myapplication.ui.components.AuthGradientContainer
import com.lockee.myapplication.ui.components.CustomButton
import com.lockee.myapplication.ui.components.CustomOutlinedButton
import com.lockee.myapplication.ui.components.CustomTextField
import com.lockee.myapplication.ui.components.PinDots
import com.lockee.myapplication.ui.components.PinKeypad
import com.lockee.myapplication.ui.theme.LockeeDarkBorder
import com.lockee.myapplication.ui.theme.LockeeDarkSurface
import com.lockee.myapplication.ui.theme.LockeeGreen
import com.lockee.myapplication.ui.theme.LockeePrimaryBlue
import com.lockee.myapplication.ui.theme.LockeeRed
import com.lockee.myapplication.ui.theme.LockeeTextSecondaryDark
import com.lockee.myapplication.ui.theme.LockeeWarningYellow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private suspend fun <T> Task<T>.awaitTask(): T = suspendCoroutine { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { cont.resumeWithException(it) }
}

private enum class RecoveryStep {
    EMAIL_VERIFICATION,   // Screen 1: Verify registered email address with real OTP
    ENTER_NEW_PIN,        // Screen 2: Enter new 6-digit Master PIN
    CONFIRM_NEW_PIN,      // Screen 2b: Re-enter new PIN to confirm
    BIOMETRIC_VERIFY,     // Screen 3: Biometric verification or verified-email fallback
    PIN_CHANGED_SUCCESS   // Screen 4: Success confirmation & Login Again
}

private enum class ChangePinStep {
    VERIFY_CURRENT_PIN,
    ENTER_NEW_PIN,
    CONFIRM_NEW_PIN,
    PIN_CHANGED_SUCCESS
}

/**
 * Redesigned PIN Reset and Forgot Master PIN Recovery workflow for LockNest (Phase 8).
 *
 * Sequence for Recovery:
 * - Screen 1: Forgot Master PIN – Email Verification (OTP via backend, cooldown, rate-limit, expiration).
 * - Screen 2: Enter New Master PIN (PinDots, PinKeypad, 6-digit validation, no reuse of old PIN).
 * - Screen 3: Biometric Verification (AndroidX BiometricPrompt if enabled, clean fallback if unavailable).
 * - Screen 4: PIN Changed Successfully (success checkmark, "Login Again" button).
 *
 * Sequence for Normal Change PIN:
 * - Verify current Master PIN -> Enter new PIN -> Confirm -> Success.
 */
@Composable
fun ResetPinScreen(
    activity: FragmentActivity,
    isRecoveryFlow: Boolean = false,
    fromLockScreen: Boolean = isRecoveryFlow,
    lockedAppPackage: String? = null
) {
    val coroutineScope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Navigation and state holders
    var recoveryStep by remember { mutableStateOf(RecoveryStep.EMAIL_VERIFICATION) }
    var changeStep by remember { mutableStateOf(ChangePinStep.VERIFY_CURRENT_PIN) }

    // Screen 1: Email verification states
    val hasVerifiedRecoveryEmail = remember { AccountSecurityManager.hasVerifiedEmail(activity) }
    val maskedRegisteredEmail = remember { AccountSecurityManager.getMaskedRegisteredEmail(activity) }
    val registeredEmail = remember { AccountSecurityManager.getRegisteredEmail(activity) ?: "" }
    var enteredEmail by remember { mutableStateOf(if (registeredEmail.isNotEmpty()) registeredEmail else "") }
    var enteredOtp by remember { mutableStateOf("") }
    var otpSessionToken by remember { mutableStateOf<String?>(null) }
    var otpExpiresAtMs by remember { mutableStateOf(0L) }
    var resendCooldownSeconds by remember { mutableStateOf(0L) }
    var resendCount by remember { mutableStateOf(0) }
    var failedOtpAttempts by remember { mutableStateOf(0) }
    var isSendingOtp by remember { mutableStateOf(false) }
    var isVerifyingOtp by remember { mutableStateOf(false) }
    var emailErrorMessage by remember { mutableStateOf<String?>(null) }
    var otpErrorMessage by remember { mutableStateOf<String?>(null) }
    var infoMessage by remember { mutableStateOf<String?>(null) }
    var recoveryToken by remember { mutableStateOf<String?>(null) }

    // Firebase Recovery Authentication states
    val recoveryMode = remember { AccountSecurityManager.getRecoveryMode(activity) }
    var firebasePassword by remember { mutableStateOf("") }
    var firebasePasswordError by remember { mutableStateOf<String?>(null) }
    var isAuthenticatingFirebase by remember { mutableStateOf(false) }
    var isSendingPasswordReset by remember { mutableStateOf(false) }
    var passwordResetSuccessMessage by remember { mutableStateOf<String?>(null) }

    // Screen 2: PIN entry states
    var enteredPinDigits by remember { mutableStateOf("") }
    var candidateNewPin by remember { mutableStateOf("") }
    var pinErrorMessage by remember { mutableStateOf<String?>(null) }

    // Screen 3: Biometric verification states
    var biometricSummary by remember { mutableStateOf(BiometricAuthManager.inspectAvailability(activity)) }
    var isBiometricPromptBusy by remember { mutableStateOf(false) }
    var biometricFeedbackMessage by remember { mutableStateOf<String?>(null) }
    var isFinalizingRecovery by remember { mutableStateOf(false) }
    var recoveryFinalizeError by remember { mutableStateOf<String?>(null) }

    // Normal Change PIN lockout states
    var lockoutRemainingMs by remember { mutableStateOf(RateLimitManager.getRemainingLockoutTime(activity)) }
    val isLockedOut = lockoutRemainingMs > 0L

    val finishFlow: (Boolean) -> Unit = { recovered ->
        if (fromLockScreen) {
            val returnIntent = Intent(activity, LockScreenActivity::class.java).apply {
                if (lockedAppPackage != null) {
                    putExtra("LOCKED_APP_PACKAGE", lockedAppPackage)
                }
                putExtra("PIN_RECOVERED", recovered)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            activity.startActivity(returnIntent)
        }
        activity.setResult(if (recovered) Activity.RESULT_OK else Activity.RESULT_CANCELED)
        activity.finish()
    }

    BackHandler {
        finishFlow(false)
    }

    // Refresh biometric availability on resume
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                biometricSummary = BiometricAuthManager.inspectAvailability(activity)
                lockoutRemainingMs = RateLimitManager.getRemainingLockoutTime(activity)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Live countdown timer for OTP expiry and resend cooldown
    LaunchedEffect(otpExpiresAtMs, resendCooldownSeconds) {
        while (otpExpiresAtMs > System.currentTimeMillis() || resendCooldownSeconds > 0L) {
            delay(1000L)
            if (resendCooldownSeconds > 0L) {
                resendCooldownSeconds -= 1L
            }
        }
    }

    // Live countdown timer for rate limit lockout (normal change PIN)
    LaunchedEffect(lockoutRemainingMs) {
        if (lockoutRemainingMs > 0L) {
            delay(1000L)
            lockoutRemainingMs = RateLimitManager.getRemainingLockoutTime(activity)
        }
    }

    // Screen 1: Send OTP handler
    val handleSendOtp: () -> Unit = {
        focusManager.clearFocus()
        emailErrorMessage = null
        otpErrorMessage = null
        infoMessage = null

        val targetEmail = if (hasVerifiedRecoveryEmail) registeredEmail else enteredEmail.trim()
        val emailValidation = AccountSecurityManager.validateEmailFormat(targetEmail)
        if (emailValidation !is com.lockee.myapplication.security.recovery.EmailValidationResult.Valid) {
            emailErrorMessage = (emailValidation as com.lockee.myapplication.security.recovery.EmailValidationResult.Invalid).reason
        } else {
            val cleanEmail = emailValidation.normalizedEmail
            val deviceId = AccountSecurityManager.getOrCreateDeviceId(activity)
            if (resendCount >= AccountSecurityManager.MAX_RESEND_COUNT) {
                emailErrorMessage = "Maximum OTP requests reached. Please wait before requesting another code."
            } else {
                isSendingOtp = true
                coroutineScope.launch {
                    val isWorkerMode = AccountSecurityManager.getRecoveryMode(activity) == RecoveryMode.FIREBASE
                    val result = if (isWorkerMode) {
                        when (val workerRes = WorkerRecoveryBackend.requestOtp(activity, deviceId)) {
                            is BackendResult.Success -> BackendResult.Success(
                                OtpSession(
                                    sessionToken = workerRes.data.sessionToken,
                                    expiresAtMs = System.currentTimeMillis() + (workerRes.data.expiresInSeconds * 1000L),
                                    cooldownSeconds = workerRes.data.cooldownSeconds
                                )
                            )
                            is BackendResult.Error -> workerRes
                        }
                    } else {
                        val backend = LockNestBackendProvider.getBackend(activity)
                        backend.requestOtp(cleanEmail, OtpPurpose.PIN_RECOVERY, deviceId)
                    }

                    when (result) {
                        is BackendResult.Success -> {
                            isSendingOtp = false
                            otpSessionToken = result.data.sessionToken
                            otpExpiresAtMs = result.data.expiresAtMs
                            resendCooldownSeconds = result.data.cooldownSeconds
                            resendCount += 1
                            failedOtpAttempts = 0
                            enteredOtp = ""
                            infoMessage = "Verification code dispatched to ${maskedRegisteredEmail ?: cleanEmail}. Enter the 6-digit code below."
                        }
                        is BackendResult.Error -> {
                            isSendingOtp = false
                            emailErrorMessage = result.message
                        }
                    }
                }
            }
        }
    }

    // Screen 1: Verify OTP handler
    val handleVerifyOtp: () -> Unit = {
        focusManager.clearFocus()
        otpErrorMessage = null
        infoMessage = null

        val token = otpSessionToken
        val targetEmail = if (hasVerifiedRecoveryEmail) registeredEmail else enteredEmail.trim()
        val deviceId = AccountSecurityManager.getOrCreateDeviceId(activity)
        if (token == null) {
            otpErrorMessage = "Please request a verification code first."
        } else if (System.currentTimeMillis() > otpExpiresAtMs) {
            otpErrorMessage = "The verification code has expired. Please tap 'Resend Code'."
        } else if (enteredOtp.length != 6 || !enteredOtp.all { it.isDigit() }) {
            otpErrorMessage = "Please enter the complete 6-digit verification code."
        } else if (failedOtpAttempts >= AccountSecurityManager.MAX_FAILED_OTP_ATTEMPTS) {
            otpErrorMessage = "Too many failed OTP attempts. This recovery session has been invalidated."
            otpSessionToken = null
        } else {
            isVerifyingOtp = true
            coroutineScope.launch {
                val isWorkerMode = AccountSecurityManager.getRecoveryMode(activity) == RecoveryMode.FIREBASE
                val result = if (isWorkerMode) {
                    when (val workerRes = WorkerRecoveryBackend.verifyOtp(activity, token, enteredOtp.trim(), deviceId)) {
                        is BackendResult.Success -> BackendResult.Success(
                            VerificationToken(
                                recoveryToken = workerRes.data.recoveryToken,
                                email = targetEmail,
                                expiresAtMs = System.currentTimeMillis() + (workerRes.data.expiresInSeconds * 1000L)
                            )
                        )
                        is BackendResult.Error -> workerRes
                    }
                } else {
                    val backend = LockNestBackendProvider.getBackend(activity)
                    backend.verifyOtp(targetEmail, enteredOtp.trim(), token, deviceId)
                }

                when (result) {
                    is BackendResult.Success -> {
                        isVerifyingOtp = false
                        // Backend issued single-use recovery token
                        val serverToken = result.data.recoveryToken
                        recoveryToken = serverToken
                        AccountSecurityManager.recordServerRecoveryToken(activity, serverToken, result.data.expiresAtMs)
                        // Advance to Screen 2: Enter New Master PIN
                        recoveryStep = RecoveryStep.ENTER_NEW_PIN
                        enteredPinDigits = ""
                        candidateNewPin = ""
                        pinErrorMessage = null
                    }
                    is BackendResult.Error -> {
                        isVerifyingOtp = false
                        failedOtpAttempts += 1
                        val remaining = (AccountSecurityManager.MAX_FAILED_OTP_ATTEMPTS - failedOtpAttempts).coerceAtLeast(0)
                        otpErrorMessage = "${result.message} ($remaining attempts remaining)"
                        if (failedOtpAttempts >= AccountSecurityManager.MAX_FAILED_OTP_ATTEMPTS) {
                            otpSessionToken = null
                        }
                    }
                }
            }
        }
    }

    val handleFirebaseRecoveryAuth: () -> Unit = {
        focusManager.clearFocus()
        firebasePasswordError = null
        emailErrorMessage = null
        infoMessage = null
        passwordResetSuccessMessage = null

        if (firebasePassword.isBlank()) {
            firebasePasswordError = "Please enter your Firebase password."
        } else {
            isAuthenticatingFirebase = true
            coroutineScope.launch {
                try {
                    val auth = FirebaseAuth.getInstance()
                    val targetEmail = if (hasVerifiedRecoveryEmail) registeredEmail else enteredEmail.trim()

                    val authResult = auth.signInWithEmailAndPassword(targetEmail, firebasePassword).awaitTask()
                    val user = authResult.user
                    if (user == null) {
                        isAuthenticatingFirebase = false
                        firebasePasswordError = "Authentication failed. User session unavailable."
                        return@launch
                    }

                    user.reload().awaitTask()
                    if (!user.isEmailVerified) {
                        isAuthenticatingFirebase = false
                        emailErrorMessage = "Email is not verified. Please verify your email before performing PIN recovery."
                        return@launch
                    }

                    val deviceId = AccountSecurityManager.getOrCreateDeviceId(activity)
                    val reqCall = WorkerRecoveryBackend.requestOtp(activity, deviceId)
                    isAuthenticatingFirebase = false

                    when (reqCall) {
                        is BackendResult.Success -> {
                            otpSessionToken = reqCall.data.sessionToken
                            otpExpiresAtMs = System.currentTimeMillis() + (reqCall.data.expiresInSeconds * 1000L)
                            resendCooldownSeconds = reqCall.data.cooldownSeconds
                            resendCount += 1
                            failedOtpAttempts = 0
                            enteredOtp = ""
                            infoMessage = "Verification code dispatched via Resend to ${maskedRegisteredEmail ?: targetEmail}. Enter the 6-digit code below."
                        }
                        is BackendResult.Error -> {
                            firebasePasswordError = reqCall.message
                        }
                    }
                } catch (e: Exception) {
                    isAuthenticatingFirebase = false
                    firebasePasswordError = e.localizedMessage ?: "Authentication failed. Please check your password."
                }
            }
        }
    }

    val handleSendPasswordReset: () -> Unit = {
        focusManager.clearFocus()
        firebasePasswordError = null
        emailErrorMessage = null
        val targetEmail = if (hasVerifiedRecoveryEmail) registeredEmail else enteredEmail.trim()
        if (targetEmail.isBlank()) {
            emailErrorMessage = "Please enter your email address."
        } else {
            isSendingPasswordReset = true
            coroutineScope.launch {
                try {
                    FirebaseAuth.getInstance().sendPasswordResetEmail(targetEmail).awaitTask()
                    isSendingPasswordReset = false
                    LockeeApp.scheduleEmailAuthTimeout(300_000L)
                    passwordResetSuccessMessage = "Password reset link sent to $targetEmail. Reset your password, then return here to log in."
                } catch (e: Exception) {
                    isSendingPasswordReset = false
                    emailErrorMessage = e.localizedMessage ?: "Failed to send password reset email."
                }
            }
        }
    }

    // Resume interrupted staged recovery if available
    LaunchedEffect(Unit) {
        if (isRecoveryFlow) {
            val pending = AccountSecurityManager.getPendingRecoveryUpdate(activity)
            if (pending != null) {
                recoveryToken = pending.recoveryToken
                recoveryStep = RecoveryStep.BIOMETRIC_VERIFY
                recoveryFinalizeError = "An interrupted recovery session was detected. Tap to finalize your PIN."
            }
        }
    }

    // Finalize PIN update and state persistence
    val finalizePinUpdate: (Boolean) -> Unit = { biometricUsed ->
        if (isRecoveryFlow) {
            val pending = AccountSecurityManager.getPendingRecoveryUpdate(activity)
            val token = recoveryToken ?: pending?.recoveryToken
            if (token.isNullOrBlank()) {
                pinErrorMessage = "Recovery authorization token missing or invalid. Please restart recovery."
                recoveryStep = RecoveryStep.EMAIL_VERIFICATION
            } else if (pending == null && candidateNewPin.length != 6) {
                pinErrorMessage = "Invalid new PIN. Please enter a 6-digit PIN."
                recoveryStep = RecoveryStep.ENTER_NEW_PIN
            } else {
                isFinalizingRecovery = true
                recoveryFinalizeError = null
                coroutineScope.launch {
                    val deviceId = AccountSecurityManager.getOrCreateDeviceId(activity)
                    val idempotencyKey = pending?.idempotencyKey ?: java.util.UUID.randomUUID().toString()

                    if (pending == null) {
                        val (saltHex, hashHex) = PinManager.createSaltAndHash(candidateNewPin)
                        val staged = AccountSecurityManager.stagePendingRecoveryUpdate(
                            context = activity,
                            recoveryToken = token,
                            deviceId = deviceId,
                            idempotencyKey = idempotencyKey,
                            saltHex = saltHex,
                            hashWithPrefix = hashHex
                        )
                        if (!staged) {
                            isFinalizingRecovery = false
                            recoveryFinalizeError = "Secure Keystore encryption failed. Unable to stage recovery."
                            return@launch
                        }
                    }

                    val isFirebase = AccountSecurityManager.getRecoveryMode(activity) == RecoveryMode.FIREBASE
                    val finalizeResult: BackendResult<Boolean> = if (isFirebase) {
                        val backendCall = WorkerRecoveryBackend.completeRecovery(activity, token, deviceId, idempotencyKey)
                        when (backendCall) {
                            is BackendResult.Success -> BackendResult.Success(true)
                            is BackendResult.Error -> BackendResult.Error(
                                code = backendCall.code,
                                message = backendCall.message,
                                isNetworkError = backendCall.isNetworkError
                            )
                        }
                    } else {
                        val backend = LockNestBackendProvider.getBackend(activity)
                        backend.completeRecovery(token, deviceId, idempotencyKey)
                    }

                    when (finalizeResult) {
                        is BackendResult.Success -> {
                            val committed = AccountSecurityManager.commitPendingRecoveryUpdate(activity)
                            isFinalizingRecovery = false
                            if (committed) {
                                candidateNewPin = ""
                                enteredPinDigits = ""
                                ActivityLogManager.logEvent(
                                    activity,
                                    ActivityLogEntry(
                                        profileName = null,
                                        appName = "Master PIN Recovered",
                                        packageName = activity.packageName,
                                        timestamp = System.currentTimeMillis(),
                                        successful = true
                                    )
                                )
                                recoveryStep = RecoveryStep.PIN_CHANGED_SUCCESS
                            } else {
                                recoveryFinalizeError = "Failed to commit recovered PIN locally. Please re-enter your new PIN."
                            }
                        }
                        is BackendResult.Error -> {
                            isFinalizingRecovery = false
                            if (finalizeResult.isNetworkError) {
                                recoveryFinalizeError = "Network error: ${finalizeResult.message}. Your pending update is securely staged. Tap to retry."
                            } else {
                                AccountSecurityManager.clearPendingRecoveryUpdate(activity)
                                AccountSecurityManager.invalidateRecoverySession(activity)
                                recoveryFinalizeError = "Recovery authorization failed: ${finalizeResult.message}. Please restart recovery."
                            }
                        }
                    }
                }
            }
        } else {
            // Normal Change PIN workflow (user authenticated with current PIN)
            PinManager.savePin(activity, candidateNewPin)
            RateLimitManager.reset(activity)
            candidateNewPin = ""
            enteredPinDigits = ""
            ActivityLogManager.logEvent(
                activity,
                ActivityLogEntry(
                    profileName = null,
                    appName = "Master PIN Updated",
                    packageName = activity.packageName,
                    timestamp = System.currentTimeMillis(),
                    successful = true
                )
            )
            changeStep = ChangePinStep.PIN_CHANGED_SUCCESS
        }
    }

    // Screen 3: Trigger AndroidX BiometricPrompt
    val launchBiometricVerification: () -> Unit = {
        if (!isBiometricPromptBusy) {
            isBiometricPromptBusy = true
            biometricFeedbackMessage = null
            BiometricAuthManager.authenticateStrongBiometric(
                activity = activity,
                title = "Verify Identity",
                subtitle = biometricSummary.promptSubtitle,
                negativeButtonText = "Cancel",
                onSuccess = {
                    isBiometricPromptBusy = false
                    finalizePinUpdate(true)
                },
                onAuthenticationFailedAttempt = { msg ->
                    biometricFeedbackMessage = msg
                },
                onCancelled = { msg ->
                    isBiometricPromptBusy = false
                    biometricFeedbackMessage = "$msg Biometric verification is required to complete recovery."
                },
                onUnavailable = { _, msg ->
                    isBiometricPromptBusy = false
                    biometricFeedbackMessage = msg
                },
                onError = { _, msg ->
                    isBiometricPromptBusy = false
                    biometricFeedbackMessage = msg
                }
            )
        }
    }

    AuthGradientContainer {
        if (isRecoveryFlow) {
            when (recoveryStep) {
                // ============================================================
                // SCREEN 1: FORGOT MASTER PIN – EMAIL VERIFICATION
                // ============================================================
                RecoveryStep.EMAIL_VERIFICATION -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 24.dp, vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { finishFlow(false) }) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back",
                                    tint = Color.White
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Circular lock / security icon badge
                        Box(
                            modifier = Modifier
                                .size(76.dp)
                                .clip(CircleShape)
                                .background(LockeePrimaryBlue.copy(alpha = 0.20f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Security,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(38.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        Text(
                            text = "RESET MASTER PIN",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = "Verify your registered email address to recover your account.",
                            fontSize = 14.sp,
                            color = LockeeTextSecondaryDark,
                            textAlign = TextAlign.Center,
                            lineHeight = 20.sp
                        )

                        Spacer(modifier = Modifier.height(26.dp))

                        if (!hasVerifiedRecoveryEmail) {
                            // Clear explanation when no verified recovery email exists
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = LockeeDarkSurface),
                                border = BorderStroke(1.dp, LockeeDarkBorder)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(22.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Info,
                                        contentDescription = null,
                                        tint = LockeeWarningYellow,
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Text(
                                        text = "No Verified Recovery Email",
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = "For security reasons, Master PIN recovery is only available when a verified recovery email address has been configured. Because no verified email was found on this device, recovery cannot proceed.",
                                        fontSize = 13.sp,
                                        color = LockeeTextSecondaryDark,
                                        textAlign = TextAlign.Center,
                                        lineHeight = 19.sp
                                    )
                                    CustomButton(
                                        text = "Return to Lock Screen",
                                        onClick = { finishFlow(false) },
                                        containerColor = LockeePrimaryBlue,
                                        contentColor = Color.White
                                    )
                                }
                            }
                        } else {
                            // Registered Email Card with masked email display
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = LockeeDarkSurface),
                                border = BorderStroke(1.dp, LockeeDarkBorder)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    Text(
                                        text = "Registered Recovery Email",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = LockeeTextSecondaryDark
                                    )

                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = Color(0x22FFFFFF),
                                        border = BorderStroke(1.dp, LockeeDarkBorder),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(14.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Email,
                                                contentDescription = null,
                                                tint = LockeePrimaryBlue,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Text(
                                                text = maskedRegisteredEmail ?: registeredEmail,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = Color.White
                                            )
                                        }
                                    }

                                    if (recoveryMode == RecoveryMode.FIREBASE) {
                                        Text(
                                            text = "Firebase Account Password",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = LockeeTextSecondaryDark
                                        )

                                        CustomTextField(
                                            value = firebasePassword,
                                            onValueChange = {
                                                firebasePassword = it
                                                firebasePasswordError = null
                                            },
                                            placeholder = "Enter your password",
                                            leadingIcon = Icons.Default.Lock,
                                            singleLine = true,
                                            isError = firebasePasswordError != null,
                                            errorMessage = firebasePasswordError,
                                            keyboardOptions = KeyboardOptions(
                                                keyboardType = KeyboardType.Password,
                                                imeAction = ImeAction.Done
                                            ),
                                            keyboardActions = KeyboardActions(onDone = { handleFirebaseRecoveryAuth() }),
                                            containerColor = Color(0x22FFFFFF)
                                        )

                                        if (emailErrorMessage != null) {
                                            Text(
                                                text = emailErrorMessage ?: "",
                                                fontSize = 12.sp,
                                                color = LockeeRed
                                            )
                                        }

                                        if (passwordResetSuccessMessage != null) {
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = Color(0x1A4CAF50),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    text = passwordResetSuccessMessage ?: "",
                                                    fontSize = 12.sp,
                                                    color = LockeeGreen,
                                                    textAlign = TextAlign.Center,
                                                    modifier = Modifier.padding(12.dp)
                                                )
                                            }
                                        }

                                        CustomButton(
                                            text = if (isAuthenticatingFirebase) "Authorizing & Sending Code..." else if (otpSessionToken != null) "Re-send Recovery Code" else "Send Recovery Code",
                                            onClick = handleFirebaseRecoveryAuth,
                                            enabled = !isAuthenticatingFirebase && firebasePassword.isNotBlank() && resendCooldownSeconds == 0L,
                                            isLoading = isAuthenticatingFirebase,
                                            containerColor = LockeePrimaryBlue,
                                            contentColor = Color.White
                                        )

                                        TextButton(
                                            onClick = handleSendPasswordReset,
                                            enabled = !isSendingPasswordReset,
                                            modifier = Modifier.align(Alignment.CenterHorizontally)
                                        ) {
                                            Text(
                                                text = if (isSendingPasswordReset) "Sending Reset Link..." else "Forgot Password? Send Reset Link",
                                                color = LockeeTextSecondaryDark,
                                                fontSize = 13.sp
                                            )
                                        }
                                    } else {
                                        // Legacy OTP trigger
                                        if (emailErrorMessage != null) {
                                            Text(
                                                text = emailErrorMessage ?: "",
                                                fontSize = 12.sp,
                                                color = LockeeRed
                                            )
                                        }

                                        CustomButton(
                                            text = if (isSendingOtp) "Sending Code..." else if (otpSessionToken != null) "Resend Code" else "Send Verification Code",
                                            onClick = handleSendOtp,
                                            enabled = !isSendingOtp && resendCooldownSeconds == 0L,
                                            isLoading = isSendingOtp,
                                            containerColor = LockeePrimaryBlue,
                                            contentColor = Color.White
                                        )

                                        if (resendCooldownSeconds > 0L) {
                                            Text(
                                                text = "Resend available in ${resendCooldownSeconds}s",
                                                fontSize = 12.sp,
                                                color = LockeeTextSecondaryDark,
                                                textAlign = TextAlign.Center,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                }
                            }

                            // OTP Input Card (Shown after dispatch)
                            if (otpSessionToken != null) {
                                Spacer(modifier = Modifier.height(18.dp))

                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(20.dp),
                                    colors = CardDefaults.cardColors(containerColor = LockeeDarkSurface),
                                    border = BorderStroke(1.dp, LockeeDarkBorder)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(20.dp),
                                        verticalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "Enter 6-Digit Code",
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = LockeeTextSecondaryDark
                                            )

                                            val remainingSeconds = ((otpExpiresAtMs - System.currentTimeMillis()) / 1000).coerceAtLeast(0)
                                            val minutes = remainingSeconds / 60
                                            val seconds = remainingSeconds % 60
                                            Text(
                                                text = "Expires in %02d:%02d".format(minutes, seconds),
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (remainingSeconds < 60) LockeeRed else LockeeWarningYellow
                                            )
                                        }

                                        CustomTextField(
                                            value = enteredOtp,
                                            onValueChange = {
                                                if (it.length <= 6 && it.all { ch -> ch.isDigit() }) {
                                                    enteredOtp = it
                                                    otpErrorMessage = null
                                                }
                                            },
                                            placeholder = "6-digit OTP",
                                            leadingIcon = Icons.Default.Lock,
                                            singleLine = true,
                                            isError = otpErrorMessage != null,
                                            errorMessage = otpErrorMessage,
                                            keyboardOptions = KeyboardOptions(
                                                keyboardType = KeyboardType.Number,
                                                imeAction = ImeAction.Done
                                            ),
                                            keyboardActions = KeyboardActions(onDone = { handleVerifyOtp() }),
                                            containerColor = Color(0x22FFFFFF)
                                        )

                                        CustomButton(
                                            text = if (isVerifyingOtp) "Verifying..." else "Verify Code",
                                            onClick = handleVerifyOtp,
                                            enabled = !isVerifyingOtp && enteredOtp.length == 6,
                                            isLoading = isVerifyingOtp,
                                            containerColor = LockeeGreen,
                                            contentColor = Color.White
                                        )
                                    }
                                }
                            }
                        }

                        if (infoMessage != null) {
                            Spacer(modifier = Modifier.height(14.dp))
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = LockeeGreen.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, LockeeGreen.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = LockeeGreen,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = infoMessage ?: "",
                                        fontSize = 13.sp,
                                        color = Color.White
                                    )
                                }
                            }
                        }

                        // Backend configuration note if unconfigured
                        if (!BackendConfig.isConfigured(activity)) {
                            Spacer(modifier = Modifier.height(16.dp))
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = LockeeDarkSurface,
                                border = BorderStroke(1.dp, LockeeDarkBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Info,
                                        contentDescription = null,
                                        tint = LockeeWarningYellow,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = "Backend Service Note: Live email OTP verification requires a deployed verification backend. Please ensure your backend endpoint is configured in LockNest Settings.",
                                        fontSize = 12.sp,
                                        color = LockeeTextSecondaryDark,
                                        lineHeight = 17.sp
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        TextButton(onClick = { finishFlow(false) }) {
                            Text(
                                text = "Cancel",
                                color = LockeeTextSecondaryDark,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }

                // ============================================================
                // SCREEN 2: ENTER NEW MASTER PIN & CONFIRM
                // ============================================================
                RecoveryStep.ENTER_NEW_PIN,
                RecoveryStep.CONFIRM_NEW_PIN -> {
                    val isConfirming = recoveryStep == RecoveryStep.CONFIRM_NEW_PIN

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp, vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = {
                                if (isConfirming) {
                                    recoveryStep = RecoveryStep.ENTER_NEW_PIN
                                    enteredPinDigits = ""
                                    pinErrorMessage = null
                                } else {
                                    recoveryStep = RecoveryStep.EMAIL_VERIFICATION
                                    enteredPinDigits = ""
                                    candidateNewPin = ""
                                    pinErrorMessage = null
                                }
                            }) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back",
                                    tint = Color.White
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(76.dp)
                                .clip(CircleShape)
                                .background(LockeePrimaryBlue.copy(alpha = 0.20f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.LockReset,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(38.dp)
                            )
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = if (isConfirming) "Confirm New Master PIN" else "Enter New Master PIN",
                                color = Color.White,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )

                            Text(
                                text = if (isConfirming) {
                                    "Re-enter your 6-digit Master PIN to confirm"
                                } else {
                                    "Create a secure 6-digit Master PIN for your account"
                                },
                                color = LockeeTextSecondaryDark,
                                fontSize = 14.sp,
                                textAlign = TextAlign.Center
                            )
                        }

                        PinDots(
                            pinLength = enteredPinDigits.length,
                            maxDigits = 6,
                            isError = pinErrorMessage != null,
                            filledColor = Color.White,
                            unfilledColor = Color.White.copy(alpha = 0.30f)
                        )

                        if (pinErrorMessage != null) {
                            Text(
                                text = pinErrorMessage ?: "",
                                color = LockeeRed,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center
                            )
                        } else {
                            Spacer(modifier = Modifier.height(18.dp))
                        }

                        PinKeypad(
                            onDigitClick = { digit ->
                                if (enteredPinDigits.length < 6) {
                                    enteredPinDigits += digit
                                    pinErrorMessage = null

                                    if (enteredPinDigits.length == 6) {
                                        if (!isConfirming) {
                                            // Check if candidate PIN matches current PIN (prevent reuse)
                                            if (PinManager.isSameAsCurrentPin(activity, enteredPinDigits)) {
                                                pinErrorMessage = "New PIN cannot be the same as your current PIN. Choose a different PIN."
                                                enteredPinDigits = ""
                                            } else {
                                                candidateNewPin = enteredPinDigits
                                                enteredPinDigits = ""
                                                recoveryStep = RecoveryStep.CONFIRM_NEW_PIN
                                            }
                                        } else {
                                            // Validate confirmation match
                                            if (enteredPinDigits == candidateNewPin) {
                                                enteredPinDigits = ""
                                                pinErrorMessage = null
                                                // Advance to Screen 3: Biometric Verification
                                                recoveryStep = RecoveryStep.BIOMETRIC_VERIFY
                                            } else {
                                                pinErrorMessage = "PINs do not match. Please enter your new PIN again."
                                                enteredPinDigits = ""
                                                candidateNewPin = ""
                                                recoveryStep = RecoveryStep.ENTER_NEW_PIN
                                            }
                                        }
                                    }
                                }
                            },
                            onDeleteClick = {
                                if (enteredPinDigits.isNotEmpty()) {
                                    enteredPinDigits = enteredPinDigits.dropLast(1)
                                    pinErrorMessage = null
                                }
                            },
                            isEnabled = true,
                            keyColor = Color(0x33FFFFFF),
                            textColor = Color.White
                        )

                        TextButton(onClick = { finishFlow(false) }) {
                            Text(
                                text = "Cancel",
                                color = LockeeTextSecondaryDark,
                                fontSize = 14.sp
                            )
                        }
                    }
                }

                // ============================================================
                // SCREEN 3: BIOMETRIC VERIFICATION (OR RECOVERY FALLBACK)
                // ============================================================
                RecoveryStep.BIOMETRIC_VERIFY -> {
                    val isBiometricEnabled = biometricSummary.isLockNestBiometricEnabled
                    val isBiometricAvailable = biometricSummary.isStrongReady

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 28.dp, vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(22.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = {
                                recoveryStep = RecoveryStep.ENTER_NEW_PIN
                                enteredPinDigits = ""
                                pinErrorMessage = null
                            }) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back",
                                    tint = Color.White
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Box(
                            modifier = Modifier
                                .size(104.dp)
                                .clip(CircleShape)
                                .background(LockeePrimaryBlue.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(80.dp)
                                    .clip(CircleShape)
                                    .background(LockeePrimaryBlue.copy(alpha = 0.28f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Fingerprint,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(46.dp)
                                )
                            }
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Biometric Verification",
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                textAlign = TextAlign.Center
                            )

                            Text(
                                text = if (isBiometricEnabled && isBiometricAvailable) {
                                    "Verify your enrolled biometric to authorize your new Master PIN."
                                } else {
                                    "Biometric verification is unavailable or disabled. Your verified email OTP provides authorized identity verification."
                                },
                                fontSize = 14.sp,
                                color = LockeeTextSecondaryDark,
                                textAlign = TextAlign.Center,
                                lineHeight = 20.sp
                            )
                        }

                        if (biometricFeedbackMessage != null) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = LockeeRed.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, LockeeRed.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = biometricFeedbackMessage ?: "",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }

                        if (recoveryFinalizeError != null) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = LockeeRed.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, LockeeRed.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = recoveryFinalizeError ?: "",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.weight(1f))

                        if (isBiometricEnabled && isBiometricAvailable) {
                            CustomButton(
                                text = if (isFinalizingRecovery) "Finalizing Recovery..." else if (isBiometricPromptBusy) "Waiting for Sensor..." else "Verify Biometrics",
                                onClick = launchBiometricVerification,
                                enabled = !isBiometricPromptBusy && !isFinalizingRecovery,
                                isLoading = isFinalizingRecovery,
                                leadingIcon = Icons.Default.Fingerprint,
                                containerColor = LockeePrimaryBlue,
                                contentColor = Color.White
                            )

                            CustomOutlinedButton(
                                text = "Skip Biometrics & Complete Recovery",
                                onClick = { finalizePinUpdate(false) },
                                enabled = !isBiometricPromptBusy && !isFinalizingRecovery,
                                borderColor = LockeeDarkBorder,
                                contentColor = Color.White
                            )
                        } else {
                            // Secure recovery alternative based on successful email OTP verification
                            CustomButton(
                                text = if (isFinalizingRecovery) "Finalizing Recovery..." else "Complete PIN Recovery",
                                onClick = { finalizePinUpdate(false) },
                                enabled = !isFinalizingRecovery,
                                isLoading = isFinalizingRecovery,
                                leadingIcon = Icons.Default.CheckCircle,
                                containerColor = LockeeGreen,
                                contentColor = Color.White
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }

                // ============================================================
                // SCREEN 4: PIN CHANGED SUCCESSFULLY
                // ============================================================
                RecoveryStep.PIN_CHANGED_SUCCESS -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 28.dp, vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(96.dp)
                                .clip(CircleShape)
                                .background(LockeeGreen.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = LockeeGreen,
                                modifier = Modifier.size(54.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(24.dp))

                        Text(
                            text = "Master PIN Changed Successfully",
                            fontSize = 23.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = "Your new 6-digit Master PIN is now active and previous lockout limits have been cleared.",
                            fontSize = 14.sp,
                            color = LockeeTextSecondaryDark,
                            textAlign = TextAlign.Center,
                            lineHeight = 20.sp
                        )

                        Spacer(modifier = Modifier.height(36.dp))

                        CustomButton(
                            text = "Login Again",
                            onClick = { finishFlow(true) },
                            containerColor = LockeePrimaryBlue,
                            contentColor = Color.White
                        )
                    }
                }
            }
        } else {
            // ============================================================
            // NORMAL CHANGE PIN WORKFLOW (FROM SETTINGS)
            // ============================================================
            when (changeStep) {
                ChangePinStep.VERIFY_CURRENT_PIN -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp, vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { finishFlow(false) }) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back",
                                    tint = Color.White
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(76.dp)
                                .clip(CircleShape)
                                .background(LockeePrimaryBlue.copy(alpha = 0.20f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(38.dp)
                            )
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Enter Current PIN",
                                color = Color.White,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )

                            Text(
                                text = if (isLockedOut) {
                                    "PIN entry locked for ${(lockoutRemainingMs + 999) / 1000}s after failed attempts"
                                } else {
                                    "Verify your current 6-digit Master PIN before setting a new one"
                                },
                                color = LockeeTextSecondaryDark,
                                fontSize = 14.sp,
                                textAlign = TextAlign.Center
                            )
                        }

                        PinDots(
                            pinLength = enteredPinDigits.length,
                            maxDigits = 6,
                            isError = pinErrorMessage != null,
                            filledColor = Color.White,
                            unfilledColor = Color.White.copy(alpha = 0.30f)
                        )

                        if (pinErrorMessage != null) {
                            Text(
                                text = pinErrorMessage ?: "",
                                color = LockeeRed,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center
                            )
                        } else {
                            Spacer(modifier = Modifier.height(18.dp))
                        }

                        PinKeypad(
                            onDigitClick = { digit ->
                                if (!isLockedOut && enteredPinDigits.length < 6) {
                                    enteredPinDigits += digit
                                    pinErrorMessage = null

                                    if (enteredPinDigits.length == 6) {
                                        if (PinManager.verifyPin(activity, enteredPinDigits)) {
                                            RateLimitManager.reset(activity)
                                            lockoutRemainingMs = 0L
                                            enteredPinDigits = ""
                                            changeStep = ChangePinStep.ENTER_NEW_PIN
                                        } else {
                                            val lockedNow = RateLimitManager.incrementFailedAttempt(activity)
                                            lockoutRemainingMs = RateLimitManager.getRemainingLockoutTime(activity)
                                            val remaining = (RateLimitManager.getMaxAttempts() - RateLimitManager.getFailedAttempts(activity)).coerceAtLeast(0)
                                            pinErrorMessage = if (lockedNow) {
                                                "Too many failed attempts. Locked for ${(lockoutRemainingMs + 999) / 1000}s."
                                            } else {
                                                "Incorrect Master PIN ($remaining attempts remaining)."
                                            }
                                            enteredPinDigits = ""
                                        }
                                    }
                                }
                            },
                            onDeleteClick = {
                                if (enteredPinDigits.isNotEmpty()) {
                                    enteredPinDigits = enteredPinDigits.dropLast(1)
                                    pinErrorMessage = null
                                }
                            },
                            isEnabled = !isLockedOut,
                            keyColor = Color(0x33FFFFFF),
                            textColor = Color.White
                        )

                        TextButton(onClick = { finishFlow(false) }) {
                            Text(
                                text = "Cancel",
                                color = LockeeTextSecondaryDark,
                                fontSize = 14.sp
                            )
                        }
                    }
                }

                ChangePinStep.ENTER_NEW_PIN,
                ChangePinStep.CONFIRM_NEW_PIN -> {
                    val isConfirming = changeStep == ChangePinStep.CONFIRM_NEW_PIN

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp, vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = {
                                if (isConfirming) {
                                    changeStep = ChangePinStep.ENTER_NEW_PIN
                                    enteredPinDigits = ""
                                    pinErrorMessage = null
                                } else {
                                    changeStep = ChangePinStep.VERIFY_CURRENT_PIN
                                    enteredPinDigits = ""
                                    candidateNewPin = ""
                                    pinErrorMessage = null
                                }
                            }) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back",
                                    tint = Color.White
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(76.dp)
                                .clip(CircleShape)
                                .background(LockeePrimaryBlue.copy(alpha = 0.20f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.LockReset,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(38.dp)
                            )
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = if (isConfirming) "Confirm New Master PIN" else "Enter New Master PIN",
                                color = Color.White,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )

                            Text(
                                text = if (isConfirming) {
                                    "Re-enter your 6-digit Master PIN to confirm"
                                } else {
                                    "Enter your new 6-digit Master PIN"
                                },
                                color = LockeeTextSecondaryDark,
                                fontSize = 14.sp,
                                textAlign = TextAlign.Center
                            )
                        }

                        PinDots(
                            pinLength = enteredPinDigits.length,
                            maxDigits = 6,
                            isError = pinErrorMessage != null,
                            filledColor = Color.White,
                            unfilledColor = Color.White.copy(alpha = 0.30f)
                        )

                        if (pinErrorMessage != null) {
                            Text(
                                text = pinErrorMessage ?: "",
                                color = LockeeRed,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center
                            )
                        } else {
                            Spacer(modifier = Modifier.height(18.dp))
                        }

                        PinKeypad(
                            onDigitClick = { digit ->
                                if (enteredPinDigits.length < 6) {
                                    enteredPinDigits += digit
                                    pinErrorMessage = null

                                    if (enteredPinDigits.length == 6) {
                                        if (!isConfirming) {
                                            if (PinManager.isSameAsCurrentPin(activity, enteredPinDigits)) {
                                                pinErrorMessage = "New PIN cannot be the same as your current PIN. Choose a different PIN."
                                                enteredPinDigits = ""
                                            } else {
                                                candidateNewPin = enteredPinDigits
                                                enteredPinDigits = ""
                                                changeStep = ChangePinStep.CONFIRM_NEW_PIN
                                            }
                                        } else {
                                            if (enteredPinDigits == candidateNewPin) {
                                                enteredPinDigits = ""
                                                finalizePinUpdate(false)
                                            } else {
                                                pinErrorMessage = "PINs do not match. Please enter your new PIN again."
                                                enteredPinDigits = ""
                                                candidateNewPin = ""
                                                changeStep = ChangePinStep.ENTER_NEW_PIN
                                            }
                                        }
                                    }
                                }
                            },
                            onDeleteClick = {
                                if (enteredPinDigits.isNotEmpty()) {
                                    enteredPinDigits = enteredPinDigits.dropLast(1)
                                    pinErrorMessage = null
                                }
                            },
                            isEnabled = true,
                            keyColor = Color(0x33FFFFFF),
                            textColor = Color.White
                        )

                        TextButton(onClick = { finishFlow(false) }) {
                            Text(
                                text = "Cancel",
                                color = LockeeTextSecondaryDark,
                                fontSize = 14.sp
                            )
                        }
                    }
                }

                ChangePinStep.PIN_CHANGED_SUCCESS -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 28.dp, vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(96.dp)
                                .clip(CircleShape)
                                .background(LockeeGreen.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = LockeeGreen,
                                modifier = Modifier.size(54.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(24.dp))

                        Text(
                            text = "Master PIN Changed Successfully",
                            fontSize = 23.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = "Your Master PIN has been securely updated and previous lockout limits have been reset.",
                            fontSize = 14.sp,
                            color = LockeeTextSecondaryDark,
                            textAlign = TextAlign.Center,
                            lineHeight = 20.sp
                        )

                        Spacer(modifier = Modifier.height(36.dp))

                        CustomButton(
                            text = "Done",
                            onClick = { finishFlow(true) },
                            containerColor = LockeePrimaryBlue,
                            contentColor = Color.White
                        )
                    }
                }
            }
        }
    }
}
