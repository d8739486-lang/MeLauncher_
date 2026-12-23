package com.el_launcher.service

import com.el_launcher.ui.theme.ThemeManager
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File

/**
 * Синхронизирует иконку активной темы с ярлыками Рабочего стола и меню приложений
 * на обеих ОС (Linux .desktop и Windows .lnk + .ico).
 * Использует уникальное имя файла на тему (theme_icon_<THEME>), чтобы обходить кэш иконок ОС.
 */
object DesktopIconSyncService {
    fun syncDesktopIconAsync() {
        Thread {
            try {
                syncNow()
            } catch (_: Exception) {}
        }.apply { isDaemon = true }.start()
    }

    fun syncNow() {
        val theme = ThemeManager.current
        val themeKey = theme.id.name.lowercase()
        val resPath = theme.iconPath

        val pngBytes = readIconBytes(resPath) ?: readIconBytes("icons/icon.png") ?: return
        val isWin = System.getProperty("os.name").contains("win", ignoreCase = true)

        if (isWin) {
            syncWindows(themeKey, pngBytes)
        } else {
            syncLinux(themeKey, pngBytes)
        }
    }

    private fun readIconBytes(resourcePath: String): ByteArray? {
        val stream = Thread.currentThread().contextClassLoader.getResourceAsStream(resourcePath)
            ?: DesktopIconSyncService::class.java.classLoader.getResourceAsStream(resourcePath)
        if (stream != null) {
            return stream.use { it.readBytes() }
        }
        val f = ResourceService.getFile(resourcePath)
        return if (f.exists() && f.isFile) f.readBytes() else null
    }

    private fun syncLinux(themeKey: String, pngBytes: ByteArray) {
        val iconFile = File(ConfigService.dataDir, "theme_icon_$themeKey.png")
        if (!iconFile.exists() || iconFile.length() != pngBytes.size.toLong()) {
            iconFile.parentFile?.mkdirs()
            iconFile.writeBytes(pngBytes)
        }

        val home = File(System.getProperty("user.home"))
        val desktopFiles = listOf(
            File(home, "Рабочий стол/MeLauncher.desktop"),
            File(home, "Desktop/MeLauncher.desktop"),
            File(home, ".local/share/applications/melauncher.desktop"),
            File(home, ".local/share/applications/el-launcher.desktop")
        )

        var anyChanged = false
        for (df in desktopFiles) {
            if (!df.exists() || !df.isFile) continue
            val content = df.readText(Charsets.UTF_8)
            val newLine = "Icon=${iconFile.absolutePath}"
            val updated = if (content.contains(Regex("^Icon=.*$", RegexOption.MULTILINE))) {
                content.replace(Regex("^Icon=.*$", RegexOption.MULTILINE), Regex.escapeReplacement(newLine))
            } else {
                content.trimEnd() + "\n$newLine\n"
            }
            if (updated != content) {
                df.writeText(updated, Charsets.UTF_8)
                df.setLastModified(System.currentTimeMillis())
                anyChanged = true
            }
        }

        if (anyChanged) {
            try {
                ProcessBuilder("kbuildsycoca6").redirectErrorStream(true).start()
            } catch (_: Exception) {}
        }
    }

    private fun syncWindows(themeKey: String, pngBytes: ByteArray) {
        val icoFile = File(ConfigService.dataDir, "theme_icon_$themeKey.ico")
        val icoBytes = wrapPngAsIco(pngBytes)
        if (!icoFile.exists() || icoFile.length() != icoBytes.size.toLong()) {
            icoFile.parentFile?.mkdirs()
            icoFile.writeBytes(icoBytes)
        }

        val safeIco = icoFile.absolutePath.replace("'", "''")
        val psScript = """
            ${'$'}ws = New-Object -ComObject WScript.Shell
            ${'$'}targets = @(
                (Join-Path ([Environment]::GetFolderPath('Desktop')) 'MeLauncher.lnk'),
                (Join-Path ([Environment]::GetFolderPath('Programs')) 'MeLauncher\MeLauncher.lnk'),
                (Join-Path ([Environment]::GetFolderPath('Programs')) 'MeLauncher.lnk')
            )
            ${'$'}changed = ${'$'}false
            foreach (${'$'}lnk in ${'$'}targets) {
                if (Test-Path ${'$'}lnk) {
                    ${'$'}s = ${'$'}ws.CreateShortcut(${'$'}lnk)
                    if (${'$'}s.IconLocation -ne '$safeIco,0') {
                        ${'$'}s.IconLocation = '$safeIco,0'
                        ${'$'}s.Save()
                        ${'$'}changed = ${'$'}true
                    }
                }
            }
            if (${'$'}changed) {
                Add-Type -TypeDefinition 'using System; using System.Runtime.InteropServices; public class IconRefresher { [DllImport("shell32.dll")] public static extern void SHChangeNotify(int wEventId, int uFlags, IntPtr dwItem1, IntPtr dwItem2); }'
                [IconRefresher]::SHChangeNotify(0x08000000, 0x0000, [IntPtr]::Zero, [IntPtr]::Zero)
            }
        """.trimIndent()

        try {
            ProcessBuilder("powershell", "-NoProfile", "-WindowStyle", "Hidden", "-Command", psScript)
                .redirectErrorStream(true)
                .start()
        } catch (_: Exception) {}
    }

    /** Упаковывает PNG в валидный Windows ICO (PNG-in-ICO, поддерживается с Windows Vista+). */
    private fun wrapPngAsIco(pngBytes: ByteArray): ByteArray {
        val baos = ByteArrayOutputStream(22 + pngBytes.size)
        val out = DataOutputStream(baos)
        fun writeLE16(v: Int) {
            out.write(v and 0xFF)
            out.write((v ushr 8) and 0xFF)
        }
        fun writeLE32(v: Int) {
            out.write(v and 0xFF)
            out.write((v ushr 8) and 0xFF)
            out.write((v ushr 16) and 0xFF)
            out.write((v ushr 24) and 0xFF)
        }
        // ICONDIR (6 bytes)
        writeLE16(0) // reserved
        writeLE16(1) // type = ICO
        writeLE16(1) // count = 1
        // ICONDIRENTRY (16 bytes)
        out.write(0) // width = 256 (0 means 256+)
        out.write(0) // height = 256
        out.write(0) // color count
        out.write(0) // reserved
        writeLE16(1) // planes
        writeLE16(32) // bit count
        writeLE32(pngBytes.size) // bytes in resource
        writeLE32(22) // image offset
        out.write(pngBytes)
        out.flush()
        return baos.toByteArray()
    }
}
