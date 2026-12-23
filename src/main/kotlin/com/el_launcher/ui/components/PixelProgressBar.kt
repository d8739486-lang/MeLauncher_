package com.el_launcher.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas as GraphicsCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.el_launcher.ui.theme.MinecraftFontFamily
import com.el_launcher.ui.theme.ThemeManager

private val cachedCandyBrush: ShaderBrush by lazy {
    val size = 32
    val step = 4
    val bmp = ImageBitmap(size, size)
    val canvas = GraphicsCanvas(bmp)
    val paint = Paint().apply { isAntiAlias = false }
    paint.color = Color(0xFFF2F7FB)
    canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
    paint.color = Color(0xFFD0342C)
    val cells = size / step
    for (ry in 0 until cells) {
        for (rx in 0 until cells) {
            if (((rx + ry) % 4) < 2) {
                canvas.drawRect(
                    (rx * step).toFloat(),
                    (ry * step).toFloat(),
                    ((rx + 1) * step).toFloat(),
                    ((ry + 1) * step).toFloat(),
                    paint
                )
            }
        }
    }
    ShaderBrush(ImageShader(bmp, TileMode.Repeated, TileMode.Repeated))
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCandyFill(left: Float, width: Float, h: Float) {
    drawRect(brush = cachedCandyBrush, topLeft = Offset(left, 0f), size = Size(width, h))
    val bevel = 2.dp.toPx().coerceAtMost(h * 0.25f)
    drawRect(Color(0xFFFFFFFF), Offset(left, 0f), Size(width, bevel))
    drawRect(Color(0xFF9FB8CE), Offset(left, h - bevel), Size(width, bevel))
}

@Composable
fun PixelProgressBar(
    progress: Float, // 0.0f .. 1.0f
    modifier: Modifier = Modifier,
    statusText: String? = null,
    height: Dp = 22.dp
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 120)
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (!statusText.isNullOrBlank()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = statusText,
                    style = TextStyle(
                        fontFamily = MinecraftFontFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFD4CEC7)
                    )
                )
                Text(
                    text = "${(animatedProgress * 100f).toInt()}%",
                    style = TextStyle(
                        fontFamily = MinecraftFontFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = com.el_launcher.ui.theme.themed(Color(0xFF88E042))
                    )
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .background(com.el_launcher.ui.theme.themed(Color(0xFF141211)))
                .border(2.dp, com.el_launcher.ui.theme.themed(Color(0xFF3E3A36)))
                .padding(2.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                // Dark inset background
                drawRect(
                    color = com.el_launcher.ui.theme.themed(Color(0xFF0F0E0D)),
                    topLeft = Offset.Zero,
                    size = size
                )

                val fillWidth = (w * animatedProgress).coerceAtLeast(0f)
                if (fillWidth > 1f && ThemeManager.isWinter) {
                    drawCandyFill(0f, fillWidth, h)
                } else if (fillWidth > 1f) {
                    val bevel = 2.dp.toPx()
                    // Green fill body
                    drawRect(
                        color = com.el_launcher.ui.theme.themed(Color(0xFF5CA32E)),
                        topLeft = Offset.Zero,
                        size = Size(fillWidth, h)
                    )
                    // Top highlight
                    drawRect(
                        color = com.el_launcher.ui.theme.themed(Color(0xFF88E042)),
                        topLeft = Offset.Zero,
                        size = Size(fillWidth, bevel)
                    )
                    // Bottom shadow
                    drawRect(
                        color = com.el_launcher.ui.theme.themed(Color(0xFF285412)),
                        topLeft = Offset(0f, h - bevel),
                        size = Size(fillWidth, bevel)
                    )
                }
            }
        }
    }
}

@Composable
fun PixelIndeterminateProgressBar(
    modifier: Modifier = Modifier,
    statusText: String? = null,
    height: Dp = 18.dp
) {
    val infiniteTransition = androidx.compose.animation.core.rememberInfiniteTransition()
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(durationMillis = 1100, easing = androidx.compose.animation.core.LinearEasing),
            repeatMode = androidx.compose.animation.core.RepeatMode.Restart
        )
    )

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (!statusText.isNullOrBlank()) {
            Text(
                text = statusText,
                style = TextStyle(
                    fontFamily = MinecraftFontFamily,
                    fontSize = 14.sp,
                    color = Color(0xFFD4CEC7)
                )
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .background(com.el_launcher.ui.theme.themed(Color(0xFF141211)))
                .border(2.dp, com.el_launcher.ui.theme.themed(Color(0xFF3E3A36)))
                .padding(2.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                // Dark inset background
                drawRect(
                    color = com.el_launcher.ui.theme.themed(Color(0xFF0F0E0D)),
                    topLeft = Offset.Zero,
                    size = size
                )

                val blockW = w * 0.32f
                val startX = (w + blockW) * phase - blockW
                val bevel = 2.dp.toPx()

                // Calculate visible chunk
                val visibleLeft = startX.coerceIn(0f, w)
                val visibleRight = (startX + blockW).coerceIn(0f, w)
                val visibleWidth = (visibleRight - visibleLeft).coerceAtLeast(0f)

                if (visibleWidth > 0f && ThemeManager.isWinter) {
                    drawCandyFill(visibleLeft, visibleWidth, h)
                } else if (visibleWidth > 0f) {
                    drawRect(
                        color = com.el_launcher.ui.theme.themed(Color(0xFF5CA32E)),
                        topLeft = Offset(visibleLeft, 0f),
                        size = Size(visibleWidth, h)
                    )
                    drawRect(
                        color = com.el_launcher.ui.theme.themed(Color(0xFF88E042)),
                        topLeft = Offset(visibleLeft, 0f),
                        size = Size(visibleWidth, bevel)
                    )
                    drawRect(
                        color = com.el_launcher.ui.theme.themed(Color(0xFF285412)),
                        topLeft = Offset(visibleLeft, h - bevel),
                        size = Size(visibleWidth, bevel)
                    )
                }
            }
        }
    }
}

