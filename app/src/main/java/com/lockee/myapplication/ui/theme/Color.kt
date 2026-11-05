package com.lockee.myapplication.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// ============================================================================
// FIGMA DESIGN SYSTEM TOKENS - LOCKEE
// ============================================================================

// --- Brand & Primary Blues ---
val LockeePrimaryBlue = Color(0xFF1E60FF)
val LockeePrimaryBlueDark = Color(0xFF1648C7)
val LockeeNavy = Color(0xFF001D43)
val LockeeNavyDark = Color(0xFF001432)
val LockeeNavyDeep = Color(0xFF0A192F)
val LockeeBlueAccent = Color(0xFF3880FF)
val LockeeBlueSoft = Color(0xFFD6E4FF)

// --- Light Theme Background & Surfaces (Figma: Light Blue Application BG) ---
val LockeeLightBlueBg = Color(0xFFF0F5FF)
val LockeeCardWhite = Color(0xFFFFFFFF)
val LockeeCardSecondary = Color(0xFFE8F1FD)
val LockeeCardBorder = Color(0xFFD9E6FB)

// --- Dark Theme Background & Surfaces ---
val LockeeDarkBg = Color(0xFF0A1224)
val LockeeDarkSurface = Color(0xFF131F38)
val LockeeDarkSurfaceVariant = Color(0xFF1B2C4E)
val LockeeDarkBorder = Color(0xFF22365D)

// --- Text Colors ---
val LockeeTextPrimaryLight = Color(0xFF0B1B3D)
val LockeeTextSecondaryLight = Color(0xFF5A6E8C)
val LockeeTextPrimaryDark = Color(0xFFF1F5F9)
val LockeeTextSecondaryDark = Color(0xFF94A3B8)
val LockeeTextWhite = Color(0xFFFFFFFF)

// --- Accent, Status & Feedback ---
val LockeeGreen = Color(0xFF10B981)
val LockeeGreenDark = Color(0xFF059669)
val LockeeRed = Color(0xFFEF4444)
val LockeeRedDark = Color(0xFFDC2626)
val LockeeWarningYellow = Color(0xFFF59E0B)

// --- Buttons & Interactive Elements ---
val ButtonBlue = LockeePrimaryBlue
val ButtonBluePressed = LockeePrimaryBlueDark
val ButtonWhite = Color(0xFFFFFFFF)
val ButtonWhiteText = LockeePrimaryBlue
val KeypadButtonBg = Color(0x33FFFFFF)
val KeypadButtonPressed = Color(0x55FFFFFF)

// --- Decorative Circles & Gradients ---
val DecorativeCircleLight = Color(0x141E60FF)
val DecorativeCircleDark = Color(0x14FFFFFF)

// Auth Background Gradient (Blue gradient from Figma)
val AuthBackgroundGradient = Brush.radialGradient(
    colors = listOf(Color(0xFF3700FF), Color(0xFF001D43)),
    radius = 1200f
)

val AuthLinearGradient = Brush.verticalGradient(
    colors = listOf(Color(0xFF1E60FF), Color(0xFF001D43))
)

// ============================================================================
// BACKWARD COMPATIBILITY TOKENS (Preserved for existing screens)
// ============================================================================
val OliveLightBg = LockeeLightBlueBg
val OliveDarkText = LockeeTextPrimaryLight
val OliveCardSurface = LockeeCardWhite
val NavyPrimary = LockeeNavy
val LightBlueText = LockeeBlueSoft
val RedError = LockeeRed

val OliveDarkBg = LockeeDarkBg
val OliveLightText = LockeeTextPrimaryDark
val OliveDarkSurface = LockeeDarkSurface
val NavyPrimaryDark = LockeeNavyDark
