package com.lockee.myapplication.ui.screens.profile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.lockee.myapplication.security.DeleteProfileResult
import com.lockee.myapplication.security.PinManager
import com.lockee.myapplication.security.PinVerificationStepOutcome
import com.lockee.myapplication.security.ProfileDeletionGuard
import com.lockee.myapplication.security.ProfileDeletionStage
import com.lockee.myapplication.security.ProfileManager
import com.lockee.myapplication.security.RateLimitManager
import com.lockee.myapplication.security.SecondFactorMethod
import com.lockee.myapplication.security.findFragmentActivity
import com.lockee.myapplication.ui.components.AuthGradientContainer
import com.lockee.myapplication.ui.components.CustomButton
import com.lockee.myapplication.ui.components.CustomOutlinedButton
import com.lockee.myapplication.ui.components.MasterPinVerificationView
import com.lockee.myapplication.ui.theme.LockeeDarkBorder
import com.lockee.myapplication.ui.theme.LockeeDarkSurface
import com.lockee.myapplication.ui.theme.LockeeDarkSurfaceVariant
import com.lockee.myapplication.ui.theme.LockeeGreen
import com.lockee.myapplication.ui.theme.LockeePrimaryBlue
import com.lockee.myapplication.ui.theme.LockeeRed
import com.lockee.myapplication.ui.theme.LockeeTextSecondaryDark
import com.lockee.myapplication.ui.theme.LockeeWarningYellow

/**
 * 4-stage Secure Profile Deletion flow:
 * 1. Delete Profile Confirmation ("YES" / "GO BACK")
 * 2. Master PIN Verification (PinManager + RateLimitManager)
 * 3. Biometric Verification (AndroidX BiometricPrompt BIOMETRIC_STRONG; no silent bypass)
 * 4. Transactional Deletion & Success Confirmation
 */
@Composable
fun SecureDeleteProfileFlow(
    profileName: String,
    appCount: Int,
    onCancel: () -> Unit,
    onDeletionComplete: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findFragmentActivity() }

    val guard = remember(profileName) { ProfileDeletionGuard(profileName) }
    var currentStage by remember { mutableStateOf(guard.stage) }
    var biometricMessage by remember { mutableStateOf<String?>(null) }
    var isProcessingAction by remember { mutableStateOf(false) }

    when (currentStage) {
        ProfileDeletionStage.CONFIRMATION -> {
            DeleteProfileConfirmationStage(
                profileName = profileName,
                appCount = appCount,
                onConfirm = {
                    if (!isProcessingAction && guard.confirmIntent()) {
                        currentStage = guard.stage
                    }
                },
                onGoBack = {
                    guard.cancel()
                    onCancel()
                }
            )
        }

        ProfileDeletionStage.MASTER_PIN -> {
            MasterPinVerificationView(
                title = "Master PIN Required",
                subtitle = "Enter your 6-digit Master PIN to continue deleting '$profileName'",
                onVerified = {
                    // Verification and state transition are performed atomically via customVerifier below
                    currentStage = guard.stage
                },
                onCancel = {
                    guard.cancel()
                    onCancel()
                },
                verifyAndAdvance = { candidatePin ->
                    val isLockedOut = RateLimitManager.isLockedOut(context)
                    val pinMatches = !isLockedOut && PinManager.verifyPin(context, candidatePin)
                    val outcome = guard.submitPinVerificationResult(
                        pinMatches = pinMatches,
                        isLockedOut = isLockedOut
                    )
                    outcome == PinVerificationStepOutcome.AdvancedToBiometric
                }
            )
        }

        ProfileDeletionStage.BIOMETRIC_AUTH,
        ProfileDeletionStage.READY_TO_DELETE -> {
            var availability by remember { mutableStateOf(BiometricAuthManager.inspectAvailability(context)) }
            var autoTriggered by remember { mutableStateOf(false) }

            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        availability = BiometricAuthManager.inspectAvailability(context)
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            fun executeDeletionIfAuthorized() {
                if (isProcessingAction) return
                isProcessingAction = true
                guard.executeAuthorizedDeletion { targetName ->
                    ProfileManager.deleteProfile(context, targetName)
                }
                currentStage = guard.stage
                isProcessingAction = false
            }

            fun launchStrongBiometricPrompt() {
                if (isProcessingAction) return
                val hostActivity = activity
                if (hostActivity == null) {
                    biometricMessage = "Unable to access Activity host for biometric authentication."
                    return
                }
                biometricMessage = null
                BiometricAuthManager.authenticateStrongBiometric(
                    activity = hostActivity,
                    title = "Verify Identity",
                    subtitle = "Verify your identity to delete this profile",
                    negativeButtonText = "Cancel",
                    onSuccess = {
                        if (guard.markSecondFactorVerified(SecondFactorMethod.BIOMETRIC_STRONG)) {
                            currentStage = guard.stage
                            executeDeletionIfAuthorized()
                        }
                    },
                    onAuthenticationFailedAttempt = { msg ->
                        biometricMessage = "$msg Profile '$profileName' was not deleted."
                    },
                    onCancelled = { msg ->
                        biometricMessage = "$msg Profile '$profileName' was not deleted."
                    },
                    onUnavailable = { _, detail ->
                        availability = BiometricAuthManager.inspectAvailability(context)
                        biometricMessage = detail
                    },
                    onError = { _, err ->
                        biometricMessage = "$err Profile '$profileName' was not deleted."
                    }
                )
            }

            fun launchDeviceCredentialRecoveryPrompt() {
                if (isProcessingAction) return
                val hostActivity = activity
                if (hostActivity == null) {
                    biometricMessage = "Unable to access Activity host for device credential verification."
                    return
                }
                biometricMessage = null
                BiometricAuthManager.authenticateDeviceCredentialOrBiometric(
                    activity = hostActivity,
                    title = "Verify Device Credential",
                    subtitle = "Biometric hardware unavailable. Verify your device lock screen credential to delete '$profileName'.",
                    allowBiometricStrong = false,
                    onSuccess = {
                        if (guard.markSecondFactorVerified(SecondFactorMethod.DEVICE_CREDENTIAL_RECOVERY)) {
                            currentStage = guard.stage
                            executeDeletionIfAuthorized()
                        }
                    },
                    onAuthenticationFailedAttempt = { msg ->
                        biometricMessage = msg
                    },
                    onCancelled = { msg ->
                        biometricMessage = "$msg Profile '$profileName' was not deleted."
                    },
                    onNotConfigured = { msg ->
                        biometricMessage = msg
                    },
                    onError = { _, err ->
                        biometricMessage = err
                    }
                )
            }

            LaunchedEffect(availability.isStrongReady) {
                if (!autoTriggered && availability.isStrongReady) {
                    autoTriggered = true
                    launchStrongBiometricPrompt()
                }
            }

            BackHandler(enabled = !isProcessingAction) {
                guard.cancel()
                onCancel()
            }

            DeleteProfileBiometricStage(
                profileName = profileName,
                availability = availability,
                statusMessage = biometricMessage,
                isProcessing = isProcessingAction,
                onRetryBiometric = { launchStrongBiometricPrompt() },
                onOpenSecuritySettings = { BiometricAuthManager.openBiometricEnrollmentSettings(context) },
                onRecoveryDeviceCredential = { launchDeviceCredentialRecoveryPrompt() },
                onCancel = {
                    guard.cancel()
                    onCancel()
                }
            )
        }

        ProfileDeletionStage.COMPLETED -> {
            BackHandler(onBack = onDeletionComplete)
            DeleteProfileSuccessStage(
                profileName = profileName,
                onDone = onDeletionComplete
            )
        }

        ProfileDeletionStage.FAILED -> {
            val dismissFailure = {
                guard.cancel()
                onCancel()
            }
            BackHandler(onBack = dismissFailure)
            DeleteProfileFailedStage(
                reason = guard.failureReason ?: "Profile deletion could not be completed.",
                onClose = dismissFailure
            )
        }
    }
}

@Composable
private fun DeleteProfileConfirmationStage(
    profileName: String,
    appCount: Int,
    onConfirm: () -> Unit,
    onGoBack: () -> Unit
) {
    BackHandler(onBack = onGoBack)

    AuthGradientContainer {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onGoBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Go Back",
                        tint = Color.White
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = LockeeDarkSurface),
                border = BorderStroke(1.dp, LockeeDarkBorder)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(CircleShape)
                            .background(LockeeRed.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteForever,
                            contentDescription = null,
                            tint = LockeeRed,
                            modifier = Modifier.size(38.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    Text(
                        text = "Delete Profile",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(LockeeDarkSurfaceVariant)
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = profileName,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = "Are you sure you want to delete this profile?",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    val appsNote = when (appCount) {
                        0 -> "This profile has no assigned apps."
                        1 -> "Its 1 protected-app assignment will be removed."
                        else -> "Its $appCount protected-app assignments will be removed."
                    }

                    Text(
                        text = "$appsNote Master PIN and biometric verification are required to complete deletion.",
                        fontSize = 13.sp,
                        color = LockeeTextSecondaryDark,
                        textAlign = TextAlign.Center,
                        lineHeight = 19.sp
                    )

                    Spacer(modifier = Modifier.height(28.dp))

                    Button(
                        onClick = onConfirm,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = LockeeRed,
                            contentColor = Color.White
                        )
                    ) {
                        Text("YES", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    CustomOutlinedButton(
                        text = "GO BACK",
                        onClick = onGoBack,
                        borderColor = LockeeDarkBorder,
                        contentColor = Color.White,
                        shape = RoundedCornerShape(14.dp),
                        height = 50.dp
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun DeleteProfileBiometricStage(
    profileName: String,
    availability: com.lockee.myapplication.security.BiometricStateSummary,
    statusMessage: String?,
    isProcessing: Boolean,
    onRetryBiometric: () -> Unit,
    onOpenSecuritySettings: () -> Unit,
    onRecoveryDeviceCredential: () -> Unit,
    onCancel: () -> Unit
) {
    AuthGradientContainer {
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
                    .padding(top = 20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { if (!isProcessing) onCancel() }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Cancel",
                        tint = Color.White
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = LockeeDarkSurface),
                border = BorderStroke(1.dp, LockeeDarkBorder)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val iconTint = if (availability.isStrongReady) LockeePrimaryBlue else LockeeWarningYellow
                    Box(
                        modifier = Modifier
                            .size(84.dp)
                            .clip(CircleShape)
                            .background(iconTint.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (availability.isStrongReady) Icons.Default.Fingerprint else Icons.Default.Warning,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(44.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    Text(
                        text = "Biometric Verification",
                        fontSize = 23.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "Verify your identity to delete profile '$profileName'.",
                        fontSize = 14.sp,
                        color = LockeeTextSecondaryDark,
                        textAlign = TextAlign.Center,
                        lineHeight = 20.sp
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    // Availability / Hardware Explanation Card
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = LockeeDarkSurfaceVariant),
                        border = BorderStroke(1.dp, LockeeDarkBorder)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = availability.statusHeadline,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                            Text(
                                text = availability.statusDetail,
                                fontSize = 12.sp,
                                color = LockeeTextSecondaryDark,
                                lineHeight = 17.sp
                            )
                        }
                    }

                    if (!statusMessage.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = statusMessage,
                            color = LockeeRed,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            lineHeight = 18.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    when {
                        availability.isStrongReady -> {
                            CustomButton(
                                text = "Verify with Biometrics",
                                onClick = onRetryBiometric,
                                isLoading = isProcessing,
                                leadingIcon = Icons.Default.Fingerprint,
                                containerColor = LockeePrimaryBlue,
                                shape = RoundedCornerShape(14.dp),
                                height = 52.dp
                            )
                        }

                        availability.strongStatus == BiometricHardwareStatus.NONE_ENROLLED -> {
                            CustomButton(
                                text = "Enroll Biometrics in Settings",
                                onClick = onOpenSecuritySettings,
                                leadingIcon = Icons.Default.Settings,
                                containerColor = LockeePrimaryBlue,
                                shape = RoundedCornerShape(14.dp),
                                height = 52.dp
                            )
                        }

                        else -> {
                            // Hardware missing or unavailable: offer secured OS Device Credential recovery if configured
                            if (availability.isDeviceCredentialReady) {
                                CustomButton(
                                    text = "Verify with Device Lock Screen",
                                    onClick = onRecoveryDeviceCredential,
                                    isLoading = isProcessing,
                                    leadingIcon = Icons.Default.Lock,
                                    containerColor = LockeePrimaryBlue,
                                    shape = RoundedCornerShape(14.dp),
                                    height = 52.dp
                                )
                            } else {
                                CustomButton(
                                    text = "Open Android Security Settings",
                                    onClick = onOpenSecuritySettings,
                                    leadingIcon = Icons.Default.Settings,
                                    containerColor = LockeePrimaryBlue,
                                    shape = RoundedCornerShape(14.dp),
                                    height = 52.dp
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    CustomOutlinedButton(
                        text = "Cancel Deletion",
                        onClick = onCancel,
                        enabled = !isProcessing,
                        borderColor = LockeeDarkBorder,
                        contentColor = Color.White,
                        shape = RoundedCornerShape(14.dp),
                        height = 48.dp
                    )
                }
            }
        }
    }
}

@Composable
private fun DeleteProfileSuccessStage(
    profileName: String,
    onDone: () -> Unit
) {
    AuthGradientContainer {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = LockeeDarkSurface),
                border = BorderStroke(1.dp, LockeeGreen.copy(alpha = 0.5f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(80.dp)
                            .clip(CircleShape)
                            .background(LockeeGreen.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Deleted",
                            tint = LockeeGreen,
                            modifier = Modifier.size(44.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    Text(
                        text = "Profile Deleted",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = "Profile '$profileName' and its protected-app assignments have been securely removed.",
                        fontSize = 14.sp,
                        color = LockeeTextSecondaryDark,
                        textAlign = TextAlign.Center,
                        lineHeight = 20.sp
                    )

                    Spacer(modifier = Modifier.height(28.dp))

                    CustomButton(
                        text = "Done",
                        onClick = onDone,
                        containerColor = LockeePrimaryBlue,
                        shape = RoundedCornerShape(14.dp),
                        height = 52.dp
                    )
                }
            }
        }
    }
}

@Composable
private fun DeleteProfileFailedStage(
    reason: String,
    onClose: () -> Unit
) {
    AuthGradientContainer {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = LockeeDarkSurface),
                border = BorderStroke(1.dp, LockeeRed.copy(alpha = 0.6f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(80.dp)
                            .clip(CircleShape)
                            .background(LockeeRed.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = "Failed",
                            tint = LockeeRed,
                            modifier = Modifier.size(44.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    Text(
                        text = "Deletion Not Completed",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = reason,
                        fontSize = 14.sp,
                        color = LockeeTextSecondaryDark,
                        textAlign = TextAlign.Center,
                        lineHeight = 20.sp
                    )

                    Spacer(modifier = Modifier.height(28.dp))

                    CustomButton(
                        text = "Close",
                        onClick = onClose,
                        containerColor = LockeePrimaryBlue,
                        shape = RoundedCornerShape(14.dp),
                        height = 52.dp
                    )
                }
            }
        }
    }
}
