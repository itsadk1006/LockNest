package com.lockee.myapplication.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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

/**
 * Renders circular decorative patterns as specified in the Figma designs.
 * Creates elegant ambient depth with translucent circular layers.
 */
@Composable
fun CircularPatternBackground(
    modifier: Modifier = Modifier,
    isDarkTheme: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val circleColor = if (isDarkTheme) DecorativeCircleDark else DecorativeCircleLight

    Box(modifier = modifier.fillMaxSize()) {
        // Top-right ambient circle
        Box(
            modifier = Modifier
                .size(260.dp)
                .offset(x = 100.dp, y = (-60).dp)
                .clip(CircleShape)
                .background(circleColor)
                .align(Alignment.TopEnd)
        )

        // Middle-left ambient circle
        Box(
            modifier = Modifier
                .size(200.dp)
                .offset(x = (-80).dp, y = 140.dp)
                .clip(CircleShape)
                .background(circleColor.copy(alpha = 0.08f))
                .align(Alignment.CenterStart)
        )

        // Bottom-right ambient circle
        Box(
            modifier = Modifier
                .size(320.dp)
                .offset(x = 120.dp, y = 100.dp)
                .clip(CircleShape)
                .background(circleColor.copy(alpha = 0.06f))
                .align(Alignment.BottomEnd)
        )

        content()
    }
}

/**
 * Dedicated full-screen container with the signature Blue Gradient Authentication background
 * and subtle circular decorative elements.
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
            .background(gradient)
    ) {
        // Subtle top glowing decorative circle
        Box(
            modifier = Modifier
                .size(300.dp)
                .offset(x = (-60).dp, y = (-80).dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.04f))
                .align(Alignment.TopStart)
        )

        // Subtle bottom decorative circle
        Box(
            modifier = Modifier
                .size(340.dp)
                .offset(x = 100.dp, y = 80.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.03f))
                .align(Alignment.BottomEnd)
        )

        content()
    }
}

