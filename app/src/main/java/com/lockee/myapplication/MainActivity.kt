package com.lockee.myapplication

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Toast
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
import com.lockee.myapplication.security.admin.DeviceAdminManager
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

    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        if ((requestCode and -65536) != 0) {
            try {
                val field = FragmentActivity::class.java.getDeclaredField("mStartedActivityFromFragment")
                field.isAccessible = true
                field.setBoolean(this, true)
            } catch (e: Exception) {
                Log.w("LockNestDeviceAdmin", "Could not set mStartedActivityFromFragment flag", e)
            }
        }
        super.startActivityForResult(intent, requestCode, options)
    }

    @Deprecated("Deprecated in Java")
    override fun startActivityForResult(intent: Intent, requestCode: Int) {
        if ((requestCode and -65536) != 0) {
            try {
                val field = FragmentActivity::class.java.getDeclaredField("mStartedActivityFromFragment")
                field.isAccessible = true
                field.setBoolean(this, true)
            } catch (e: Exception) {
                Log.w("LockNestDeviceAdmin", "Could not set mStartedActivityFromFragment flag", e)
            }
        }
        super.startActivityForResult(intent, requestCode)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == DeviceAdminManager.REQUEST_CODE_ENABLE_ADMIN) {
            val isActive = DeviceAdminManager.isDeviceAdminActive(this)
            Log.d("LockNestDeviceAdmin", "Step 9: MainActivity.onActivityResult: resultCode=$resultCode, isActive=$isActive")
            LockStateManager.isAwaitingExternalAuth = false
            ProtectionState.isDeviceAdminActivationInProgress = false
            if (isActive) {
                Toast.makeText(this, "Anti-Tamper Protection Active", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Device Administrator activation cancelled.", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
