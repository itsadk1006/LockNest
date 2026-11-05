package com.lockee.myapplication.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Reusable 3x4 Numeric Keypad matching Figma design specifications.
 * Supports circular keys, ripple animations, backspace, and optional biometric quick-trigger.
 */
@Composable
fun PinKeypad(
    onDigitClick: (String) -> Unit,
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier,
    onExtraActionClick: (() -> Unit)? = null,
    extraActionIcon: ImageVector? = null,
    isEnabled: Boolean = true,
    keySize: Dp = 72.dp,
    horizontalSpacing: Dp = 32.dp,
    verticalSpacing: Dp = 16.dp,
    keyColor: Color = Color(0x33FFFFFF),
    textColor: Color = Color.White,
    disabledKeyColor: Color = Color(0x1AFFFFFF),
    disabledTextColor: Color = Color(0x4DFFFFFF)
) {
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf("EXTRA", "0", "DELETE")
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(verticalSpacing)
    ) {
        rows.forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(horizontalSpacing),
                verticalAlignment = Alignment.CenterVertically
            ) {
                row.forEach { key ->
                    when (key) {
                        "EXTRA" -> {
                            if (extraActionIcon != null && onExtraActionClick != null) {
                                KeypadCircleButton(
                                    size = keySize,
                                    isEnabled = isEnabled,
                                    backgroundColor = keyColor,
                                    onClick = onExtraActionClick
                                ) {
                                    Icon(
                                        imageVector = extraActionIcon,
                                        contentDescription = "Extra Action",
                                        tint = if (isEnabled) textColor else disabledTextColor,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                            } else {
                                Spacer(modifier = Modifier.size(keySize))
                            }
                        }

                        "DELETE" -> {
                            KeypadCircleButton(
                                size = keySize,
                                isEnabled = isEnabled,
                                backgroundColor = keyColor,
                                onClick = onDeleteClick
                            ) {
                                Text(
                                    text = "⌫",
                                    color = if (isEnabled) textColor else disabledTextColor,
                                    fontSize = 26.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        else -> {
                            KeypadCircleButton(
                                size = keySize,
                                isEnabled = isEnabled,
                                backgroundColor = if (isEnabled) keyColor else disabledKeyColor,
                                onClick = { onDigitClick(key) }
                            ) {
                                Text(
                                    text = key,
                                    color = if (isEnabled) textColor else disabledTextColor,
                                    fontSize = 26.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KeypadCircleButton(
    size: Dp,
    isEnabled: Boolean,
    backgroundColor: Color,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(backgroundColor)
            .clickable(
                enabled = isEnabled,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}
