package com.lockee.myapplication.ui.screens.resetpin

import android.content.Intent
import android.widget.Toast
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.lockee.myapplication.security.ActivityLogManager
import com.lockee.myapplication.security.PinManager
import com.lockee.myapplication.security.model.ActivityLogEntry
import com.lockee.myapplication.ui.components.AuthGradientContainer
import com.lockee.myapplication.ui.components.CustomButton
import com.lockee.myapplication.ui.components.PinDots
import com.lockee.myapplication.ui.components.PinKeypad
import com.lockee.myapplication.ui.screens.settings.SettingsActivity
import com.lockee.myapplication.ui.theme.ButtonBlue
import com.lockee.myapplication.ui.theme.LockeePrimaryBlue
import com.lockee.myapplication.ui.theme.LockeeRed

/**
 * PIN reset and recovery screen.
 * Reuses PinDots and PinKeypad.
 * Implements the approved recovery flow using the phone's device credential through BiometricPrompt.
 * Only allows PIN reset after successful verification.
 */
@Composable
fun ResetPinScreen(
    activity: FragmentActivity,
    isRecoveryFlow: Boolean = false
) {
    // Steps:
    // Step 0: Recovery required (Biometric/Device credential prompt)
    // Step 1: Enter Current Passcode (Normal change PIN flow)
    // Step 2: Enter New Passcode
    // Step 3: Re-enter Passcode (Confirmation)
    var step by remember { mutableStateOf(if (isRecoveryFlow) 0 else 1) }
    var enteredPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var showError by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf("") }
    var showSuccessDialog by remember { mutableStateOf(false) }

    val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
    val biometricManager = remember { BiometricManager.from(activity) }

    val launchBiometricVerification = {
        val canAuth = biometricManager.canAuthenticate(authenticators)
        when (canAuth) {
            BiometricManager.BIOMETRIC_SUCCESS -> {
                val executor = ContextCompat.getMainExecutor(activity)
                val prompt = BiometricPrompt(
                    activity,
                    executor,
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                            super.onAuthenticationSucceeded(result)
                            step = 2
                            enteredPin = ""
                            showError = false
                            errorMessage = ""
                        }

                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                            super.onAuthenticationError(errorCode, errString)
                            if (errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                                errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON
                            ) {
                                showError = true
                                errorMessage = "Authentication cancelled."
                            } else {
                                showError = true
                                errorMessage = errString.toString()
                            }
                        }

                        override fun onAuthenticationFailed() {
                            super.onAuthenticationFailed()
                            showError = true
                            errorMessage = "Authentication failed. Please try again."
                        }
                    }
                )

                val promptInfo = BiometricPrompt.PromptInfo.Builder()
                    .setTitle("Verify Identity")
                    .setSubtitle("Confirm device credentials or biometrics to reset your PIN")
                    .setAllowedAuthenticators(authenticators)
                    .build()

                try {
                    prompt.authenticate(promptInfo)
                } catch (e: Exception) {
                    showError = true
                    errorMessage = "Unable to launch authentication prompt: ${e.localizedMessage}"
                }
            }
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> {
                showError = true
                errorMessage = "No biometric or screen lock hardware detected on this device."
            }
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> {
                showError = true
                errorMessage = "Biometric hardware is currently busy or unavailable."
            }
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> {
                showError = true
                errorMessage = "No biometrics or device PIN/pattern enrolled in device settings."
            }
            else -> {
                showError = true
                errorMessage = "Device authentication is currently unavailable on this device."
            }
        }
    }

    // If starting in recovery flow, trigger biometric prompt on mount
    LaunchedEffect(isRecoveryFlow) {
        if (isRecoveryFlow) {
            launchBiometricVerification()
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
                // Circular icon
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.15f)),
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

                // Title & Subtitle
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = when (step) {
                            0 -> "Verify Identity"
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
                            0 -> "Authenticate using device biometrics or lock screen credentials"
                            1 -> "Verify your current master PIN before setting a new one"
                            2 -> "Enter your new 6-digit PIN"
                            else -> "Re-enter your new 6-digit PIN to confirm"
                        },
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center
                    )
                }

                if (step == 0) {
                    // Recovery step: requires biometric or device credential
                    Spacer(modifier = Modifier.height(16.dp))

                    CustomButton(
                        text = "Verify with Biometrics / Credentials",
                        onClick = launchBiometricVerification,
                        leadingIcon = Icons.Default.Fingerprint,
                        containerColor = LockeePrimaryBlue,
                        contentColor = Color.White
                    )

                    if (showError) {
                        Text(
                            text = errorMessage,
                            color = LockeeRed,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center
                        )
                    }

                    TextButton(onClick = { activity.finish() }) {
                        Text("Cancel", color = Color.White.copy(alpha = 0.8f), fontSize = 15.sp)
                    }

                } else {
                    // PIN Entry Steps (1, 2, 3)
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

                    // Reusable Keypad
                    PinKeypad(
                        onDigitClick = { digit ->
                            if (enteredPin.length < 6) {
                                enteredPin += digit
                                showError = false
                                errorMessage = ""

                                if (enteredPin.length == 6) {
                                    when (step) {
                                        1 -> {
                                            if (PinManager.verifyPin(activity, enteredPin)) {
                                                step = 2
                                                enteredPin = ""
                                                showError = false
                                            } else {
                                                showError = true
                                                errorMessage = "Incorrect current PIN. Please try again."
                                                enteredPin = ""
                                            }
                                        }

                                        2 -> {
                                            newPin = enteredPin
                                            enteredPin = ""
                                            step = 3
                                            showError = false
                                        }

                                        3 -> {
                                            if (enteredPin == newPin) {
                                                PinManager.savePin(activity, newPin)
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
                                                showSuccessDialog = true
                                            } else {
                                                showError = true
                                                errorMessage = "PINs do not match. Please re-enter."
                                                enteredPin = ""
                                                step = 2
                                                newPin = ""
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
                        onExtraActionClick = if (step == 1) { { launchBiometricVerification() } } else null,
                        extraActionIcon = if (step == 1) Icons.Default.Fingerprint else null,
                        isEnabled = true,
                        keyColor = Color(0x33FFFFFF),
                        textColor = Color.White
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    if (step == 1) {
                        TextButton(onClick = launchBiometricVerification) {
                            Text(
                                text = "Forgot PIN? Verify with phone credentials",
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        if (showSuccessDialog) {
            SuccessDialog(
                activity = activity,
                isRecoveryFlow = isRecoveryFlow
            ) {
                showSuccessDialog = false
            }
        }
    }
}

@Composable
fun SuccessDialog(
    activity: FragmentActivity,
    isRecoveryFlow: Boolean,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "PIN Updated Successfully",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        },
        text = {
            Text(
                text = "Your master PIN has been safely updated and encrypted. Use your new PIN for future unlocks.",
                fontSize = 15.sp,
                color = Color.White.copy(alpha = 0.85f)
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    if (isRecoveryFlow) {
                        activity.setResult(android.app.Activity.RESULT_OK)
                        activity.finish()
                    } else {
                        val intent = Intent(activity, SettingsActivity::class.java)
                        activity.startActivity(intent)
                        activity.finish()
                    }
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = ButtonBlue),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Done", color = Color.White, fontWeight = FontWeight.SemiBold)
            }
        },
        containerColor = Color(0xFF131F38),
        shape = RoundedCornerShape(20.dp)
    )
}
