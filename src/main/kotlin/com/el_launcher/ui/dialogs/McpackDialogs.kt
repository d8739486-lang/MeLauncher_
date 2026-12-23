package com.el_launcher.ui.dialogs

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.el_launcher.model.Instance
import com.el_launcher.service.McpackPreview
import com.el_launcher.service.McpackService
import com.el_launcher.ui.components.PixelButton
import com.el_launcher.ui.components.PixelButtonStyle
import com.el_launcher.ui.components.PixelPanel
import com.el_launcher.ui.components.PixelTextField
import com.el_launcher.ui.theme.MinecraftFontFamily
import com.el_launcher.util.PlatformUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URI

private fun resolveDroppedMcpack(raw: String): File? {
    val trimmed = raw.trim()
    return try {
        if (trimmed.startsWith("file:", ignoreCase = true)) File(URI(trimmed)) else File(trimmed)
    } catch (_: Exception) {
        File(trimmed.removePrefix("file://").removePrefix("file:"))
    }?.takeIf { it.exists() && it.isFile }
}

private fun findQuickMcpacks(): List<File> {
    val home = File(System.getProperty("user.home"))
    val dirs = listOf(
        File(home, "Desktop"),
        File(home, "Рабочий стол"),
        File(home, "Downloads"),
        File(home, "Загрузки")
    ).distinctBy { it.absolutePath }
    return dirs.flatMap { dir ->
        if (dir.exists() && dir.isDirectory) {
            dir.listFiles { f -> f.isFile && f.extension.equals("mcpack", ignoreCase = true) }?.toList() ?: emptyList()
        } else emptyList()
    }.distinctBy { it.absolutePath }.sortedByDescending { it.lastModified() }.take(8)
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
fun McpackImportDialog(
    instance: Instance,
    onDismiss: () -> Unit,
    onImportStarted: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    var isDragHover by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<McpackPreview?>(null) }
    val quickFiles = remember { findQuickMcpacks() }

    fun loadFile(file: File) {
        if (!file.extension.equals("mcpack", ignoreCase = true)) {
            errorText = "Нужен файл .mcpack"
            return
        }
        errorText = null
        scope.launch {
            val loaded = withContext(Dispatchers.IO) { McpackService.inspectMcpack(file) }
            if (loaded.manifest == null) {
                errorText = "Неверный формат .mcpack"
            } else {
                preview = loaded
            }
        }
    }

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
                val file = resolveDroppedMcpack(firstPath) ?: return false
                loadFile(file)
                return true
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(com.el_launcher.ui.theme.themed(Color(0xD90D0C0B)))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.Center
    ) {
        PixelPanel(
            modifier = Modifier
                .width(640.dp)
                .wrapContentHeight()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            innerPadding = 24.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Импорт (.mcpack)",
                        fontFamily = MinecraftFontFamily,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    PixelButton(
                        text = "X",
                        onClick = onDismiss,
                        style = PixelButtonStyle.GRAY,
                        height = 36.dp,
                        fontSize = 14
                    )
                }

                Spacer(Modifier.height(14.dp))

                // Drop zone + cover preview (no frame)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                        .background(com.el_launcher.ui.theme.themed(Color(0xFF191715)))
                        .border(
                            width = 2.dp,
                            color = if (isDragHover) com.el_launcher.ui.theme.themed(Color(0xFF88E042)) else com.el_launcher.ui.theme.themed(Color(0xFF3E3935))
                        )
                        .dragAndDropTarget(
                            shouldStartDragAndDrop = { event -> event.dragData() is DragData.FilesList },
                            target = dropTarget
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    val currentPreview = preview
                    if (currentPreview == null) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = "Перетащите файл .mcpack сюда",
                                fontFamily = MinecraftFontFamily,
                                fontSize = 15.sp,
                                color = Color(0xFFCCCCCC)
                            )
                            Spacer(Modifier.height(12.dp))
                            PixelButton(
                                text = "Выбрать файл",
                                onClick = {
                                    val desktop = File(System.getProperty("user.home"), "Desktop").takeIf { it.exists() }
                                        ?: File(System.getProperty("user.home"), "Рабочий стол").takeIf { it.exists() }
                                    val chosen = PlatformUtils.chooseFile("Выбор .mcpack", desktop, listOf("mcpack"))
                                    if (chosen != null) loadFile(chosen)
                                },
                                style = PixelButtonStyle.BLUE,
                                height = 40.dp,
                                fontSize = 14,
                                horizontalPadding = 18.dp
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxSize().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(240.dp)
                                    .fillMaxHeight()
                                    .background(com.el_launcher.ui.theme.themed(Color(0xFF12100F))),
                                contentAlignment = Alignment.Center
                            ) {
                                if (currentPreview.coverBitmap != null) {
                                    Image(
                                        bitmap = currentPreview.coverBitmap,
                                        contentDescription = currentPreview.manifest?.name ?: "",
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop,
                                        filterQuality = FilterQuality.High
                                    )
                                }
                            }
                            Spacer(Modifier.width(16.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = currentPreview.manifest?.name ?: currentPreview.file.nameWithoutExtension,
                                    fontFamily = MinecraftFontFamily,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "${currentPreview.manifest?.gameVersion ?: ""} • ${currentPreview.manifest?.loader ?: ""}",
                                    fontFamily = MinecraftFontFamily,
                                    fontSize = 13.sp,
                                    color = Color(0xFFAAAAAA)
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Файлов: ${currentPreview.manifest?.projects?.size ?: 0}",
                                    fontFamily = MinecraftFontFamily,
                                    fontSize = 13.sp,
                                    color = com.el_launcher.ui.theme.themed(Color(0xFF88837E))
                                )
                                Spacer(Modifier.height(12.dp))
                                PixelButton(
                                    text = "Другой файл",
                                    onClick = { preview = null },
                                    style = PixelButtonStyle.GRAY,
                                    height = 34.dp,
                                    fontSize = 13
                                )
                            }
                        }
                    }
                }

                if (quickFiles.isNotEmpty() && preview == null) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Найдено на Рабочем столе / в Загрузках:",
                        fontFamily = MinecraftFontFamily,
                        fontSize = 13.sp,
                        color = Color(0xFFAAAAAA)
                    )
                    Spacer(Modifier.height(6.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 120.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        quickFiles.forEach { f ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(com.el_launcher.ui.theme.themed(Color(0xFF201D1B)))
                                    .border(1.dp, com.el_launcher.ui.theme.themed(Color(0xFF36322E)))
                                    .clickable { loadFile(f) }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = f.name,
                                    fontFamily = MinecraftFontFamily,
                                    fontSize = 13.sp,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = f.parentFile?.name ?: "",
                                    fontFamily = MinecraftFontFamily,
                                    fontSize = 12.sp,
                                    color = com.el_launcher.ui.theme.themed(Color(0xFF88837E))
                                )
                            }
                        }
                    }
                }

                if (errorText != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = errorText!!,
                        fontFamily = MinecraftFontFamily,
                        fontSize = 13.sp,
                        color = Color(0xFFFF5555)
                    )
                }

                Spacer(Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    PixelButton(
                        text = "Отмена",
                        onClick = onDismiss,
                        style = PixelButtonStyle.GRAY,
                        height = 40.dp,
                        fontSize = 14
                    )
                    Spacer(Modifier.width(10.dp))
                    PixelButton(
                        text = "Импортировать",
                        onClick = {
                            val target = preview?.file ?: return@PixelButton
                            McpackService.startImportMcpack(instance, target) {
                                onImportStarted()
                            }
                            onDismiss()
                        },
                        enabled = preview != null,
                        style = PixelButtonStyle.GREEN,
                        height = 40.dp,
                        fontSize = 14
                    )
                }
            }
        }
    }
}

@Composable
fun McpackExportDialog(
    instance: Instance,
    onDismiss: () -> Unit
) {
    val home = File(System.getProperty("user.home"))
    val desktopDir = remember {
        File(home, "Desktop").takeIf { it.exists() }
            ?: File(home, "Рабочий стол").takeIf { it.exists() }
            ?: home
    }
    val downloadsDir = remember {
        File(home, "Downloads").takeIf { it.exists() }
            ?: File(home, "Загрузки").takeIf { it.exists() }
            ?: home
    }

    var fileName by remember { mutableStateOf("${instance.name}.mcpack") }
    var targetDir by remember { mutableStateOf(desktopDir) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(com.el_launcher.ui.theme.themed(Color(0xD90D0C0B)))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.Center
    ) {
        PixelPanel(
            modifier = Modifier
                .width(560.dp)
                .wrapContentHeight()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            innerPadding = 24.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Экспорт (.mcpack)",
                        fontFamily = MinecraftFontFamily,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    PixelButton(
                        text = "X",
                        onClick = onDismiss,
                        style = PixelButtonStyle.GRAY,
                        height = 36.dp,
                        fontSize = 14
                    )
                }

                Spacer(Modifier.height(14.dp))

                Text(
                    text = "Имя файла:",
                    fontFamily = MinecraftFontFamily,
                    fontSize = 14.sp,
                    color = Color(0xFFCCCCCC)
                )
                Spacer(Modifier.height(6.dp))
                PixelTextField(
                    value = fileName,
                    onValueChange = {
                        fileName = it
                        statusText = null
                    },
                    placeholder = "${instance.name}.mcpack",
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(14.dp))

                Text(
                    text = "Папка: ${targetDir.absolutePath}",
                    fontFamily = MinecraftFontFamily,
                    fontSize = 13.sp,
                    color = Color(0xFFAAAAAA),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PixelButton(
                        text = "Рабочий стол",
                        onClick = { targetDir = desktopDir },
                        style = if (targetDir.absolutePath == desktopDir.absolutePath) PixelButtonStyle.GREEN else PixelButtonStyle.GRAY,
                        height = 36.dp,
                        fontSize = 13,
                        modifier = Modifier.weight(1f)
                    )
                    PixelButton(
                        text = "Загрузки",
                        onClick = { targetDir = downloadsDir },
                        style = if (targetDir.absolutePath == downloadsDir.absolutePath) PixelButtonStyle.GREEN else PixelButtonStyle.GRAY,
                        height = 36.dp,
                        fontSize = 13,
                        modifier = Modifier.weight(1f)
                    )
                    PixelButton(
                        text = "Выбрать...",
                        onClick = {
                            val chosen = PlatformUtils.chooseDirectory("Папка для сохранения", targetDir)
                            if (chosen != null) targetDir = chosen
                        },
                        style = PixelButtonStyle.BLUE,
                        height = 36.dp,
                        fontSize = 13,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (statusText != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = statusText!!,
                        fontFamily = MinecraftFontFamily,
                        fontSize = 13.sp,
                        color = if (isError) Color(0xFFFF5555) else com.el_launcher.ui.theme.themed(Color(0xFF88E042))
                    )
                }

                Spacer(Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    PixelButton(
                        text = "Отмена",
                        onClick = onDismiss,
                        style = PixelButtonStyle.GRAY,
                        height = 40.dp,
                        fontSize = 14
                    )
                    Spacer(Modifier.width(10.dp))
                    PixelButton(
                        text = "Экспортировать",
                        onClick = {
                            val clean = fileName.trim().ifEmpty { instance.name }
                            val finalName = if (clean.endsWith(".mcpack", ignoreCase = true)) clean else "$clean.mcpack"
                            val outFile = File(targetDir, finalName)
                            val res = McpackService.exportMcpack(instance, outFile)
                            if (res.isSuccess) {
                                isError = false
                                statusText = "Сохранено: ${outFile.absolutePath}"
                            } else {
                                isError = true
                                statusText = "Ошибка: ${res.exceptionOrNull()?.message ?: "не удалось сохранить"}"
                            }
                        },
                        style = PixelButtonStyle.GREEN,
                        height = 40.dp,
                        fontSize = 14
                    )
                }
            }
        }
    }
}
