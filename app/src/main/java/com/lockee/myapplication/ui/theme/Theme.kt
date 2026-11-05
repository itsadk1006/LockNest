package com.lockee.myapplication.ui.theme

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Light Theme Scheme (Figma: Light blue background, crisp white cards, blue buttons)
private val LightColorScheme = lightColorScheme(
    primary = LockeePrimaryBlue,
    onPrimary = Color.White,
    primaryContainer = LockeeCardSecondary,
    onPrimaryContainer = LockeePrimaryBlue,

    secondary = LockeeNavy,
    onSecondary = Color.White,

    background = LockeeLightBlueBg,
    onBackground = LockeeTextPrimaryLight,

    surface = LockeeCardWhite,
    onSurface = LockeeTextPrimaryLight,
    surfaceVariant = LockeeCardSecondary,
    onSurfaceVariant = LockeeTextSecondaryLight,

    outline = LockeeCardBorder,

    error = LockeeRed,
    onError = Color.White
)

// Dark Theme Scheme (Deep navy surfaces, soft blue accents)
private val DarkColorScheme = darkColorScheme(
    primary = LockeeBlueAccent,
    onPrimary = Color.White,
    primaryContainer = LockeeDarkSurfaceVariant,
    onPrimaryContainer = LockeeBlueSoft,

    secondary = LockeeBlueSoft,
    onSecondary = LockeeDarkBg,

    background = LockeeDarkBg,
    onBackground = LockeeTextPrimaryDark,

    surface = LockeeDarkSurface,
    onSurface = LockeeTextPrimaryDark,
    surfaceVariant = LockeeDarkSurfaceVariant,
    onSurfaceVariant = LockeeTextSecondaryDark,

    outline = LockeeDarkBorder,

    error = Color(0xFFFF5252),
    onError = Color.White
)

@Composable
fun LockeeTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}

object ThemeManager {
    private const val PREFS_NAME = "lockee_prefs"
    private const val KEY_DARK_MODE = "is_dark_mode"

    fun isDarkMode(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_DARK_MODE, false)
    }

    fun setDarkMode(context: Context, isDark: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_DARK_MODE, isDark).apply()
    }
}
