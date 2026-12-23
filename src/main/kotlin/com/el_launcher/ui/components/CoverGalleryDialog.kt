package com.el_launcher.ui.components

import androidx.compose.animation.*
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.el_launcher.ui.theme.MinecraftTypography
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

data class PredefinedCover(
    val id: String,
    val name: String,
    val path: String
)

val GALLERY_COVERS = listOf(
    PredefinedCover("taiga", "Тайга", "covers/taiga.png"),
    PredefinedCover("desert", "Пустыня", "covers/desert.png"),
    PredefinedCover("ocean", "Коралловый океан", "covers/ocean.png"),
    PredefinedCover("lush_caves", "Пышные пещеры", "covers/lush_caves.png"),
    PredefinedCover("blank", "Чистый холст", "textures/blank_painting.png")
)

@Composable
fun CoverGalleryDialog(
    currentCoverPath: String,
    onSelectCover: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var currentIndex by remember {
        val found = GALLERY_COVERS.indexOfFirst { it.path == currentCoverPath }
        mutableStateOf(if (found >= 0) found else 0)
    }
    var slideDirection by remember { mutableStateOf(1) }
    var dragAccumulator by remember { mutableStateOf(0f) }

    val activeCover = GALLERY_COVERS[currentIndex]

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(com.el_launcher.ui.theme.themed(Color(0xD9000000)))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.Center
    ) {
        PixelPanel(
            modifier = Modifier
                .width(960.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            innerPadding = 26.dp
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Галерея обложек",
                    style = MinecraftTypography.Header.copy(fontSize = 24.sp)
                )

                Spacer(Modifier.height(18.dp))

                // Slide view with Left / Right Arrows + swipeable smooth AnimatedContent
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val canPrev = currentIndex > 0
                    val canNext = currentIndex < GALLERY_COVERS.lastIndex

                    PixelButton(
                        text = "<",
                        onClick = {
                            if (canPrev) {
                                slideDirection = -1
                                currentIndex--
                            }
                        },
                        enabled = canPrev,
                        height = 54.dp,
                        fontSize = 20,
                        style = if (canPrev) PixelButtonStyle.GRAY else PixelButtonStyle.DARK_GRAY,
                        horizontalPadding = 14.dp
                    )

                    Spacer(Modifier.width(14.dp))

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(380.dp)
                            .pointerInput(Unit) {
                                detectHorizontalDragGestures(
                                    onDragEnd = {
                                        if (dragAccumulator < -40f && currentIndex < GALLERY_COVERS.lastIndex) {
                                            slideDirection = 1
                                            currentIndex++
                                        } else if (dragAccumulator > 40f && currentIndex > 0) {
                                            slideDirection = -1
                                            currentIndex--
                                        }
                                        dragAccumulator = 0f
                                    },
                                    onDragCancel = { dragAccumulator = 0f },
                                    onHorizontalDrag = { change, dragAmount ->
                                        change.consume()
                                        dragAccumulator += dragAmount
                                    }
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        AnimatedContent(
                            targetState = currentIndex,
                            contentAlignment = Alignment.Center,
                            transitionSpec = {
                                if (slideDirection >= 0) {
                                    (slideInHorizontally(
                                        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                                        initialOffsetX = { fullWidth -> fullWidth }
                                    ) + fadeIn(tween(200))) togetherWith
                                    (slideOutHorizontally(
                                        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                                        targetOffsetX = { fullWidth -> -fullWidth }
                                    ) + fadeOut(tween(200)))
                                } else {
                                    (slideInHorizontally(
                                        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                                        initialOffsetX = { fullWidth -> -fullWidth }
                                    ) + fadeIn(tween(200))) togetherWith
                                    (slideOutHorizontally(
                                        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                                        targetOffsetX = { fullWidth -> fullWidth }
                                    ) + fadeOut(tween(200)))
                                }
                            }
                        ) { targetIndex ->
                            val item = GALLERY_COVERS[targetIndex]
                            FramedCoverImage(
                                coverFile = File(item.path),
                                contentDescription = item.name,
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .aspectRatio(520f / 296f)
                            )
                        }
                    }

                    Spacer(Modifier.width(14.dp))

                    PixelButton(
                        text = ">",
                        onClick = {
                            if (canNext) {
                                slideDirection = 1
                                currentIndex++
                            }
                        },
                        enabled = canNext,
                        height = 54.dp,
                        fontSize = 20,
                        style = if (canNext) PixelButtonStyle.GRAY else PixelButtonStyle.DARK_GRAY,
                        horizontalPadding = 14.dp
                    )
                }

                Spacer(Modifier.height(14.dp))

                // Cover title & slide counter
                Text(
                    text = "${activeCover.name}  (${currentIndex + 1} / ${GALLERY_COVERS.size})",
                    style = MinecraftTypography.SubHeader.copy(fontSize = 18.sp, color = Color(0xFFFFAF4A))
                )

                Spacer(Modifier.height(20.dp))

                // Actions row: "Свой файл...", "Отмена", "Выбрать"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PixelButton(
                        text = "Свой файл...",
                        onClick = {
                            val file = com.el_launcher.util.PlatformUtils.chooseFile(
                                title = "Выбор обложки",
                                filterExtensions = listOf("png", "jpg", "jpeg")
                            )
                            if (file != null) {
                                val coversDir = File(com.el_launcher.service.ConfigService.dataDir, "covers").apply { mkdirs() }
                                val ext = file.extension.lowercase().ifBlank { "png" }
                                val dest = File(coversDir, "${java.util.UUID.randomUUID()}.$ext")
                                try {
                                    file.copyTo(dest, overwrite = true)
                                    onSelectCover(dest.absolutePath)
                                } catch (_: Exception) {
                                    onSelectCover(file.absolutePath)
                                }
                            }
                        },
                        height = 42.dp,
                        fontSize = 14,
                        style = PixelButtonStyle.GRAY
                    )

                    Row {
                        PixelButton(
                            text = "Отмена",
                            onClick = onDismiss,
                            height = 42.dp,
                            fontSize = 15,
                            style = PixelButtonStyle.GRAY
                        )
                        Spacer(Modifier.width(10.dp))
                        PixelButton(
                            text = "Выбрать",
                            onClick = { onSelectCover(activeCover.path) },
                            height = 42.dp,
                            fontSize = 15,
                            style = PixelButtonStyle.GREEN
                        )
                    }
                }
            }
        }
    }
}

