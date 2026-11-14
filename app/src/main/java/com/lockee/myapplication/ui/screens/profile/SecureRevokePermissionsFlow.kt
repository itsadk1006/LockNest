package com.lockee.myapplication.ui.screens.profile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.SecurityUpdateWarning
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.lockee.myapplication.LockStateManager
import com.lockee.myapplication.security.*
import com.lockee.myapplication.security.model.ActivityLogEntry
import com.lockee.myapplication.ui.components.AuthGradientContainer
import com.lockee.myapplication.ui.components.CustomButton
import com.lockee.myapplication.ui.components.CustomOutlinedButton
import com.lockee.myapplication.ui.components.MasterPinVerificationView
import com.lockee.myapplication.ui.theme.*

/**
 * 5-stage Secure Revoke Permissions flow:
 * 1. Operation Explanation & Confirmation ("CONTINUE" / "CANCEL")
 * 2. Master PIN Verification (PinManager + RateLimitManager)
 * 3. Biometric Verification (AndroidX BiometricPrompt BIOMETRIC_STRONG; secured device credential fallback)
 * 4. Atomic Execution & State Scrubbing (ProfileManager + LockStateManager)
 * 5. Success Confirmation & Accessibility guidance
 */
@Composable
fun SecureRevokePermissionsFlow(
    onCancel: () -> Unit,
    onRevocationComplete: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findFragmentActivity() }

    val guard = remember { RevokePermissionsGuard() }
    var currentStage by remember { mutableStateOf(guard.stage) }
    var biometricMessage by remember { mutableStateOf<String?>(null) }
    var isProcessingAction by remember { mutableStateOf(false) }

    when (currentStage) {
        RevokePermissionsStage.EXPLANATION -> {
            RevokeExplanationStage(
                onContinue = {
                    if (!isProcessingAction && guard.confirmExplanation()) {
                        ActivityLogManager.logEvent(
                            context,
                            ActivityLogEntry(
                                profileName = "Security",
                                appName = "Revoke Permissions: Initiated",
                                packageName = context.packageName,
                                timestamp = System.currentTimeMillis(),
                                successful = true
                            )
                        )
                        currentStage = guard.stage
                    }
                },
                onCancel = {
                    guard.cancel()
                    onCancel()
                }
            )
        }

        RevokePermissionsStage.MASTER_PIN -> {
            MasterPinVerificationView(
                title = "Master PIN Required",
                subtitle = "Enter your 6-digit Master PIN to continue revoking app-lock permissions",
                onVerified = {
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

        RevokePermissionsStage.BIOMETRIC_AUTH,
        RevokePermissionsStage.READY_TO_REVOKE -> {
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

            fun executeRevocationIfAuthorized() {
                if (isProcessingAction) return
                isProcessingAction = true
                guard.executeAuthorizedRevocation {
                    try {
                        val profilesBefore = ProfileManager.getProfiles(context)
                        val blockedBefore = LockStateManager.getBlockedApps(context)

                        val saved = ProfileManager.revokeAllProfileAppLocksTransactional(context)
                        if (!saved) {
                            return@executeAuthorizedRevocation RevokeResult.Failure(
                                "Failed to update profile persistence."
                            )
                        }

                        LockStateManager.clearAllBlockedApps(context)
                        LockStateManager.clearAllSessions()

                        ActivityLogManager.logEvent(
                            context,
                            ActivityLogEntry(
                                profileName = "Security",
                                appName = "Revoke Permissions: Completed",
                                packageName = context.packageName,
                                timestamp = System.currentTimeMillis(),
                                successful = true
                            )
                        )

                        RevokeResult.Success(
                            profilesUpdatedCount = profilesBefore.size,
                            globalAppsRemovedCount = blockedBefore.size
                        )
                    } catch (e: Exception) {
                        ActivityLogManager.logEvent(
                            context,
                            ActivityLogEntry(
                                profileName = "Security",
                                appName = "Revoke Permissions: Failed (${e.localizedMessage ?: "error"})",
                                packageName = context.packageName,
                                timestamp = System.currentTimeMillis(),
                                successful = false
                            )
                        )
                        RevokeResult.Failure(e.localizedMessage ?: "Revocation failed during storage update.")
                    }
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
                    subtitle = "Verify your identity to revoke LockNest permissions",
                    negativeButtonText = "Cancel",
                    onSuccess = {
                        ActivityLogManager.logEvent(
                            context,
                            ActivityLogEntry(
                                profileName = "Security",
                                appName = "Revoke Permissions: Auth Success (Biometric)",
                                packageName = context.packageName,
                                timestamp = System.currentTimeMillis(),
                                successful = true
                            )
                        )
                        if (guard.markSecondFactorVerified(SecondFactorMethod.BIOMETRIC_STRONG)) {
                            currentStage = guard.stage
                            executeRevocationIfAuthorized()
                        }
                    },
                    onAuthenticationFailedAttempt = { msg ->
                        biometricMessage = "$msg Permissions were not revoked."
                        ActivityLogManager.logEvent(
                            context,
                            ActivityLogEntry(
                                profileName = "Security",
                                appName = "Revoke Permissions: Auth Failed (Attempt)",
                                packageName = context.packageName,
                                timestamp = System.currentTimeMillis(),
                                successful = false
                            )
                        )
                    },
                    onCancelled = { msg ->
                        biometricMessage = "$msg Permissions were not revoked."
                    },
                    onUnavailable = { _, detail ->
                        availability = BiometricAuthManager.inspectAvailability(context)
                        biometricMessage = detail
                    },
                    onError = { _, err ->
                        biometricMessage = "$err Permissions were not revoked."
                        ActivityLogManager.logEvent(
                            context,
                            ActivityLogEntry(
                                profileName = "Security",
                                appName = "Revoke Permissions: Auth Failed ($err)",
                                packageName = context.packageName,
                                timestamp = System.currentTimeMillis(),
                                successful = false
                            )
                        )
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
                    subtitle = "Biometric hardware unavailable. Verify your device lock screen credential to revoke permissions.",
                    allowBiometricStrong = false,
                    onSuccess = {
                        ActivityLogManager.logEvent(
                            context,
                            ActivityLogEntry(
                                profileName = "Security",
                                appName = "Revoke Permissions: Auth Success (Device Credential)",
                                packageName = context.packageName,
                                timestamp = System.currentTimeMillis(),
                                successful = true
                            )
                        )
                        if (guard.markSecondFactorVerified(SecondFactorMethod.DEVICE_CREDENTIAL_RECOVERY)) {
                            currentStage = guard.stage
                            executeRevocationIfAuthorized()
                        }
                    },
                    onAuthenticationFailedAttempt = { msg ->
                        biometricMessage = msg
                    },
                    onCancelled = { msg ->
                        biometricMessage = "$msg Permissions were not revoked."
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

            RevokeBiometricStage(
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

        RevokePermissionsStage.COMPLETED -> {
            BackHandler(onBack = onRevocationComplete)
            RevokeSuccessStage(onDone = onRevocationComplete)
        }

        RevokePermissionsStage.FAILED -> {
            val dismissFailure = {
                guard.cancel()
                onCancel()
            }
            BackHandler(onBack = dismissFailure)
            RevokeFailedStage(
                reason = guard.failureReason ?: "Permissions revocation could not be completed.",
                onClose = dismissFailure
            )
        }
    }
}

@Composable
private fun RevokeExplanationStage(
    onContinue: () -> Unit,
    onCancel: () -> Unit
) {
    BackHandler(onBack = onCancel)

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
                IconButton(onClick = onCancel) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Cancel",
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
                            .background(LockeePrimaryBlue.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.SecurityUpdateWarning,
                            contentDescription = null,
                            tint = LockeePrimaryBlue,
                            modifier = Modifier.size(38.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    Text(
                        text = "Revoke Permissions",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = "Revoking app-lock permissions will perform the following actions:",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = LockeeDarkSurfaceVariant),
                        border = BorderStroke(1.dp, LockeeDarkBorder)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            BulletItem("Protected applications will be removed from LockNest's internal assignments.")
                            BulletItem("Profile-specific protected-app assignments will be cleared.")
                            BulletItem("The global blocklist will be cleared.")
                            BulletItem("AccessibilityService may need to be re-enabled to resume app locking.")
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = "Master PIN and biometric authentication are required before permissions can be revoked.",
                        fontSize = 13.sp,
                        color = LockeeTextSecondaryDark,
                        textAlign = TextAlign.Center,
                        lineHeight = 18.sp
                    )

                    Spacer(modifier = Modifier.height(26.dp))

                    Button(
                        onClick = onContinue,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = LockeePrimaryBlue,
                            contentColor = Color.White
                        )
                    ) {
                        Text("CONTINUE", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    CustomOutlinedButton(
                        text = "CANCEL",
                        onClick = onCancel,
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
private fun BulletItem(text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Text("• ", color = LockeePrimaryBlue, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Text(
            text = text,
            color = Color.White.copy(alpha = 0.9f),
            fontSize = 13.sp,
            lineHeight = 18.sp
        )
    }
}

@Composable
private fun RevokeBiometricStage(
    availability: BiometricStateSummary,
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
                        text = "Verify your identity to revoke LockNest permissions.",
                        fontSize = 14.sp,
                        color = LockeeTextSecondaryDark,
                        textAlign = TextAlign.Center,
                        lineHeight = 20.sp
                    )

                    Spacer(modifier = Modifier.height(16.dp))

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
                        text = "Cancel Revocation",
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
private fun RevokeSuccessStage(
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
                            contentDescription = "Success",
                            tint = LockeeGreen,
                            modifier = Modifier.size(44.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    Text(
                        text = "Permissions Revoked Successfully",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = "All protected application assignments and global blocklists have been cleared.",
                        fontSize = 14.sp,
                        color = LockeeTextSecondaryDark,
                        textAlign = TextAlign.Center,
                        lineHeight = 20.sp
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "You may need to re-enable LockNest's AccessibilityService before protecting applications again.",
                        fontSize = 13.sp,
                        color = LockeeTextSecondaryDark.copy(alpha = 0.8f),
                        textAlign = TextAlign.Center,
                        lineHeight = 18.sp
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
private fun RevokeFailedStage(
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
                        text = "Revocation Not Completed",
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
