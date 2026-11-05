package com.lockee.myapplication.ui.screens.settings

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import com.lockee.myapplication.ui.theme.LockeeTheme
import com.lockee.myapplication.ui.theme.ThemeManager

class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var isDark by remember { mutableStateOf(ThemeManager.isDarkMode(this)) }

            LockeeTheme(darkTheme = isDark) {
                SettingsScreen(
                    isDarkTheme = isDark,
                    onThemeChange = { newMode -> isDark = newMode }
                )
            }
        }
    }
}