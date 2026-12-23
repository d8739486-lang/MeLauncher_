package com.el_launcher.service

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import java.io.File
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap

object ResourceService {
    private val bitmapCache = ConcurrentHashMap<String, ImageBitmap>()

    fun getStream(path: String): InputStream? {
        val normPath = path.replace('\\', '/')
        val cleanPath = normPath
            .removePrefix("src/main/resources/")
            .removePrefix("src/main/resources")
            .removePrefix("/")

        // 1. Classpath (works inside JAR, native distribution, on any OS)
        val stream = javaClass.getResourceAsStream("/$cleanPath")
        if (stream != null) return stream

        // 2. Direct local file (development in IDE)
        val localDev = File("src/main/resources/$cleanPath")
        if (localDev.exists()) return localDev.inputStream()

        // 3. Absolute or relative file path on disk
        val directFile = File(path)
        if (directFile.exists()) return directFile.inputStream()

        return null
    }

    fun getInputStream(path: String): InputStream? = getStream(path)

    fun loadBitmap(path: String): ImageBitmap? {
        val cached = bitmapCache[path]
        if (cached != null) return cached

        return try {
            getStream(path)?.use { stream ->
                val bmp = loadImageBitmap(stream)
                bitmapCache[path] = bmp
                bmp
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Guarantees a physical File on disk for APIs requiring java.io.File (e.g. fonts, external tools).
     * If the file is bundled inside the JAR, extracts it to ~/.el_launcher/resources_cache/...
     */
    fun getFile(path: String): File {
        val directFile = File(path)
        if (directFile.isAbsolute && directFile.exists()) return directFile

        val cleanPath = path.replace('\\', '/')
            .removePrefix("src/main/resources/")
            .removePrefix("src/main/resources")
            .removePrefix("/")

        val localDev = File("src/main/resources/$cleanPath")
        if (localDev.exists()) return localDev

        // Extract from classpath to local data dir cache
        val target = File(ConfigService.dataDir, "resources_cache/$cleanPath")
        if (target.exists() && target.length() > 0L) return target

        try {
            val stream = javaClass.getResourceAsStream("/$cleanPath")
            if (stream != null) {
                target.parentFile?.mkdirs()
                target.outputStream().use { out -> stream.copyTo(out) }
                return target
            }
        } catch (_: Exception) {}

        return directFile
    }

    val minecraftFontFamily: FontFamily by lazy {
        try {
            val boldFile = getFile("fonts/minecraft-bold.ttf")
            val regFile = getFile("fonts/minecraft.ttf")

            if (boldFile.exists() && boldFile.length() > 1000L) {
                FontFamily(
                    Font(boldFile, weight = FontWeight.Normal),
                    Font(boldFile, weight = FontWeight.Bold)
                )
            } else if (regFile.exists() && regFile.length() > 1000L) {
                FontFamily(Font(regFile))
            } else {
                FontFamily.Default
            }
        } catch (_: Exception) {
            FontFamily.Default
        }
    }
}
