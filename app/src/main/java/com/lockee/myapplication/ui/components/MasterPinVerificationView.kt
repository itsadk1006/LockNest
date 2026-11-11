package com.lockee.myapplication.ui.components

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lockee.myapplication.security.PinManager
import com.lockee.myapplication.security.RateLimitManager
import com.lockee.myapplication.ui.screens.auth.LockoutScreen
import com.lockee.myapplication.ui.theme.LockeeRed
import com.lockee.myapplication.ui.theme.LockeeTextSecondaryDark
import kotlinx.coroutines.delay

/**
 * Reusable 6-digit Master PIN verification screen.
 * Enforces PinManager verification and RateLimitManager brute-force lockout.
 * Never logs or persists the entered PIN.
 */
@Composable
fun MasterPinVerificationView(
    title: String,
    subtitle: String,
    onVerified: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    verifyAndAdvance: ((String) -> Boolean)? = null,
    onFailedAttempt: (() -> Unit)? = null
) {
    val context = LocalContext.current
    var enteredPin by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }
    var lockoutRemainingMs by remember {
        mutableStateOf(RateLimitManager.getRemainingLockoutTime(context))
    }
    var isProcessing by remember { mutableStateOf(false) }

    BackHandler(onBack = onCancel)

    LaunchedEffect(lockoutRemainingMs) {
        if (lockoutRemainingMs > 0L) {
            delay(1000L)
            lockoutRemainingMs = RateLimitManager.getRemainingLockoutTime(context)
        }
    }

    if (lockoutRemainingMs > 0L) {
        Box(modifier = modifier.fillMaxSize()) {
            LockoutScreen(
                onLockoutExpired = {
                    lockoutRemainingMs = 0L
                    enteredPin = ""
                    errorText = null
                },
                onEmergencyBiometric = null
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 40.dp, start = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onCancel) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White
                    )
                }
            }
        }
        return
    }

    AuthGradientContainer(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 24.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onCancel) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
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
                            .background(Color.White.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Master PIN Verification",
                            tint = Color.White,
                            modifier = Modifier.size(36.dp)
                        )
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = title,
                            color = Color.White,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = subtitle,
                            color = LockeeTextSecondaryDark,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                            lineHeight = 20.sp
                        )
                    }

                    PinDots(
                        pinLength = enteredPin.length,
                        maxDigits = 6,
                        isError = errorText != null,
                        filledColor = Color.White,
                        unfilledColor = Color.White.copy(alpha = 0.30f)
                    )

                    if (errorText != null) {
                        Text(
                            text = errorText ?: "",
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
                            if (!isProcessing && enteredPin.length < 6) {
                                enteredPin += digit
                                errorText = null
                                if (enteredPin.length == 6) {
                                    isProcessing = true
                                    val candidatePin = enteredPin
                                    enteredPin = ""
                                    val verified = if (verifyAndAdvance != null) {
                                        verifyAndAdvance(candidatePin)
                                    } else {
                                        !RateLimitManager.isLockedOut(context) &&
                                            PinManager.verifyPin(context, candidatePin)
                                    }
                                    if (verified) {
                                        RateLimitManager.reset(context)
                                        isProcessing = false
                                        onVerified()
                                    } else {
                                        val lockedOutNow = RateLimitManager.incrementFailedAttempt(context)
                                        lockoutRemainingMs = RateLimitManager.getRemainingLockoutTime(context)
                                        val remainingAttempts =
                                            (RateLimitManager.getMaxAttempts() - RateLimitManager.getFailedAttempts(context))
                                                .coerceAtLeast(0)
                                        errorText = if (lockedOutNow) {
                                            "Too many incorrect attempts. Try again shortly."
                                        } else {
                                            "Incorrect Master PIN ($remainingAttempts attempts remaining)."
                                        }
                                        isProcessing = false
                                        onFailedAttempt?.invoke()
                                    }
                                }
                            }
                        },
                        onDeleteClick = {
                            if (!isProcessing && enteredPin.isNotEmpty()) {
                                enteredPin = enteredPin.dropLast(1)
                                errorText = null
                            }
                        },
                        isEnabled = !isProcessing,
                        keyColor = Color(0x28FFFFFF),
                        textColor = Color.White
                    )

                    TextButton(onClick = onCancel) {
                        Text(
                            text = "Cancel",
                            color = LockeeTextSecondaryDark,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}
