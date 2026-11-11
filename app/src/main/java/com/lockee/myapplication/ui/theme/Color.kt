package com.lockee.myapplication.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// ============================================================================
// FIGMA DESIGN SYSTEM TOKENS - LOCKNEST
// ============================================================================

// --- Brand & Primary Blues ---
val LockeePrimaryBlue = Color(0xFF377DFF)
val LockeePrimaryBlueDark = Color(0xFF2563EB)
val LockeeNavy = Color(0xFF0B1428)
val LockeeNavyDark = Color(0xFF070E1C)
val LockeeNavyDeep = Color(0xFF0B1428)
val LockeeBlueAccent = Color(0xFF377DFF)
val LockeeBlueSoft = Color(0xFFD6E4FF)

// --- Light Theme Background & Surfaces ---
val LockeeLightBlueBg = Color(0xFFF0F5FF)
val LockeeCardWhite = Color(0xFFFFFFFF)
val LockeeCardSecondary = Color(0xFFE8F1FD)
val LockeeCardBorder = Color(0xFFD9E6FB)

// --- Dark Theme Background & Surfaces (Hi-Fi Dark Navy Palette) ---
val LockeeDarkBg = Color(0xFF0B1428)
val LockeeDarkSurface = Color(0xFF14213A)
val LockeeDarkSurfaceVariant = Color(0xFF1C2D4F)
val LockeeDarkBorder = Color(0xFF263E6B)

// --- Text Colors ---
val LockeeTextPrimaryLight = Color(0xFF0B1B3D)
val LockeeTextSecondaryLight = Color(0xFF5A6E8C)
val LockeeTextPrimaryDark = Color(0xFFFFFFFF)
val LockeeTextSecondaryDark = Color(0xFF9FB2D1)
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
val KeypadButtonBg = Color(0x26FFFFFF)
val KeypadButtonPressed = Color(0x44FFFFFF)

// --- Decorative Circles & Gradients ---
val DecorativeCircleLight = Color(0x14377DFF)
val DecorativeCircleDark = Color(0x16377DFF)

// Auth & Creation Background Gradients (Clean Dark Navy & Blue)
val AuthBackgroundGradient = Brush.radialGradient(
    colors = listOf(Color(0xFF142F66), Color(0xFF0B1428)),
    radius = 1400f
)

val AuthLinearGradient = Brush.verticalGradient(
    colors = listOf(Color(0xFF122854), Color(0xFF0B1428))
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
