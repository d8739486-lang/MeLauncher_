package com.el_launcher.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
fun PixelSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    step: Float = 512f,
    trackHeight: Dp = 24.dp,
    thumbWidth: Dp = 22.dp,
    thumbHeight: Dp = 34.dp
) {
    val density = LocalDensity.current
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()

    val rangeSpan = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1f)
    val fraction = ((value - valueRange.start) / rangeSpan).coerceIn(0f, 1f)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(thumbHeight)
            .pointerHoverIcon(PointerIcon.Hand),
        contentAlignment = Alignment.CenterStart
    ) {
        val widthPx = constraints.maxWidth.toFloat()
        val thumbWidthPx = with(density) { thumbWidth.toPx() }
        val usableWidth = (widthPx - thumbWidthPx).coerceAtLeast(1f)

        fun updateFromX(x: Float) {
            val clampedX = (x - thumbWidthPx / 2f).coerceIn(0f, usableWidth)
            val newFraction = clampedX / usableWidth
            val rawValue = valueRange.start + newFraction * rangeSpan
            val steppedValue = if (step > 0f) {
                (Math.round(rawValue / step) * step).coerceIn(valueRange.start, valueRange.endInclusive)
            } else {
                rawValue.coerceIn(valueRange.start, valueRange.endInclusive)
            }
            onValueChange(steppedValue)
        }

        // Tap and Drag handlers over entire slider area
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(usableWidth, rangeSpan) {
                    detectTapGestures { offset ->
                        updateFromX(offset.x)
                    }
                }
                .pointerInput(usableWidth, rangeSpan) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        updateFromX(change.position.x)
                    }
                }
        ) {
            // Track (Centered vertically)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(trackHeight)
                    .align(Alignment.Center)
                    .background(com.el_launcher.ui.theme.themed(Color(0xFF141211)))
                    .border(2.dp, com.el_launcher.ui.theme.themed(Color(0xFF38332F)))
                    .padding(2.dp)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val fillW = (w * fraction).coerceIn(0f, w)

                    // Inactive background groove
                    drawRect(
                        color = com.el_launcher.ui.theme.themed(Color(0xFF1F1C1A)),
                        topLeft = Offset(fillW, 0f),
                        size = Size(w - fillW, h)
                    )

                    // Active fill (Green)
                    if (fillW > 0f) {
                        drawRect(
                            color = com.el_launcher.ui.theme.themed(Color(0xFF5BA32A)),
                            topLeft = Offset.Zero,
                            size = Size(fillW, h)
                        )
                        // Top light highlight bevel
                        drawRect(
                            color = com.el_launcher.ui.theme.themed(Color(0xFF88E042)),
                            topLeft = Offset.Zero,
                            size = Size(fillW, 2.dp.toPx())
                        )
                        // Bottom dark bevel
                        drawRect(
                            color = com.el_launcher.ui.theme.themed(Color(0xFF3B681B)),
                            topLeft = Offset(0f, h - 2.dp.toPx()),
                            size = Size(fillW, 2.dp.toPx())
                        )
                    }
                }
            }

            // Authentic Pixel Thumb Handle (sticks out vertically)
            val thumbOffsetXDp = with(density) { (fraction * usableWidth).toDp() }
            Box(
                modifier = Modifier
                    .offset(x = thumbOffsetXDp)
                    .size(width = thumbWidth, height = thumbHeight)
                    .align(Alignment.CenterStart)
                    .background(if (isHovered) com.el_launcher.ui.theme.themed(Color(0xFF6B6661)) else com.el_launcher.ui.theme.themed(Color(0xFF5A544F)))
                    .border(2.dp, com.el_launcher.ui.theme.themed(Color(0xFF0F0E0D)))
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val b = 2.dp.toPx()

                    // Top and Left light bevel
                    drawRect(color = com.el_launcher.ui.theme.themed(Color(0xFF8C8680)), topLeft = Offset.Zero, size = Size(w, b))
                    drawRect(color = com.el_launcher.ui.theme.themed(Color(0xFF8C8680)), topLeft = Offset.Zero, size = Size(b, h))

                    // Bottom and Right dark bevel
                    drawRect(color = com.el_launcher.ui.theme.themed(Color(0xFF3E3A36)), topLeft = Offset(0f, h - b), size = Size(w, b))
                    drawRect(color = com.el_launcher.ui.theme.themed(Color(0xFF3E3A36)), topLeft = Offset(w - b, 0f), size = Size(b, h))

                    // Center grip lines
                    val midX = w / 2f
                    drawLine(
                        color = com.el_launcher.ui.theme.themed(Color(0xFF38332F)),
                        start = Offset(midX - 3.dp.toPx(), h * 0.28f),
                        end = Offset(midX - 3.dp.toPx(), h * 0.72f),
                        strokeWidth = 2.dp.toPx()
                    )
                    drawLine(
                        color = com.el_launcher.ui.theme.themed(Color(0xFF38332F)),
                        start = Offset(midX + 3.dp.toPx(), h * 0.28f),
                        end = Offset(midX + 3.dp.toPx(), h * 0.72f),
                        strokeWidth = 2.dp.toPx()
                    )
                }
            }
        }
    }
}
