package com.lockee.myapplication.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lockee.myapplication.ui.theme.LockeeRed

/**
 * Reusable PIN indicator dots matching Figma designs.
 * Supports smooth fill animations, custom digit count, and error flashing state.
 */
@Composable
fun PinDots(
    pinLength: Int,
    modifier: Modifier = Modifier,
    maxDigits: Int = 6,
    isError: Boolean = false,
    filledColor: Color = Color.White,
    unfilledColor: Color = Color.White.copy(alpha = 0.3f),
    borderColor: Color = Color.Transparent,
    dotSize: Dp = 18.dp,
    spacing: Dp = 14.dp
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(maxDigits) { index ->
            val isFilled = index < pinLength

            val targetColor = when {
                isError -> LockeeRed
                isFilled -> filledColor
                else -> unfilledColor
            }

            val animatedColor by animateColorAsState(
                targetValue = targetColor,
                animationSpec = tween(durationMillis = 150),
                label = "PinDotColorAnimation"
            )

            val animatedSize by animateDpAsState(
                targetValue = if (isFilled) dotSize + 2.dp else dotSize,
                animationSpec = tween(durationMillis = 150),
                label = "PinDotSizeAnimation"
            )

            Box(
                modifier = Modifier
                    .size(animatedSize)
                    .clip(CircleShape)
                    .background(animatedColor)
                    .then(
                        if (borderColor != Color.Transparent) {
                            Modifier.border(1.5.dp, borderColor, CircleShape)
                        } else {
                            Modifier
                        }
                    )
            )
        }
    }
}

