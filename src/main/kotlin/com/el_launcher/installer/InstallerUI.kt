package com.el_launcher.installer

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.el_launcher.ui.components.*
import com.el_launcher.ui.theme.MinecraftFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import javax.swing.JFileChooser

enum class InstallerStep {
    CONFIG,
    INSTALLING,
    FINISHED
}

@Composable
fun InstallerScreen(
    onExit: (launchApp: Boolean, installPath: String) -> Unit
) {
    var step by remember { mutableStateOf(InstallerStep.CONFIG) }
    var forAllUsers by remember { mutableStateOf(false) }
    var installPath by remember { mutableStateOf(InstallationManager.getDefaultInstallPath(false)) }
    var createDesktopShortcut by remember { mutableStateOf(true) }
    var createStartMenuShortcut by remember { mutableStateOf(true) }
    var launchOnFinish by remember { mutableStateOf(true) }

    var progress by remember { mutableStateOf(0f) }
    var statusText by remember { mutableStateOf("Готово к установке") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var remainingSeconds by remember { mutableStateOf(10) }

    val coroutineScope = rememberCoroutineScope()

    // 10-second countdown on FINISHED step
    LaunchedEffect(step) {
        if (step == InstallerStep.FINISHED) {
            remainingSeconds = 10
            while (remainingSeconds > 0) {
                delay(1000)
                remainingSeconds--
            }
            onExit(launchOnFinish, installPath)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF141211))
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        PixelPanel(
            modifier = Modifier.fillMaxSize(),
            innerPadding = 20.dp
        ) {
            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    fadeIn(tween(200)) togetherWith fadeOut(tween(160))
                }
            ) { currentStep ->
                when (currentStep) {
                    InstallerStep.CONFIG -> {
                        ConfigStep(
                            installPath = installPath,
                            forAllUsers = forAllUsers,
                            createDesktop = createDesktopShortcut,
                            createStartMenu = createStartMenuShortcut,
                            onPathChange = { installPath = it },
                            onToggleForAllUsers = {
                                forAllUsers = it
                                installPath = InstallationManager.getDefaultInstallPath(it)
                            },
                            onToggleDesktop = { createDesktopShortcut = it },
                            onToggleStartMenu = { createStartMenuShortcut = it },
                            onInstallClick = {
                                val resolvedDir = InstallationManager.resolveInstallDirectory(installPath)
                                installPath = resolvedDir.absolutePath
                                step = InstallerStep.INSTALLING
                                coroutineScope.launch {
                                    val result = InstallationManager.performInstall(
                                        targetDir = resolvedDir,
                                        createDesktop = createDesktopShortcut,
                                        createStartMenu = createStartMenuShortcut,
                                        onProgress = { p, msg ->
                                            progress = p
                                            statusText = msg
                                        }
                                    )
                                    if (result.isSuccess) {
                                        step = InstallerStep.FINISHED
                                    } else {
                                        errorMessage = result.exceptionOrNull()?.message ?: "Неизвестная ошибка"
                                    }
                                }
                            }
                        )
                    }

                    InstallerStep.INSTALLING -> {
                        InstallingStep(
                            progress = progress,
                            statusText = statusText,
                            errorMessage = errorMessage,
                            onRetry = {
                                errorMessage = null
                                step = InstallerStep.CONFIG
                            }
                        )
                    }

                    InstallerStep.FINISHED -> {
                        FinishedStep(
                            installPath = installPath,
                            launchOnFinish = launchOnFinish,
                            remainingSeconds = remainingSeconds,
                            onToggleLaunch = { launchOnFinish = it },
                            onFinishClick = {
                                onExit(launchOnFinish, installPath)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConfigStep(
    installPath: String,
    forAllUsers: Boolean,
    createDesktop: Boolean,
    createStartMenu: Boolean,
    onPathChange: (String) -> Unit,
    onToggleForAllUsers: (Boolean) -> Unit,
    onToggleDesktop: (Boolean) -> Unit,
    onToggleStartMenu: (Boolean) -> Unit,
    onInstallClick: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                painter = painterResource("icons/icon.png"),
                contentDescription = null,
                modifier = Modifier.size(48.dp)
            )
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    text = "Установка MeLauncher",
                    fontFamily = MinecraftFontFamily,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Text(
                    text = "Выберите параметры установки на ваш компьютер",
                    fontFamily = MinecraftFontFamily,
                    fontSize = 12.sp,
                    color = Color(0xFFAAAAAA)
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // Mode switch: "Для меня" / "Для всех пользователей"
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Тип установки:",
                fontFamily = MinecraftFontFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PixelButton(
                    text = "Только для меня",
                    onClick = { onToggleForAllUsers(false) },
                    style = if (!forAllUsers) PixelButtonStyle.GREEN else PixelButtonStyle.GRAY,
                    height = 36.dp,
                    fontSize = 13
                )
                PixelButton(
                    text = "Для всех пользователей",
                    onClick = { onToggleForAllUsers(true) },
                    style = if (forAllUsers) PixelButtonStyle.GREEN else PixelButtonStyle.GRAY,
                    height = 36.dp,
                    fontSize = 13
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // Path field with browse button
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Папка установки:",
                fontFamily = MinecraftFontFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PixelTextField(
                    value = installPath,
                    onValueChange = onPathChange,
                    modifier = Modifier.weight(1f),
                    placeholder = "Путь к папке..."
                )
                Spacer(Modifier.width(8.dp))
                PixelButton(
                    text = "Обзор...",
                    onClick = {
                        val chooser = JFileChooser(installPath).apply {
                            fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                            dialogTitle = "Выберите папку установки"
                        }
                        if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                            onPathChange(InstallationManager.resolveInstallDirectory(chooser.selectedFile.absolutePath).absolutePath)
                        }
                    },
                    style = PixelButtonStyle.GRAY,
                    height = 40.dp,
                    fontSize = 13
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // Shortcuts checkboxes
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            InstallerCheckboxItem(
                text = "Создать ярлык на рабочем столе",
                checked = createDesktop,
                onCheckedChange = onToggleDesktop
            )
            InstallerCheckboxItem(
                text = "Создать ярлык в меню «Пуск»",
                checked = createStartMenu,
                onCheckedChange = onToggleStartMenu
            )
        }

        Spacer(Modifier.height(14.dp))

        // Action button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            PixelButton(
                text = "Установить",
                onClick = onInstallClick,
                style = PixelButtonStyle.GREEN,
                height = 42.dp,
                fontSize = 15,
                horizontalPadding = 24.dp,
                icon = { PixelDownloadIcon(size = 14.dp, color = Color.White) }
            )
        }
    }
}

@Composable
private fun InstallingStep(
    progress: Float,
    statusText: String,
    errorMessage: String?,
    onRetry: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painter = painterResource("icons/icon.png"),
            contentDescription = null,
            modifier = Modifier.size(64.dp)
        )

        Spacer(Modifier.height(16.dp))

        Text(
            text = if (errorMessage == null) "Идёт установка MeLauncher..." else "Ошибка установки",
            fontFamily = MinecraftFontFamily,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = if (errorMessage == null) Color.White else Color(0xFFE24C4C)
        )

        Spacer(Modifier.height(8.dp))

        Text(
            text = errorMessage ?: statusText,
            fontFamily = MinecraftFontFamily,
            fontSize = 13.sp,
            color = Color(0xFFAAAAAA)
        )

        Spacer(Modifier.height(20.dp))

        if (errorMessage == null) {
            PixelProgressBar(
                progress = progress,
                modifier = Modifier.fillMaxWidth(0.85f),
                height = 20.dp
            )
        } else {
            PixelButton(
                text = "Повторить",
                onClick = onRetry,
                style = PixelButtonStyle.AMBER,
                height = 38.dp,
                fontSize = 14
            )
        }
    }
}

@Composable
private fun FinishedStep(
    installPath: String,
    launchOnFinish: Boolean,
    remainingSeconds: Int,
    onToggleLaunch: (Boolean) -> Unit,
    onFinishClick: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Spacer(Modifier.height(10.dp))
            Image(
                painter = painterResource("icons/icon.png"),
                contentDescription = null,
                modifier = Modifier.size(60.dp)
            )

            Spacer(Modifier.height(14.dp))

            Text(
                text = "Установка завершена!",
                fontFamily = MinecraftFontFamily,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF88E042)
            )

            Spacer(Modifier.height(6.dp))

            Text(
                text = "Лаунчер успешно установлен в:\n$installPath",
                fontFamily = MinecraftFontFamily,
                fontSize = 12.sp,
                color = Color(0xFFAAAAAA),
                lineHeight = 16.sp
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            InstallerCheckboxItem(
                text = "Запустить MeLauncher после закрытия",
                checked = launchOnFinish,
                onCheckedChange = onToggleLaunch
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                PixelButton(
                    text = "Завершить (${remainingSeconds}с)",
                    onClick = onFinishClick,
                    style = PixelButtonStyle.GREEN,
                    height = 42.dp,
                    fontSize = 15,
                    horizontalPadding = 24.dp
                )
            }
        }
    }
}

@Composable
internal fun InstallerCheckboxItem(
    text: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { onCheckedChange(!checked) }
            )
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .background(if (checked) Color(0xFF5CA32E) else Color(0xFF22201F)),
            contentAlignment = Alignment.Center
        ) {
            if (checked) {
                Text(
                    text = "+",
                    fontFamily = MinecraftFontFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = text,
            fontFamily = MinecraftFontFamily,
            fontSize = 13.sp,
            color = Color(0xFFDDDDDD)
        )
    }
}
