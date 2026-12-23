package com.el_launcher.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.el_launcher.ui.theme.ThemeManager

@Composable
fun PixelPanel(
    modifier: Modifier = Modifier,
    backgroundColor: Color = com.el_launcher.ui.theme.themed(Color(0xFF262220)),
    borderColor: Color = com.el_launcher.ui.theme.themed(Color(0xFF141211)),
    bevelLight: Color = com.el_launcher.ui.theme.themed(Color(0xFF453F3B)),
    bevelDark: Color = com.el_launcher.ui.theme.themed(Color(0xFF181514)),
    stepSize: Dp = 4.dp,
    borderWidth: Dp = 2.dp,
    bevelWidth: Dp = 2.5.dp,
    innerPadding: Dp = 10.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val clickModifier = if (onClick != null) {
        val interactionSource = remember { MutableInteractionSource() }
        Modifier
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
    } else Modifier

    Box(
        modifier = modifier
            .then(clickModifier)
            .drawWithCache {
                val w = size.width
                val h = size.height
                val step = stepSize.toPx()
                val bw = borderWidth.toPx()
                val bev = bevelWidth.toPx()

                val borderPath = Path().apply {
                    moveTo(step, 0f)
                    lineTo(w - step, 0f)
                    lineTo(w - step, step)
                    lineTo(w, step)
                    lineTo(w, h - step)
                    lineTo(w - step, h - step)
                    lineTo(w - step, h)
                    lineTo(step, h)
                    lineTo(step, h - step)
                    lineTo(0f, h - step)
                    lineTo(0f, step)
                    lineTo(step, step)
                    close()
                }

                val innerPath = Path().apply {
                    moveTo(step, bw)
                    lineTo(w - step, bw)
                    lineTo(w - step, step)
                    lineTo(w - bw, step)
                    lineTo(w - bw, h - step)
                    lineTo(w - step, h - step)
                    lineTo(w - step, h - bw)
                    lineTo(step, h - bw)
                    lineTo(step, h - step)
                    lineTo(bw, h - step)
                    lineTo(bw, step)
                    lineTo(step, step)
                    close()
                }

                onDrawBehind {
                    drawPath(borderPath, color = borderColor, style = Fill)
                    drawPath(innerPath, color = backgroundColor, style = Fill)

                    drawRect(color = bevelLight, topLeft = Offset(step, bw), size = Size(w - step * 2, bev))
                    drawRect(color = bevelLight, topLeft = Offset(bw, step), size = Size(bev, h - step * 2))
                    drawRect(color = bevelDark, topLeft = Offset(step, h - bw - bev), size = Size(w - step * 2, bev))
                    drawRect(color = bevelDark, topLeft = Offset(w - bw - bev, step), size = Size(bev, h - step * 2))
                }
            }
            .padding(innerPadding),
        content = content
    )
}
