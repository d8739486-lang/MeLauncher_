package com.el_launcher.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.el_launcher.ui.theme.MinecraftFontFamily

enum class PixelButtonStyle {
    AMBER,      // Milida's iconic golden-orange
    GREEN,      // Minecraft emerald green
    BLUE,       // Royal blue
    GRAY,       // Classic stone gray
    DARK_GRAY,  // Inactive / unselected dark gray
    RED,        // Danger / Delete red
    LIME,       // Lime whitish / light green style
    CHRISTMAS_GREEN // Festive evergreen holiday green across all themes
}

private data class PixelButtonColors(
    val body: Color,
    val hover: Color,
    val press: Color,
    val bevelLight: Color,
    val bevelDark: Color,
    val border: Color,
    val text: Color
)

@Composable
fun PixelPlayArrow(
    modifier: Modifier = Modifier,
    size: Dp = 16.dp,
    color: Color = Color(0xFF241407)
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val colWidth = w / 7f

        for (col in 0 until 7) {
            val stepFraction = col / 7f
            val top = h * (stepFraction * 0.44f)
            val bottom = h * (1f - stepFraction * 0.44f)
            drawRect(
                color = color,
                topLeft = Offset(col * colWidth, top),
                size = Size(colWidth + 0.5f, bottom - top)
            )
        }
    }
}

@Composable
fun PixelDownloadIcon(
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
    color: Color = Color.White
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val px = w / 16f
        val py = h / 16f

        fun rect(x: Int, y: Int, rw: Int, rh: Int) {
            drawRect(
                color = color,
                topLeft = Offset(x * px, y * py),
                size = Size(rw * px + 0.2f, rh * py + 0.2f)
            )
        }

        // Arrow stem
        rect(6, 1, 4, 6)
        // Arrow head
        rect(4, 7, 8, 2)
        rect(6, 9, 4, 2)
        rect(7, 11, 2, 2)
        // Bottom tray
        rect(2, 13, 12, 2)
        rect(2, 10, 2, 3)
        rect(12, 10, 2, 3)
    }
}

@Composable
fun PixelTrashIcon(
    modifier: Modifier = Modifier,
    size: Dp = 16.dp,
    color: Color = Color.White
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val px = w / 16f
        val py = h / 16f

        fun rect(x: Int, y: Int, rw: Int, rh: Int) {
            drawRect(
                color = color,
                topLeft = Offset(x * px, y * py),
                size = Size(rw * px + 0.2f, rh * py + 0.2f)
            )
        }

        // Lid handle
        rect(6, 1, 4, 2)
        // Lid rim
        rect(2, 3, 12, 2)
        // Bin body
        rect(3, 5, 10, 8)
        rect(4, 13, 8, 2)
        // Knockouts for vertical slats
        drawRect(
            color = Color.Black.copy(alpha = 0f),
            topLeft = Offset(5 * px, 7 * py),
            size = Size(2 * px, 5 * py),
            blendMode = androidx.compose.ui.graphics.BlendMode.Clear
        )
        drawRect(
            color = Color.Black.copy(alpha = 0f),
            topLeft = Offset(9 * px, 7 * py),
            size = Size(2 * px, 5 * py),
            blendMode = androidx.compose.ui.graphics.BlendMode.Clear
        )
    }
}

private val SvgGearVector: ImageVector by lazy {
    ImageVector.Builder("SvgGear", 24.dp, 24.dp, 24f, 24f).apply {
        path(
            fill = null,
            stroke = SolidColor(Color.White),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(15f, 12f)
            arcTo(3f, 3f, 0f, isMoreThanHalf = true, isPositiveArc = true, 9f, 12f)
            arcTo(3f, 3f, 0f, isMoreThanHalf = true, isPositiveArc = true, 15f, 12f)
            close()
            moveTo(19.4f, 15f)
            arcTo(1.65f, 1.65f, 0f, false, false, 19.73f, 16.82f)
            lineTo(19.79f, 16.88f)
            arcTo(2f, 2f, 0f, false, true, 16.96f, 19.71f)
            lineTo(16.9f, 19.65f)
            arcTo(1.65f, 1.65f, 0f, false, false, 15.08f, 19.32f)
            arcTo(1.65f, 1.65f, 0f, false, false, 14.08f, 20.83f)
            lineTo(14.08f, 21f)
            arcTo(2f, 2f, 0f, false, true, 10.08f, 21f)
            lineTo(10.08f, 20.91f)
            arcTo(1.65f, 1.65f, 0f, false, false, 9f, 19.4f)
            arcTo(1.65f, 1.65f, 0f, false, false, 7.18f, 19.73f)
            lineTo(7.12f, 19.79f)
            arcTo(2f, 2f, 0f, false, true, 4.29f, 16.96f)
            lineTo(4.35f, 16.9f)
            arcTo(1.65f, 1.65f, 0f, false, false, 4.68f, 15.08f)
            arcTo(1.65f, 1.65f, 0f, false, false, 3.17f, 14.08f)
            lineTo(3f, 14.08f)
            arcTo(2f, 2f, 0f, false, true, 3f, 10.08f)
            lineTo(3.09f, 10.08f)
            arcTo(1.65f, 1.65f, 0f, false, false, 4.6f, 9f)
            arcTo(1.65f, 1.65f, 0f, false, false, 4.27f, 7.18f)
            lineTo(4.21f, 7.12f)
            arcTo(2f, 2f, 0f, false, true, 7.04f, 4.29f)
            lineTo(7.1f, 4.35f)
            arcTo(1.65f, 1.65f, 0f, false, false, 8.92f, 4.68f)
            horizontalLineTo(9f)
            arcTo(1.65f, 1.65f, 0f, false, false, 10f, 3.17f)
            verticalLineTo(3f)
            arcTo(2f, 2f, 0f, false, true, 14f, 3f)
            verticalLineTo(3.09f)
            arcTo(1.65f, 1.65f, 0f, false, false, 15f, 4.6f)
            arcTo(1.65f, 1.65f, 0f, false, false, 16.82f, 4.27f)
            lineTo(16.88f, 4.21f)
            arcTo(2f, 2f, 0f, false, true, 19.71f, 7.04f)
            lineTo(19.65f, 7.1f)
            arcTo(1.65f, 1.65f, 0f, false, false, 19.32f, 8.92f)
            verticalLineTo(9f)
            arcTo(1.65f, 1.65f, 0f, false, false, 20.83f, 10f)
            horizontalLineTo(21f)
            arcTo(2f, 2f, 0f, false, true, 21f, 14f)
            horizontalLineTo(20.91f)
            arcTo(1.65f, 1.65f, 0f, false, false, 19.4f, 15f)
            close()
        }
    }.build()
}

private val SvgHomeVector: ImageVector by lazy {
    ImageVector.Builder("SvgHome", 24.dp, 24.dp, 24f, 24f).apply {
        path(
            fill = null,
            stroke = SolidColor(Color.White),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(3f, 10f)
            lineTo(12f, 3f)
            lineTo(21f, 10f)
            verticalLineTo(20f)
            arcTo(1f, 1f, 0f, false, true, 20f, 21f)
            horizontalLineTo(15f)
            verticalLineTo(14f)
            horizontalLineTo(9f)
            verticalLineTo(21f)
            horizontalLineTo(4f)
            arcTo(1f, 1f, 0f, false, true, 3f, 20f)
            close()
        }
    }.build()
}

private val SvgBoxVector: ImageVector by lazy {
    ImageVector.Builder("SvgBox", 24.dp, 24.dp, 24f, 24f).apply {
        path(
            fill = null,
            stroke = SolidColor(Color.White),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(21f, 8f)
            arcTo(2f, 2f, 0f, false, false, 20f, 6.27f)
            lineTo(13f, 2.27f)
            arcTo(2f, 2f, 0f, false, false, 11f, 2.27f)
            lineTo(4f, 6.27f)
            arcTo(2f, 2f, 0f, false, false, 3f, 8f)
            verticalLineTo(16f)
            arcTo(2f, 2f, 0f, false, false, 4f, 17.73f)
            lineTo(11f, 21.73f)
            arcTo(2f, 2f, 0f, false, false, 13f, 21.73f)
            lineTo(20f, 17.73f)
            arcTo(2f, 2f, 0f, false, false, 21f, 16f)
            close()
            moveTo(3.27f, 6.96f)
            lineTo(12f, 12.01f)
            lineTo(20.73f, 6.96f)
            moveTo(12f, 22.08f)
            verticalLineTo(12f)
        }
    }.build()
}

private val SvgBookVector: ImageVector by lazy {
    ImageVector.Builder("SvgBook", 24.dp, 24.dp, 24f, 24f).apply {
        path(
            fill = null,
            stroke = SolidColor(Color.White),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(2f, 3f)
            horizontalLineTo(8f)
            arcTo(4f, 4f, 0f, false, true, 12f, 7f)
            verticalLineTo(21f)
            arcTo(3f, 3f, 0f, false, false, 9f, 18f)
            horizontalLineTo(2f)
            close()
            moveTo(22f, 3f)
            horizontalLineTo(16f)
            arcTo(4f, 4f, 0f, false, false, 12f, 7f)
            verticalLineTo(21f)
            arcTo(3f, 3f, 0f, false, true, 15f, 18f)
            horizontalLineTo(22f)
            close()
        }
    }.build()
}

@Composable
fun PixelGearIcon(
    modifier: Modifier = Modifier,
    size: Dp = 16.dp,
    color: Color = Color(0xFFECECEC)
) {
    Icon(
        imageVector = SvgGearVector,
        contentDescription = null,
        tint = color,
        modifier = modifier.size(size)
    )
}

@Composable
fun PixelHomeIcon(
    modifier: Modifier = Modifier,
    size: Dp = 16.dp,
    color: Color = Color(0xFFECECEC)
) {
    Icon(
        imageVector = SvgHomeVector,
        contentDescription = null,
        tint = color,
        modifier = modifier.size(size)
    )
}

@Composable
fun PixelLayersIcon(
    modifier: Modifier = Modifier,
    size: Dp = 16.dp,
    color: Color = Color(0xFFECECEC)
) {
    PixelChestIcon(modifier = modifier, size = size, color = color)
}

@Composable
fun PixelChestIcon(
    modifier: Modifier = Modifier,
    size: Dp = 16.dp,
    color: Color = Color(0xFFECECEC)
) {
    Icon(
        imageVector = SvgBoxVector,
        contentDescription = null,
        tint = color,
        modifier = modifier.size(size)
    )
}

@Composable
fun PixelBookIcon(
    modifier: Modifier = Modifier,
    size: Dp = 16.dp,
    color: Color = Color(0xFFECECEC)
) {
    Icon(
        imageVector = SvgBookVector,
        contentDescription = null,
        tint = color,
        modifier = modifier.size(size)
    )
}

@Composable
fun PixelHeartIcon(
    modifier: Modifier = Modifier,
    size: Dp = 14.dp,
    color: Color = Color(0xFFE24C4C)
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val px = w / 14f
        val py = h / 14f

        fun rect(x: Int, y: Int, rw: Int, rh: Int) {
            drawRect(
                color = color,
                topLeft = Offset(x * px, y * py),
                size = Size(rw * px + 0.2f, rh * py + 0.2f)
            )
        }

        // Heart top lobes
        rect(2, 2, 4, 3)
        rect(8, 2, 4, 3)
        // Middle block
        rect(1, 5, 12, 3)
        // Lower taper
        rect(2, 8, 10, 2)
        rect(4, 10, 6, 2)
        rect(6, 12, 2, 1)
    }
}

private val christmasGreenButtonColors = PixelButtonColors(
    body = Color(0xFF1F7A3A),
    hover = Color(0xFF289448),
    press = Color(0xFF165C2B),
    bevelLight = Color(0xFF56C976),
    bevelDark = Color(0xFF0E401C),
    border = Color(0xFF06210E),
    text = Color(0xFFFFFFFF)
)

@Composable
fun PixelButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: PixelButtonStyle = PixelButtonStyle.AMBER,
    height: Dp = 48.dp,
    enabled: Boolean = true,
    fontSize: Int = 18,
    horizontalPadding: Dp = 16.dp,
    icon: (@Composable () -> Unit)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isPressed by interactionSource.collectIsPressedAsState()

    val defaultColors = when (style) {
        PixelButtonStyle.AMBER -> PixelButtonColors(
            body = Color(0xFFE58826),
            hover = Color(0xFFF29633),
            press = Color(0xFFD47A1F),
            bevelLight = Color(0xFFFFAF4A),
            bevelDark = Color(0xFF9E5310),
            border = Color(0xFF2E1705),
            text = Color(0xFF241407)
        )
        PixelButtonStyle.GREEN -> PixelButtonColors(
            body = Color(0xFF5CA32E),
            hover = Color(0xFF6BBA35),
            press = Color(0xFF4A8824),
            bevelLight = Color(0xFF98E656),
            bevelDark = Color(0xFF285412),
            border = Color(0xFF112607),
            text = Color(0xFFFFFFFF)
        )
        PixelButtonStyle.BLUE -> PixelButtonColors(
            body = Color(0xFF1858BA),
            hover = Color(0xFF2368D1),
            press = Color(0xFF154EA5),
            bevelLight = Color(0xFF4A91F8),
            bevelDark = Color(0xFF0D3678),
            border = Color(0xFF081E44),
            text = Color(0xFFFFFFFF)
        )
        PixelButtonStyle.GRAY -> PixelButtonColors(
            body = Color(0xFF62605D),
            hover = Color(0xFF73716D),
            press = Color(0xFF504E4B),
            bevelLight = Color(0xFF9E9C98),
            bevelDark = Color(0xFF383634),
            border = Color(0xFF181716),
            text = Color(0xFFFFFFFF)
        )
        PixelButtonStyle.DARK_GRAY -> PixelButtonColors(
            body = Color(0xFF2A2A2A),
            hover = Color(0xFF383838),
            press = Color(0xFF222222),
            bevelLight = Color(0xFF4C4C4C),
            bevelDark = Color(0xFF181818),
            border = Color(0xFF0F0F0F),
            text = Color(0xFFFFFFFF)
        )
        PixelButtonStyle.RED -> PixelButtonColors(
            body = Color(0xFFB3261E),
            hover = Color(0xFFC73027),
            press = Color(0xFF961F18),
            bevelLight = Color(0xFFE55850),
            bevelDark = Color(0xFF6E120D),
            border = Color(0xFF330906),
            text = Color(0xFFFFFFFF)
        )
        PixelButtonStyle.LIME -> PixelButtonColors(
            body = Color(0xFF5CA32E),
            hover = Color(0xFF6BBA35),
            press = Color(0xFF4A8824),
            bevelLight = Color(0xFF98E656),
            bevelDark = Color(0xFF285412),
            border = Color(0xFF112607),
            text = Color(0xFFFFFFFF)
        )
        PixelButtonStyle.CHRISTMAS_GREEN -> christmasGreenButtonColors
    }

    val colors = defaultColors

    val currentBody = when {
        !enabled -> Color(0xFF383838)
        isPressed -> colors.press
        isHovered -> colors.hover
        else -> colors.body
    }

    val topLight = if (enabled && !isPressed) colors.bevelLight else colors.bevelDark
    val bottomDark = colors.bevelDark

    Box(
        modifier = modifier
            .height(height)
            .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .drawWithCache {
                val w = size.width
                val h = size.height

                val step = 4.dp.toPx()
                val borderW = 2.5.dp.toPx()
                val bevelTopW = 2.5.dp.toPx()
                val bevelBottomW = if (height >= 50.dp) 4.5.dp.toPx() else 2.5.dp.toPx()
                val bevelRightW = if (height >= 50.dp) 3.5.dp.toPx() else 2.5.dp.toPx()
                val snowUnit = 2.5.dp.toPx()
                val hasSnow = height >= 50.dp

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
                    moveTo(step, borderW)
                    lineTo(w - step, borderW)
                    lineTo(w - step, step)
                    lineTo(w - borderW, step)
                    lineTo(w - borderW, h - step)
                    lineTo(w - step, h - step)
                    lineTo(w - step, h - borderW)
                    lineTo(step, h - borderW)
                    lineTo(step, h - step)
                    lineTo(borderW, h - step)
                    lineTo(borderW, step)
                    lineTo(step, step)
                    close()
                }

                onDrawBehind {
                    drawPath(borderPath, color = colors.border, style = Fill)
                    drawPath(innerPath, color = currentBody, style = Fill)

                    if (enabled) {
                        drawRect(color = topLight, topLeft = Offset(step, borderW), size = Size(w - step * 2, bevelTopW))
                        drawRect(color = topLight, topLeft = Offset(borderW, step), size = Size(bevelTopW, h - step * 2))
                        drawRect(color = bottomDark, topLeft = Offset(step, h - borderW - bevelBottomW), size = Size(w - step * 2, bevelBottomW))
                        drawRect(color = bottomDark, topLeft = Offset(w - borderW - bevelRightW, step), size = Size(bevelRightW, h - step * 2))
                    }
                }
            }
            .padding(horizontal = horizontalPadding),
        contentAlignment = Alignment.Center
    ) {
        val yOffset = if (isPressed) 1.dp else 0.dp
        Row(
            modifier = Modifier.offset(y = yOffset),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                icon()
                Spacer(Modifier.width(if (horizontalPadding < 12.dp) 6.dp else 10.dp))
            }
            Text(
                text = text,
                style = TextStyle(
                    fontFamily = MinecraftFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = if (enabled) colors.text else Color(0xFF7A7A7A),
                    fontSize = fontSize.sp
                )
            )
        }
    }
}
