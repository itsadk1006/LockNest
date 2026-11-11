package com.lockee.myapplication.ui.screens.settings

import android.widget.Toast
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
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.lockee.myapplication.security.ActivityLogManager
import com.lockee.myapplication.security.BiometricAuthManager
import com.lockee.myapplication.security.BiometricHardwareStatus
import com.lockee.myapplication.security.PinManager
import com.lockee.myapplication.security.RateLimitManager
import com.lockee.myapplication.security.findFragmentActivity
import com.lockee.myapplication.security.model.ActivityLogEntry
import com.lockee.myapplication.ui.components.CircularPatternBackground
import com.lockee.myapplication.ui.components.CustomButton
import com.lockee.myapplication.ui.components.MasterPinVerificationView
import com.lockee.myapplication.ui.theme.LockeeDarkBorder
import com.lockee.myapplication.ui.theme.LockeeGreen
import com.lockee.myapplication.ui.theme.LockeePrimaryBlue
import com.lockee.myapplication.ui.theme.LockeeRed
import com.lockee.myapplication.ui.theme.LockeeTextSecondaryDark
import com.lockee.myapplication.ui.theme.LockeeWarningYellow
import com.lockee.myapplication.ui.theme.ThemeManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class UpdateBiometricsStage {
    PIN_GATE,
    MANAGEMENT
}

/**
 * Phase 4: Master-PIN-gated Biometric Management flow.
 * Always requires real Master PIN verification first, inspects Android OS biometric availability,
 * uses AndroidX BiometricPrompt for real biometric authentication, and never fakes registration.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateBiometricsFlow(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var stage by remember { mutableStateOf(UpdateBiometricsStage.PIN_GATE) }

    if (stage == UpdateBiometricsStage.PIN_GATE) {
        MasterPinVerificationView(
            title = "Verify Master PIN",
            subtitle = "Enter your 6-digit Master PIN before updating biometric preferences.",
            verifyAndAdvance = { candidatePin ->
                !RateLimitManager.isLockedOut(context) &&
                    PinManager.verifyPin(context, candidatePin)
            },
            onVerified = {
                stage = UpdateBiometricsStage.MANAGEMENT
            },
            onCancel = onDismiss
        )
        return
    }

    val isDark = ThemeManager.isDarkMode(context)
    val lifecycleOwner = LocalLifecycleOwner.current
    var availability by remember { mutableStateOf(BiometricAuthManager.inspectAvailability(context)) }
    var lastUpdatedMs by remember { mutableStateOf(BiometricAuthManager.getLastUpdatedTimestamp(context)) }
    var isPromptBusy by remember { mutableStateOf(false) }
    var successMessage by remember { mutableStateOf<String?>(null) }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }

    fun refreshBiometricStatus() {
        availability = BiometricAuthManager.inspectAvailability(context)
        lastUpdatedMs = BiometricAuthManager.getLastUpdatedTimestamp(context)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshBiometricStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    BackHandler(onBack = onDismiss)

    val textPrimary = MaterialTheme.colorScheme.onBackground
    val textSecondary = if (isDark) LockeeTextSecondaryDark else MaterialTheme.colorScheme.onSurfaceVariant
    val cardColor = MaterialTheme.colorScheme.surface
    val borderColor = if (isDark) LockeeDarkBorder else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)

    val statusColor = when {
        availability.isStrongReady && availability.isLockNestBiometricEnabled -> LockeeGreen
        availability.isStrongReady -> LockeePrimaryBlue
        availability.strongStatus == BiometricHardwareStatus.NONE_ENROLLED -> LockeeWarningYellow
        else -> LockeeRed
    }

    CircularPatternBackground(isDarkTheme = isDark) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                CenterAlignedTopAppBar(
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back to Settings",
                                tint = textPrimary
                            )
                        }
                    },
                    title = {
                        Text(
                            text = "Biometric Security",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = textPrimary
                        )
                    },
                    actions = {
                        IconButton(onClick = { refreshBiometricStatus() }) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Refresh biometric status",
                                tint = textPrimary
                            )
                        }
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = Color.Transparent)
                )
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Header Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = cardColor),
                    border = BorderStroke(1.dp, borderColor)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .background(statusColor.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Fingerprint,
                                    contentDescription = "Biometric Sensor",
                                    tint = statusColor,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = availability.statusHeadline,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = when {
                                        !availability.isStrongReady -> "Action required in Android OS"
                                        availability.isLockNestBiometricEnabled -> "LockNest Biometric Unlock: Enabled"
                                        else -> "LockNest Biometric Unlock: Disabled"
                                    },
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = statusColor
                                )
                            }
                        }

                        Text(
                            text = availability.statusDetail,
                            fontSize = 13.sp,
                            color = textSecondary,
                            lineHeight = 19.sp
                        )
                    }
                }

                // Hardware & Preference Details Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = cardColor),
                    border = BorderStroke(1.dp, borderColor)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Device Hardware & Preference",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        StatusDetailRow(
                            label = "Strong Biometric Hardware",
                            value = when {
                                availability.hasFingerprintFeature && availability.hasFaceFeature ->
                                    "Fingerprint & Face detected"
                                availability.hasFingerprintFeature ->
                                    "Fingerprint sensor only (no face sensor)"
                                availability.hasFaceFeature ->
                                    "Face sensor detected"
                                else -> "Not detected"
                            },
                            textSecondary = textSecondary
                        )
                        StatusDetailRow(
                            label = "OS Enrollment Status",
                            value = when (availability.strongStatus) {
                                BiometricHardwareStatus.AVAILABLE_ENROLLED -> "Enrolled"
                                BiometricHardwareStatus.NONE_ENROLLED -> "Not Enrolled"
                                BiometricHardwareStatus.NO_HARDWARE -> "No Hardware"
                                BiometricHardwareStatus.HW_UNAVAILABLE -> "Temporarily Unavailable"
                                BiometricHardwareStatus.SECURITY_UPDATE_REQUIRED -> "Security Update Required"
                                BiometricHardwareStatus.UNAVAILABLE_OTHER -> "Unsupported"
                            },
                            textSecondary = textSecondary
                        )
                        StatusDetailRow(
                            label = "LockNest Setting",
                            value = if (availability.isLockNestBiometricEnabled) "Enabled" else "Disabled",
                            textSecondary = textSecondary
                        )
                        if (lastUpdatedMs > 0L) {
                            val formattedTime = remember(lastUpdatedMs) {
                                SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.getDefault())
                                    .format(Date(lastUpdatedMs))
                            }
                            StatusDetailRow(
                                label = "Last Updated",
                                value = formattedTime,
                                textSecondary = textSecondary
                            )
                        }
                    }
                }

                // OS Delegation Explanation
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = LockeePrimaryBlue.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, LockeePrimaryBlue.copy(alpha = 0.35f)),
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
                            tint = LockeePrimaryBlue,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Fingerprints and device biometrics are enrolled and stored strictly by Android OS. To register a new fingerprint, open Android Security Settings and return here to refresh.",
                            fontSize = 12.sp,
                            color = textSecondary,
                            lineHeight = 18.sp
                        )
                    }
                }

                if (successMessage != null) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = LockeeGreen.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, LockeeGreen.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = LockeeGreen
                            )
                            Text(
                                text = successMessage ?: "",
                                color = textPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                if (feedbackMessage != null) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = LockeeRed.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, LockeeRed.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = LockeeRed
                            )
                            Text(
                                text = feedbackMessage ?: "",
                                color = textPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                if (availability.isStrongReady) {
                    CustomButton(
                        text = if (availability.isLockNestBiometricEnabled) {
                            "Re-verify & Refresh Biometrics"
                        } else {
                            "Verify & Enable Biometrics"
                        },
                        enabled = !isPromptBusy,
                        isLoading = isPromptBusy,
                        onClick = {
                            val hostActivity = context.findFragmentActivity()
                            if (hostActivity == null) {
                                feedbackMessage = "Unable to access biometric host activity."
                                return@CustomButton
                            }
                            isPromptBusy = true
                            successMessage = null
                            feedbackMessage = null
                            BiometricAuthManager.authenticateStrongBiometric(
                                activity = hostActivity,
                                title = "Update Biometric Unlock",
                                subtitle = availability.promptSubtitle,
                                negativeButtonText = "Cancel",
                                onSuccess = {
                                    isPromptBusy = false
                                    val saved = BiometricAuthManager.setBiometricEnabled(context, true)
                                    if (saved) {
                                        ActivityLogManager.logEvent(
                                            context,
                                            ActivityLogEntry(
                                                timestamp = System.currentTimeMillis(),
                                                packageName = "com.lockee.security",
                                                appName = "Biometrics Updated",
                                                successful = true,
                                                profileName = null
                                            )
                                        )
                                        refreshBiometricStatus()
                                        successMessage = "Biometric authentication verified and enabled for LockNest."
                                    } else {
                                        feedbackMessage = "Biometric verification succeeded, but saving preference failed."
                                    }
                                },
                                onAuthenticationFailedAttempt = { msg ->
                                    feedbackMessage = msg
                                },
                                onCancelled = { msg ->
                                    isPromptBusy = false
                                    feedbackMessage = "$msg No changes were saved."
                                },
                                onUnavailable = { _, msg ->
                                    isPromptBusy = false
                                    refreshBiometricStatus()
                                    feedbackMessage = msg
                                },
                                onError = { _, msg ->
                                    isPromptBusy = false
                                    feedbackMessage = msg
                                }
                            )
                        }
                    )

                    if (availability.isLockNestBiometricEnabled) {
                        OutlinedButton(
                            onClick = {
                                successMessage = null
                                feedbackMessage = null
                                val saved = BiometricAuthManager.setBiometricEnabled(context, false)
                                if (saved) {
                                    ActivityLogManager.logEvent(
                                        context,
                                        ActivityLogEntry(
                                            timestamp = System.currentTimeMillis(),
                                            packageName = "com.lockee.security",
                                            appName = "Biometrics Disabled",
                                            successful = true,
                                            profileName = null
                                        )
                                    )
                                    refreshBiometricStatus()
                                    successMessage = "Biometric unlock disabled. Your Master PIN remains active."
                                } else {
                                    feedbackMessage = "Unable to update biometric preference."
                                }
                            },
                            shape = RoundedCornerShape(28.dp),
                            border = BorderStroke(1.dp, LockeeRed.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.VerifiedUser,
                                contentDescription = null,
                                tint = LockeeRed,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Disable Biometric Unlock",
                                color = LockeeRed,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp
                            )
                        }
                    }
                }

                OutlinedButton(
                    onClick = {
                        feedbackMessage = null
                        try {
                            BiometricAuthManager.openBiometricEnrollmentSettings(context)
                        } catch (_: Exception) {
                            Toast.makeText(
                                context,
                                "Unable to open Android Security Settings on this device.",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    shape = RoundedCornerShape(28.dp),
                    border = BorderStroke(1.dp, borderColor),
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
                        text = if (availability.needsOsEnrollment) {
                            "Enroll Biometrics in Android Settings"
                        } else {
                            "Open Android Security Settings"
                        },
                        color = textPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun StatusDetailRow(
    label: String,
    value: String,
    textSecondary: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            color = textSecondary,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
