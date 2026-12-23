package com.el_launcher.installer

import java.awt.BorderLayout
import java.awt.Color
import java.awt.Dimension
import java.awt.Font
import java.awt.GraphicsEnvironment
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.zip.ZipFile
import javax.swing.BorderFactory
import javax.swing.JFrame
import javax.swing.JLabel
import javax.swing.JOptionPane
import javax.swing.JPanel
import javax.swing.JProgressBar
import javax.swing.SwingUtilities
import javax.swing.UIManager
import kotlin.system.exitProcess

/**
 * Self-updater process.
 *
 * Args: --self-update <targetJar> <downloadUrl> <relaunchExe|-> <coreUrl|-> <coreSha256|-> <libsUrl|-> <libsSha256|->
 *
 * Split mode (coreUrl + libsUrl + hashes present): downloads the small core jar (launcher code) and
 * downloads lib/MeLauncher-libs.jar only when its SHA-256 differs from the installed one.
 * Legacy mode: downloads the single fat jar from <downloadUrl>.
 * Nothing is replaced until every download is verified; temp files are always removed.
 */
object SelfUpdaterWindow {
    private class Ui {
        private var frame: JFrame? = null
        private var label: JLabel? = null
        private var bar: JProgressBar? = null

        init {
            if (!GraphicsEnvironment.isHeadless()) {
                try {
                    UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName())
                } catch (_: Exception) {}
                SwingUtilities.invokeAndWait {
                    val f = JFrame("Обновление MeLauncher").apply {
                        defaultCloseOperation = JFrame.DO_NOTHING_ON_CLOSE
                        isResizable = false
                        size = Dimension(440, 150)
                        setLocationRelativeTo(null)
                        try {
                            SelfUpdaterWindow::class.java.getResourceAsStream("/icons/icon.png")?.use { inp ->
                                iconImage = javax.imageio.ImageIO.read(inp)
                            }
                        } catch (_: Exception) {}
                        addWindowListener(object : java.awt.event.WindowAdapter() {
                            override fun windowClosing(e: java.awt.event.WindowEvent?) {
                                val res = JOptionPane.showConfirmDialog(
                                    this@apply,
                                    "Обновление ещё идёт. Точно прервать?",
                                    "Подтверждение",
                                    JOptionPane.YES_NO_OPTION,
                                    JOptionPane.WARNING_MESSAGE
                                )
                                if (res == JOptionPane.YES_OPTION) {
                                    exitProcess(1)
                                }
                            }
                        })
                    }
                    val panel = JPanel(BorderLayout(10, 12)).apply {
                        border = BorderFactory.createCompoundBorder(
                            BorderFactory.createLineBorder(Color(0x38, 0x33, 0x2F), 2),
                            BorderFactory.createEmptyBorder(16, 18, 16, 18)
                        )
                        background = Color(0x1E, 0x1B, 0x18)
                    }
                    val l = JLabel("Подготовка к обновлению...").apply {
                        foreground = Color.WHITE
                        font = Font("SansSerif", Font.BOLD, 13)
                    }
                    val b = JProgressBar(0, 100).apply {
                        isStringPainted = true
                        value = 0
                        preferredSize = Dimension(400, 26)
                        background = Color(0x14, 0x12, 0x10)
                        foreground = Color(0x52, 0xA5, 0x35)
                        border = BorderFactory.createLineBorder(Color(0x38, 0x33, 0x2F), 1)
                        setUI(object : javax.swing.plaf.basic.BasicProgressBarUI() {
                            override fun getSelectionBackground(): Color = Color.WHITE
                            override fun getSelectionForeground(): Color = Color.WHITE
                        })
                    }
                    panel.add(l, BorderLayout.NORTH)
                    panel.add(b, BorderLayout.CENTER)
                    f.contentPane = panel
                    f.isVisible = true
                    frame = f
                    label = l
                    bar = b
                }
            }
        }

        fun status(text: String) {
            if (frame == null) {
                println(text)
                return
            }
            SwingUtilities.invokeLater { label?.text = text }
        }

        fun progress(pct: Int) {
            val p = pct.coerceIn(0, 100)
            SwingUtilities.invokeLater {
                bar?.isIndeterminate = false
                bar?.value = p
            }
        }

        fun close() {
            val f = frame ?: return
            try {
                SwingUtilities.invokeAndWait { f.dispose() }
            } catch (_: Exception) {}
        }

        fun error(msg: String) {
            val f = frame
            if (f == null) {
                System.err.println(msg)
                return
            }
            try {
                SwingUtilities.invokeAndWait {
                    f.dispose()
                    JOptionPane.showMessageDialog(null, msg, "Обновление MeLauncher", JOptionPane.ERROR_MESSAGE)
                }
            } catch (_: Exception) {}
        }
    }

    private fun arg(args: Array<String>, i: Int): String? =
        args.getOrNull(i)?.takeIf { it.isNotBlank() && it != "-" }

    private fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { inp ->
            val buf = ByteArray(65536)
            while (true) {
                val n = inp.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun download(url: String, dest: File, onBytes: (Long, Long) -> Unit) {
        dest.parentFile?.mkdirs()
        if (dest.exists()) dest.delete()
        val conn = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 30000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "MeLauncher-Updater")
            setRequestProperty("Cache-Control", "no-cache")
        }
        val code = conn.responseCode
        if (code !in 200..299) throw RuntimeException("Сервер вернул код $code")
        val total = conn.contentLengthLong
        var done = 0L
        val buffer = ByteArray(32768)
        conn.inputStream.use { input ->
            dest.outputStream().use { output ->
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    output.write(buffer, 0, read)
                    done += read
                    onBytes(done, total)
                }
            }
        }
        if (total > 0 && dest.length() != total) {
            throw RuntimeException("Файл скачан не полностью (${dest.length()} из $total байт)")
        }
    }

    /** Downloads with up to 3 attempts, verifies SHA-256 (when given) and that the file is a valid archive. */
    private fun downloadVerified(
        ui: Ui,
        label: String,
        url: String,
        dest: File,
        sha: String?,
        minSize: Long,
        from: Int,
        to: Int
    ) {
        var last: Exception? = null
        for (attempt in 1..3) {
            try {
                download(url, dest) { done, total ->
                    val mbDone = String.format("%.1f", done / (1024.0 * 1024.0))
                    if (total > 0) {
                        val frac = done.toDouble() / total
                        ui.progress(from + ((to - from) * frac).toInt())
                        ui.status("$label: $mbDone / ${String.format("%.1f", total / (1024.0 * 1024.0))} МБ")
                    } else {
                        ui.status("$label: $mbDone МБ")
                    }
                }
                ui.status("Проверка: $label")
                if (dest.length() < minSize) throw RuntimeException("Файл слишком мал")
                if (sha != null && !sha256(dest).equals(sha, ignoreCase = true)) {
                    throw RuntimeException("Контрольная сумма не совпала")
                }
                ZipFile(dest).use { zip ->
                    if (zip.size() < 1) throw RuntimeException("Пустой JAR-архив")
                }
                ui.progress(to)
                return
            } catch (e: Exception) {
                last = e
                dest.delete()
                if (attempt < 3) Thread.sleep(800)
            }
        }
        throw RuntimeException("$label: ${last?.message ?: "ошибка загрузки"}")
    }

    private fun moveWithRetry(src: File, dst: File) {
        var lastErr: Exception? = null
        for (attempt in 1..15) {
            try {
                dst.parentFile?.mkdirs()
                Files.move(src.toPath(), dst.toPath(), StandardCopyOption.REPLACE_EXISTING)
                return
            } catch (e: Exception) {
                lastErr = e
                Thread.sleep(400)
            }
        }
        throw lastErr ?: RuntimeException("Не удалось заменить ${dst.name}")
    }

    fun run(args: Array<String>) {
        val idx = args.indexOf("--self-update")
        if (idx < 0 || args.size < idx + 3) {
            exitProcess(1)
        }
        val targetJar = File(args[idx + 1])
        val downloadUrl = args[idx + 2]
        val relaunchExe = arg(args, idx + 3)?.let { File(it) }
        val coreUrl = arg(args, idx + 4)
        val coreSha = arg(args, idx + 5)
        val libsUrl = arg(args, idx + 6)
        val libsSha = arg(args, idx + 7)

        val ui = Ui()
        val targetDir = targetJar.parentFile
        val tmpCore = File(targetDir, "${targetJar.name}.tmp")
        val libsFile = File(targetDir, "lib/MeLauncher-libs.jar")
        val tmpLibs = File(targetDir, "lib/MeLauncher-libs.jar.tmp")

        try {
            ui.status("Ожидание закрытия лаунчера...")
            Thread.sleep(900)

            val splitMode = coreUrl != null && coreSha != null && libsUrl != null && libsSha != null
            if (splitMode) {
                val needLibs = !libsFile.exists() || !sha256(libsFile).equals(libsSha, ignoreCase = true)
                val coreFrom = if (needLibs) 85 else 0
                if (needLibs) {
                    downloadVerified(ui, "Установка дополнительных зависимостей", libsUrl!!, tmpLibs, libsSha, 1_000_000L, 0, 85)
                }
                downloadVerified(ui, "Лаунчер", coreUrl!!, tmpCore, coreSha, 10_000L, coreFrom, 98)

                ui.status("Установка обновления...")
                if (needLibs) moveWithRetry(tmpLibs, libsFile)
                moveWithRetry(tmpCore, targetJar)
            } else {
                downloadVerified(ui, "Лаунчер", downloadUrl, tmpCore, null, 1_000_000L, 0, 98)
                ui.status("Установка обновления...")
                moveWithRetry(tmpCore, targetJar)
            }
            ui.progress(100)
            ui.close()

            if (System.getProperty("melauncher.noRelaunch") == "true") {
                exitProcess(0)
            }
            if (relaunchExe != null && relaunchExe.exists()) {
                ProcessBuilder(relaunchExe.absolutePath)
                    .directory(relaunchExe.parentFile)
                    .start()
            } else {
                val javaHome = System.getProperty("java.home")
                val isWin = System.getProperty("os.name").lowercase().contains("win")
                val javaBin = if (isWin) {
                    File(javaHome, "bin/javaw.exe").takeIf { it.exists() } ?: File(javaHome, "bin/java.exe")
                } else {
                    File(javaHome, "bin/java")
                }
                ProcessBuilder(javaBin.absolutePath, "-jar", targetJar.absolutePath)
                    .directory(targetDir)
                    .start()
            }
            exitProcess(0)
        } catch (e: Exception) {
            tmpCore.delete()
            tmpLibs.delete()
            ui.error("Ошибка обновления: ${e.message ?: "неизвестная ошибка"}")
            exitProcess(1)
        }
    }
}
