package com.lockee.myapplication.ui.screens.resetpin

import android.app.Activity
import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lockee.myapplication.R
import com.lockee.myapplication.security.PinManager
import com.lockee.myapplication.ui.screens.settings.SettingsActivity

@Composable
fun ResetPinScreen(activity: Activity) {
    var step by remember { mutableStateOf(1) }
    var enteredPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var showError by remember { mutableStateOf(false) }
    var showDialog by remember { mutableStateOf(false) }

    val gradientBrush = Brush.radialGradient(
        colors = listOf(Color(0xFF3700FF), Color(0xFF001D43)),
        radius = 1000f
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(gradientBrush),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.lockee_logo),
                contentDescription = "App Logo",
                modifier = Modifier.size(96.dp)
            )

            Text(
                text = when (step) {
                    1 -> "Enter Current Passcode"
                    2 -> "Enter New Passcode"
                    else -> "Re-enter Passcode"
                },
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(6) { index ->
                    val filled = index < enteredPin.length
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(if (filled) Color.White else Color.White.copy(alpha = 0.3f))
                    )
                }
            }

            if (showError) {
                Text(
                    text = when (step) {
                        1 -> "Incorrect current PIN"
                        3 -> "PINs do not match"
                        else -> ""
                    },
                    color = Color.Red,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val digits = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9"),
                    listOf("", "0", "←")
                )

                digits.forEach { row ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(32.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        row.forEach { key ->
                            when (key) {
                                "" -> Spacer(modifier = Modifier.size(70.dp))
                                "←" -> {
                                    Box(
                                        modifier = Modifier
                                            .size(70.dp)
                                            .clip(CircleShape)
                                            .background(Color(0x336AA141))
                                            .clickable {
                                                if (enteredPin.isNotEmpty()) {
                                                    enteredPin = enteredPin.dropLast(1)
                                                }
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("⌫", color = Color.White, fontSize = 26.sp)
                                    }
                                }

                                else -> {
                                    Box(
                                        modifier = Modifier
                                            .size(70.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF6AA141))
                                            .clickable {
                                                if (enteredPin.length < 6) {
                                                    enteredPin += key
                                                }

                                                if (enteredPin.length == 6) {
                                                    when (step) {
                                                        1 -> {
                                                            if (PinManager.verifyPin(activity, enteredPin)) {
                                                                step = 2
                                                                enteredPin = ""
                                                                showError = false
                                                            } else {
                                                                showError = true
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
                                                                showDialog = true
                                                            } else {
                                                                showError = true
                                                                enteredPin = ""
                                                            }
                                                        }
                                                    }
                                                }
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = key,
                                            color = Color.White,
                                            fontSize = 26.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showDialog) {
            SuccessDialog(activity) {
                showDialog = false
            }
        }
    }
}

@Composable
fun SuccessDialog(activity: Activity, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = { onDismiss() },
        title = {
            Text(
                "PIN Reset Successful",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF2C490F)
            )
        },
        text = {
            Text(
                "Your PIN has been successfully updated.",
                fontSize = 16.sp,
                color = Color.Black
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    val intent = Intent(activity, SettingsActivity::class.java)
                    activity.startActivity(intent)
                    activity.finish()
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2C490F))
            ) {
                Text("OK", color = Color.White)
            }
        },
        containerColor = Color(0xFFC3E0A6)
    )
}