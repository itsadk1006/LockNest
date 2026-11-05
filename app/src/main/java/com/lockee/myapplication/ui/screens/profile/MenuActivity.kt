package com.lockee.myapplication.ui.screens.menu

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent

class MenuActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val selected = intent.getIntExtra("selected", 0)

        setContent {
            MenuScreen(selected = selected)
        }
    }
}
