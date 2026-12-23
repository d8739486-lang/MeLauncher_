package com.el_launcher.installer

import java.io.File

object ShortcutService {
    private val isWindows = System.getProperty("os.name").lowercase().contains("windows")

    fun createDesktopShortcut(appDir: File, executableName: String, appName: String = "MeLauncher") {
        if (isWindows) {
            val desktopDir = File(System.getProperty("user.home"), "Desktop")
            val shortcutFile = File(desktopDir, "$appName.lnk")
            val targetExe = File(appDir, executableName)
            val iconFile = File(appDir, "icon.ico")
            createWindowsShortcut(shortcutFile, targetExe, appDir, iconFile)
        } else {
            val desktopDir = File(System.getProperty("user.home"), "Desktop")
            if (desktopDir.exists()) {
                val shortcutFile = File(desktopDir, "$appName.desktop")
                val targetExec = File(appDir, executableName)
                val iconFile = File(appDir, "icon.png")
                createLinuxShortcut(shortcutFile, targetExec, iconFile, appName)
            }
        }
    }

    fun removeShortcuts(appName: String = "MeLauncher") {
        if (isWindows) {
            val desktopDir = File(System.getProperty("user.home"), "Desktop")
            File(desktopDir, "$appName.lnk").delete()

            val appData = System.getenv("APPDATA") ?: System.getProperty("user.home")
            val startMenuPrograms = File(appData, "Microsoft/Windows/Start Menu/Programs")
            File(startMenuPrograms, "$appName.lnk").delete()
        } else {
            val desktopDir = File(System.getProperty("user.home"), "Desktop")
            File(desktopDir, "$appName.desktop").delete()

            val appsDir = File(System.getProperty("user.home"), ".local/share/applications")
            File(appsDir, "$appName.desktop").delete()
        }
    }

    fun createStartMenuShortcut(appDir: File, executableName: String, appName: String = "MeLauncher") {
        if (isWindows) {
            val appData = System.getenv("APPDATA") ?: System.getProperty("user.home")
            val startMenuPrograms = File(appData, "Microsoft/Windows/Start Menu/Programs")
            if (!startMenuPrograms.exists()) startMenuPrograms.mkdirs()
            val shortcutFile = File(startMenuPrograms, "$appName.lnk")
            val targetExe = File(appDir, executableName)
            val iconFile = File(appDir, "icon.ico")
            createWindowsShortcut(shortcutFile, targetExe, appDir, iconFile)
        } else {
            val appsDir = File(System.getProperty("user.home"), ".local/share/applications")
            if (!appsDir.exists()) appsDir.mkdirs()
            val shortcutFile = File(appsDir, "$appName.desktop")
            val targetExec = File(appDir, executableName)
            val iconFile = File(appDir, "icon.png")
            createLinuxShortcut(shortcutFile, targetExec, iconFile, appName)
        }
    }

    private fun createWindowsShortcut(shortcutFile: File, targetExe: File, workingDir: File, iconFile: File) {
        try {
            val vbsScript = """
                Set oWS = WScript.CreateObject("WScript.Shell")
                sLinkFile = "${shortcutFile.absolutePath.replace("\\", "\\\\")}"
                Set oLink = oWS.CreateShortcut(sLinkFile)
                oLink.TargetPath = "${targetExe.absolutePath.replace("\\", "\\\\")}"
                oLink.WorkingDirectory = "${workingDir.absolutePath.replace("\\", "\\\\")}"
                ${if (iconFile.exists()) "oLink.IconLocation = \"${iconFile.absolutePath.replace("\\", "\\\\")},0\"" else ""}
                oLink.Save
            """.trimIndent()

            val tempVbs = File.createTempFile("shortcut", ".vbs")
            tempVbs.writeText(vbsScript)
            ProcessBuilder("wscript", tempVbs.absolutePath).start().waitFor()
            tempVbs.delete()
        } catch (_: Exception) {
            // Fallback via PowerShell
            try {
                val psCommand = """
                    ${'$'}w = New-Object -ComObject WScript.Shell;
                    ${'$'}s = ${'$'}w.CreateShortcut('${shortcutFile.absolutePath}');
                    ${'$'}s.TargetPath = '${targetExe.absolutePath}';
                    ${'$'}s.WorkingDirectory = '${workingDir.absolutePath}';
                    ${if (iconFile.exists()) "${'$'}s.IconLocation = '${iconFile.absolutePath}';" else ""}
                    ${'$'}s.Save()
                """.trimIndent().replace("\n", " ")

                ProcessBuilder("powershell", "-NoProfile", "-Command", psCommand).start().waitFor()
            } catch (_: Exception) {}
        }
    }

    private fun createLinuxShortcut(shortcutFile: File, targetExec: File, iconFile: File, appName: String) {
        try {
            val desktopEntry = """
                [Desktop Entry]
                Type=Application
                Name=$appName
                Comment=Minecraft Launcher
                Exec="${targetExec.absolutePath}"
                Icon=${if (iconFile.exists()) iconFile.absolutePath else "minecraft"}
                Terminal=false
                Categories=Game;
            """.trimIndent()
            shortcutFile.writeText(desktopEntry)
            shortcutFile.setExecutable(true, false)
        } catch (_: Exception) {}
    }
}
