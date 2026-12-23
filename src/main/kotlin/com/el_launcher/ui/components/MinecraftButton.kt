package com.el_launcher.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.el_launcher.ui.theme.MinecraftColors
import com.el_launcher.ui.theme.MinecraftFontFamily
import com.el_launcher.ui.theme.MinecraftTypography

enum class MinecraftButtonStyle {
    GRAY,
    GREEN
}

@Composable
fun MinecraftButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: MinecraftButtonStyle = MinecraftButtonStyle.GRAY,
    height: Dp = 42.dp,
    enabled: Boolean = true,
    textStyle: TextStyle = MinecraftTypography.ButtonText,
    icon: (@Composable () -> Unit)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isPressed by interactionSource.collectIsPressedAsState()

    val (baseColor, hoverColor, borderLight, borderDark, shadowTextColor) = when (style) {
        MinecraftButtonStyle.GRAY -> listOf(
            com.el_launcher.ui.theme.themed(Color(0xFF585858)),
            com.el_launcher.ui.theme.themed(Color(0xFF6B6B6B)),
            com.el_launcher.ui.theme.themed(Color(0xFF8B8B8B)),
            com.el_launcher.ui.theme.themed(Color(0xFF282828)),
            com.el_launcher.ui.theme.themed(Color(0xFF1E1E1E))
        )
        MinecraftButtonStyle.GREEN -> listOf(
            com.el_launcher.ui.theme.themed(Color(0xFF2E7D32)),
            com.el_launcher.ui.theme.themed(Color(0xFF388E3C)),
            com.el_launcher.ui.theme.themed(Color(0xFF55BA5A)),
            com.el_launcher.ui.theme.themed(Color(0xFF144D17)),
            com.el_launcher.ui.theme.themed(Color(0xFF0C2E0E))
        )
    }

    val currentBg = when {
        !enabled -> com.el_launcher.ui.theme.themed(Color(0xFF353535))
        isPressed -> borderDark
        isHovered -> hoverColor
        else -> baseColor
    }

    val bevelLight = if (enabled && !isPressed) borderLight else borderDark
    val bevelDark = if (enabled && !isPressed) borderDark else borderLight

    Box(
        modifier = modifier
            .height(height)
            .border(2.dp, com.el_launcher.ui.theme.themed(Color(0xFF000000)))
            .drawBehind {
                val bw = 3.dp.toPx()
                // Top border (light)
                drawRect(
                    color = bevelLight,
                    topLeft = Offset.Zero,
                    size = Size(size.width, bw)
                )
                // Left border (light)
                drawRect(
                    color = bevelLight,
                    topLeft = Offset.Zero,
                    size = Size(bw, size.height)
                )
                // Bottom border (dark shadow)
                drawRect(
                    color = bevelDark,
                    topLeft = Offset(0f, size.height - bw),
                    size = Size(size.width, bw)
                )
                // Right border (dark shadow)
                drawRect(
                    color = bevelDark,
                    topLeft = Offset(size.width - bw, 0f),
                    size = Size(bw, size.height)
                )

                // Minecraft authentic 3D split highlight (upper half)
                if (enabled && !isPressed) {
                    val highlightColor = if (style == MinecraftButtonStyle.GREEN) {
                        com.el_launcher.ui.theme.themed(Color(0xFF3D9942))
                    } else {
                        com.el_launcher.ui.theme.themed(Color(0xFF666666))
                    }
                    drawRect(
                        color = highlightColor,
                        topLeft = Offset(bw, bw),
                        size = Size(size.width - bw * 2, (size.height - bw * 2) * 0.46f)
                    )
                }
            }
            .background(currentBg)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        val yOffset = if (isPressed) 2.dp else 0.dp
        val xOffset = if (isPressed) 1.dp else 0.dp

        Box(
            modifier = Modifier.offset(x = xOffset, y = yOffset),
            contentAlignment = Alignment.Center
        ) {
            // Shadow layer for text & icon (Iconic Minecraft text shadow)
            Row(
                modifier = Modifier.offset(x = 2.dp, y = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (icon != null) {
                    Box(modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(10.dp))
                }
                Text(
                    text = text,
                    style = textStyle.copy(
                        color = shadowTextColor,
                        fontWeight = FontWeight.Bold
                    )
                )
            }

            // Foreground layer
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (icon != null) {
                    icon()
                    Spacer(Modifier.width(10.dp))
                }
                Text(
                    text = text,
                    style = textStyle.copy(
                        color = if (enabled) Color(0xFFFFFFFF) else com.el_launcher.ui.theme.themed(Color(0xFF888888)),
                        fontWeight = FontWeight.Bold
                    )
                )
            }
        }
    }
}
