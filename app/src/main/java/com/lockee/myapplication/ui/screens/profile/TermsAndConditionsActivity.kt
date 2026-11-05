package com.lockee.myapplication.ui.screens.terms

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.lockee.myapplication.ui.theme.LockeeTheme
import com.lockee.myapplication.ui.theme.ThemeManager

class TermsAndConditionsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            LockeeTheme(darkTheme = ThemeManager.isDarkMode(this)) {
                TermsAndConditionsScreen()
            }
        }
    }
}
