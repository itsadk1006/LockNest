package com.lockee.myapplication.ui.screens.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.lockee.myapplication.security.BiometricAuthManager
import com.lockee.myapplication.security.BiometricHardwareStatus
import com.lockee.myapplication.security.findFragmentActivity
import com.lockee.myapplication.ui.components.AuthGradientContainer
import com.lockee.myapplication.ui.components.CustomWhiteButton
import com.lockee.myapplication.ui.theme.LockeeDarkBorder
import com.lockee.myapplication.ui.theme.LockeePrimaryBlue
import com.lockee.myapplication.ui.theme.LockeeRed
import com.lockee.myapplication.ui.theme.LockeeTextSecondaryDark
import com.lockee.myapplication.ui.theme.LockeeWarningYellow

/**
 * Biometric authentication screen using AndroidX BiometricPrompt (BIOMETRIC_STRONG).
 * Strictly enforces real hardware/OS verification, handles cancellation/lockout/no-enrollment,
 * refreshes availability on resume, and provides Master PIN fallback without fragile context casts.
 */
@Composable
fun BiometricScreen(
    onAuthenticationSuccess: () -> Unit,
    onFallbackToPin: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = "Biometric Unlock",
    subtitle: String? = null
) {
    val context = LocalContext.current
    val hostActivity = remember(context) { context.findFragmentActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current

    var availability by remember { mutableStateOf(BiometricAuthManager.inspectAvailability(context)) }
    var authErrorText by remember { mutableStateOf<String?>(null) }
    var isPromptRunning by remember { mutableStateOf(false) }

    val resolvedSubtitle = subtitle ?: availability.promptSubtitle

    fun refreshAvailability() {
        availability = BiometricAuthManager.inspectAvailability(context)
    }

    val launchBiometricPrompt: () -> Unit = {
        refreshAvailability()
        val currentAvailability = availability
        if (hostActivity == null) {
            authErrorText = "Biometric host activity is unavailable. Use your Master PIN instead."
        } else if (!currentAvailability.isLockNestBiometricEnabled) {
            authErrorText = "Biometric unlock is disabled in LockNest Settings. Use your Master PIN."
        } else if (!currentAvailability.isStrongReady) {
            authErrorText = currentAvailability.statusDetail
        } else if (!isPromptRunning) {
            isPromptRunning = true
            authErrorText = null
            BiometricAuthManager.authenticateStrongBiometric(
                activity = hostActivity,
                title = title,
                subtitle = currentAvailability.promptSubtitle,
                negativeButtonText = "Use Master PIN",
                onSuccess = {
                    isPromptRunning = false
                    authErrorText = null
                    onAuthenticationSuccess()
                },
                onAuthenticationFailedAttempt = { msg ->
                    authErrorText = msg
                },
                onCancelled = { msg ->
                    isPromptRunning = false
                    authErrorText = "$msg You can try again or enter your Master PIN."
                },
                onUnavailable = { _, msg ->
                    isPromptRunning = false
                    refreshAvailability()
                    authErrorText = msg
                },
                onError = { _, msg ->
                    isPromptRunning = false
                    authErrorText = msg
                }
            )
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshAvailability()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        if (availability.isStrongReady && availability.isLockNestBiometricEnabled) {
            launchBiometricPrompt()
        } else {
            authErrorText = if (!availability.isLockNestBiometricEnabled) {
                "Biometric unlock is disabled in LockNest Settings."
            } else {
                availability.statusDetail
            }
        }
    }

    val canUsePrompt = availability.isStrongReady && availability.isLockNestBiometricEnabled

    AuthGradientContainer(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(104.dp)
                        .clip(CircleShape)
                        .background(LockeePrimaryBlue.copy(alpha = 0.16f))
                        .clickable(enabled = canUsePrompt) { launchBiometricPrompt() },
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
                            contentDescription = "Scan Biometric",
                            tint = Color.White,
                            modifier = Modifier.size(48.dp)
                        )
                    }
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = title,
                        fontSize = 25.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = resolvedSubtitle,
                        fontSize = 14.sp,
                        color = LockeeTextSecondaryDark,
                        textAlign = TextAlign.Center,
                        lineHeight = 20.sp
                    )
                }

                if (authErrorText != null) {
                    val isWarning = availability.strongStatus == BiometricHardwareStatus.NONE_ENROLLED
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = (if (isWarning) LockeeWarningYellow else LockeeRed).copy(alpha = 0.14f),
                        border = BorderStroke(
                            1.dp,
                            (if (isWarning) LockeeWarningYellow else LockeeRed).copy(alpha = 0.45f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = authErrorText ?: "",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.height(12.dp))
                }

                if (canUsePrompt) {
                    CustomWhiteButton(
                        text = if (isPromptRunning) "Waiting for Sensor..." else "Verify Biometrics",
                        enabled = !isPromptRunning,
                        onClick = launchBiometricPrompt,
                        leadingIcon = Icons.Default.Fingerprint
                    )
                } else if (availability.needsOsEnrollment) {
                    OutlinedButton(
                        onClick = { BiometricAuthManager.openBiometricEnrollmentSettings(context) },
                        shape = RoundedCornerShape(28.dp),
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
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                TextButton(
                    onClick = onFallbackToPin,
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.9f),
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Enter Master PIN instead",
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}
