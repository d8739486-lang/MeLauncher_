package com.el_launcher.installer

import java.io.File

object ShortcutService {
    private val isWindows = System.getProperty("os.name").lowercase().contains("windows")

    private fun resolveLinuxDesktopDir(): File? {
        val home = File(System.getProperty("user.home"))
        try {
            val proc = ProcessBuilder("xdg-user-dir", "DESKTOP")
                .redirectErrorStream(true)
                .start()
            val out = proc.inputStream.bufferedReader().use { it.readText().trim() }
            if (proc.waitFor() == 0 && out.isNotBlank() && out != home.absolutePath) {
                val dir = File(out)
                if (dir.exists() && dir.isDirectory) return dir
            }
        } catch (_: Exception) {}

        return listOf(
            File(home, "Desktop"),
            File(home, "Рабочий стол")
        ).firstOrNull { it.exists() && it.isDirectory }
    }

    private fun installLinuxIcon(appDir: File): String {
        val srcIcon = File(appDir, "icon.png")
        if (!srcIcon.exists()) return "minecraft"
        return try {
            val home = File(System.getProperty("user.home"))
            val hicolorDir = File(home, ".local/share/icons/hicolor/256x256/apps")
            hicolorDir.mkdirs()
            val dstIcon = File(hicolorDir, "melauncher.png")
            srcIcon.copyTo(dstIcon, overwrite = true)
            dstIcon.absolutePath
        } catch (_: Exception) {
            srcIcon.absolutePath
        }
    }

    private fun refreshLinuxDesktopCaches(desktopShortcut: File?) {
        val home = File(System.getProperty("user.home"))
        if (desktopShortcut != null && desktopShortcut.exists()) {
            try {
                ProcessBuilder("gio", "set", desktopShortcut.absolutePath, "metadata::trusted", "true")
                    .redirectErrorStream(true)
                    .start()
                    .waitFor()
            } catch (_: Exception) {}
        }
        try {
            val appsDir = File(home, ".local/share/applications")
            if (appsDir.exists()) {
                ProcessBuilder("update-desktop-database", appsDir.absolutePath)
                    .redirectErrorStream(true)
                    .start()
                    .waitFor()
            }
        } catch (_: Exception) {}
        try {
            ProcessBuilder("kbuildsycoca6")
                .redirectErrorStream(true)
                .start()
                .waitFor()
        } catch (_: Exception) {}
    }

    fun createDesktopShortcut(appDir: File, executableName: String, appName: String = "MeLauncher") {
        if (isWindows) {
            val desktopDir = File(System.getProperty("user.home"), "Desktop")
            val shortcutFile = File(desktopDir, "$appName.lnk")
            val targetExe = File(appDir, executableName)
            val iconFile = File(appDir, "icon.ico")
            createWindowsShortcut(shortcutFile, targetExe, appDir, iconFile)
        } else {
            val desktopDir = resolveLinuxDesktopDir() ?: return
            val shortcutFile = File(desktopDir, "$appName.desktop")
            val targetExec = File(appDir, executableName)
            val iconPath = installLinuxIcon(appDir)
            createLinuxShortcut(shortcutFile, targetExec, appDir, iconPath, appName)
            refreshLinuxDesktopCaches(shortcutFile)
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
            val home = File(System.getProperty("user.home"))
            listOfNotNull(
                resolveLinuxDesktopDir(),
                File(home, "Desktop"),
                File(home, "Рабочий стол")
            ).distinct().forEach { dir ->
                File(dir, "$appName.desktop").delete()
            }

            val appsDir = File(home, ".local/share/applications")
            File(appsDir, "$appName.desktop").delete()
            File(appsDir, "melauncher.desktop").delete()
            refreshLinuxDesktopCaches(null)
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
            val shortcutFile = File(appsDir, "melauncher.desktop")
            val targetExec = File(appDir, executableName)
            val iconPath = installLinuxIcon(appDir)
            createLinuxShortcut(shortcutFile, targetExec, appDir, iconPath, appName)
            refreshLinuxDesktopCaches(null)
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

    private fun createLinuxShortcut(
        shortcutFile: File,
        targetExec: File,
        workingDir: File,
        iconPath: String,
        appName: String
    ) {
        try {
            val desktopEntry = """
                [Desktop Entry]
                Type=Application
                Name=$appName
                Comment=Minecraft Launcher
                Exec="${targetExec.absolutePath}"
                Path=${workingDir.absolutePath}
                Icon=$iconPath
                Terminal=false
                Categories=Game;
                StartupWMClass=melauncher
            """.trimIndent() + "\n"
            shortcutFile.writeText(desktopEntry)
            shortcutFile.setExecutable(true, false)
        } catch (_: Exception) {}
    }
}
