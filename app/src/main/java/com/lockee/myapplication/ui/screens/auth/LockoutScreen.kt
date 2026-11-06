package com.lockee.myapplication.ui.screens.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.LockClock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.*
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
import com.lockee.myapplication.security.RateLimitManager
import com.lockee.myapplication.ui.components.AuthGradientContainer
import com.lockee.myapplication.ui.components.CustomButton
import com.lockee.myapplication.ui.theme.LockeePrimaryBlue
import com.lockee.myapplication.ui.theme.LockeeRed
import kotlinx.coroutines.delay

/**
 * Screen displayed when the user exceeds the maximum allowed PIN attempts (5 failed attempts).
 * Strictly enforces rate-limiting:
 * - Prevents any PIN entry while locked out.
 * - Computes the live countdown based on the actual persistent timestamp from RateLimitManager.
 * - Automatically re-enables PIN entry when the lockout expires.
 */
@Composable
fun LockoutScreen(
    onLockoutExpired: () -> Unit,
    onEmergencyBiometric: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var remainingMs by remember { mutableStateOf(RateLimitManager.getRemainingLockoutTime(context)) }

    // Real-time countdown tracking actual wall-clock duration from RateLimitManager
    LaunchedEffect(remainingMs) {
        if (remainingMs > 0) {
            delay(1000L)
            val updated = RateLimitManager.getRemainingLockoutTime(context)
            remainingMs = updated
            if (updated <= 0) {
                onLockoutExpired()
            }
        } else {
            onLockoutExpired()
        }
    }

    val secondsRemaining = (remainingMs + 999) / 1000
    val maxAttempts = RateLimitManager.getMaxAttempts()

    AuthGradientContainer(modifier = modifier) {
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
                // Circular Alert Icon with glowing red background
                Box(
                    modifier = Modifier
                        .size(100.dp)
                        .clip(CircleShape)
                        .background(LockeeRed.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(CircleShape)
                            .background(LockeeRed.copy(alpha = 0.35f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.LockClock,
                            contentDescription = "Lockout Active",
                            tint = Color.White,
                            modifier = Modifier.size(42.dp)
                        )
                    }
                }

                // Title & Failed-Attempt Information
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Security Lockout Active",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = "$maxAttempts consecutive incorrect PIN attempts were detected. App entry is temporarily disabled.",
                        fontSize = 14.sp,
                        color = Color.White.copy(alpha = 0.85f),
                        textAlign = TextAlign.Center,
                        lineHeight = 20.sp
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Prominent Countdown Card
                Surface(
                    modifier = Modifier.fillMaxWidth(0.85f),
                    shape = RoundedCornerShape(20.dp),
                    color = Color.White.copy(alpha = 0.12f),
                    tonalElevation = 4.dp
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(vertical = 24.dp, horizontal = 20.dp)
                    ) {
                        Text(
                            text = "TIME REMAINING",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White.copy(alpha = 0.7f),
                            letterSpacing = 1.5.sp
                        )

                        Text(
                            text = "${secondsRemaining}s",
                            fontSize = 44.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = LockeeRed
                        )

                        Text(
                            text = "PIN entry will automatically re-enable when the timer expires.",
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.75f),
                            textAlign = TextAlign.Center
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Optional Emergency Biometric shortcut
                if (onEmergencyBiometric != null) {
                    CustomButton(
                        text = "Verify with Biometrics",
                        onClick = onEmergencyBiometric,
                        containerColor = LockeePrimaryBlue,
                        contentColor = Color.White,
                        shape = RoundedCornerShape(16.dp)
                    )
                }
            }
        }
    }
}

