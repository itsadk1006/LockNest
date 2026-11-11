package com.lockee.myapplication.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.lockee.myapplication.ui.theme.AuthBackgroundGradient
import com.lockee.myapplication.ui.theme.DecorativeCircleDark
import com.lockee.myapplication.ui.theme.DecorativeCircleLight
import com.lockee.myapplication.ui.theme.LockeeDarkBg

/**
 * Renders an opaque theme background with subtle circular ambient patterns.
 * Guarantees no underlying window background or old splash asset bleeds through.
 */
@Composable
fun CircularPatternBackground(
    modifier: Modifier = Modifier,
    isDarkTheme: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val baseBackground = MaterialTheme.colorScheme.background
    val circleColor = if (isDarkTheme) DecorativeCircleDark else DecorativeCircleLight

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(baseBackground)
    ) {
        // Top-right subtle ambient circle
        Box(
            modifier = Modifier
                .size(240.dp)
                .offset(x = 96.dp, y = (-70).dp)
                .clip(CircleShape)
                .background(circleColor)
                .align(Alignment.TopEnd)
        )

        // Bottom-left subtle ambient circle
        Box(
            modifier = Modifier
                .size(280.dp)
                .offset(x = (-110).dp, y = 110.dp)
                .clip(CircleShape)
                .background(circleColor.copy(alpha = 0.06f))
                .align(Alignment.BottomStart)
        )

        content()
    }
}

/**
 * Dedicated full-screen container with the dark navy / blue gradient background
 * and subtle circular decorative elements for auth, PIN, recovery, and creation screens.
 */
@Composable
fun AuthGradientContainer(
    modifier: Modifier = Modifier,
    gradient: Brush = AuthBackgroundGradient,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(LockeeDarkBg)
            .background(gradient)
    ) {
        // Subtle top glowing decorative circle
        Box(
            modifier = Modifier
                .size(280.dp)
                .offset(x = (-70).dp, y = (-80).dp)
                .clip(CircleShape)
                .background(Color(0xFF377DFF).copy(alpha = 0.08f))
                .align(Alignment.TopStart)
        )

        // Subtle bottom decorative circle
        Box(
            modifier = Modifier
                .size(320.dp)
                .offset(x = 100.dp, y = 90.dp)
                .clip(CircleShape)
                .background(Color(0xFF377DFF).copy(alpha = 0.06f))
                .align(Alignment.BottomEnd)
        )

        content()
    }
}
