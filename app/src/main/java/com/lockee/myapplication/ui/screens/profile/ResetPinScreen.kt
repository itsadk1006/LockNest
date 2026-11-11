package com.lockee.myapplication.ui.screens.resetpin

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockReset
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.lockee.myapplication.LockScreenActivity
import com.lockee.myapplication.LockStateManager
import com.lockee.myapplication.security.ActivityLogManager
import com.lockee.myapplication.security.BiometricAuthManager
import com.lockee.myapplication.security.PinManager
import com.lockee.myapplication.security.RateLimitManager
import com.lockee.myapplication.security.model.ActivityLogEntry
import com.lockee.myapplication.ui.components.AuthGradientContainer
import com.lockee.myapplication.ui.components.CustomButton
import com.lockee.myapplication.ui.components.PinDots
import com.lockee.myapplication.ui.components.PinKeypad
import com.lockee.myapplication.ui.theme.LockeeDarkBorder
import com.lockee.myapplication.ui.theme.LockeeDarkSurface
import com.lockee.myapplication.ui.theme.LockeePrimaryBlue
import com.lockee.myapplication.ui.theme.LockeeRed
import com.lockee.myapplication.ui.theme.LockeeTextSecondaryDark
import kotlinx.coroutines.delay

/**
 * PIN reset and Forgot-PIN recovery screen.
 * Reuses PinDots and PinKeypad and enforces real OS identity verification or RateLimit-guarded current PIN verification.
 * Only resets RateLimitManager AFTER new PIN persistence succeeds.
 */
@Composable
fun ResetPinScreen(
    activity: FragmentActivity,
    isRecoveryFlow: Boolean = false,
    fromLockScreen: Boolean = isRecoveryFlow,
    lockedAppPackage: String? = null
) {
    // Steps:
    // Step 0: Recovery identity verification (OS Biometric / Device Credential)
    // Step 1: Current Master PIN verification (normal Change PIN flow)
    // Step 2: Enter New 6-digit PIN
    // Step 3: Confirm New 6-digit PIN
    var step by remember { mutableStateOf(if (isRecoveryFlow) 0 else 1) }
    var isIdentityVerified by remember { mutableStateOf(false) }
    var usedDeviceRecovery by remember { mutableStateOf(isRecoveryFlow) }

    var enteredPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var showError by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf("") }
    var showSuccessDialog by remember { mutableStateOf(false) }
    var isPromptRunning by remember { mutableStateOf(false) }
    var needsOsSecuritySetup by remember { mutableStateOf(false) }

    var availability by remember { mutableStateOf(BiometricAuthManager.inspectAvailability(activity)) }
    var lockoutRemainingMs by remember { mutableStateOf(RateLimitManager.getRemainingLockoutTime(activity)) }
    val isLockedOut = lockoutRemainingMs > 0L

    val lifecycleOwner = LocalLifecycleOwner.current

    fun finishFlow(recovered: Boolean) {
        if (fromLockScreen) {
            val returnIntent = Intent(activity, LockScreenActivity::class.java).apply {
                if (lockedAppPackage != null) {
                    putExtra("LOCKED_APP_PACKAGE", lockedAppPackage)
                }
                putExtra("PIN_RECOVERED", recovered)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            activity.startActivity(returnIntent)
        }
        activity.setResult(if (recovered) Activity.RESULT_OK else Activity.RESULT_CANCELED)
        activity.finish()
    }

    val launchRecoveryVerification: () -> Unit = {
        if (!isPromptRunning) {
            isPromptRunning = true
            showError = false
            errorMessage = ""
            needsOsSecuritySetup = false
            BiometricAuthManager.authenticateDeviceCredentialOrBiometric(
                activity = activity,
                title = "Verify Your Identity",
                subtitle = "Authenticate with your device screen lock or biometrics to reset your Master PIN",
                allowBiometricStrong = true,
                onSuccess = {
                    isPromptRunning = false
                    isIdentityVerified = true
                    usedDeviceRecovery = true
                    step = 2
                    enteredPin = ""
                    showError = false
                    errorMessage = ""
                },
                onAuthenticationFailedAttempt = { msg ->
                    showError = true
                    errorMessage = msg
                },
                onCancelled = { msg ->
                    isPromptRunning = false
                    showError = true
                    errorMessage = msg
                },
                onNotConfigured = { msg ->
                    isPromptRunning = false
                    needsOsSecuritySetup = true
                    showError = true
                    errorMessage = "$msg Set up a device PIN, pattern, password, or biometric in Android Settings to recover your PIN."
                },
                onError = { _, msg ->
                    isPromptRunning = false
                    showError = true
                    errorMessage = msg
                }
            )
        }
    }

    BackHandler {
        finishFlow(recovered = false)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                availability = BiometricAuthManager.inspectAvailability(activity)
                lockoutRemainingMs = RateLimitManager.getRemainingLockoutTime(activity)
                needsOsSecuritySetup = !availability.isStrongReady && !availability.isDeviceCredentialReady
                if (!isRecoveryFlow && !fromLockScreen && !LockStateManager.isLockeeUnlocked() && step >= 2 && !showSuccessDialog) {
                    isIdentityVerified = false
                    step = 1
                    enteredPin = ""
                    newPin = ""
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(lockoutRemainingMs) {
        if (lockoutRemainingMs > 0L) {
            delay(1000L)
            lockoutRemainingMs = RateLimitManager.getRemainingLockoutTime(activity)
        }
    }

    LaunchedEffect(isRecoveryFlow) {
        if (isRecoveryFlow && !isIdentityVerified) {
            launchRecoveryVerification()
        }
    }

    AuthGradientContainer {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .background(LockeePrimaryBlue.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when (step) {
                            0 -> Icons.Default.Security
                            1 -> Icons.Default.Lock
                            else -> Icons.Default.LockReset
                        },
                        contentDescription = "Reset PIN",
                        tint = Color.White,
                        modifier = Modifier.size(38.dp)
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = when (step) {
                            0 -> "Recover Master PIN"
                            1 -> "Enter Current PIN"
                            2 -> "Enter New PIN"
                            else -> "Confirm New PIN"
                        },
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Text(
                        text = when (step) {
                            0 -> "Authenticate using your device screen lock or biometrics before setting a new Master PIN"
                            1 -> if (isLockedOut) {
                                "PIN entry locked for ${(lockoutRemainingMs + 999) / 1000}s after failed attempts"
                            } else {
                                "Verify your current 6-digit Master PIN before setting a new one"
                            }
                            2 -> "Enter your new 6-digit Master PIN"
                            else -> "Re-enter your new 6-digit Master PIN to confirm"
                        },
                        color = LockeeTextSecondaryDark,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                        lineHeight = 20.sp
                    )
                }

                if (step == 0) {
                    Spacer(modifier = Modifier.height(8.dp))

                    CustomButton(
                        text = if (isPromptRunning) "Verifying..." else "Verify Device Identity",
                        enabled = !isPromptRunning,
                        isLoading = isPromptRunning,
                        onClick = launchRecoveryVerification,
                        leadingIcon = Icons.Default.Fingerprint,
                        containerColor = LockeePrimaryBlue,
                        contentColor = Color.White
                    )

                    if (needsOsSecuritySetup) {
                        OutlinedButton(
                            onClick = { BiometricAuthManager.openBiometricEnrollmentSettings(activity) },
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, LockeeDarkBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = null,
                                tint = LockeePrimaryBlue,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Open Android Security Settings",
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp
                            )
                        }
                    }

                    if (showError && errorMessage.isNotEmpty()) {
                        Text(
                            text = errorMessage,
                            color = LockeeRed,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center
                        )
                    }

                    TextButton(onClick = { finishFlow(recovered = false) }) {
                        Text("Back", color = LockeeTextSecondaryDark, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    PinDots(
                        pinLength = enteredPin.length,
                        maxDigits = 6,
                        isError = showError,
                        filledColor = Color.White,
                        unfilledColor = Color.White.copy(alpha = 0.35f)
                    )

                    if (showError) {
                        Text(
                            text = errorMessage,
                            color = LockeeRed,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center
                        )
                    } else {
                        Spacer(modifier = Modifier.height(18.dp))
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    PinKeypad(
                        onDigitClick = { digit ->
                            if (step == 1 && isLockedOut) return@PinKeypad
                            if (enteredPin.length < 6) {
                                enteredPin += digit
                                showError = false
                                errorMessage = ""

                                if (enteredPin.length == 6) {
                                    when (step) {
                                        1 -> {
                                            if (PinManager.verifyPin(activity, enteredPin)) {
                                                RateLimitManager.reset(activity)
                                                lockoutRemainingMs = 0L
                                                isIdentityVerified = true
                                                usedDeviceRecovery = false
                                                step = 2
                                                enteredPin = ""
                                                showError = false
                                            } else {
                                                val lockedNow = RateLimitManager.incrementFailedAttempt(activity)
                                                lockoutRemainingMs = RateLimitManager.getRemainingLockoutTime(activity)
                                                val remainingAttempts =
                                                    (RateLimitManager.getMaxAttempts() - RateLimitManager.getFailedAttempts(activity))
                                                        .coerceAtLeast(0)
                                                showError = true
                                                errorMessage = if (lockedNow) {
                                                    "Too many incorrect attempts. Locked for ${(lockoutRemainingMs + 999) / 1000}s."
                                                } else {
                                                    "Incorrect current PIN ($remainingAttempts attempts remaining)."
                                                }
                                                enteredPin = ""
                                            }
                                        }

                                        2 -> {
                                            if (!isIdentityVerified) {
                                                step = if (isRecoveryFlow) 0 else 1
                                                enteredPin = ""
                                            } else {
                                                newPin = enteredPin
                                                enteredPin = ""
                                                step = 3
                                                showError = false
                                            }
                                        }

                                        3 -> {
                                            if (!isIdentityVerified) {
                                                step = if (isRecoveryFlow) 0 else 1
                                                enteredPin = ""
                                                newPin = ""
                                            } else if (enteredPin == newPin) {
                                                PinManager.savePin(activity, newPin)
                                                RateLimitManager.reset(activity)
                                                ActivityLogManager.logEvent(
                                                    activity,
                                                    ActivityLogEntry(
                                                        profileName = null,
                                                        appName = if (usedDeviceRecovery) "Master PIN Recovered" else "Master PIN Updated",
                                                        packageName = activity.packageName,
                                                        timestamp = System.currentTimeMillis(),
                                                        successful = true
                                                    )
                                                )
                                                enteredPin = ""
                                                newPin = ""
                                                showSuccessDialog = true
                                            } else {
                                                showError = true
                                                errorMessage = "PINs do not match. Please enter your new PIN again."
                                                enteredPin = ""
                                                newPin = ""
                                                step = 2
                                            }
                                        }
                                    }
                                }
                            }
                        },
                        onDeleteClick = {
                            if (enteredPin.isNotEmpty()) {
                                enteredPin = enteredPin.dropLast(1)
                                showError = false
                                errorMessage = ""
                            }
                        },
                        onExtraActionClick = if (step == 1) { { launchRecoveryVerification() } } else null,
                        extraActionIcon = if (step == 1) Icons.Default.Fingerprint else null,
                        isEnabled = !(step == 1 && isLockedOut),
                        keyColor = Color(0x33FFFFFF),
                        textColor = Color.White
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    if (step == 1) {
                        TextButton(onClick = launchRecoveryVerification) {
                            Text(
                                text = "Forgot PIN? Verify with device credentials",
                                color = LockeeTextSecondaryDark,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    TextButton(onClick = { finishFlow(recovered = false) }) {
                        Text(
                            text = "Cancel",
                            color = LockeeTextSecondaryDark,
                            fontSize = 14.sp
                        )
                    }
                }
            }
        }

        if (showSuccessDialog) {
            SuccessDialog(
                fromLockScreen = fromLockScreen,
                onConfirm = {
                    showSuccessDialog = false
                    finishFlow(recovered = true)
                }
            )
        }
    }
}

@Composable
fun SuccessDialog(
    fromLockScreen: Boolean,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onConfirm,
        title = {
            Text(
                text = "Master PIN Updated",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        },
        text = {
            Text(
                text = if (fromLockScreen) {
                    "Your new Master PIN has been saved and previous lockout limits cleared. Return to the lock screen to unlock with your new PIN."
                } else {
                    "Your Master PIN has been securely updated. Use your new PIN for future unlocks."
                },
                fontSize = 15.sp,
                color = LockeeTextSecondaryDark,
                lineHeight = 21.sp
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = LockeePrimaryBlue),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = if (fromLockScreen) "Return to Lock Screen" else "Done",
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        containerColor = LockeeDarkSurface,
        shape = RoundedCornerShape(20.dp)
    )
}
