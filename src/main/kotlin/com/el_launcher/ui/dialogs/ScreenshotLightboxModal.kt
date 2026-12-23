package com.el_launcher.ui.dialogs

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.el_launcher.service.rememberAsyncImage
import com.el_launcher.ui.components.PixelButton
import com.el_launcher.ui.components.PixelButtonStyle
import com.el_launcher.ui.theme.MinecraftFontFamily

@Composable
fun ScreenshotLightboxModal(
    urls: List<String>,
    initialIndex: Int,
    onClose: () -> Unit
) {
    if (urls.isEmpty()) {
        onClose()
        return
    }

    var currentIndex by remember(initialIndex) { mutableStateOf(initialIndex.coerceIn(0, urls.size - 1)) }
    val currentUrl = urls[currentIndex]
    val bitmap = rememberAsyncImage(currentUrl)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(com.el_launcher.ui.theme.themed(Color(0xF20E0D0D)))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose
            )
    ) {
        // Main Screenshot View
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 70.dp, vertical = 60.dp),
            contentAlignment = Alignment.Center
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        ),
                    contentScale = ContentScale.Fit,
                    filterQuality = FilterQuality.High
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize(0.6f)
                        .background(com.el_launcher.ui.theme.themed(Color(0xFF22201F))),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Загрузка изображения...",
                        fontFamily = MinecraftFontFamily,
                        fontSize = 16.sp,
                        color = Color.Gray
                    )
                }
            }
        }

        // Top-right close button
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(20.dp)
        ) {
            PixelButton(
                text = "X",
                onClick = onClose,
                style = PixelButtonStyle.GRAY,
                height = 40.dp,
                fontSize = 16
            )
        }

        // Left Navigation Button
        if (urls.size > 1) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 16.dp)
            ) {
                PixelButton(
                    text = "<",
                    onClick = {
                        currentIndex = if (currentIndex > 0) currentIndex - 1 else urls.size - 1
                    },
                    style = PixelButtonStyle.DARK_GRAY,
                    height = 50.dp,
                    fontSize = 18
                )
            }

            // Right Navigation Button
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 16.dp)
            ) {
                PixelButton(
                    text = ">",
                    onClick = {
                        currentIndex = if (currentIndex < urls.size - 1) currentIndex + 1 else 0
                    },
                    style = PixelButtonStyle.DARK_GRAY,
                    height = 50.dp,
                    fontSize = 18
                )
            }
        }

        // Bottom counter
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 20.dp)
        ) {
            Text(
                text = "${currentIndex + 1} / ${urls.size}",
                fontFamily = MinecraftFontFamily,
                fontSize = 16.sp,
                color = Color.White
            )
        }
    }
}
