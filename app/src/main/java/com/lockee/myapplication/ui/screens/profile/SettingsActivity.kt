package com.lockee.myapplication.ui.screens.settings

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.lockee.myapplication.LockStateManager
import com.lockee.myapplication.ProtectionState
import com.lockee.myapplication.security.admin.DeviceAdminManager
import com.lockee.myapplication.ui.theme.LockeeTheme
import com.lockee.myapplication.ui.theme.ThemeManager

class SettingsActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var isDark by remember { mutableStateOf(ThemeManager.isDarkMode(this)) }
            val lifecycleOwner = LocalLifecycleOwner.current

            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        isDark = ThemeManager.isDarkMode(this@SettingsActivity)
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            LockeeTheme(darkTheme = isDark) {
                SettingsScreen(
                    isDarkTheme = isDark,
                    onThemeChange = { newMode -> isDark = newMode }
                )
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
                Log.w("LockNestDeviceAdmin", "SettingsActivity: Could not set mStartedActivityFromFragment flag", e)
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
                Log.w("LockNestDeviceAdmin", "SettingsActivity: Could not set mStartedActivityFromFragment flag", e)
            }
        }
        super.startActivityForResult(intent, requestCode)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == DeviceAdminManager.REQUEST_CODE_ENABLE_ADMIN) {
            val isActive = DeviceAdminManager.isDeviceAdminActive(this)
            Log.d("LockNestDeviceAdmin", "SettingsActivity onActivityResult: resultCode=$resultCode, isActive=$isActive")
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
