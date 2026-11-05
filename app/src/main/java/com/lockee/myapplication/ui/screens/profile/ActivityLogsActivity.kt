package com.lockee.myapplication.ui.screens.activitylogs

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.lockee.myapplication.ui.theme.LockeeTheme
import com.lockee.myapplication.ui.theme.ThemeManager

class ActivityLogsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val isDark = ThemeManager.isDarkMode(this)

        setContent {
            LockeeTheme(darkTheme = isDark) {
                ActivityLogsScreen(this)
            }
        }
    }
}