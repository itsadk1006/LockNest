package com.lockee.myapplication.ui.screens.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lockee.myapplication.security.PinManager
import com.lockee.myapplication.ui.components.AuthGradientContainer
import com.lockee.myapplication.ui.components.PinDots
import com.lockee.myapplication.ui.components.PinKeypad
import com.lockee.myapplication.ui.theme.LockeeRed

enum class PinSetupStep {
    ENTER_NEW_PIN,
    CONFIRM_NEW_PIN
}

/**
 * Screen for setting up a new master 6-digit PIN.
 * Adheres strictly to security standards:
 * - 6-digit requirement.
 * - Confirmation step with matching validation.
 * - Cryptographic storage via PinManager (salted SHA-256).
 * - Never stores or logs plaintext PIN.
 */
@Composable
fun PinSetupScreen(
    onPinSetupComplete: () -> Unit,
    onCancel: (() -> Unit)? = null
) {
    val context = LocalContext.current
    var currentStep by remember { mutableStateOf(PinSetupStep.ENTER_NEW_PIN) }
    var enteredPin by remember { mutableStateOf("") }
    var firstPin by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isErrorState by remember { mutableStateOf(false) }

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
                // Top Lock / Shield Icon
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (currentStep == PinSetupStep.ENTER_NEW_PIN) Icons.Default.Lock else Icons.Default.Shield,
                        contentDescription = "Security Icon",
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
                        text = when (currentStep) {
                            PinSetupStep.ENTER_NEW_PIN -> "Create Master PIN"
                            PinSetupStep.CONFIRM_NEW_PIN -> "Confirm Master PIN"
                        },
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = when (currentStep) {
                            PinSetupStep.ENTER_NEW_PIN -> "Enter a 6-digit PIN to protect your apps"
                            PinSetupStep.CONFIRM_NEW_PIN -> "Re-enter your 6-digit PIN to confirm"
                        },
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 14.sp
                    )
                }

                // PIN dots indicator
                PinDots(
                    pinLength = enteredPin.length,
                    maxDigits = 6,
                    isError = isErrorState,
                    filledColor = Color.White,
                    unfilledColor = Color.White.copy(alpha = 0.35f)
                )

                // Error message
                if (errorMessage != null) {
                    Text(
                        text = errorMessage ?: "",
                        color = LockeeRed,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                } else {
                    Spacer(modifier = Modifier.height(18.dp))
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Numeric keypad
                PinKeypad(
                    onDigitClick = { digit ->
                        if (enteredPin.length < 6) {
                            enteredPin += digit
                            isErrorState = false
                            errorMessage = null

                            if (enteredPin.length == 6) {
                                when (currentStep) {
                                    PinSetupStep.ENTER_NEW_PIN -> {
                                        firstPin = enteredPin
                                        enteredPin = ""
                                        currentStep = PinSetupStep.CONFIRM_NEW_PIN
                                    }
                                    PinSetupStep.CONFIRM_NEW_PIN -> {
                                        if (enteredPin == firstPin) {
                                            // Persist salted hash securely
                                            PinManager.savePin(context, enteredPin)
                                            // Reset transient state
                                            enteredPin = ""
                                            firstPin = ""
                                            onPinSetupComplete()
                                        } else {
                                            isErrorState = true
                                            errorMessage = "PINs do not match. Please try again."
                                            enteredPin = ""
                                            // Restart confirmation
                                            currentStep = PinSetupStep.ENTER_NEW_PIN
                                            firstPin = ""
                                        }
                                    }
                                }
                            }
                        }
                    },
                    onDeleteClick = {
                        if (enteredPin.isNotEmpty()) {
                            enteredPin = enteredPin.dropLast(1)
                            isErrorState = false
                            errorMessage = null
                        }
                    },
                    extraActionIcon = null,
                    onExtraActionClick = null,
                    isEnabled = true,
                    keyColor = Color(0x33FFFFFF),
                    textColor = Color.White
                )

                Spacer(modifier = Modifier.height(4.dp))

                if (onCancel != null) {
                    TextButton(onClick = onCancel) {
                        Text(
                            text = "Cancel",
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

