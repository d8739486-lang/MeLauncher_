package com.el_launcher.service

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.loadImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

object ImageCacheService {
    private val cacheDir = File(ConfigService.dataDir, "cache/images").apply { mkdirs() }
    private val memCache = ConcurrentHashMap<String, ImageBitmap>()

    private fun md5(input: String): String {
        val bytes = MessageDigest.getInstance("MD5").digest(input.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }

    suspend fun getImage(url: String?): ImageBitmap? {
        if (url.isNullOrBlank()) return null
        memCache[url]?.let { return it }

        return withContext(Dispatchers.IO) {
            val hash = md5(url)
            val cachedFile = File(cacheDir, "$hash.img")

            if (!cachedFile.exists() || cachedFile.length() == 0L) {
                try {
                    val conn = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
                        connectTimeout = 8000
                        readTimeout = 8000
                        setRequestProperty("User-Agent", "MeLauncher/1.0 (ModrinthClient)")
                    }
                    if (conn.responseCode in 200..299) {
                        val bytes = conn.inputStream.use { it.readBytes() }
                        if (bytes.isNotEmpty()) {
                            cachedFile.writeBytes(bytes)
                        }
                    } else {
                        return@withContext null
                    }
                } catch (_: Exception) {
                    return@withContext null
                }
            }

            try {
                val bytes = cachedFile.readBytes()
                val bitmap = loadImageBitmap(ByteArrayInputStream(bytes))
                memCache[url] = bitmap
                bitmap
            } catch (_: Exception) {
                cachedFile.delete()
                null
            }
        }
    }
}

@Composable
fun rememberAsyncImage(url: String?): ImageBitmap? {
    var bitmap by remember(url) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(url) {
        if (!url.isNullOrBlank()) {
            bitmap = ImageCacheService.getImage(url)
        } else {
            bitmap = null
        }
    }
    return bitmap
}
