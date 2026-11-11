package com.lockee.myapplication.ui.screens.settings

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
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
}
