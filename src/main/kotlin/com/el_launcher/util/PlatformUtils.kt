package com.el_launcher.util

import java.awt.FileDialog
import java.awt.Frame
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import javax.swing.JFileChooser

object PlatformUtils {
    fun openFileOrUrl(target: String) {
        try {
            ProcessBuilder("xdg-open", target).start()
        } catch (_: Exception) {
            try {
                ProcessBuilder("gio", "open", target).start()
            } catch (_: Exception) {
                try {
                    val desktop = java.awt.Desktop.getDesktop()
                    if (desktop.isSupported(java.awt.Desktop.Action.BROWSE)) {
                        desktop.browse(java.net.URI(target))
                    }
                } catch (_: Exception) {}
            }
        }
    }

    fun openFolder(folder: File) {
        folder.mkdirs()
        try {
            ProcessBuilder("xdg-open", folder.absolutePath).start()
        } catch (_: Exception) {
            try {
                ProcessBuilder("gio", "open", folder.absolutePath).start()
            } catch (_: Exception) {
                try {
                    val desktop = java.awt.Desktop.getDesktop()
                    if (desktop.isSupported(java.awt.Desktop.Action.OPEN)) {
                        desktop.open(folder)
                    }
                } catch (_: Exception) {}
            }
        }
    }

    private val isWindows: Boolean
        get() = System.getProperty("os.name").contains("win", ignoreCase = true)

    fun chooseDirectory(title: String, initialDir: File? = null): File? {
        if (isWindows) {
            try {
                val safeTitle = title.replace("'", "''")
                val initPath = initialDir?.takeIf { it.exists() }?.absolutePath?.replace("'", "''") ?: ""
                val psScript = buildString {
                    append("Add-Type -AssemblyName System.Windows.Forms; ")
                    append("\$d = New-Object System.Windows.Forms.FolderBrowserDialog; ")
                    append("\$d.Description = '$safeTitle'; ")
                    if (initPath.isNotEmpty()) append("\$d.SelectedPath = '$initPath'; ")
                    append("if (\$d.ShowDialog() -eq 'OK') { Write-Output \$d.SelectedPath }")
                }
                val process = ProcessBuilder("powershell", "-NoProfile", "-Command", psScript).start()
                val line = BufferedReader(InputStreamReader(process.inputStream)).readLine()?.trim()
                val exitCode = process.waitFor()
                if (exitCode == 0 && !line.isNullOrBlank()) {
                    val f = File(line)
                    if (f.exists() || f.parentFile?.exists() == true) return f
                }
                return null
            } catch (_: Exception) {}
        }

        // Try native yad file chooser (GTK on Wayland/Linux); if yad runs, do not fall through on user cancel
        var yadAvailable = false
        try {
            val cmd = mutableListOf("yad", "--file", "--directory", "--title=$title")
            if (initialDir != null && initialDir.exists()) {
                cmd.add("--filename=${initialDir.absolutePath}/")
            }
            val process = ProcessBuilder(cmd).start()
            yadAvailable = true
            val reader = BufferedReader(InputStreamReader(process.inputStream))
            val line = reader.readLine()?.trim()
            val exitCode = process.waitFor()
            if (exitCode == 0 && !line.isNullOrBlank()) {
                val f = File(line)
                if (f.exists() || f.parentFile?.exists() == true) return f
            }
            return null
        } catch (_: Exception) {
            if (yadAvailable) return null
        }

        // Fallback to JFileChooser
        try {
            val chooser = JFileChooser().apply {
                dialogTitle = title
                fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                isAcceptAllFileFilterUsed = false
                if (initialDir != null && initialDir.exists()) {
                    currentDirectory = initialDir
                }
            }
            val result = chooser.showOpenDialog(null)
            return if (result == JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
        } catch (_: Exception) {}

        // Fallback to FileDialog
        try {
            System.setProperty("apple.awt.fileDialogForDirectories", "true")
            val dialog = FileDialog(null as Frame?, title, FileDialog.LOAD).apply {
                if (initialDir != null && initialDir.exists()) {
                    directory = initialDir.absolutePath
                }
                isVisible = true
            }
            val d = dialog.directory
            val f = dialog.file
            if (d != null && f != null) {
                return File(d, f)
            } else if (d != null) {
                return File(d)
            }
            return null
        } catch (_: Exception) {}

        return null
    }

    fun chooseFile(title: String, initialDir: File? = null, filterExtensions: List<String>? = null): File? {
        if (isWindows) {
            try {
                val dialog = FileDialog(null as Frame?, title, FileDialog.LOAD).apply {
                    if (initialDir != null && initialDir.exists()) {
                        directory = initialDir.absolutePath
                    }
                    if (!filterExtensions.isNullOrEmpty()) {
                        file = filterExtensions.joinToString(";") { "*.$it" }
                    }
                    isVisible = true
                }
                val d = dialog.directory
                val f = dialog.file
                return if (d != null && f != null) File(d, f) else null
            } catch (_: Exception) {}
        }

        // Try native yad file chooser; if yad runs, do not fall through on user cancel
        var yadAvailable = false
        try {
            val cmd = mutableListOf("yad", "--file", "--title=$title")
            if (initialDir != null && initialDir.exists()) {
                cmd.add("--filename=${initialDir.absolutePath}/")
            }
            if (!filterExtensions.isNullOrEmpty()) {
                val patterns = filterExtensions.joinToString(" ") { "*.$it" }
                cmd.add("--file-filter=$patterns")
            }
            val process = ProcessBuilder(cmd).start()
            yadAvailable = true
            val reader = BufferedReader(InputStreamReader(process.inputStream))
            val line = reader.readLine()?.trim()
            val exitCode = process.waitFor()
            if (exitCode == 0 && !line.isNullOrBlank()) {
                val f = File(line)
                if (f.exists()) return f
            }
            return null
        } catch (_: Exception) {
            if (yadAvailable) return null
        }

        // Fallback to FileDialog
        try {
            val dialog = FileDialog(null as Frame?, title, FileDialog.LOAD).apply {
                if (initialDir != null && initialDir.exists()) {
                    directory = initialDir.absolutePath
                }
                isVisible = true
            }
            val d = dialog.directory
            val f = dialog.file
            return if (d != null && f != null) File(d, f) else null
        } catch (_: Exception) {}

        // Fallback to JFileChooser
        try {
            val chooser = JFileChooser().apply {
                dialogTitle = title
                fileSelectionMode = JFileChooser.FILES_ONLY
                if (initialDir != null && initialDir.exists()) {
                    currentDirectory = initialDir
                }
            }
            val result = chooser.showOpenDialog(null)
            return if (result == JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
        } catch (_: Exception) {}

        return null
    }
}
