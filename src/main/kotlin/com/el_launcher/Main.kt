package com.el_launcher

import androidx.compose.animation.*
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.el_launcher.service.ConfigService
import com.el_launcher.service.GameConsoleService
import com.el_launcher.service.MinecraftVersionService
import com.el_launcher.ui.console.GameConsoleOverlay
import com.el_launcher.ui.dialogs.SettingsDialog
import com.el_launcher.ui.screens.CatalogScreen
import com.el_launcher.ui.screens.HomeScreen
import com.el_launcher.ui.screens.InstancesScreen
import com.el_launcher.ui.theme.MinecraftFontFamily
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

fun main(args: Array<String>) {
    if (!args.contains("--gpu-offload-attempted") && relaunchWithDiscreteGpuIfNeeded(args)) {
        return
    }
    if (args.contains("--self-update")) {
        com.el_launcher.installer.SelfUpdaterWindow.run(args)
        return
    }
    if (args.contains("--install") || args.contains("-install")) {
        com.el_launcher.installer.runInstallerApplication()
        return
    }
    if (args.contains("--uninstall") || args.contains("-uninstall")) {
        val dirArg = args.firstOrNull { it.startsWith("--dir=") }?.removePrefix("--dir=")
        com.el_launcher.installer.runUninstallerApplication(dirArg)
        return
    }

    com.el_launcher.service.SelfUpdateService.cleanupTempFiles()

    // Single-instance lock: prevent opening multiple launcher windows
    val lockFile = File(ConfigService.dataDir, "launcher.lock")
    val lockChannel = try {
        java.nio.channels.FileChannel.open(
            lockFile.toPath(),
            java.nio.file.StandardOpenOption.CREATE,
            java.nio.file.StandardOpenOption.WRITE
        )
    } catch (_: Exception) { null }
    val instanceLock = try { lockChannel?.tryLock() } catch (_: Exception) { null }
    if (lockChannel != null && instanceLock == null) {
        kotlin.system.exitProcess(0)
    }

    System.setProperty("awt.app.class", "melauncher")
    System.setProperty("skiko.linux.wm.class", "melauncher")
    System.setProperty("skiko.linux.wm.name", "melauncher")

    application {
        androidx.compose.runtime.LaunchedEffect(Unit) {
            kotlinx.coroutines.withContext(Dispatchers.IO) {
                MinecraftVersionService.getVersions()
            }
            com.el_launcher.service.DiscordRpcService.start()
            while (true) {
                if (ConfigService.config.autoCheckUpdates && com.el_launcher.service.SelfUpdateService.availableUpdate == null) {
                    com.el_launcher.service.SelfUpdateService.checkForUpdates(silent = true)
                }
                kotlinx.coroutines.delay(45_000L)
            }
        }

        val iconPath = com.el_launcher.ui.theme.ThemeManager.current.iconPath
        androidx.compose.runtime.LaunchedEffect(iconPath) {
            com.el_launcher.service.DesktopIconSyncService.syncDesktopIconAsync()
        }
        val iconBmp = remember(iconPath) {
            com.el_launcher.service.ResourceService.loadBitmap(iconPath)
                ?: com.el_launcher.service.ResourceService.loadBitmap("icons/icon.png")
        }
        val iconPainter = iconBmp?.let { BitmapPainter(it) }

        val appTypography = remember {
            Typography(
                bodyLarge = TextStyle(fontFamily = MinecraftFontFamily, fontSize = 16.sp),
                bodyMedium = TextStyle(fontFamily = MinecraftFontFamily, fontSize = 14.sp),
                bodySmall = TextStyle(fontFamily = MinecraftFontFamily, fontSize = 12.sp),
                titleLarge = TextStyle(fontFamily = MinecraftFontFamily, fontSize = 22.sp),
                titleMedium = TextStyle(fontFamily = MinecraftFontFamily, fontSize = 16.sp),
                labelLarge = TextStyle(fontFamily = MinecraftFontFamily, fontSize = 14.sp),
                labelMedium = TextStyle(fontFamily = MinecraftFontFamily, fontSize = 12.sp)
            )
        }

        val windowState = rememberWindowState(
            placement = WindowPlacement.Maximized,
            width = 1100.dp,
            height = 700.dp
        )

        Window(
            onCloseRequest = {
                try { com.el_launcher.service.DiscordRpcService.stop() } catch (_: Exception) {}
                exitApplication()
                Thread {
                    try { Thread.sleep(500) } catch (_: InterruptedException) {}
                    Runtime.getRuntime().halt(0)
                }.apply { isDaemon = true }.start()
            },
            title = "MeLauncher",
            state = windowState,
            icon = iconPainter
        ) {
            androidx.compose.runtime.SideEffect {
                MainWindowIconHelper.applyDarkBackground(window)
            }
            androidx.compose.runtime.LaunchedEffect(iconPath) {
                try {
                    MainWindowIconHelper.applyWindowAndTaskbarIcon(window, "/$iconPath")
                } catch (_: Exception) {}
            }

            MaterialTheme(typography = appTypography) {
                var currentScreen by remember { mutableStateOf("Главная") }
                val baseDensity = androidx.compose.ui.platform.LocalDensity.current
                val uiScale = ConfigService.uiScaleState
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(
                        density = baseDensity.density * uiScale,
                        fontScale = baseDensity.fontScale
                    )
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(com.el_launcher.ui.theme.themed(Color(0xFF1B1714)))
                        ) {
                                AnimatedContent(
                                    targetState = currentScreen,
                    transitionSpec = {
                        when {
                            targetState == "Каталог" -> {
                                // Slide right to left (opening catalog)
                                (slideInHorizontally(
                                    animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                                    initialOffsetX = { it }
                                ) + fadeIn(tween(durationMillis = 220))).togetherWith(
                                    slideOutHorizontally(
                                        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                                        targetOffsetX = { -it }
                                    ) + fadeOut(tween(durationMillis = 220))
                                )
                            }
                            initialState == "Каталог" -> {
                                // Slide left to right (closing catalog)
                                (slideInHorizontally(
                                    animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                                    initialOffsetX = { -it }
                                ) + fadeIn(tween(durationMillis = 220))).togetherWith(
                                    slideOutHorizontally(
                                        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                                        targetOffsetX = { it }
                                    ) + fadeOut(tween(durationMillis = 220))
                                )
                            }
                            targetState == "Сборки" -> {
                                (slideInVertically(
                                    animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                                    initialOffsetY = { -it }
                                ) + fadeIn(tween(durationMillis = 220))).togetherWith(
                                    slideOutVertically(
                                        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                                        targetOffsetY = { it }
                                    ) + fadeOut(tween(durationMillis = 220))
                                )
                            }
                            else -> {
                                (slideInVertically(
                                    animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                                    initialOffsetY = { it }
                                ) + fadeIn(tween(durationMillis = 220))).togetherWith(
                                    slideOutVertically(
                                        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                                        targetOffsetY = { -it }
                                    ) + fadeOut(tween(durationMillis = 220))
                                )
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize().clipToBounds().graphicsLayer()
                ) { screen ->
                    when (screen) {
                        "Сборки" -> InstancesScreen(
                            onNavigateBack = { currentScreen = "Главная" }
                        )
                        "Каталог" -> CatalogScreen(
                            onNavigateBack = { currentScreen = "Главная" },
                            onNavigate = { currentScreen = it }
                        )
                        else -> HomeScreen(
                            onNavigate = { currentScreen = it }
                        )
                    }
                }

                // Settings Dialog Modal Overlay
                AnimatedVisibility(
                    visible = ConfigService.isSettingsOpen,
                    enter = fadeIn(tween(160, easing = FastOutSlowInEasing)),
                    exit = fadeOut(tween(140, easing = FastOutSlowInEasing))
                ) {
                    SettingsDialog(
                        onDismiss = { ConfigService.isSettingsOpen = false }
                    )
                }

                // Smooth In-App Game Console Overlay: Zero white flash, smoothly animated with the interface
                AnimatedVisibility(
                    visible = GameConsoleService.isConsoleOpen,
                    enter = fadeIn(tween(220, easing = FastOutSlowInEasing)) + scaleIn(tween(220, easing = FastOutSlowInEasing), initialScale = 0.96f),
                    exit = fadeOut(tween(180, easing = FastOutSlowInEasing)) + scaleOut(tween(180, easing = FastOutSlowInEasing), targetScale = 0.96f)
                ) {
                    GameConsoleOverlay(
                        onClose = { GameConsoleService.closeConsole() }
                    )
                }

                // Auto-update prompt overlay
                val pendingUpdate = com.el_launcher.service.SelfUpdateService.availableUpdate
                val dismissedVer = com.el_launcher.service.SelfUpdateService.dismissedVersion
                if (pendingUpdate != null && pendingUpdate.hasUpdate && dismissedVer != pendingUpdate.latestVersion) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(com.el_launcher.ui.theme.themed(Color(0x99000000)))
                            .clickable(
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null,
                                onClick = {}
                            ),
                        contentAlignment = androidx.compose.ui.Alignment.Center
                    ) {
                        com.el_launcher.ui.components.PixelPanel(
                            modifier = Modifier.width(420.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                androidx.compose.material3.Text(
                                    text = "Доступно обновление ${pendingUpdate.latestVersion}",
                                    color = Color.White,
                                    fontSize = 18.sp,
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                                )
                                if (pendingUpdate.changelog.isNotBlank()) {
                                    androidx.compose.material3.Text(
                                        text = pendingUpdate.changelog,
                                        color = Color(0xFFCCCCCC),
                                        fontSize = 13.sp
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    com.el_launcher.ui.components.PixelButton(
                                        text = "Позже",
                                        onClick = { com.el_launcher.service.SelfUpdateService.dismissedVersion = pendingUpdate.latestVersion },
                                        style = com.el_launcher.ui.components.PixelButtonStyle.DARK_GRAY,
                                        height = 42.dp,
                                        fontSize = 13,
                                        horizontalPadding = 14.dp,
                                        modifier = Modifier.weight(1f)
                                    )
                                    com.el_launcher.ui.components.PixelButton(
                                        text = "Обновить",
                                        onClick = {
                                            com.el_launcher.service.SelfUpdateService.launchSelfUpdate(pendingUpdate.downloadUrl)
                                        },
                                        style = com.el_launcher.ui.components.PixelButtonStyle.GREEN,
                                        height = 42.dp,
                                        fontSize = 13,
                                        horizontalPadding = 14.dp,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }

                        }
                    }
                }
            }
        }
    }
}

private object MainWindowIconHelper {
    fun applyDarkBackground(window: java.awt.Window) {
        try {
            val bg = java.awt.Color(0x06, 0x0E, 0x1C)
            window.background = bg
            (window as? javax.swing.JFrame)?.let { frame ->
                frame.rootPane?.background = bg
                frame.contentPane?.background = bg
            }
        } catch (_: Exception) {}
    }

    fun applyWindowAndTaskbarIcon(window: java.awt.Window, resourcePath: String) {
        val stream = MainWindowIconHelper::class.java.getResourceAsStream(resourcePath) ?: return
        val img = stream.use { javax.imageio.ImageIO.read(it) } ?: return
        window.setIconImage(img)
        if (java.awt.Taskbar.isTaskbarSupported()) {
            val tb = java.awt.Taskbar.getTaskbar()
            if (tb.isSupported(java.awt.Taskbar.Feature.ICON_IMAGE)) {
                tb.iconImage = img
            }
        }
    }
}

/**
 * Если на ПК есть дискретная видеокарта (NVIDIA / AMD dGPU), а процесс запущен на встроенной без PRIME offload,
 * перезапускает процесс до инициализации Skiko с переменными окружения дискретной видеокарты.
 */
private fun relaunchWithDiscreteGpuIfNeeded(args: Array<String>): Boolean {
    val os = System.getProperty("os.name").lowercase()
    if (!os.contains("linux")) return false
    if (System.getenv("__NV_PRIME_RENDER_OFFLOAD") == "1" || System.getenv("DRI_PRIME") == "1") {
        return false
    }

    val hasNvidia = File("/proc/driver/nvidia/version").exists()
    val hasSecondCard = File("/sys/class/drm/card1").exists()
    if (!hasNvidia && !hasSecondCard) return false

    return try {
        val codeSource = MainWindowIconHelper::class.java.protectionDomain?.codeSource?.location?.toURI()?.let { File(it) }
        if (codeSource == null || !codeSource.isFile || !codeSource.name.endsWith(".jar")) {
            return false
        }
        val javaBin = File(System.getProperty("java.home"), "bin/java").absolutePath
        val cmd = mutableListOf(javaBin, "-jar", codeSource.absolutePath, "--gpu-offload-attempted")
        cmd.addAll(args)

        val pb = ProcessBuilder(cmd).inheritIO()
        val env = pb.environment()
        if (hasNvidia) {
            env["__NV_PRIME_RENDER_OFFLOAD"] = "1"
            env["__GLX_VENDOR_LIBRARY_NAME"] = "nvidia"
            env["__VK_LAYER_NV_optimus"] = "NVIDIA_only"
        } else {
            env["DRI_PRIME"] = "1"
        }
        pb.start()
        true
    } catch (_: Exception) {
        false
    }
}
