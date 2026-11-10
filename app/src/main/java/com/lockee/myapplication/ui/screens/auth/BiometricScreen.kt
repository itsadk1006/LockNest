package com.lockee.myapplication.ui.screens.auth

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.lockee.myapplication.ui.components.AuthGradientContainer
import com.lockee.myapplication.ui.components.CustomWhiteButton
import com.lockee.myapplication.ui.theme.ButtonBlue
import com.lockee.myapplication.ui.theme.LockeeRed

/**
 * Biometric authentication screen matching the Figma visual design.
 * Uses official AndroidX BiometricPrompt with DEVICE_CREDENTIAL fallback.
 * Strictly adheres to security guidelines:
 * - Never simulates success.
 * - Relies on system-level hardware biometric / keystore verification.
 * - Handles error states, user cancellation, and fallback to PIN.
 */
@Composable
fun BiometricScreen(
    onAuthenticationSuccess: () -> Unit,
    onFallbackToPin: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = "Biometric Unlock",
    subtitle: String = "Touch the fingerprint sensor or verify device credentials to continue"
) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    var authErrorText by remember { mutableStateOf<String?>(null) }
    var canAuthenticate by remember { mutableStateOf(true) }

    val biometricManager = remember { BiometricManager.from(context) }
    val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL

    // Function to launch the AndroidX BiometricPrompt dialog
    val launchBiometricPrompt: () -> Unit = {
        if (activity != null) {
            authErrorText = null
            val canAuth = biometricManager.canAuthenticate(authenticators)
            if (canAuth == BiometricManager.BIOMETRIC_SUCCESS) {
                val executor = ContextCompat.getMainExecutor(context)
                val prompt = BiometricPrompt(
                    activity,
                    executor,
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                            super.onAuthenticationSucceeded(result)
                            authErrorText = null
                            onAuthenticationSuccess()
                        }

                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                            super.onAuthenticationError(errorCode, errString)
                            if (errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                                errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON
                            ) {
                                authErrorText = "Authentication cancelled"
                            } else {
                                authErrorText = errString.toString()
                            }
                        }

                        override fun onAuthenticationFailed() {
                            super.onAuthenticationFailed()
                            authErrorText = "Biometric not recognized. Please try again."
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
                    authErrorText = "Unable to start biometric scanner"
                }
            } else {
                canAuthenticate = false
                authErrorText = when (canAuth) {
                    BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> "No biometric hardware detected"
                    BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> "Biometric hardware is currently unavailable"
                    BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> "No biometrics or screen lock enrolled"
                    else -> "Biometric authentication not supported"
                }
            }
        } else {
            authErrorText = "Activity context is required for biometric authentication"
        }
    }

    // Automatically trigger on mount if supported
    LaunchedEffect(Unit) {
        launchBiometricPrompt()
    }

    AuthGradientContainer(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(24.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                // Large Glowing Fingerprint Sensor Icon
                Box(
                    modifier = Modifier
                        .size(110.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.12f))
                        .clickable { launchBiometricPrompt() },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(86.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Fingerprint,
                            contentDescription = "Scan Fingerprint",
                            tint = Color.White,
                            modifier = Modifier.size(54.dp)
                        )
                    }
                }

                // Header Information
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = title,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = subtitle,
                        fontSize = 15.sp,
                        color = Color.White.copy(alpha = 0.8f),
                        textAlign = TextAlign.Center,
                        lineHeight = 22.sp
                    )
                }

                // Error Feedback Banner
                if (authErrorText != null) {
                    Text(
                        text = authErrorText ?: "",
                        color = LockeeRed,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center
                    )
                } else {
                    Spacer(modifier = Modifier.height(18.dp))
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Retry Button (if cancelled or error)
                if (canAuthenticate) {
                    CustomWhiteButton(
                        text = "Touch to Scan",
                        onClick = launchBiometricPrompt,
                        leadingIcon = Icons.Default.Fingerprint
                    )
                }

                // Fallback to PIN option
                TextButton(
                    onClick = onFallbackToPin,
                    modifier = Modifier.padding(top = 8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Enter Master PIN instead",
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

