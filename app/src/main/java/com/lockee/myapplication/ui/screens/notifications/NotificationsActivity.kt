package com.lockee.myapplication.ui.screens.notifications

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.lockee.myapplication.ui.theme.LockeeTheme
import com.lockee.myapplication.ui.theme.ThemeManager

class NotificationsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val isDark = ThemeManager.isDarkMode(this)

        setContent {
            LockeeTheme(darkTheme = isDark) {
                NotificationsScreen(
                    onNavigateBack = { finish() }
                )
            }
        }
    }
}

