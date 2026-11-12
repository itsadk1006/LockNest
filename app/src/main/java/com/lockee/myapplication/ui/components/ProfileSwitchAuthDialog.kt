package com.lockee.myapplication.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.lockee.myapplication.security.BiometricAuthManager
import com.lockee.myapplication.security.PinManager
import com.lockee.myapplication.security.RateLimitManager
import com.lockee.myapplication.security.findFragmentActivity
import com.lockee.myapplication.security.model.Profile
import com.lockee.myapplication.ui.theme.LockeeDarkBorder
import com.lockee.myapplication.ui.theme.LockeeDarkSurface
import com.lockee.myapplication.ui.theme.LockeePrimaryBlue
import com.lockee.myapplication.ui.theme.LockeeRed
import com.lockee.myapplication.ui.theme.LockeeTextSecondaryDark
import kotlinx.coroutines.delay

/**
 * Master-PIN and Biometric Authentication Dialog for Secure Profile Switching (Phase 8, Part 5).
 *
 * Security Requirements:
 * - Only switches profiles after successful authentication.
 * - If cancelled or authentication fails, remains on the current profile without modifying state.
 * - Brute-force protected via RateLimitManager.
 * - Where enabled, allows AndroidX BiometricPrompt as an alternative.
 */
@Composable
fun ProfileSwitchAuthDialog(
    targetProfile: Profile,
    onAuthenticated: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val hostActivity = remember(context) { context.findFragmentActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current

    var enteredPin by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var biometricSummary by remember { mutableStateOf(BiometricAuthManager.inspectAvailability(context)) }
    var lockoutRemainingMs by remember { mutableStateOf(RateLimitManager.getRemainingLockoutTime(context)) }
    val isLockedOut = lockoutRemainingMs > 0L
    var isBiometricPromptActive by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                biometricSummary = BiometricAuthManager.inspectAvailability(context)
                lockoutRemainingMs = RateLimitManager.getRemainingLockoutTime(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(lockoutRemainingMs) {
        if (lockoutRemainingMs > 0L) {
            delay(1000L)
            lockoutRemainingMs = RateLimitManager.getRemainingLockoutTime(context)
        }
    }

    val launchBiometricPrompt: () -> Unit = {
        val activity = hostActivity
        if (activity != null && !isBiometricPromptActive && !isLockedOut) {
            if (biometricSummary.isLockNestBiometricEnabled && biometricSummary.isStrongReady) {
                isBiometricPromptActive = true
                BiometricAuthManager.authenticateStrongBiometric(
                    activity = activity,
                    title = "Switch Profile",
                    subtitle = "Verify identity to switch to '${targetProfile.name}'",
                    negativeButtonText = "Use Master PIN",
                    onSuccess = {
                        isBiometricPromptActive = false
                        RateLimitManager.reset(context)
                        onAuthenticated()
                    },
                    onAuthenticationFailedAttempt = { msg ->
                        errorMessage = msg
                    },
                    onCancelled = {
                        isBiometricPromptActive = false
                    },
                    onUnavailable = { _, msg ->
                        isBiometricPromptActive = false
                        errorMessage = msg
                    },
                    onError = { _, msg ->
                        isBiometricPromptActive = false
                        errorMessage = msg
                    }
                )
            }
        }
    }

    // Auto-launch biometric prompt once if enabled and available
    LaunchedEffect(Unit) {
        if (biometricSummary.isLockNestBiometricEnabled && biometricSummary.isStrongReady && !isLockedOut) {
            launchBiometricPrompt()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.75f))
                .padding(horizontal = 24.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .wrapContentHeight(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = LockeeDarkSurface),
                border = BorderStroke(1.dp, LockeeDarkBorder)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(LockeePrimaryBlue.copy(alpha = 0.20f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(32.dp)
                        )
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Authenticate to Switch Profile",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = if (isLockedOut) {
                                "PIN entry locked for ${(lockoutRemainingMs + 999) / 1000}s"
                            } else {
                                "Switching to '${targetProfile.name}' requires Master PIN verification"
                            },
                            fontSize = 13.sp,
                            color = LockeeTextSecondaryDark,
                            textAlign = TextAlign.Center
                        )
                    }

                    PinDots(
                        pinLength = enteredPin.length,
                        maxDigits = 6,
                        isError = errorMessage != null,
                        filledColor = Color.White,
                        unfilledColor = Color.White.copy(alpha = 0.30f)
                    )

                    if (errorMessage != null) {
                        Text(
                            text = errorMessage ?: "",
                            color = LockeeRed,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center
                        )
                    } else {
                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    PinKeypad(
                        onDigitClick = { digit ->
                            if (!isLockedOut && enteredPin.length < 6) {
                                enteredPin += digit
                                errorMessage = null

                                if (enteredPin.length == 6) {
                                    if (PinManager.verifyPin(context, enteredPin)) {
                                        RateLimitManager.reset(context)
                                        enteredPin = ""
                                        onAuthenticated()
                                    } else {
                                        val lockedNow = RateLimitManager.incrementFailedAttempt(context)
                                        lockoutRemainingMs = RateLimitManager.getRemainingLockoutTime(context)
                                        val remaining = (RateLimitManager.getMaxAttempts() - RateLimitManager.getFailedAttempts(context)).coerceAtLeast(0)
                                        errorMessage = if (lockedNow) {
                                            "Too many failed attempts. Locked for ${(lockoutRemainingMs + 999) / 1000}s."
                                        } else {
                                            "Incorrect Master PIN ($remaining attempts remaining)."
                                        }
                                        enteredPin = ""
                                    }
                                }
                            }
                        },
                        onDeleteClick = {
                            if (enteredPin.isNotEmpty()) {
                                enteredPin = enteredPin.dropLast(1)
                                errorMessage = null
                            }
                        },
                        onExtraActionClick = if (biometricSummary.isLockNestBiometricEnabled && biometricSummary.isStrongReady && !isLockedOut) {
                            { launchBiometricPrompt() }
                        } else null,
                        extraActionIcon = if (biometricSummary.isLockNestBiometricEnabled && biometricSummary.isStrongReady) Icons.Default.Fingerprint else null,
                        isEnabled = !isLockedOut,
                        keyColor = Color(0x22FFFFFF),
                        textColor = Color.White
                    )

                    TextButton(onClick = onDismiss) {
                        Text(
                            text = "Cancel",
                            color = LockeeTextSecondaryDark,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

