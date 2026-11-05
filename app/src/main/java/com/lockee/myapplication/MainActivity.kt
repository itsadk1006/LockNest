package com.lockee.myapplication

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.lockee.myapplication.ui.screens.profile.ProfileScreen
import com.lockee.myapplication.ui.theme.LockeeTheme
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.lockee.myapplication.ui.theme.ThemeManager

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        val isDark = ThemeManager.isDarkMode(this)
        super.onCreate(savedInstanceState)
        setContent {
            LockeeTheme(darkTheme = isDark){
                ProfileScreen()
            }
        }
    }
}