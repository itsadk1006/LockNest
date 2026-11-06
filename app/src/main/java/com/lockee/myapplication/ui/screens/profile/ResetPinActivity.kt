package com.lockee.myapplication.ui.screens.resetpin

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.fragment.app.FragmentActivity
import com.lockee.myapplication.ui.theme.LockeeTheme
import com.lockee.myapplication.ui.theme.ThemeManager

class ResetPinActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val isDark = ThemeManager.isDarkMode(this)
        val isRecoveryFlow = intent.getBooleanExtra("IS_RECOVERY", false)

        setContent {
            LockeeTheme(darkTheme = isDark) {
                ResetPinScreen(
                    activity = this,
                    isRecoveryFlow = isRecoveryFlow
                )
            }
        }
    }
}
