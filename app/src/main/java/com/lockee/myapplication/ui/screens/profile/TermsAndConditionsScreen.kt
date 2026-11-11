package com.lockee.myapplication.ui.screens.terms

import android.app.Activity
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lockee.myapplication.ui.screens.settings.SettingsActivity

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TermsAndConditionsScreen() {
    val context = LocalContext.current
    val activity = context as? Activity

    val configuration = LocalConfiguration.current
    val screenWidth = configuration.screenWidthDp.dp
    val screenHeight = configuration.screenHeightDp.dp

    val boxWidth = screenWidth * 0.73f
    val boxHeight = screenHeight * 0.76f

    val bgColor = MaterialTheme.colorScheme.background
    val textColor = MaterialTheme.colorScheme.onBackground
    val cardColor = MaterialTheme.colorScheme.surface
    val cardTextColor = MaterialTheme.colorScheme.onSurface

    val gradientBrush = Brush.radialGradient(
        colors = listOf(bgColor, bgColor),
        radius = 1200f
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(gradientBrush)
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                CenterAlignedTopAppBar(
                    navigationIcon = {
                        IconButton(onClick = {
                            context.startActivity(Intent(context, SettingsActivity::class.java))
                            activity?.finish()
                        }) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = textColor,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    },
                    title = {
                        Text(
                            text = "Terms & Conditions",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            color = textColor
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
                )
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {

                Box(
                    modifier = Modifier
                        .width(boxWidth)
                        .height(boxHeight)
                        .background(
                            color = cardColor,
                            shape = RoundedCornerShape(16.dp)
                        )
                        .padding(horizontal = 20.dp, vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()), // FIX 1: Make Column scrollable
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "Welcome to LockNest. These terms and conditions outline the rules and regulations for the use of our application."
                                    + "\n\n" +
                                    "By accessing this app, we assume you accept these terms and conditions. Do not continue to use LockNest if you do not agree to all of the terms and conditions stated on this page."
                                    + "\n\n" +
                                    "1. License to Use"
                                    + "\n" +
                                    "Unless otherwise stated, LockNest and/or its licensors own the intellectual property rights for all material on LockNest. You may access this from LockNest for your own personal use subjected to restrictions set in these terms and conditions."
                                    + "\n\n" +
                                    "2. User Responsibility"
                                    + "\n" +
                                    "You are responsible for safeguarding the PIN that you use to access the Service and for any activities or actions under your PIN. We encourage you to use a strong PIN (a combination of numbers not easily guessed) with your account."
                                    + "\n\n" +
                                    "3. Limitation of Liability"
                                    + "\n" +
                                    "In no event shall LockNest, nor any of its officers, directors and employees, be held liable for anything arising out of or in any way connected with your use of this app. The app is provided \"as is,\" without any warranties, and you use it at your own risk."
                                    + "\n\n" +
                                    "4. Governing Law"
                                    + "\n" +
                                    "These Terms will be governed by and interpreted in accordance with the laws of the jurisdiction in which the developer resides, without regard to its conflict of law provisions."
                                    + "\n\n" +
                                    "We reserve the right to amend these terms and conditions at any time. By continuing to access or use our Service after those revisions become effective, you agree to be bound by the revised terms.",
                            color = cardTextColor,
                            fontSize = 16.sp,
                            textAlign = TextAlign.Center,
                            lineHeight = 22.sp,
                        )

                        Spacer(modifier = Modifier.height(24.dp)) // Added space for padding

                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "© 2025 damera corp.",
                                color = textColor,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                            Text(
                                text = "All Rights Reserved",
                                color = textColor,
                                fontSize = 14.sp
                            )
                        }
                    }
                }
            }
        }
    }
}