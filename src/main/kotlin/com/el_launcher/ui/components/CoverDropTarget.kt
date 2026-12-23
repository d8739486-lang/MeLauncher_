package com.el_launcher.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragData
import androidx.compose.ui.draganddrop.dragData
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.el_launcher.service.ConfigService
import com.el_launcher.ui.theme.MinecraftFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URI
import java.util.UUID

@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
fun CoverDropArea(
    coverFile: File,
    contentDescription: String?,
    onCoverLoaded: (String) -> Unit,
    modifier: Modifier = Modifier,
    frameModifier: Modifier = Modifier,
    frameId: String = com.el_launcher.service.QuestService.selectedFrameId
) {
    val scope = rememberCoroutineScope()
    var isDragHover by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val hoverScale by animateFloatAsState(
        targetValue = if (isDragHover) 1.025f else 1f,
        animationSpec = tween(160)
    )

    val dropTarget = remember {
        object : DragAndDropTarget {
            override fun onStarted(event: DragAndDropEvent) {
                errorText = null
            }

            override fun onEntered(event: DragAndDropEvent) {
                isDragHover = true
            }

            override fun onExited(event: DragAndDropEvent) {
                isDragHover = false
            }

            override fun onEnded(event: DragAndDropEvent) {
                isDragHover = false
            }

            override fun onDrop(event: DragAndDropEvent): Boolean {
                isDragHover = false
                val data = event.dragData() as? DragData.FilesList ?: return false
                val firstPath = data.readFiles().firstOrNull() ?: return false
                val droppedFile = resolveDroppedFile(firstPath) ?: return false
                val ext = droppedFile.extension.lowercase()
                if (ext !in setOf("png", "jpg", "jpeg", "webp")) {
                    errorText = "Поддерживаются PNG, JPG, WEBP"
                    return false
                }

                isLoading = true
                errorText = null
                scope.launch {
                    val savedPath = withContext(Dispatchers.IO) {
                        try {
                            // Verify full-resolution image decodes cleanly before applying
                            droppedFile.inputStream().use { loadImageBitmap(it) }
                            val coversDir = File(ConfigService.dataDir, "covers").apply { mkdirs() }
                            val destFile = File(coversDir, "${UUID.randomUUID()}.$ext")
                            droppedFile.copyTo(destFile, overwrite = true)
                            destFile.absolutePath
                        } catch (_: Exception) {
                            null
                        }
                    }
                    isLoading = false
                    if (savedPath != null) {
                        onCoverLoaded(savedPath)
                    } else {
                        errorText = "Не удалось загрузить изображение"
                    }
                }
                return true
            }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = frameModifier
                .graphicsLayer {
                    scaleX = hoverScale
                    scaleY = hoverScale
                }
                .then(
                    if (isDragHover) Modifier.border(2.dp, com.el_launcher.ui.theme.themed(Color(0xFF88E042))) else Modifier
                )
                .dragAndDropTarget(
                    shouldStartDragAndDrop = { event -> event.dragData() is DragData.FilesList },
                    target = dropTarget
                ),
            contentAlignment = Alignment.Center
        ) {
            FramedCoverImage(
                coverFile = coverFile,
                contentDescription = contentDescription,
                frameId = frameId,
                modifier = Modifier.fillMaxWidth()
            )

            androidx.compose.animation.AnimatedVisibility(
                visible = isDragHover && !isLoading,
                enter = fadeIn(tween(140)),
                exit = fadeOut(tween(140)),
                modifier = Modifier.matchParentSize()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(com.el_launcher.ui.theme.themed(Color(0xB3141211))),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Отпустите изображение",
                        fontFamily = MinecraftFontFamily,
                        fontSize = 15.sp,
                        color = com.el_launcher.ui.theme.themed(Color(0xFF88E042))
                    )
                }
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = isLoading,
                enter = fadeIn(tween(140)),
                exit = fadeOut(tween(180)),
                modifier = Modifier.matchParentSize()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(com.el_launcher.ui.theme.themed(Color(0xCC141211)))
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    PixelIndeterminateProgressBar(
                        modifier = Modifier.fillMaxWidth(),
                        statusText = "Загрузка обложки..."
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))
        Text(
            text = errorText ?: "Можно просто перетащить изображение в это поле",
            fontFamily = MinecraftFontFamily,
            fontSize = 12.sp,
            color = if (errorText != null) Color(0xFFE05252) else com.el_launcher.ui.theme.themed(Color(0xFF9E958C))
        )
    }
}

private fun resolveDroppedFile(raw: String): File? {
    return try {
        if (raw.startsWith("file:", ignoreCase = true)) {
            File(URI(raw))
        } else {
            File(raw)
        }.takeIf { it.exists() && it.isFile }
    } catch (_: Exception) {
        val cleaned = raw.removePrefix("file://").removePrefix("file:")
        File(cleaned).takeIf { it.exists() && it.isFile }
    }
}
