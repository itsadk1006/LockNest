package com.lockee.myapplication.security.model

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

data class Profile(
    val name: String,
    var lockedApps: List<LockedApp>,
    val color: Int = Color.Black.toArgb(),
    var lastUsed: Long = System.currentTimeMillis()
)

data class LockedApp(
    val packageName: String,
    val appName: String
)
