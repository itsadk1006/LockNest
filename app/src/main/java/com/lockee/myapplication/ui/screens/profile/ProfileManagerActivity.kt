package com.lockee.myapplication.ui.screens.profile

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.lockee.myapplication.ui.theme.LockeeTheme
import com.lockee.myapplication.ui.theme.ThemeManager

class ProfileManagerActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val profileName = intent.getStringExtra("profile_name")
            ?: intent.getStringExtra("PROFILE_ID")
            ?: intent.getStringExtra("profileId")

        setContent {
            var isDark by remember { mutableStateOf(ThemeManager.isDarkMode(this)) }
            val lifecycleOwner = LocalLifecycleOwner.current

            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        isDark = ThemeManager.isDarkMode(this@ProfileManagerActivity)
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            LockeeTheme(darkTheme = isDark) {
                ProfileManagerScreen(profileName ?: "Unnamed Profile")
            }
        }
    }
}
