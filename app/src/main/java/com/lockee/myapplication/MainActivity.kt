package com.lockee.myapplication

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.lockee.myapplication.security.PinManager
import com.lockee.myapplication.ui.screens.auth.PinSetupScreen
import com.lockee.myapplication.ui.screens.profile.ProfileScreen
import com.lockee.myapplication.ui.theme.LockeeTheme
import com.lockee.myapplication.ui.theme.ThemeManager

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        val isDark = ThemeManager.isDarkMode(this)
        super.onCreate(savedInstanceState)
        setContent {
            LockeeTheme(darkTheme = isDark) {
                var isPinConfigured by remember { mutableStateOf(PinManager.isPinSet(this)) }

                if (!isPinConfigured) {
                    PinSetupScreen(
                        onPinSetupComplete = {
                            isPinConfigured = true
                        }
                    )
                } else {
                    ProfileScreen()
                }
            }
        }
    }
}
