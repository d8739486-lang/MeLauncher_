package com.el_launcher.service

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpHandler
import com.sun.net.httpserver.HttpServer
import kotlinx.serialization.json.Json
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import java.io.InputStream
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.imageio.ImageIO

object LegacyResourceService {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private var activeServer: HttpServer? = null

    fun isLegacyVersion(gameVersion: String, assetIndexId: String?): Boolean {
        if (assetIndexId == "pre-1.6" || assetIndexId == "legacy") return true
        val lower = gameVersion.lowercase()
        if (lower.startsWith("rd-") || lower.startsWith("c") || lower.startsWith("inf-") ||
            lower.startsWith("in-") || lower.startsWith("a") || lower.startsWith("b")) {
            return true
        }
        val match = Regex("""^(\d+)\.(\d+)""").find(gameVersion)
        if (match != null) {
            val major = match.groupValues[1].toIntOrNull() ?: 1
            val minor = match.groupValues[2].toIntOrNull() ?: 0
            if (major == 1 && minor < 6) return true
            if (major < 1) return true
        }
        return false
    }

    /**
     * Guarantees icon_16x16.png and icon_32x32.png exist and are valid PNG images
     * in all locations expected by launchwrapper and the game.
     */
    fun ensureIconFiles(assetsDir: File, effectiveAssetsDir: File, instanceDir: File) {
        val targets = listOf(
            File(assetsDir, "icons"),
            File(assetsDir, "virtual/pre-1.6/icons"),
            File(assetsDir, "virtual/legacy/icons"),
            File(effectiveAssetsDir, "icons"),
            File(instanceDir, "resources/icons"),
            File(instanceDir, "icons"),
            File(instanceDir, "assets/icons")
        )

        for (dir in targets) {
            dir.mkdirs()
            val icon16 = File(dir, "icon_16x16.png")
            val icon32 = File(dir, "icon_32x32.png")
            if (!icon16.exists() || icon16.length() < 50L) {
                writeFallbackIcon(icon16, 16)
            }
            if (!icon32.exists() || icon32.length() < 50L) {
                writeFallbackIcon(icon32, 32)
            }
        }
    }

    private fun writeFallbackIcon(target: File, size: Int) {
        try {
            target.parentFile?.mkdirs()
            try {
                if (target.exists() || Files.isSymbolicLink(target.toPath())) {
                    target.delete()
                }
            } catch (_: Exception) {}

            val resStream = ResourceService.getInputStream("icons/icon.png")
            if (resStream != null) {
                resStream.use { s ->
                    val orig = ImageIO.read(s)
                    if (orig != null) {
                        val scaled = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
                        val g = scaled.createGraphics()
                        g.drawImage(orig, 0, 0, size, size, null)
                        g.dispose()
                        ImageIO.write(scaled, "png", target)
                        return
                    }
                }
            }

            // Simple colored square if icon.png not found
            val fallback = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
            val g = fallback.createGraphics()
            g.color = Color(85, 170, 0) // Minecraft green
            g.fillRect(0, 0, size, size)
            g.dispose()
            ImageIO.write(fallback, "png", target)
        } catch (_: Exception) {}
    }

    /**
     * Physically copies all legacy sounds and music into <instanceDir>/resources
     * so that the game finds them instantly without relying on symlinks.
     */
    fun prepareResources(instanceDir: File, assetsDir: File, assetIndexId: String) {
        val actualIdx = if (assetIndexId.isBlank()) "pre-1.6" else assetIndexId
        val indexFile = File(MinecraftDownloadService.indexesDir, "$actualIdx.json")
        if (!indexFile.exists()) return

        try {
            val indexData = json.decodeFromString<AssetIndex>(indexFile.readText())
            val objectsDir = MinecraftDownloadService.objectsDir
            val resourcesDir = File(instanceDir, "resources").apply { mkdirs() }
            val vDir = File(assetsDir, "virtual/$actualIdx").apply { mkdirs() }
            val lDir = File(assetsDir, "virtual/legacy").apply { mkdirs() }

            for ((relPath, obj) in indexData.objects) {
                val sub = obj.hash.take(2)
                val src = File(objectsDir, "$sub/${obj.hash}")
                if (!src.exists()) continue

                // 1. In virtual directories
                val destV = File(vDir, relPath)
                if (!destV.exists() || destV.length() != obj.size) {
                    destV.parentFile?.mkdirs()
                    try { Files.copy(src.toPath(), destV.toPath(), StandardCopyOption.REPLACE_EXISTING) } catch (_: Exception) {}
                }
                val destL = File(lDir, relPath)
                if (!destL.exists() || destL.length() != obj.size) {
                    destL.parentFile?.mkdirs()
                    try { Files.copy(src.toPath(), destL.toPath(), StandardCopyOption.REPLACE_EXISTING) } catch (_: Exception) {}
                }

                // 2. In <instanceDir>/resources
                val destRes = File(resourcesDir, relPath)
                if (!destRes.exists() || destRes.length() != obj.size) {
                    destRes.parentFile?.mkdirs()
                    try { Files.copy(src.toPath(), destRes.toPath(), StandardCopyOption.REPLACE_EXISTING) } catch (_: Exception) {}
                }
            }
        } catch (_: Exception) {}
    }

    /**
     * Starts an in-memory HTTP proxy for legacy Minecraft sound downloads.
     * When old Minecraft requests http://s3.amazonaws.com/MinecraftResources/,
     * it receives the full XML directory of sound/music assets.
     */
    @Synchronized
    fun startProxy(assetsDir: File, instanceDir: File, assetIndexId: String): Int {
        stopProxy()

        val actualIdx = if (assetIndexId.isBlank()) "pre-1.6" else assetIndexId
        val indexFile = File(MinecraftDownloadService.indexesDir, "$actualIdx.json")
        val indexData = if (indexFile.exists()) {
            try { json.decodeFromString<AssetIndex>(indexFile.readText()) } catch (_: Exception) { null }
        } else null

        val xmlResponse = buildS3Xml(indexData)
        val objectsDir = MinecraftDownloadService.objectsDir
        val resourcesDir = File(instanceDir, "resources")
        val vDir = File(assetsDir, "virtual/$actualIdx")

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/", object : HttpHandler {
            override fun handle(exchange: HttpExchange) {
                try {
                    val rawUri = exchange.requestURI.toString()
                    val path = exchange.requestURI.path ?: "/"

                    // Directory list request: http://s3.amazonaws.com/MinecraftResources/ or root
                    if (path == "/" || path == "/MinecraftResources" || path == "/MinecraftResources/" ||
                        rawUri.contains("s3.amazonaws.com/MinecraftResources/") || rawUri.endsWith("/MinecraftResources/")
                    ) {
                        val bytes = xmlResponse.toByteArray(Charsets.UTF_8)
                        exchange.responseHeaders.set("Content-Type", "application/xml; charset=utf-8")
                        exchange.sendResponseHeaders(200, bytes.size.toLong())
                        exchange.responseBody.use { it.write(bytes) }
                        return
                    }

                    // Individual file request: e.g. /MinecraftResources/sound/step/grass1.ogg
                    var relPath = path.removePrefix("/MinecraftResources").removePrefix("/")
                    if (relPath.startsWith("http://") || relPath.startsWith("https://")) {
                        relPath = relPath.substringAfter("MinecraftResources/").removePrefix("/")
                    }

                    // Try finding file in resourcesDir, vDir, or objectsDir
                    val fileInRes = File(resourcesDir, relPath)
                    val fileInV = File(vDir, relPath)
                    val targetFile = if (fileInRes.exists() && fileInRes.length() > 0L) {
                        fileInRes
                    } else if (fileInV.exists() && fileInV.length() > 0L) {
                        fileInV
                    } else {
                        val obj = indexData?.objects?.get(relPath)
                        if (obj != null) {
                            val sub = obj.hash.take(2)
                            File(objectsDir, "$sub/${obj.hash}")
                        } else null
                    }

                    if (targetFile != null && targetFile.exists() && targetFile.length() > 0L) {
                        val contentType = when {
                            relPath.endsWith(".ogg") -> "audio/ogg"
                            relPath.endsWith(".mus") -> "application/octet-stream"
                            relPath.endsWith(".wav") -> "audio/wav"
                            relPath.endsWith(".png") -> "image/png"
                            else -> "application/octet-stream"
                        }
                        exchange.responseHeaders.set("Content-Type", contentType)
                        exchange.sendResponseHeaders(200, targetFile.length())
                        exchange.responseBody.use { out ->
                            targetFile.inputStream().use { input -> input.copyTo(out) }
                        }
                    } else {
                        exchange.sendResponseHeaders(404, -1)
                    }
                } catch (_: Exception) {
                    try { exchange.sendResponseHeaders(500, -1) } catch (_: Exception) {}
                }
            }
        })

        server.executor = null
        server.start()
        activeServer = server
        return server.address.port
    }

    @Synchronized
    fun stopProxy() {
        try {
            activeServer?.stop(0)
        } catch (_: Exception) {}
        activeServer = null
    }

    private fun buildS3Xml(indexData: AssetIndex?): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<ListBucketResult xmlns=\"http://s3.amazonaws.com/doc/2006-03-01/\">\n")
        sb.append("  <Name>MinecraftResources</Name>\n")
        sb.append("  <Prefix></Prefix>\n")
        sb.append("  <Marker></Marker>\n")
        sb.append("  <MaxKeys>1000</MaxKeys>\n")
        sb.append("  <IsTruncated>false</IsTruncated>\n")

        if (indexData != null) {
            for ((key, obj) in indexData.objects) {
                // Include audio and streaming assets
                if (key.endsWith(".ogg") || key.endsWith(".mus") || key.endsWith(".wav") ||
                    key.startsWith("sound/") || key.startsWith("newsound/") ||
                    key.startsWith("music/") || key.startsWith("newmusic/") ||
                    key.startsWith("streaming/")
                ) {
                    sb.append("  <Contents>\n")
                    sb.append("    <Key>").append(key).append("</Key>\n")
                    sb.append("    <Size>").append(obj.size).append("</Size>\n")
                    sb.append("  </Contents>\n")
                }
            }
        }

        sb.append("</ListBucketResult>")
        return sb.toString()
    }
}
