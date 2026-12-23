package com.el_launcher.installer

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

object InstallationManager {
    val isWindows: Boolean = System.getProperty("os.name").lowercase().contains("windows")

    fun getDefaultInstallPath(forAllUsers: Boolean): String {
        return if (isWindows) {
            if (forAllUsers) {
                val programFiles = System.getenv("ProgramFiles") ?: "C:\\Program Files"
                File(programFiles, "MeLauncher").absolutePath
            } else {
                val localAppData = System.getenv("LOCALAPPDATA")
                    ?: File(System.getProperty("user.home"), "AppData/Local").absolutePath
                File(localAppData, "MeLauncher").absolutePath
            }
        } else {
            if (forAllUsers) {
                "/opt/MeLauncher"
            } else {
                File(System.getProperty("user.home"), ".local/share/MeLauncher").absolutePath
            }
        }
    }

    fun resolveInstallDirectory(rawPath: String): File {
        val dir = File(rawPath.trim())
        if (dir.name.equals("MeLauncher", ignoreCase = true)) {
            return dir
        }
        val isRoot = dir.parentFile == null
        val hasExistingFiles = dir.exists() && dir.isDirectory && (dir.listFiles()?.isNotEmpty() == true)
        val alreadyHasLauncher = File(dir, "MeLauncher.jar").exists()
        return if (!alreadyHasLauncher && (isRoot || hasExistingFiles || !dir.exists())) {
            File(dir, "MeLauncher")
        } else {
            dir
        }
    }

    suspend fun performInstall(
        targetDir: File,
        createDesktop: Boolean,
        createStartMenu: Boolean,
        onProgress: (Float, String) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            onProgress(0.05f, "Подготовка директории установки...")
            if (!targetDir.exists()) {
                targetDir.mkdirs()
            }

            onProgress(0.15f, "Распаковка компонентов лаунчера...")
            val currentDir = File(System.getProperty("user.dir"))
            val selfLocation = try {
                File(InstallationManager::class.java.protectionDomain.codeSource.location.toURI())
            } catch (_: Exception) { null }
            val appSourceDir = if (selfLocation != null && selfLocation.isFile) selfLocation.parentFile else currentDir

            val bundleJar = listOf(
                File(appSourceDir, "MeLauncher.jar"),
                File(currentDir, "MeLauncher.jar"),
                selfLocation
            ).firstOrNull { it != null && it.exists() && it.isFile && it.name.endsWith(".jar") }

            val bundleRuntime = listOf(
                File(appSourceDir, "runtime"),
                File(currentDir, "runtime")
            ).firstOrNull { it.exists() && it.isDirectory }

            val payloadZipStream = javaClass.getResourceAsStream("/payload.zip")
            val payloadFolder = listOf(
                File(appSourceDir, "app_data"),
                File(currentDir, "app_data")
            ).firstOrNull { it.exists() && it.isDirectory }

            if (bundleJar != null && bundleJar.exists()) {
                val destJar = File(targetDir, "MeLauncher.jar")
                bundleJar.copyTo(destJar, overwrite = true)

                // Copy companion files from appSourceDir or currentDir (excluding Setup* files)
                val filesToCopy = listOf("MeLauncher.exe", "Uninstall.exe", "icon.ico", "icon.png", "MeLauncher.cmd", "MeLauncher.vbs")
                filesToCopy.forEach { name ->
                    val src = listOf(File(appSourceDir, name), File(currentDir, name)).firstOrNull { it.exists() }
                    if (src != null) {
                        src.copyTo(File(targetDir, name), overwrite = true)
                    }
                }

                // Extract icons if missing
                val targetIco = File(targetDir, "icon.ico")
                if (!targetIco.exists()) {
                    try {
                        javaClass.getResourceAsStream("/icons/icon.ico")?.use { input ->
                            targetIco.outputStream().use { out -> input.copyTo(out) }
                        }
                    } catch (_: Exception) {}
                }
                val targetPng = File(targetDir, "icon.png")
                if (!targetPng.exists()) {
                    try {
                        javaClass.getResourceAsStream("/icons/icon.png")?.use { input ->
                            targetPng.outputStream().use { out -> input.copyTo(out) }
                        }
                    } catch (_: Exception) {}
                }

                if (bundleRuntime != null && bundleRuntime.exists() && bundleRuntime.isDirectory) {
                    copyFolderWithProgress(bundleRuntime, File(targetDir, "runtime")) { fraction ->
                        onProgress(0.15f + fraction * 0.55f, "Копирование Java runtime: ${(fraction * 100).toInt()}%")
                    }
                }
            } else if (payloadZipStream != null) {
                unzipStream(payloadZipStream, targetDir) { fraction ->
                    onProgress(0.15f + fraction * 0.55f, "Распаковка: ${(fraction * 100).toInt()}%")
                }
            } else if (payloadFolder != null && payloadFolder.exists()) {
                copyFolderWithProgress(payloadFolder, targetDir) { fraction ->
                    onProgress(0.15f + fraction * 0.55f, "Копирование файлов: ${(fraction * 100).toInt()}%")
                }
            } else {
                // If running in development/local mode, copy current app jar/runtime
                val localJar = File(currentDir, "build/libs/MeLauncher-1.0.0.jar")
                if (localJar.exists()) {
                    val destJar = File(targetDir, "MeLauncher.jar")
                    localJar.copyTo(destJar, overwrite = true)
                }
            }

            onProgress(0.75f, "Создание исполняемых файлов запуска...")
            createLauncherLaunchers(targetDir)

            onProgress(0.85f, "Регистрация в системе...")
            registerUninstaller(targetDir)

            onProgress(0.90f, "Создание ярлыков...")
            val exeName = if (isWindows) "MeLauncher.exe" else "MeLauncher"
            if (createDesktop) {
                ShortcutService.createDesktopShortcut(targetDir, exeName)
            }
            if (createStartMenu) {
                ShortcutService.createStartMenuShortcut(targetDir, exeName)
            }

            onProgress(1.0f, "Установка успешно завершена!")
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun createLauncherLaunchers(targetDir: File) {
        if (isWindows) {
            // 1. MeLauncher.cmd launcher
            val cmdFile = File(targetDir, "MeLauncher.cmd")
            val cmdContent = """
                @echo off
                set "DIR=%~dp0"
                if exist "%DIR%runtime\bin\javaw.exe" (
                    start "" "%DIR%runtime\bin\javaw.exe" -jar "%DIR%MeLauncher.jar"
                ) else if exist "%DIR%runtime\bin\java.exe" (
                    start "" "%DIR%runtime\bin\java.exe" -jar "%DIR%MeLauncher.jar"
                ) else (
                    start "" javaw -jar "%DIR%MeLauncher.jar"
                )
            """.trimIndent()
            cmdFile.writeText(cmdContent)

            // 2. Silent VBS launcher (runs without console window flashing)
            val vbsFile = File(targetDir, "MeLauncher.vbs")
            val vbsContent = """
                Set WshShell = CreateObject("WScript.Shell")
                WshShell.Run chr(34) & WshShell.CurrentDirectory & "\MeLauncher.cmd" & chr(34), 0
                Set WshShell = Nothing
            """.trimIndent()
            vbsFile.writeText(vbsContent)

            // 3. Uninstall.cmd fallback launcher
            val uninstallCmd = File(targetDir, "Uninstall.cmd")
            uninstallCmd.writeText(
                """
                @echo off
                set "DIR=%~dp0"
                if exist "%DIR%runtime\bin\javaw.exe" (
                    start "" "%DIR%runtime\bin\javaw.exe" -jar "%DIR%MeLauncher.jar" --uninstall --dir="%DIR%"
                ) else (
                    start "" javaw -jar "%DIR%MeLauncher.jar" --uninstall --dir="%DIR%"
                )
                """.trimIndent()
            )

            // If MeLauncher.exe doesn't already exist, point to vbs or copy template
            val exeFile = File(targetDir, "MeLauncher.exe")
            if (!exeFile.exists()) {
                val exeResource = javaClass.getResourceAsStream("/windows/launcher_stub.exe")
                if (exeResource != null) {
                    exeResource.use { inp ->
                        exeFile.outputStream().use { out -> inp.copyTo(out) }
                    }
                } else {
                    // Fallback to cmd
                    cmdFile.copyTo(File(targetDir, "MeLauncher.bat"), overwrite = true)
                }
            }
        } else {
            val shFile = File(targetDir, "MeLauncher")
            val shContent = """
                #!/usr/bin/env bash
                DIR="$(cd "$(dirname "${'$'}{BASH_SOURCE[0]}")" && pwd)"
                if [ -x "${'$'}DIR/runtime/bin/java" ]; then
                    exec "${'$'}DIR/runtime/bin/java" -jar "${'$'}DIR/MeLauncher.jar" "${'$'}@"
                else
                    exec java -jar "${'$'}DIR/MeLauncher.jar" "${'$'}@"
                fi
            """.trimIndent()
            shFile.writeText(shContent)
            shFile.setExecutable(true, false)

            val uninstallSh = File(targetDir, "Uninstall")
            val uninstallShContent = """
                #!/usr/bin/env bash
                DIR="$(cd "$(dirname "${'$'}{BASH_SOURCE[0]}")" && pwd)"
                if [ -x "${'$'}DIR/runtime/bin/java" ]; then
                    exec "${'$'}DIR/runtime/bin/java" -jar "${'$'}DIR/MeLauncher.jar" --uninstall --dir="${'$'}DIR"
                else
                    exec java -jar "${'$'}DIR/MeLauncher.jar" --uninstall --dir="${'$'}DIR"
                fi
            """.trimIndent()
            uninstallSh.writeText(uninstallShContent)
            uninstallSh.setExecutable(true, false)
        }
    }

    private fun registerUninstaller(targetDir: File) {
        if (!isWindows) return
        try {
            val regKey = "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Uninstall\\MeLauncher"
            val uninstallExe = File(targetDir, "Uninstall.exe")
            val uninstallCmd = File(targetDir, "Uninstall.cmd")
            val uninstallString = if (uninstallExe.exists()) {
                "\"${uninstallExe.absolutePath}\""
            } else {
                "\"${uninstallCmd.absolutePath}\""
            }
            val iconPath = File(targetDir, "icon.ico").absolutePath

            fun regAdd(name: String, type: String, value: String) {
                ProcessBuilder("reg", "add", regKey, "/v", name, "/t", type, "/d", value, "/f")
                    .start().waitFor()
            }

            regAdd("DisplayName", "REG_SZ", "MeLauncher")
            regAdd("DisplayVersion", "REG_SZ", "1.0.0")
            regAdd("Publisher", "REG_SZ", "MeLauncher")
            regAdd("InstallLocation", "REG_SZ", targetDir.absolutePath)
            regAdd("DisplayIcon", "REG_SZ", iconPath)
            regAdd("UninstallString", "REG_SZ", uninstallString)
            regAdd("NoModify", "REG_DWORD", "1")
            regAdd("NoRepair", "REG_DWORD", "1")
        } catch (_: Exception) {}
    }

    fun detectInstallDir(dirArg: String?): File {
        if (!dirArg.isNullOrBlank()) {
            val f = File(dirArg.trim().trimEnd('\\', '/'))
            if (f.exists()) return f
        }
        val selfLocation = try {
            File(InstallationManager::class.java.protectionDomain.codeSource.location.toURI())
        } catch (_: Exception) { null }
        if (selfLocation != null && selfLocation.isFile) {
            return selfLocation.parentFile
        }
        return File(System.getProperty("user.dir"))
    }

    suspend fun performUninstall(
        installDir: File,
        removeData: Boolean,
        onProgress: (Float, String) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            onProgress(0.2f, "Удаление ярлыков...")
            ShortcutService.removeShortcuts("MeLauncher")

            if (isWindows) {
                onProgress(0.4f, "Удаление записи из системы...")
                try {
                    val regKey = "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Uninstall\\MeLauncher"
                    ProcessBuilder("reg", "delete", regKey, "/f").start().waitFor()
                } catch (_: Exception) {}
            }

            if (removeData) {
                onProgress(0.6f, "Удаление сборок и настроек...")
                try {
                    com.el_launcher.service.ConfigService.dataDir.deleteRecursively()
                } catch (_: Exception) {}
            }

            onProgress(0.85f, "Удаление файлов программы...")
            if (installDir.exists() && installDir.isDirectory) {
                // Safety check: only delete if it actually contains MeLauncher files
                val hasLauncher = File(installDir, "MeLauncher.jar").exists() || File(installDir, "MeLauncher.exe").exists()
                if (hasLauncher) {
                    if (isWindows) {
                        // Spawn delayed cmd deletion because current JVM holds locks on MeLauncher.jar / runtime
                        val path = installDir.absolutePath
                        ProcessBuilder(
                            "cmd", "/c",
                            "timeout /t 2 /nobreak >nul & rmdir /s /q \"$path\""
                        ).start()
                    } else {
                        val path = installDir.absolutePath
                        ProcessBuilder(
                            "sh", "-c",
                            "sleep 1 && rm -rf \"$path\""
                        ).start()
                    }
                }
            }

            onProgress(1.0f, "Удаление завершено!")
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun unzipStream(inputStream: InputStream, targetDir: File, onProgress: (Float) -> Unit) {
        val buffer = ByteArray(8192)
        var totalBytesRead = 0L
        ZipInputStream(inputStream).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val newFile = File(targetDir, entry.name)
                if (entry.isDirectory) {
                    newFile.mkdirs()
                } else {
                    newFile.parentFile?.mkdirs()
                    newFile.outputStream().use { fos ->
                        var len: Int
                        while (zis.read(buffer).also { len = it } > 0) {
                            fos.write(buffer, 0, len)
                            totalBytesRead += len
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        onProgress(1.0f)
    }

    private fun copyFolderWithProgress(source: File, target: File, onProgress: (Float) -> Unit) {
        val allFiles = source.walk().toList()
        val total = allFiles.size.toFloat()
        allFiles.forEachIndexed { index, file ->
            val relativePath = file.relativeTo(source).path
            val dest = File(target, relativePath)
            if (file.isDirectory) {
                dest.mkdirs()
            } else {
                dest.parentFile?.mkdirs()
                file.copyTo(dest, overwrite = true)
            }
            if (index % 10 == 0 || index == allFiles.size - 1) {
                onProgress((index + 1) / total)
            }
        }
    }
}
