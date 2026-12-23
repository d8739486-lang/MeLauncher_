package com.el_launcher.util

import androidx.compose.runtime.*
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.loadImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile

object ArchiveIconLoader {
    private val cache = ConcurrentHashMap<String, ImageBitmap>()
    private val misses = ConcurrentHashMap.newKeySet<String>()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val logoRegex = Regex("""logoFile\s*=\s*["']([^"']+)["']""")
    private val catalogueIconRegex = Regex("""catalogueImageIcon\s*=\s*["']([^"']+)["']""")

    fun loadIconFromArchive(file: File): ImageBitmap? {
        if (!file.exists() || !file.isFile) return null
        val key = "${file.absolutePath}:${file.lastModified()}"
        cache[key]?.let { return it }
        if (misses.contains(key)) return null

        val lower = file.name.lowercase().removeSuffix(".disabled")
        if (!lower.endsWith(".jar") && !lower.endsWith(".zip")) {
            misses.add(key)
            return null
        }

        val bitmap = try {
            ZipFile(file).use { zip ->
                val candidatePaths = mutableListOf<String>()

                // 1. Fabric: fabric.mod.json -> "icon"
                zip.getEntry("fabric.mod.json")?.let { entry ->
                    try {
                        val text = zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() }
                        val elem = json.parseToJsonElement(text) as? JsonObject
                        when (val iconEl = elem?.get("icon")) {
                            is JsonPrimitive -> iconEl.content.takeIf { it.isNotBlank() }?.let { candidatePaths.add(it) }
                            is JsonObject -> {
                                iconEl.values.mapNotNull { (it as? JsonPrimitive)?.content }.firstOrNull()?.let {
                                    candidatePaths.add(it)
                                }
                            }
                            else -> {}
                        }
                    } catch (_: Exception) {}
                }

                // 2. Forge / NeoForge: META-INF/neoforge.mods.toml or META-INF/mods.toml -> logoFile / catalogueImageIcon
                for (tomlPath in listOf("META-INF/neoforge.mods.toml", "META-INF/mods.toml")) {
                    zip.getEntry(tomlPath)?.let { entry ->
                        try {
                            val text = zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() }
                            logoRegex.find(text)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }?.let {
                                candidatePaths.add(it)
                            }
                            catalogueIconRegex.find(text)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }?.let {
                                candidatePaths.add(it)
                            }
                        } catch (_: Exception) {}
                    }
                }

                // 3. Quilt: quilt.mod.json -> quilt_loader.metadata.icon
                zip.getEntry("quilt.mod.json")?.let { entry ->
                    try {
                        val text = zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() }
                        val root = json.parseToJsonElement(text) as? JsonObject
                        val meta = (root?.get("quilt_loader") as? JsonObject)?.get("metadata") as? JsonObject
                        when (val iconEl = meta?.get("icon")) {
                            is JsonPrimitive -> iconEl.content.takeIf { it.isNotBlank() }?.let { candidatePaths.add(it) }
                            is JsonObject -> {
                                iconEl.values.mapNotNull { (it as? JsonPrimitive)?.content }.firstOrNull()?.let {
                                    candidatePaths.add(it)
                                }
                            }
                            else -> {}
                        }
                    } catch (_: Exception) {}
                }

                // 4. Common fallbacks (resourcepacks, Forge/Fabric mods without explicit metadata)
                candidatePaths.addAll(listOf("pack.png", "icon.png", "logo.png"))

                var resolved: ImageBitmap? = null
                for (raw in candidatePaths) {
                    val clean = raw.trimStart('/')
                    val entry = zip.getEntry(clean) ?: continue
                    resolved = tryDecode(zip, entry)
                    if (resolved != null) break
                }

                // 5. Fallback scan for assets/<modid>/icon.png, logo.png or root *icon*.png / *logo*.png
                if (resolved == null) {
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val e = entries.nextElement()
                        if (e.isDirectory) continue
                        val n = e.name.lowercase()
                        val isRootImg = !n.contains('/') && n.endsWith(".png") && (n.contains("icon") || n.contains("logo"))
                        if (isRootImg ||
                            (n.startsWith("assets/") && (n.endsWith("/icon.png") || n.endsWith("/logo.png") || n.endsWith("/mod icon.png"))) ||
                            n.endsWith("mod_icon.png")
                        ) {
                            resolved = tryDecode(zip, e)
                            if (resolved != null) break
                        }
                    }
                }

                resolved
            }
        } catch (_: Exception) {
            null
        }

        if (bitmap != null) {
            cache[key] = bitmap
        } else {
            misses.add(key)
        }
        return bitmap
    }

    private fun tryDecode(zip: ZipFile, entry: java.util.zip.ZipEntry): ImageBitmap? {
        return try {
            val bytes = zip.getInputStream(entry).use { it.readBytes() }
            if (bytes.isEmpty()) null else loadImageBitmap(ByteArrayInputStream(bytes))
        } catch (_: Exception) {
            null
        }
    }
}

@Composable
fun rememberArchiveIcon(file: File): ImageBitmap? {
    var bitmap by remember(file.absolutePath, file.lastModified()) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(file.absolutePath, file.lastModified()) {
        bitmap = withContext(Dispatchers.IO) {
            ArchiveIconLoader.loadIconFromArchive(file)
        }
    }
    return bitmap
}
