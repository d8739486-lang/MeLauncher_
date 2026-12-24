package com.melauncher.ui.dialogs

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.melauncher.service.ConfigService
import com.melauncher.service.JavaService
import com.melauncher.ui.components.*
import com.melauncher.ui.theme.MinecraftFontFamily
import com.melauncher.ui.theme.MinecraftTypography
import com.melauncher.util.PlatformUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

@Composable
fun SettingsDialog(
    onDismiss: () -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    var config by remember { mutableStateOf(ConfigService.config) }
    var isContentVisible by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        isContentVisible = true
    }

    var selectedTab by remember { mutableStateOf("Java") }

    // Memory settings
    val totalRamMb = remember { JavaService.getTotalSystemMemoryMb() }
    val safeMaxRamMb = remember(totalRamMb) { (totalRamMb - 1536).coerceAtLeast(1024) }
    val dangerRamThresholdMb = remember(totalRamMb) { (totalRamMb - 2560).coerceAtLeast(1024) }
    var allocatedRamMb by remember { mutableStateOf(config.allocatedMemoryMb.coerceIn(1024, safeMaxRamMb)) }
    var showRamDangerDialog by remember { mutableStateOf(false) }
    var ramConfirmSeconds by remember { mutableStateOf(10) }

    LaunchedEffect(showRamDangerDialog) {
        if (showRamDangerDialog) {
            ramConfirmSeconds = 10
            while (ramConfirmSeconds > 0) {
                delay(1000)
                ramConfirmSeconds--
            }
        }
    }

    // Java settings
    var autoJava by remember { mutableStateOf(config.autoJava) }
    var customJavaPath by remember { mutableStateOf(config.javaPath ?: "") }
    var jvmArgs by remember { mutableStateOf(config.jvmArgs) }
    var closeOnLaunch by remember { mutableStateOf(config.closeOnLaunch) }
    var autoOpenConsole by remember { mutableStateOf(config.autoOpenConsole) }
    var enableDiscordRpc by remember { mutableStateOf(config.enableDiscordRpc) }

    // Window Resolution
    var startFullscreen by remember { mutableStateOf(config.startFullscreen) }
    var windowWidth by remember { mutableStateOf(config.windowWidth.toString()) }
    var windowHeight by remember { mutableStateOf(config.windowHeight.toString()) }

    // Folder paths
    var customInstancesDir by remember { mutableStateOf(config.customInstancesDir ?: "") }
    var cacheCleanStatus by remember { mutableStateOf<String?>(null) }

    var refreshJavaTrigger by remember { mutableStateOf(0) }
    val javaInstallations = remember(refreshJavaTrigger) {
        JavaService.getDetectedJavaInstallations()
    }

    val missingMojangVersions = remember(javaInstallations) {
        listOf(21, 17, 8).filter { ver ->
            javaInstallations.none { it.majorVersion == ver && it.isInstalled && !it.isSystem }
        }
    }

    val isDownloadingJava = JavaService.isDownloading
    val downloadJavaProgress = JavaService.downloadProgress
    val downloadJavaStatusText = JavaService.downloadStatusText
    val downloadingMajor = JavaService.downloadingMajorVersion

    fun forceSaveAndClose() {
        val w = windowWidth.toIntOrNull() ?: 925
        val h = windowHeight.toIntOrNull() ?: 530

        ConfigService.updateSettings(
            allocatedMemoryMb = allocatedRamMb,
            javaPath = if (customJavaPath.isNotBlank()) customJavaPath.trim() else null,
            autoJava = autoJava,
            closeOnLaunch = closeOnLaunch,
            jvmArgs = jvmArgs.trim(),
            windowWidth = w,
            windowHeight = h,
            startFullscreen = startFullscreen,
            autoOpenConsole = autoOpenConsole,
            customInstancesDir = if (customInstancesDir.isNotBlank()) customInstancesDir.trim() else null,
            enableDiscordRpc = enableDiscordRpc
        )
        com.melauncher.service.DiscordRpcService.setEnabled(enableDiscordRpc)

        isContentVisible = false
        coroutineScope.launch {
            delay(140)
            onDismiss()
        }
    }

    fun saveAndClose() {
        if (allocatedRamMb >= dangerRamThresholdMb && totalRamMb > 2048) {
            showRamDangerDialog = true
        } else {
            forceSaveAndClose()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(com.melauncher.ui.theme.themed(Color(0xD90D0C0B)))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { saveAndClose() }
            ),
        contentAlignment = Alignment.Center
    ) {
        AnimatedVisibility(
            visible = isContentVisible,
            enter = fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.94f),
            exit = fadeOut(tween(130)) + scaleOut(tween(130), targetScale = 0.94f)
        ) {
            PixelPanel(
                modifier = Modifier
                    .width(920.dp)
                    .height(740.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    ),
                innerPadding = 20.dp,
                backgroundColor = com.melauncher.ui.theme.themed(Color(0xFF221F1D)),
                borderColor = com.melauncher.ui.theme.themed(Color(0xFF0F0E0D)),
                bevelLight = com.melauncher.ui.theme.themed(Color(0xFF48423E)),
                bevelDark = com.melauncher.ui.theme.themed(Color(0xFF48423E)),
                borderWidth = 3.dp,
                bevelWidth = 3.dp
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Header Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Настройки",
                            style = MinecraftTypography.Header.copy(
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        )

                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .background(com.melauncher.ui.theme.themed(Color(0xFF33302C)))
                                .border(2.dp, com.melauncher.ui.theme.themed(Color(0xFF141211)))
                                .pointerHoverIcon(PointerIcon.Hand)
                                .clickable { saveAndClose() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Закрыть",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    // Main Content Body: Sidebar tabs (left) + Tab content (right)
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        // Left navigation tabs
                        Column(
                            modifier = Modifier
                                .width(185.dp)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val navTabs = listOf(
                                "Java" to "Java и запуск",
                                "Память" to "Память (ОЗУ)",
                                "Экран" to "Разрешение",
                                "Папки" to "Папки и файлы",
                                "Перенос" to "Перенос данных",
                                "О программе" to "О программе"
                            )

                            navTabs.forEach { (tabKey, title) ->
                                val isSel = selectedTab == tabKey
                                PixelButton(
                                    text = title,
                                    onClick = { selectedTab = tabKey },
                                    style = if (isSel) PixelButtonStyle.AMBER else PixelButtonStyle.DARK_GRAY,
                                    height = 42.dp,
                                    fontSize = 14,
                                    horizontalPadding = 12.dp,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }

                        Spacer(Modifier.width(16.dp))

                        // Vertical divider line
                        Box(
                            modifier = Modifier
                                .width(2.dp)
                                .fillMaxHeight()
                                .background(com.melauncher.ui.theme.themed(Color(0xFF38332F)))
                        )

                        Spacer(Modifier.width(16.dp))

                        // Right Content Area
                        val tabScrollState = rememberScrollState()
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .verticalScroll(tabScrollState)
                        ) {
                            when (selectedTab) {
                                "Java" -> {
                                    Text(
                                        text = "Выбор Java:",
                                        style = MinecraftTypography.Caption.copy(
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                    )
                                    Spacer(Modifier.height(6.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        PixelButton(
                                            text = "Автоматически",
                                            onClick = { autoJava = true },
                                            style = if (autoJava) PixelButtonStyle.GREEN else PixelButtonStyle.DARK_GRAY,
                                            height = 38.dp,
                                            fontSize = 13,
                                            modifier = Modifier.weight(1f)
                                        )
                                        PixelButton(
                                            text = "Фиксированная Java",
                                            onClick = { autoJava = false },
                                            style = if (!autoJava) PixelButtonStyle.GREEN else PixelButtonStyle.DARK_GRAY,
                                            height = 38.dp,
                                            fontSize = 13,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }

                                    Spacer(Modifier.height(12.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = if (autoJava) "Доступные версии Java:" else "Выберите используемую версию:",
                                            style = MinecraftTypography.Caption.copy(
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFFD4CEC7)
                                            )
                                        )

                                        if (missingMojangVersions.isNotEmpty() && !isDownloadingJava) {
                                            PixelButton(
                                                text = "Скачать все (${missingMojangVersions.size})",
                                                onClick = {
                                                    coroutineScope.launch {
                                                        JavaService.downloadAllMissing(missingMojangVersions)
                                                        refreshJavaTrigger++
                                                    }
                                                },
                                                style = PixelButtonStyle.AMBER,
                                                height = 32.dp,
                                                fontSize = 12,
                                                horizontalPadding = 10.dp
                                            )
                                        }
                                    }

                                    Spacer(Modifier.height(8.dp))

                                    // List of Java Runtimes (21, 17, 8, and System)
                                    javaInstallations.forEach { install ->
                                        val isCurrentCustom = !autoJava && customJavaPath == install.path && install.path.isNotBlank()

                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 52.dp)
                                                .background(if (isCurrentCustom) com.melauncher.ui.theme.themed(Color(0xFF2E2A26)) else com.melauncher.ui.theme.themed(Color(0xFF1B1816)))
                                                .border(1.dp, if (isCurrentCustom) Color(0xFFFFAF4A) else com.melauncher.ui.theme.themed(Color(0xFF38332F)))
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = install.name,
                                                    style = TextStyle(
                                                        fontFamily = MinecraftFontFamily,
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color.White
                                                    )
                                                )
                                                Spacer(Modifier.height(2.dp))
                                                Text(
                                                    text = if (install.isInstalled) install.path else "Не установлена",
                                                    style = TextStyle(
                                                        fontFamily = MinecraftFontFamily,
                                                        fontSize = 11.sp,
                                                        color = if (install.isInstalled) com.melauncher.ui.theme.themed(Color(0xFF88E042)) else Color(0xFFFF6666)
                                                    )
                                                )
                                            }

                                            Spacer(Modifier.width(10.dp))

                                            if (!install.isInstalled) {
                                                val isThisDownloading = isDownloadingJava && downloadingMajor == install.majorVersion
                                                PixelButton(
                                                    text = if (isThisDownloading) "Загрузка..." else "Скачать",
                                                    onClick = {
                                                        coroutineScope.launch {
                                                            JavaService.downloadJava(install.majorVersion)
                                                            refreshJavaTrigger++
                                                        }
                                                    },
                                                    enabled = !isDownloadingJava,
                                                    style = PixelButtonStyle.AMBER,
                                                    height = 32.dp,
                                                    fontSize = 12,
                                                    horizontalPadding = 12.dp
                                                )
                                            } else if (!autoJava) {
                                                PixelButton(
                                                    text = if (isCurrentCustom) "Выбрано" else "Выбрать",
                                                    onClick = { customJavaPath = install.path },
                                                    style = if (isCurrentCustom) PixelButtonStyle.GREEN else PixelButtonStyle.DARK_GRAY,
                                                    height = 32.dp,
                                                    fontSize = 12,
                                                    horizontalPadding = 12.dp
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(6.dp))
                                    }

                                    // Java Download Progress Bar if active
                                    AnimatedVisibility(visible = isDownloadingJava) {
                                        Column(modifier = Modifier.padding(vertical = 6.dp)) {
                                            PixelProgressBar(
                                                progress = downloadJavaProgress,
                                                statusText = downloadJavaStatusText,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }

                                    Spacer(Modifier.height(10.dp))

                                    // Custom Java Path Input
                                    Text(
                                        text = "Свой путь к Java:",
                                        style = MinecraftTypography.Caption.copy(
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFFD4CEC7)
                                        )
                                    )
                                    Spacer(Modifier.height(4.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        val isWin = System.getProperty("os.name").lowercase().contains("win")
                                        val javaPlaceholder = if (isWin) "Путь к java.exe" else "Путь к java"
                                        val javaInitialDir = if (isWin) {
                                            listOf(
                                                File(System.getProperty("java.home") ?: "", "bin"),
                                                File("C:\\Program Files\\Java"),
                                                File("C:\\Program Files\\Eclipse Adoptium"),
                                                File(System.getProperty("user.home") ?: "")
                                            ).firstOrNull { it.exists() }
                                        } else {
                                            File("/usr/bin").takeIf { it.exists() }
                                        }

                                        PixelTextField(
                                            value = customJavaPath,
                                            onValueChange = {
                                                customJavaPath = it
                                                if (it.isNotBlank()) autoJava = false
                                            },
                                            placeholder = javaPlaceholder,
                                            modifier = Modifier.weight(1f)
                                        )

                                        PixelButton(
                                            text = "Обзор...",
                                            onClick = {
                                                val file = PlatformUtils.chooseFile(
                                                    if (isWin) "Выберите файл java.exe" else "Выберите файл java",
                                                    javaInitialDir
                                                )
                                                if (file != null) {
                                                    customJavaPath = file.absolutePath
                                                    autoJava = false
                                                }
                                            },
                                            style = PixelButtonStyle.GRAY,
                                            height = 40.dp,
                                            fontSize = 13,
                                            horizontalPadding = 12.dp
                                        )
                                    }

                                    Spacer(Modifier.height(12.dp))

                                    // JVM Arguments Section
                                    Text(
                                        text = "Параметры запуска JVM:",
                                        style = MinecraftTypography.Caption.copy(
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFFD4CEC7)
                                        )
                                    )
                                    Spacer(Modifier.height(4.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        PixelTextField(
                                            value = jvmArgs,
                                            onValueChange = { jvmArgs = it },
                                            placeholder = "-XX:+UseG1GC",
                                            modifier = Modifier.weight(1f)
                                        )

                                        PixelButton(
                                            text = "Сброс",
                                            onClick = { jvmArgs = "-XX:+UseG1GC" },
                                            style = PixelButtonStyle.DARK_GRAY,
                                            height = 40.dp,
                                            fontSize = 13,
                                            horizontalPadding = 12.dp
                                        )
                                    }

                                    Spacer(Modifier.height(12.dp))

                                    // Options: Close on launch & Console auto-open
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        PixelButton(
                                            text = if (closeOnLaunch) "Закрывать лаунчер" else "Оставлять открытым",
                                            onClick = { closeOnLaunch = !closeOnLaunch },
                                            style = if (closeOnLaunch) PixelButtonStyle.AMBER else PixelButtonStyle.DARK_GRAY,
                                            height = 36.dp,
                                            fontSize = 12,
                                            modifier = Modifier.weight(1f)
                                        )
                                        PixelButton(
                                            text = if (autoOpenConsole) "Консоль: при запуске" else "Консоль: при ошибке",
                                            onClick = { autoOpenConsole = !autoOpenConsole },
                                            style = if (autoOpenConsole) PixelButtonStyle.GREEN else PixelButtonStyle.DARK_GRAY,
                                            height = 36.dp,
                                            fontSize = 12,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    Spacer(Modifier.height(10.dp))
                                    PixelButton(
                                        text = if (enableDiscordRpc) "Discord RPC: включён" else "Discord RPC: выключен",
                                        onClick = { enableDiscordRpc = !enableDiscordRpc },
                                        style = if (enableDiscordRpc) PixelButtonStyle.GREEN else PixelButtonStyle.DARK_GRAY,
                                        height = 36.dp,
                                        fontSize = 12,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                "Память" -> {
                                    Text(
                                        text = "Выделение оперативной памяти (ОЗУ):",
                                        style = MinecraftTypography.Caption.copy(
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                    )
                                    Spacer(Modifier.height(6.dp))

                                    val allocatedGb = String.format("%.1f", allocatedRamMb / 1024.0)
                                    val totalGb = String.format("%.1f", totalRamMb / 1024.0)

                                    Text(
                                        text = "$allocatedRamMb МБ ($allocatedGb ГБ) из $totalRamMb МБ ($totalGb ГБ)",
                                        style = MinecraftTypography.Header.copy(
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = com.melauncher.ui.theme.themed(Color(0xFF88E042))
                                        )
                                    )

                                    Spacer(Modifier.height(14.dp))

                                    // Authentic Minecraft-style Pixel Slider
                                    PixelSlider(
                                        value = allocatedRamMb.toFloat(),
                                        onValueChange = { newVal ->
                                            allocatedRamMb = newVal.toInt().coerceIn(1024, safeMaxRamMb)
                                        },
                                        valueRange = 1024f..safeMaxRamMb.toFloat(),
                                        step = 512f,
                                        trackHeight = 24.dp,
                                        thumbWidth = 22.dp,
                                        thumbHeight = 34.dp
                                    )

                                    if (allocatedRamMb >= dangerRamThresholdMb && totalRamMb > 2048) {
                                        Spacer(Modifier.height(10.dp))
                                        Text(
                                            text = "Внимание: выделено слишком много ОЗУ. Системе может не хватить памяти, что приведёт к зависанию или крашу ПК.",
                                            color = Color(0xFFFF5555),
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }

                                    Spacer(Modifier.height(18.dp))

                                    // Quick presets
                                    Text(
                                        text = "Быстрый выбор объёма:",
                                        style = MinecraftTypography.Caption.copy(fontSize = 13.sp, color = Color(0xFFAAAAAA))
                                    )
                                    Spacer(Modifier.height(6.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        listOf(2048 to "2 ГБ", 4096 to "4 ГБ", 6144 to "6 ГБ", 8192 to "8 ГБ", 12288 to "12 ГБ").forEach { (mb, label) ->
                                            if (mb <= safeMaxRamMb) {
                                                val isSel = allocatedRamMb == mb
                                                PixelButton(
                                                    text = label,
                                                    onClick = { allocatedRamMb = mb },
                                                    style = if (isSel) PixelButtonStyle.GREEN else PixelButtonStyle.DARK_GRAY,
                                                    height = 36.dp,
                                                    fontSize = 13,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                    }

                                    Spacer(Modifier.height(16.dp))

                                    Text(
                                        text = "Рекомендация: 4096 МБ для стандартной игры, 6144–8192 МБ для сборок с модами.",
                                        style = TextStyle(
                                            fontFamily = MinecraftFontFamily,
                                            fontSize = 13.sp,
                                            color = com.melauncher.ui.theme.themed(Color(0xFF8C8680))
                                        )
                                    )
                                }

                                "Экран" -> {
                                    Text(
                                        text = "Масштаб интерфейса:",
                                        style = MinecraftTypography.Caption.copy(
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    val currentScale = ConfigService.uiScaleState
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f).forEach { scale ->
                                            val isSelected = kotlin.math.abs(currentScale - scale) < 0.02f
                                            val label = if (scale == 1.0f) "1.0x" else "${scale}x"
                                            PixelButton(
                                                text = label,
                                                onClick = { ConfigService.updateUiScale(scale) },
                                                style = if (isSelected) PixelButtonStyle.GREEN else PixelButtonStyle.DARK_GRAY,
                                                height = 36.dp,
                                                fontSize = 12,
                                                horizontalPadding = 6.dp,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }

                                    Spacer(Modifier.height(18.dp))

                                    Text(
                                        text = "Разрешение окна игры:",
                                        style = MinecraftTypography.Caption.copy(
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                    )
                                    Spacer(Modifier.height(8.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        PixelButton(
                                            text = "Оконный режим",
                                            onClick = { startFullscreen = false },
                                            style = if (!startFullscreen) PixelButtonStyle.GREEN else PixelButtonStyle.DARK_GRAY,
                                            height = 38.dp,
                                            fontSize = 13,
                                            modifier = Modifier.weight(1f)
                                        )
                                        PixelButton(
                                            text = "Полноэкранный",
                                            onClick = { startFullscreen = true },
                                            style = if (startFullscreen) PixelButtonStyle.GREEN else PixelButtonStyle.DARK_GRAY,
                                            height = 38.dp,
                                            fontSize = 13,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }

                                    Spacer(Modifier.height(14.dp))

                                    if (!startFullscreen) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "Ширина:",
                                                    style = MinecraftTypography.Caption.copy(fontSize = 12.sp, color = Color(0xFFAAAAAA))
                                                )
                                                Spacer(Modifier.height(4.dp))
                                                PixelTextField(
                                                    value = windowWidth,
                                                    onValueChange = { windowWidth = it.filter { ch -> ch.isDigit() } },
                                                    placeholder = "925"
                                                )
                                            }

                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "Высота:",
                                                    style = MinecraftTypography.Caption.copy(fontSize = 12.sp, color = Color(0xFFAAAAAA))
                                                )
                                                Spacer(Modifier.height(4.dp))
                                                PixelTextField(
                                                    value = windowHeight,
                                                    onValueChange = { windowHeight = it.filter { ch -> ch.isDigit() } },
                                                    placeholder = "530"
                                                )
                                            }
                                        }

                                        Spacer(Modifier.height(14.dp))

                                        Text(
                                            text = "Пресеты:",
                                            style = MinecraftTypography.Caption.copy(fontSize = 12.sp, color = Color(0xFFAAAAAA))
                                        )
                                        Spacer(Modifier.height(6.dp))

                                        val presets = listOf(
                                            854 to 480,
                                            1024 to 600,
                                            1280 to 720,
                                            1600 to 900,
                                            1920 to 1080,
                                            2560 to 1440,
                                            3840 to 2160,
                                            7680 to 4320
                                        )
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            presets.chunked(4).forEach { rowPresets ->
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    rowPresets.forEach { (w, h) ->
                                                        PixelButton(
                                                            text = "${w}x${h}",
                                                            onClick = {
                                                                windowWidth = w.toString()
                                                                windowHeight = h.toString()
                                                            },
                                                            style = if (windowWidth == w.toString() && windowHeight == h.toString()) PixelButtonStyle.AMBER else PixelButtonStyle.DARK_GRAY,
                                                            height = 34.dp,
                                                            fontSize = 11,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                    }
                                                    repeat(4 - rowPresets.size) {
                                                        Spacer(Modifier.weight(1f))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                "Папки" -> {
                                    Text(
                                        text = "Расположение файлов:",
                                        style = MinecraftTypography.Caption.copy(
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                    )
                                    Spacer(Modifier.height(10.dp))

                                    val effectiveInstancesDir = if (customInstancesDir.isNotBlank()) File(customInstancesDir) else ConfigService.instancesDir
                                    val folderItems = listOf(
                                        "Корневая папка лаунчера" to ConfigService.dataDir,
                                        "Папка со сборками" to effectiveInstancesDir,
                                        "Папка версий" to File(ConfigService.dataDir, "versions")
                                    )

                                    folderItems.forEach { (name, folder) ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(com.melauncher.ui.theme.themed(Color(0xFF1B1816)))
                                                .border(1.dp, com.melauncher.ui.theme.themed(Color(0xFF38332F)))
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = name,
                                                    style = TextStyle(
                                                        fontFamily = MinecraftFontFamily,
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color.White
                                                    )
                                                )
                                                Spacer(Modifier.height(2.dp))
                                                Text(
                                                    text = folder.absolutePath,
                                                    style = TextStyle(
                                                        fontFamily = MinecraftFontFamily,
                                                        fontSize = 11.sp,
                                                        color = Color(0xFFAAAAAA)
                                                    )
                                                )
                                            }

                                            Spacer(Modifier.width(10.dp))

                                            PixelButton(
                                                text = "Открыть",
                                                onClick = {
                                                    folder.mkdirs()
                                                    PlatformUtils.openFolder(folder)
                                                },
                                                style = PixelButtonStyle.GRAY,
                                                height = 32.dp,
                                                fontSize = 12,
                                                horizontalPadding = 10.dp
                                            )
                                        }
                                        Spacer(Modifier.height(6.dp))
                                    }

                                    Spacer(Modifier.height(8.dp))

                                    // Custom Instances Directory path
                                    Text(
                                        text = "Своя папка для хранения сборок:",
                                        style = MinecraftTypography.Caption.copy(
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFFD4CEC7)
                                        )
                                    )
                                    Spacer(Modifier.height(4.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        PixelTextField(
                                            value = customInstancesDir,
                                            onValueChange = { customInstancesDir = it },
                                            placeholder = ConfigService.instancesDir.absolutePath,
                                            modifier = Modifier.weight(1f)
                                        )

                                        PixelButton(
                                            text = "Изменить...",
                                            onClick = {
                                                val dir = PlatformUtils.chooseDirectory("Выберите папку для сборок", ConfigService.instancesDir)
                                                if (dir != null) {
                                                    customInstancesDir = dir.absolutePath
                                                }
                                            },
                                            style = PixelButtonStyle.GRAY,
                                            height = 40.dp,
                                            fontSize = 13,
                                            horizontalPadding = 12.dp
                                        )
                                    }

                                    Spacer(Modifier.height(14.dp))

                                    // Clear Cache Button
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Очистка временных файлов",
                                                style = TextStyle(fontFamily = MinecraftFontFamily, fontSize = 13.sp, color = Color.White)
                                            )
                                            if (cacheCleanStatus != null) {
                                                Text(
                                                    text = cacheCleanStatus!!,
                                                    style = TextStyle(fontFamily = MinecraftFontFamily, fontSize = 11.sp, color = com.melauncher.ui.theme.themed(Color(0xFF88E042)))
                                                )
                                            }
                                        }

                                        PixelButton(
                                            text = "Очистить кэш",
                                            onClick = {
                                                coroutineScope.launch(Dispatchers.IO) {
                                                    try {
                                                        val tmpDir = File(ConfigService.dataDir, "tmp")
                                                        if (tmpDir.exists()) tmpDir.deleteRecursively()
                                                        val cacheDir = File(ConfigService.dataDir, ".cache")
                                                        if (cacheDir.exists()) cacheDir.deleteRecursively()
                                                        withContext(Dispatchers.Main) {
                                                            cacheCleanStatus = "Кэш успешно очищен"
                                                        }
                                                    } catch (_: Exception) {
                                                        withContext(Dispatchers.Main) {
                                                            cacheCleanStatus = "Ошибка очистки"
                                                        }
                                                    }
                                                }
                                            },
                                            style = PixelButtonStyle.DARK_GRAY,
                                            height = 36.dp,
                                            fontSize = 12,
                                            horizontalPadding = 14.dp
                                        )
                                    }

                                    Spacer(Modifier.height(14.dp))
                                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(com.melauncher.ui.theme.themed(Color(0xFF2B2B2B))))
                                    Spacer(Modifier.height(14.dp))

                                    var advancedEnabled by remember { mutableStateOf(ConfigService.config.advancedSettings) }
                                    PixelButton(
                                        text = if (advancedEnabled) "Расширенные параметры: ВКЛ" else "Расширенные параметры: ВЫКЛ",
                                        onClick = {
                                            advancedEnabled = !advancedEnabled
                                            ConfigService.save(ConfigService.config.copy(advancedSettings = advancedEnabled))
                                        },
                                        style = if (advancedEnabled) PixelButtonStyle.AMBER else PixelButtonStyle.DARK_GRAY,
                                        height = 42.dp,
                                        fontSize = 13,
                                        horizontalPadding = 14.dp,
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    if (advancedEnabled) {
                                        Spacer(Modifier.height(10.dp))
                                        var installedVersions by remember {
                                            mutableStateOf(
                                                com.melauncher.service.MinecraftDownloadService.versionsDir
                                                    .listFiles()
                                                    ?.filter { it.isDirectory }
                                                    ?.sortedBy { it.name }
                                                    ?: emptyList()
                                            )
                                        }
                                        var confirmDeleteVer by remember { mutableStateOf<String?>(null) }

                                        Text(
                                            text = "Скачанные версии (${installedVersions.size})",
                                            color = Color.White,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold
                                        )

                                        if (installedVersions.isEmpty()) {
                                            Text(
                                                text = "Нет скачанных версий",
                                                color = Color(0xFFAAAAAA),
                                                fontSize = 13.sp
                                            )
                                        } else {
                                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                installedVersions.forEach { verDir ->
                                                    val sizeMb = remember(verDir) {
                                                        val bytes = verDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                                                        String.format("%.1f МБ", bytes / (1024.0 * 1024.0))
                                                    }
                                                    val isConfirming = confirmDeleteVer == verDir.name
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            text = "${verDir.name} ($sizeMb)",
                                                            color = Color.White,
                                                            fontSize = 13.sp,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        if (isConfirming) {
                                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                                PixelButton(
                                                                    text = "Точно удалить",
                                                                    onClick = {
                                                                        verDir.deleteRecursively()
                                                                        confirmDeleteVer = null
                                                                        installedVersions = com.melauncher.service.MinecraftDownloadService.versionsDir
                                                                            .listFiles()
                                                                            ?.filter { it.isDirectory }
                                                                            ?.sortedBy { it.name }
                                                                            ?: emptyList()
                                                                    },
                                                                    style = PixelButtonStyle.RED,
                                                                    height = 34.dp,
                                                                    fontSize = 12,
                                                                    horizontalPadding = 10.dp
                                                                )
                                                                PixelButton(
                                                                    text = "Отмена",
                                                                    onClick = { confirmDeleteVer = null },
                                                                    style = PixelButtonStyle.DARK_GRAY,
                                                                    height = 34.dp,
                                                                    fontSize = 12,
                                                                    horizontalPadding = 10.dp
                                                                )
                                                            }
                                                        } else {
                                                            PixelButton(
                                                                text = "Удалить",
                                                                onClick = { confirmDeleteVer = verDir.name },
                                                                style = PixelButtonStyle.DARK_GRAY,
                                                                height = 34.dp,
                                                                fontSize = 12,
                                                                horizontalPadding = 12.dp
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                "Перенос" -> {
                                    var detectedSources by remember { mutableStateOf(com.melauncher.service.LauncherMigrationService.detectExternalLaunchers()) }
                                    var foundAccounts by remember { mutableStateOf(com.melauncher.service.LauncherMigrationService.scanAccounts(detectedSources)) }
                                    var selectedSource by remember { mutableStateOf(detectedSources.firstOrNull()) }
                                    var customSourcePath by remember { mutableStateOf(selectedSource?.gameDir?.absolutePath ?: "") }
                                    var targetInstanceId by remember { mutableStateOf<String?>(null) } // null = shared
                                    var copyWorlds by remember { mutableStateOf(true) }
                                    var copyServers by remember { mutableStateOf(true) }
                                    var copyResourcePacks by remember { mutableStateOf(false) }
                                    var copyShaderPacks by remember { mutableStateOf(false) }
                                    var migrationStatus by remember { mutableStateOf<String?>(null) }

                                    var syncSharedWorlds by remember { mutableStateOf(ConfigService.config.syncSharedWorlds) }
                                    var syncSharedServers by remember { mutableStateOf(ConfigService.config.syncSharedServers) }
                                    var externalSyncDir by remember { mutableStateOf(ConfigService.config.externalSyncSourceDir ?: "") }

                                        Text(
                                            text = "Аккаунты из других лаунчеров",
                                            color = Color.White,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Bold
                                        )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        PixelButton(
                                            text = "Найти аккаунты",
                                            onClick = {
                                                detectedSources = com.melauncher.service.LauncherMigrationService.detectExternalLaunchers()
                                                foundAccounts = com.melauncher.service.LauncherMigrationService.scanAccounts(detectedSources)
                                            },
                                            style = PixelButtonStyle.DARK_GRAY,
                                            height = 42.dp,
                                            fontSize = 14,
                                            horizontalPadding = 16.dp,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }

                                    if (foundAccounts.isEmpty()) {
                                        Text(
                                            text = "Аккаунты не найдены",
                                            color = Color(0xFFAAAAAA),
                                            fontSize = 13.sp
                                        )
                                    } else {
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            foundAccounts.forEach { acc ->
                                                val alreadyExists = ConfigService.config.accounts.any {
                                                    it.username.equals(acc.username, ignoreCase = true) && it.type == acc.type
                                                }
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = "${acc.username} (${acc.type.displayName}, ${acc.sourceName})",
                                                        color = Color.White,
                                                        fontSize = 13.sp,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    PixelButton(
                                                        text = if (alreadyExists) "Добавлен" else "Добавить",
                                                        onClick = {
                                                            if (!alreadyExists) {
                                                                com.melauncher.service.LauncherMigrationService.importAccount(acc)
                                                                migrationStatus = "Добавлен аккаунт: ${acc.username}"
                                                            }
                                                        },
                                                        enabled = !alreadyExists,
                                                        style = if (alreadyExists) PixelButtonStyle.DARK_GRAY else PixelButtonStyle.GREEN,
                                                        height = 32.dp,
                                                        fontSize = 12,
                                                        horizontalPadding = 12.dp
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(8.dp))
                                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(com.melauncher.ui.theme.themed(Color(0xFF2B2B2B))))
                                    Spacer(modifier = Modifier.height(8.dp))

                                    Text(
                                        text = "Перенос миров и серверов",
                                        color = Color.White,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold
                                    )

                                    if (detectedSources.isNotEmpty()) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            detectedSources.forEach { src ->
                                                val isSel = selectedSource?.gameDir?.absolutePath == src.gameDir.absolutePath
                                                PixelButton(
                                                    text = "${src.name} (${src.worldCount})",
                                                    onClick = {
                                                        selectedSource = src
                                                        customSourcePath = src.gameDir.absolutePath
                                                    },
                                                    style = if (isSel) PixelButtonStyle.AMBER else PixelButtonStyle.DARK_GRAY,
                                                    height = 34.dp,
                                                    fontSize = 12,
                                                    horizontalPadding = 10.dp
                                                )
                                            }
                                        }
                                    }

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        PixelTextField(
                                            value = customSourcePath,
                                            onValueChange = { customSourcePath = it },
                                            placeholder = "Путь к .minecraft",
                                            modifier = Modifier.weight(1f)
                                        )
                                        PixelButton(
                                            text = "Обзор",
                                            onClick = {
                                                val chooser = javax.swing.JFileChooser()
                                                chooser.fileSelectionMode = javax.swing.JFileChooser.DIRECTORIES_ONLY
                                                if (chooser.showOpenDialog(null) == javax.swing.JFileChooser.APPROVE_OPTION) {
                                                    customSourcePath = chooser.selectedFile.absolutePath
                                                }
                                            },
                                            style = PixelButtonStyle.DARK_GRAY,
                                            height = 36.dp,
                                            fontSize = 12,
                                            horizontalPadding = 12.dp
                                        )
                                    }

                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        PixelButton(
                                            text = "Миры",
                                            onClick = { copyWorlds = !copyWorlds },
                                            style = if (copyWorlds) PixelButtonStyle.AMBER else PixelButtonStyle.DARK_GRAY,
                                            height = 40.dp,
                                            fontSize = 13,
                                            horizontalPadding = 10.dp,
                                            modifier = Modifier.weight(1f)
                                        )
                                        PixelButton(
                                            text = "Сервера",
                                            onClick = { copyServers = !copyServers },
                                            style = if (copyServers) PixelButtonStyle.AMBER else PixelButtonStyle.DARK_GRAY,
                                            height = 40.dp,
                                            fontSize = 13,
                                            horizontalPadding = 10.dp,
                                            modifier = Modifier.weight(1f)
                                        )
                                        PixelButton(
                                            text = "Ресурспаки",
                                            onClick = { copyResourcePacks = !copyResourcePacks },
                                            style = if (copyResourcePacks) PixelButtonStyle.AMBER else PixelButtonStyle.DARK_GRAY,
                                            height = 40.dp,
                                            fontSize = 13,
                                            horizontalPadding = 10.dp,
                                            modifier = Modifier.weight(1f)
                                        )
                                        PixelButton(
                                            text = "Шейдеры",
                                            onClick = { copyShaderPacks = !copyShaderPacks },
                                            style = if (copyShaderPacks) PixelButtonStyle.AMBER else PixelButtonStyle.DARK_GRAY,
                                            height = 40.dp,
                                            fontSize = 13,
                                            horizontalPadding = 10.dp,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        PixelButton(
                                            text = "В общую папку",
                                            onClick = { targetInstanceId = null },
                                            style = if (targetInstanceId == null) PixelButtonStyle.AMBER else PixelButtonStyle.DARK_GRAY,
                                            height = 40.dp,
                                            fontSize = 13,
                                            horizontalPadding = 12.dp,
                                            modifier = Modifier.weight(1f)
                                        )
                                        ConfigService.config.instances.take(3).forEach { inst ->
                                            PixelButton(
                                                text = inst.name,
                                                onClick = { targetInstanceId = inst.id },
                                                style = if (targetInstanceId == inst.id) PixelButtonStyle.AMBER else PixelButtonStyle.DARK_GRAY,
                                                height = 40.dp,
                                                fontSize = 13,
                                                horizontalPadding = 12.dp,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }

                                    PixelButton(
                                        text = "Скопировать в MeLauncher",
                                        onClick = {
                                            val src = java.io.File(customSourcePath.trim())
                                            if (!src.exists() || !src.isDirectory) {
                                                migrationStatus = "Папка не найдена"
                                            } else {
                                                val dst = if (targetInstanceId == null) {
                                                    com.melauncher.service.LauncherMigrationService.sharedDataDir
                                                } else {
                                                    java.io.File(ConfigService.instancesDir, targetInstanceId!!)
                                                }
                                                val res = com.melauncher.service.LauncherMigrationService.migrateData(
                                                    sourceDir = src,
                                                    targetDir = dst,
                                                    copyWorlds = copyWorlds,
                                                    copyServers = copyServers,
                                                    copyResourcePacks = copyResourcePacks,
                                                    copyShaderPacks = copyShaderPacks
                                                )
                                                migrationStatus = "Скопировано: миров ${res.copiedWorlds}, серверов ${if (res.copiedServersDat) "да" else "нет"}"
                                            }
                                        },
                                        style = PixelButtonStyle.GREEN,
                                        height = 44.dp,
                                        fontSize = 14,
                                        horizontalPadding = 16.dp,
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    if (migrationStatus != null) {
                                        Text(
                                            text = migrationStatus!!,
                                            color = Color.White,
                                            fontSize = 13.sp
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(8.dp))
                                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(com.melauncher.ui.theme.themed(Color(0xFF2B2B2B))))
                                    Spacer(modifier = Modifier.height(8.dp))

                                    Text(
                                        text = "Общие папки",
                                        color = Color.White,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold
                                    )

                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        PixelButton(
                                            text = "Общие миры (saves)",
                                            onClick = {
                                                syncSharedWorlds = !syncSharedWorlds
                                                ConfigService.save(ConfigService.config.copy(syncSharedWorlds = syncSharedWorlds))
                                            },
                                            style = if (syncSharedWorlds) PixelButtonStyle.AMBER else PixelButtonStyle.DARK_GRAY,
                                            height = 42.dp,
                                            fontSize = 13,
                                            horizontalPadding = 12.dp,
                                            modifier = Modifier.weight(1f)
                                        )
                                        PixelButton(
                                            text = "Общие сервера (servers.dat)",
                                            onClick = {
                                                syncSharedServers = !syncSharedServers
                                                ConfigService.save(ConfigService.config.copy(syncSharedServers = syncSharedServers))
                                            },
                                            style = if (syncSharedServers) PixelButtonStyle.AMBER else PixelButtonStyle.DARK_GRAY,
                                            height = 42.dp,
                                            fontSize = 13,
                                            horizontalPadding = 12.dp,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        PixelTextField(
                                            value = externalSyncDir,
                                            onValueChange = {
                                                externalSyncDir = it
                                                ConfigService.save(ConfigService.config.copy(externalSyncSourceDir = it.ifBlank { null }))
                                            },
                                            placeholder = "Внешняя папка синхронизации",
                                            modifier = Modifier.weight(1f)
                                        )
                                        PixelButton(
                                            text = "Выбрать",
                                            onClick = {
                                                val chooser = javax.swing.JFileChooser()
                                                chooser.fileSelectionMode = javax.swing.JFileChooser.DIRECTORIES_ONLY
                                                if (chooser.showOpenDialog(null) == javax.swing.JFileChooser.APPROVE_OPTION) {
                                                    externalSyncDir = chooser.selectedFile.absolutePath
                                                    ConfigService.save(ConfigService.config.copy(externalSyncSourceDir = externalSyncDir))
                                                }
                                            },
                                            style = PixelButtonStyle.DARK_GRAY,
                                            height = 36.dp,
                                            fontSize = 12,
                                            horizontalPadding = 12.dp
                                        )
                                    }
                                }

                                "О программе" -> {
                                    // About / Credits Tab
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        val bmp = remember {
                                            com.melauncher.service.ResourceService.loadBitmap("icons/icon.png")
                                        }
                                        if (bmp != null) {
                                            Image(
                                                bitmap = bmp,
                                                contentDescription = "MeLauncher Logo",
                                                modifier = Modifier.size(52.dp),
                                                filterQuality = FilterQuality.None
                                            )
                                            Spacer(Modifier.width(14.dp))
                                        }

                                        Column {
                                            Text(
                                                text = "MeLauncher",
                                                style = MinecraftTypography.Header.copy(
                                                    fontSize = 24.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White
                                                )
                                            )
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = "Версия ${com.melauncher.util.AppInfo.VERSION}",
                                                style = TextStyle(
                                                    fontFamily = MinecraftFontFamily,
                                                    fontSize = 13.sp,
                                                    color = com.melauncher.ui.theme.themed(Color(0xFF88E042))
                                                )
                                            )
                                        }
                                    }

                                    Spacer(Modifier.height(14.dp))

                                    var autoCheckUpdates by remember { mutableStateOf(ConfigService.config.autoCheckUpdates) }
                                    val updateScope = rememberCoroutineScope()
                                    val isCheckingUpd = com.melauncher.service.SelfUpdateService.isChecking
                                    val updStatus = com.melauncher.service.SelfUpdateService.lastCheckStatus
                                    val foundUpd = com.melauncher.service.SelfUpdateService.availableUpdate

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        PixelButton(
                                            text = if (isCheckingUpd) "Проверка..." else "Проверить обновления",
                                            onClick = {
                                                if (!isCheckingUpd) {
                                                    updateScope.launch {
                                                        com.melauncher.service.SelfUpdateService.checkForUpdates(silent = false)
                                                    }
                                                }
                                            },
                                            enabled = !isCheckingUpd,
                                            style = PixelButtonStyle.DARK_GRAY,
                                            height = 42.dp,
                                            fontSize = 13,
                                            horizontalPadding = 12.dp,
                                            modifier = Modifier.weight(1f)
                                        )
                                        PixelButton(
                                            text = if (autoCheckUpdates) "Автопроверка: ВКЛ" else "Автопроверка: ВЫКЛ",
                                            onClick = {
                                                autoCheckUpdates = !autoCheckUpdates
                                                ConfigService.save(ConfigService.config.copy(autoCheckUpdates = autoCheckUpdates))
                                            },
                                            style = if (autoCheckUpdates) PixelButtonStyle.AMBER else PixelButtonStyle.DARK_GRAY,
                                            height = 42.dp,
                                            fontSize = 13,
                                            horizontalPadding = 12.dp,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }

                                    if (updStatus != null) {
                                        Spacer(Modifier.height(8.dp))
                                        Text(
                                            text = updStatus,
                                            color = if (foundUpd != null) com.melauncher.ui.theme.themed(Color(0xFF88E042)) else Color(0xFFAAAAAA),
                                            fontSize = 13.sp
                                        )
                                    }

                                    if (foundUpd != null && foundUpd.hasUpdate) {
                                        Spacer(Modifier.height(8.dp))
                                        PixelButton(
                                            text = "Обновить до ${foundUpd.latestVersion}",
                                            onClick = {
                                                com.melauncher.service.SelfUpdateService.launchSelfUpdate(foundUpd.downloadUrl)
                                            },
                                            style = PixelButtonStyle.GREEN,
                                            height = 44.dp,
                                            fontSize = 14,
                                            horizontalPadding = 16.dp,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }

                                    Spacer(Modifier.height(16.dp))

                                    // License row
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(com.melauncher.ui.theme.themed(Color(0xFF1B1816)))
                                            .border(1.dp, com.melauncher.ui.theme.themed(Color(0xFF38332F)))
                                            .padding(horizontal = 12.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = "Лицензия: Открытое ПО (MIT License)",
                                            style = TextStyle(
                                                fontFamily = MinecraftFontFamily,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White
                                            )
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = "Бесплатное программное обеспечение с открытым исходным кодом",
                                            style = TextStyle(
                                                fontFamily = MinecraftFontFamily,
                                                fontSize = 11.sp,
                                                color = Color(0xFFAAAAAA)
                                            )
                                        )
                                    }

                                    Spacer(Modifier.height(10.dp))

                                    val siteInteraction = remember { MutableInteractionSource() }
                                    val siteHovered by siteInteraction.collectIsHoveredAsState()
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(44.dp)
                                            .background(
                                                com.melauncher.ui.theme.themed(
                                                    if (siteHovered) Color(0xFF25211E) else Color(0xFF1B1816)
                                                )
                                            )
                                            .border(
                                                1.dp,
                                                if (siteHovered) Color(0xFF55A6FF) else com.melauncher.ui.theme.themed(Color(0xFF38332F))
                                            )
                                            .pointerHoverIcon(PointerIcon.Hand)
                                            .clickable(
                                                interactionSource = siteInteraction,
                                                indication = null
                                            ) {
                                                PlatformUtils.openFileOrUrl("https://melauncher.vercel.app")
                                            }
                                            .padding(horizontal = 14.dp)
                                    ) {
                                        Text(
                                            text = "Сайт",
                                            color = Color.White,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = MinecraftFontFamily
                                        )
                                        Text(
                                            text = "https://melauncher.vercel.app",
                                            color = if (siteHovered) Color(0xFF7CC0FF) else Color(0xFF55A6FF),
                                            fontSize = 14.sp,
                                            fontFamily = FontFamily.SansSerif,
                                            textDecoration = if (siteHovered) TextDecoration.Underline else TextDecoration.None
                                        )
                                    }

                                    Spacer(Modifier.height(6.dp))

                                    val mirrorInteraction = remember { MutableInteractionSource() }
                                    val mirrorHovered by mirrorInteraction.collectIsHoveredAsState()
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(44.dp)
                                            .background(
                                                com.melauncher.ui.theme.themed(
                                                    if (mirrorHovered) Color(0xFF25211E) else Color(0xFF1B1816)
                                                )
                                            )
                                            .border(
                                                1.dp,
                                                if (mirrorHovered) Color(0xFF55A6FF) else com.melauncher.ui.theme.themed(Color(0xFF38332F))
                                            )
                                            .pointerHoverIcon(PointerIcon.Hand)
                                            .clickable(
                                                interactionSource = mirrorInteraction,
                                                indication = null
                                            ) {
                                                PlatformUtils.openFileOrUrl("https://melauncher.duckdns.org")
                                            }
                                            .padding(horizontal = 14.dp)
                                    ) {
                                        androidx.compose.foundation.Canvas(
                                            modifier = Modifier
                                                .size(width = 18.dp, height = 12.dp)
                                                .border(1.dp, Color(0xFF0E0D0C))
                                        ) {
                                            val stripeH = size.height / 3f
                                            drawRect(Color(0xFFFFFFFF), androidx.compose.ui.geometry.Offset(0f, 0f), androidx.compose.ui.geometry.Size(size.width, stripeH))
                                            drawRect(Color(0xFF0039A6), androidx.compose.ui.geometry.Offset(0f, stripeH), androidx.compose.ui.geometry.Size(size.width, stripeH))
                                            drawRect(Color(0xFFD52B1E), androidx.compose.ui.geometry.Offset(0f, stripeH * 2f), androidx.compose.ui.geometry.Size(size.width, stripeH))
                                        }
                                        Text(
                                            text = "Зеркало",
                                            color = Color.White,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = MinecraftFontFamily
                                        )
                                        Text(
                                            text = "https://melauncher.duckdns.org",
                                            color = if (mirrorHovered) Color(0xFF7CC0FF) else Color(0xFF55A6FF),
                                            fontSize = 14.sp,
                                            fontFamily = FontFamily.SansSerif,
                                            textDecoration = if (mirrorHovered) TextDecoration.Underline else TextDecoration.None
                                        )
                                    }

                                    Spacer(Modifier.height(10.dp))
                                    Text(
                                        text = "Для пользователей из РФ возможны ошибки при проверке и скачивании обновлений — при ошибке рекомендуется использовать VPN.",
                                        color = Color(0xFFFFAA00),
                                        fontSize = 12.sp
                                    )

                                    Spacer(Modifier.height(14.dp))

                                    // Copyrights & Legal disclaimer
                                    Text(
                                        text = "© 2026 MeLauncher Team. Все права защищены.",
                                        style = TextStyle(
                                            fontFamily = MinecraftFontFamily,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                    )

                                    Spacer(Modifier.height(8.dp))

                                    Text(
                                        text = "Minecraft является зарегистрированной торговой маркой компании Mojang AB и Microsoft Corporation. Данный лаунчер является независимой разработкой и никоим образом не связан с Mojang AB или Microsoft.",
                                        style = TextStyle(
                                            fontFamily = MinecraftFontFamily,
                                            fontSize = 12.sp,
                                            color = com.melauncher.ui.theme.themed(Color(0xFF8C8680)),
                                            lineHeight = 16.sp
                                        )
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    // Bottom Footer Buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        PixelButton(
                            text = "Готово",
                            onClick = { saveAndClose() },
                            style = PixelButtonStyle.GREEN,
                            height = 42.dp,
                            fontSize = 15,
                            horizontalPadding = 28.dp
                        )
                    }
                }
            }
        }

        if (showRamDangerDialog) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(com.melauncher.ui.theme.themed(Color(0xAA000000)))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    ),
                contentAlignment = Alignment.Center
            ) {
                PixelPanel(
                    modifier = Modifier.width(440.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        androidx.compose.foundation.Canvas(modifier = Modifier.size(44.dp)) {
                            val w = size.width
                            val h = size.height
                            val tri = androidx.compose.ui.graphics.Path().apply {
                                moveTo(w * 0.5f, h * 0.08f)
                                lineTo(w * 0.94f, h * 0.90f)
                                lineTo(w * 0.06f, h * 0.90f)
                                close()
                            }
                            drawPath(tri, Color(0xFFFFAA00))
                            drawRect(com.melauncher.ui.theme.themed(Color(0xFF1A1A1A)), androidx.compose.ui.geometry.Offset(w * 0.46f, h * 0.34f), androidx.compose.ui.geometry.Size(w * 0.08f, h * 0.30f))
                            drawRect(com.melauncher.ui.theme.themed(Color(0xFF1A1A1A)), androidx.compose.ui.geometry.Offset(w * 0.46f, h * 0.72f), androidx.compose.ui.geometry.Size(w * 0.08f, h * 0.09f))
                        }
                        val allocGb = String.format("%.1f", allocatedRamMb / 1024.0)
                        Text(
                            text = "Опасный объём ОЗУ ($allocGb ГБ)",
                            color = Color(0xFFFF5555),
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Вы уверены, что хотите выделить столько памяти? Системе может не хватить ОЗУ, что приведёт к зависанию или крашу ПК. Вы осознаёте все риски?",
                            color = Color(0xFFCCCCCC),
                            fontSize = 13.sp
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            PixelButton(
                                text = "Отмена",
                                onClick = { showRamDangerDialog = false },
                                style = PixelButtonStyle.DARK_GRAY,
                                height = 42.dp,
                                fontSize = 13,
                                horizontalPadding = 12.dp,
                                modifier = Modifier.weight(1f)
                            )
                            PixelButton(
                                text = if (ramConfirmSeconds > 0) "Подтвердить (${ramConfirmSeconds}с)" else "Подтвердить",
                                onClick = {
                                    if (ramConfirmSeconds == 0) {
                                        showRamDangerDialog = false
                                        forceSaveAndClose()
                                    }
                                },
                                enabled = ramConfirmSeconds == 0,
                                style = PixelButtonStyle.RED,
                                height = 42.dp,
                                fontSize = 13,
                                horizontalPadding = 12.dp,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}
