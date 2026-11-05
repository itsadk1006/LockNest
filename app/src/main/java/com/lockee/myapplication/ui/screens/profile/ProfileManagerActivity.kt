package com.lockee.myapplication.ui.screens.profile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.lockee.myapplication.ui.theme.LockeeTheme
import com.lockee.myapplication.ui.theme.ThemeManager

class ProfileManagerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val profileName = intent.getStringExtra("profile_name")

        setContent {
            val isDark = ThemeManager.isDarkMode(this)

            LockeeTheme(darkTheme = isDark) {
                ProfileManagerScreen(profileName ?: "Unnamed Profile")
            }
        }
    }
}