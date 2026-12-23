package com.el_launcher.installer

import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import androidx.compose.ui.Alignment
import java.io.File

fun main() {
    runInstallerApplication()
}

fun runInstallerApplication() = application {
    val windowState = rememberWindowState(
        position = WindowPosition(Alignment.Center),
        width = 620.dp,
        height = 450.dp
    )

    Window(
        onCloseRequest = ::exitApplication,
        title = "Установка MeLauncher",
        state = windowState,
        resizable = false,
        icon = painterResource("icons/icon.png")
    ) {
        InstallerScreen(
            onExit = { launchApp, installPath ->
                if (launchApp) {
                    try {
                        val isWin = System.getProperty("os.name").lowercase().contains("windows")
                        val exeFile = if (isWin) {
                            val vbs = File(installPath, "MeLauncher.vbs")
                            val cmd = File(installPath, "MeLauncher.cmd")
                            val exe = File(installPath, "MeLauncher.exe")
                            when {
                                vbs.exists() -> vbs
                                exe.exists() -> exe
                                else -> cmd
                            }
                        } else {
                            File(installPath, "MeLauncher")
                        }

                        if (exeFile.exists()) {
                            if (isWin && exeFile.name.endsWith(".vbs")) {
                                ProcessBuilder("wscript", exeFile.absolutePath).directory(File(installPath)).start()
                            } else if (isWin && exeFile.name.endsWith(".cmd")) {
                                ProcessBuilder("cmd", "/c", "start", "", exeFile.absolutePath).directory(File(installPath)).start()
                            } else {
                                ProcessBuilder(exeFile.absolutePath).directory(File(installPath)).start()
                            }
                        }
                    } catch (_: Exception) {}
                }
                exitApplication()
            }
        )
    }
}

fun runUninstallerApplication(dirArg: String? = null) = application {
    val installDir = InstallationManager.detectInstallDir(dirArg)
    val windowState = rememberWindowState(
        position = WindowPosition(Alignment.Center),
        width = 520.dp,
        height = 280.dp
    )

    Window(
        onCloseRequest = ::exitApplication,
        title = "Удаление MeLauncher",
        state = windowState,
        resizable = false,
        icon = painterResource("icons/icon.png")
    ) {
        UninstallerScreen(
            installDir = installDir,
            onExit = ::exitApplication
        )
    }
}
