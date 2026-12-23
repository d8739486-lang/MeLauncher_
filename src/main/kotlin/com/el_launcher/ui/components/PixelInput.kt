package com.el_launcher.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.el_launcher.ui.theme.MinecraftFontFamily

private val SvgEyeOpenVector: ImageVector by lazy {
    ImageVector.Builder(
        name = "EyeOpen",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        // Контур глаза: M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7-10-7-10-7Z
        path(
            fill = null,
            stroke = SolidColor(Color.White),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathFillType = PathFillType.NonZero
        ) {
            moveTo(2f, 12f)
            curveTo(3.8f, 7.5f, 7.2f, 5f, 12f, 5f)
            curveTo(16.8f, 5f, 20.2f, 7.5f, 22f, 12f)
            curveTo(20.2f, 16.5f, 16.8f, 19f, 12f, 19f)
            curveTo(7.2f, 19f, 3.8f, 16.5f, 2f, 12f)
            close()
        }
        // Зрачок (круг r=3 в центре 12,12)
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
        }
    }.build()
}

private val SvgEyeOffVector: ImageVector by lazy {
    ImageVector.Builder(
        name = "EyeOff",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        // Верхняя правая дуга глаза
        path(
            fill = null,
            stroke = SolidColor(Color.White),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(9.9f, 5.2f)
            curveTo(10.6f, 5.07f, 11.3f, 5f, 12f, 5f)
            curveTo(16.8f, 5f, 20.2f, 7.5f, 22f, 12f)
            curveTo(21.3f, 13.7f, 20.3f, 15.1f, 19.0f, 16.2f)
        }
        // Нижняя левая дуга глаза + полукруг зрачка
        path(
            fill = null,
            stroke = SolidColor(Color.White),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(6.6f, 6.7f)
            curveTo(4.6f, 8.0f, 3.0f, 9.8f, 2f, 12f)
            curveTo(3.8f, 16.5f, 7.2f, 19f, 12f, 19f)
            curveTo(13.9f, 19f, 15.6f, 18.5f, 17.1f, 17.6f)
            moveTo(14.12f, 14.12f)
            curveTo(13.55f, 14.68f, 12.8f, 15f, 12f, 15f)
            curveTo(10.34f, 15f, 9f, 13.66f, 9f, 12f)
            curveTo(9f, 11.2f, 9.32f, 10.45f, 9.88f, 9.88f)
        }
        // Диагональная перечёркивающая линия
        path(
            fill = null,
            stroke = SolidColor(Color.White),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round
        ) {
            moveTo(3f, 3f)
            lineTo(21f, 21f)
        }
    }.build()
}

@Composable
fun PixelEyeIcon(
    visible: Boolean,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Icon(
        imageVector = if (visible) SvgEyeOpenVector else SvgEyeOffVector,
        contentDescription = null,
        tint = tint,
        modifier = modifier.size(20.dp)
    )
}

@Composable
fun PixelTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isPassword: Boolean = false,
    allowPasswordReveal: Boolean = isPassword
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
    var cursorVisible by remember { mutableStateOf(true) }
    var passwordVisible by remember { mutableStateOf(false) }

    LaunchedEffect(isFocused) {
        if (isFocused) {
            while (true) {
                cursorVisible = true
                kotlinx.coroutines.delay(530)
                cursorVisible = false
                kotlinx.coroutines.delay(530)
            }
        } else {
            cursorVisible = false
        }
    }

    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        singleLine = true,
        textStyle = TextStyle(
            fontFamily = MinecraftFontFamily,
            fontSize = 16.sp,
            color = if (enabled) Color.White else Color(0xFFCCCCCC)
        ),
        visualTransformation = if (isPassword && !passwordVisible) PasswordVisualTransformation() else VisualTransformation.None,
        interactionSource = interactionSource,
        onTextLayout = { textLayoutResult = it },
        cursorBrush = SolidColor(Color.Transparent),
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .background(com.el_launcher.ui.theme.themed(Color(0xFF1E1C1A)))
            .border(
                width = 2.dp,
                color = if (isFocused) Color(0xFFFFAF4A) else com.el_launcher.ui.theme.themed(Color(0xFF48423E))
            ),
        decorationBox = { innerTextField ->
            Box(
                modifier = Modifier.fillMaxSize()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 14.dp, end = if (isPassword && allowPasswordReveal) 44.dp else 14.dp)
                        .drawWithContent {
                            drawContent()

                            // Draw thick visible Minecraft cursor (width 4.dp, golden amber)
                            if (isFocused && cursorVisible && enabled && textLayoutResult != null) {
                                val layout = textLayoutResult!!
                                val cursorOffset = value.length.coerceAtMost(layout.layoutInput.text.length)
                                val rect = layout.getCursorRect(cursorOffset)
                                val cursorWidth = 4.dp.toPx()
                                val cursorHeight = rect.height.coerceAtLeast(18.dp.toPx())
                                val cursorTop = (size.height - cursorHeight) / 2f

                                drawRect(
                                    color = Color(0xFFFFAF4A),
                                    topLeft = Offset(rect.left.coerceAtLeast(0f), cursorTop),
                                    size = Size(cursorWidth, cursorHeight)
                                )
                            }
                        },
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = TextStyle(
                                fontFamily = MinecraftFontFamily,
                                fontSize = 16.sp,
                                color = com.el_launcher.ui.theme.themed(Color(0xFF888078))
                            )
                        )
                    }
                    innerTextField()
                }

                if (isPassword && allowPasswordReveal) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .align(Alignment.CenterEnd)
                            .padding(end = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
                                .clickable(enabled = enabled) {
                                    passwordVisible = !passwordVisible
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            PixelEyeIcon(
                                visible = passwordVisible,
                                tint = if (passwordVisible) Color(0xFFFFAF4A) else Color(0xFFAAAAAA)
                            )
                        }
                    }
                }
            }
        }
    )
}

@Composable
fun PixelProgressBar(
    text: String = "Авторизация в Ely.by...",
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition()
    val progress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        )
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = text,
            style = TextStyle(
                fontFamily = MinecraftFontFamily,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFFFAF4A)
            )
        )
        Spacer(Modifier.height(10.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .background(com.el_launcher.ui.theme.themed(Color(0xFF12100E)))
                .border(2.dp, com.el_launcher.ui.theme.themed(Color(0xFF48423E)))
        ) {
            val w = size.width
            val h = size.height
            val blockW = w * 0.32f
            val x = (progress * (w + blockW) - blockW).coerceIn(0f, w - blockW)

            // Base green block
            drawRect(
                color = com.el_launcher.ui.theme.themed(Color(0xFF2E7D32)),
                topLeft = Offset(x, 0f),
                size = Size(blockW, h)
            )
            // Bright lime top highlight
            drawRect(
                color = com.el_launcher.ui.theme.themed(Color(0xFF55FF55)),
                topLeft = Offset(x, 0f),
                size = Size(blockW, h * 0.45f)
            )
        }
    }
}

