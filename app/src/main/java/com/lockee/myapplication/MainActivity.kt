package com.lockee.myapplication

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.lockee.myapplication.security.admin.AntiTamperMonitor
import com.lockee.myapplication.security.recovery.AccountSecurityManager
import com.lockee.myapplication.ui.screens.auth.SecuritySetupScreen
import com.lockee.myapplication.ui.screens.profile.ProfileScreen
import com.lockee.myapplication.ui.theme.LockeeTheme
import com.lockee.myapplication.ui.theme.ThemeManager

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        setContent {
            var isDark by remember { mutableStateOf(ThemeManager.isDarkMode(this)) }
            val lifecycleOwner = LocalLifecycleOwner.current

            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        isDark = ThemeManager.isDarkMode(this@MainActivity)
                        AntiTamperMonitor.checkAndLogStateChanges(this@MainActivity)
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            LockeeTheme(darkTheme = isDark) {
                var isSecuritySetupCompleted by remember {
                    mutableStateOf(AccountSecurityManager.isSecuritySetupComplete(this))
                }

                if (!isSecuritySetupCompleted) {
                    SecuritySetupScreen(
                        onSetupComplete = {
                            LockStateManager.setLockeeUnlocked(true)
                            isSecuritySetupCompleted = true
                        }
                    )
                } else {
                    ProfileScreen()
                }
            }
        }
    }
}
