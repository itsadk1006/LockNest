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
        val fromLockScreen = intent.getBooleanExtra("FROM_LOCK_SCREEN", isRecoveryFlow)
        val lockedAppPackage = intent.getStringExtra("LOCKED_APP_PACKAGE")

        setContent {
            LockeeTheme(darkTheme = isDark) {
                ResetPinScreen(
                    activity = this,
                    isRecoveryFlow = isRecoveryFlow,
                    fromLockScreen = fromLockScreen,
                    lockedAppPackage = lockedAppPackage
                )
            }
        }
    }
}
