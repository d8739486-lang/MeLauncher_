package com.el_launcher.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.el_launcher.ui.theme.MinecraftColors

@Composable
fun MinecraftPanel(
    modifier: Modifier = Modifier,
    backgroundColor: Color = MinecraftColors.PanelBg,
    innerPadding: Dp = 12.dp,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .border(2.dp, com.el_launcher.ui.theme.themed(Color(0xFF100F0F)))
            .drawBehind {
                val bw = 2.dp.toPx()
                // Top border (light)
                drawRect(
                    color = MinecraftColors.PanelBorderTopLeft,
                    topLeft = Offset.Zero,
                    size = Size(size.width, bw)
                )
                // Left border (light)
                drawRect(
                    color = MinecraftColors.PanelBorderTopLeft,
                    topLeft = Offset.Zero,
                    size = Size(bw, size.height)
                )
                // Bottom border (dark)
                drawRect(
                    color = MinecraftColors.PanelBorderBottomRight,
                    topLeft = Offset(0f, size.height - bw),
                    size = Size(size.width, bw)
                )
                // Right border (dark)
                drawRect(
                    color = MinecraftColors.PanelBorderBottomRight,
                    topLeft = Offset(size.width - bw, 0f),
                    size = Size(bw, size.height)
                )
            }
            .background(backgroundColor)
            .padding(innerPadding),
        content = content
    )
}

