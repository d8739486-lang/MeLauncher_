package com.el_launcher.service

import java.io.File
import java.util.concurrent.ConcurrentHashMap

object SharedOptionsService {
    val sharedOptionsFile = File(ConfigService.dataDir, "shared_options.txt")
    private val preLaunchSnapshots = ConcurrentHashMap<String, Map<String, String>>()

    init {
        initIfMissing()
    }

    fun initIfMissing() {
        if (!sharedOptionsFile.exists() || sharedOptionsFile.length() < 20L) {
            val existing = ConfigService.instancesDir.listFiles()
                ?.map { File(it, "options.txt") }
                ?.firstOrNull { it.exists() && it.length() > 50L }
            if (existing != null) {
                try {
                    existing.copyTo(sharedOptionsFile, overwrite = true)
                } catch (_: Exception) {}
            }
        }
    }

    private data class McVersionInfo(
        val isLegacyPre17: Boolean,
        val isPre111: Boolean,
        val isPre113: Boolean
    )

    private fun parseVersionInfo(gameVersion: String): McVersionInfo {
        val v = gameVersion.trim().lowercase()
        if (v.isEmpty()) return McVersionInfo(isLegacyPre17 = false, isPre111 = false, isPre113 = false)

        if (v.startsWith("b1.") || v.startsWith("a1.") || v.startsWith("c0.") || v.startsWith("rd-") || v.startsWith("inf-")) {
            return McVersionInfo(isLegacyPre17 = true, isPre111 = true, isPre113 = true)
        }

        val parts = v.split(".", "-", " ").mapNotNull { it.toIntOrNull() }
        val major = parts.getOrNull(0) ?: 1
        val minor = parts.getOrNull(1) ?: 20

        if (major < 1) {
            return McVersionInfo(isLegacyPre17 = true, isPre111 = true, isPre113 = true)
        }
        if (major > 1) {
            return McVersionInfo(isLegacyPre17 = false, isPre111 = false, isPre113 = false)
        }

        return McVersionInfo(
            isLegacyPre17 = minor <= 6,
            isPre111 = minor <= 10,
            isPre113 = minor <= 12
        )
    }

    private fun chunksToLegacyRenderDistance(chunks: Int): Int = when {
        chunks >= 13 -> 0 // Far
        chunks >= 7 -> 1  // Normal
        chunks >= 4 -> 2  // Short
        else -> 3         // Tiny
    }

    private fun legacyRenderDistanceToChunks(idx: Int): Int = when (idx) {
        0 -> 16
        1 -> 8
        2 -> 4
        else -> 2
    }

    private fun formatLangForVersion(lang: String, isPre111: Boolean): String {
        val parts = lang.split("_")
        if (parts.size != 2) return lang
        return if (isPre111) {
            "${parts[0].lowercase()}_${parts[1].uppercase()}"
        } else {
            "${parts[0].lowercase()}_${parts[1].lowercase()}"
        }
    }

    /**
     * Called before Minecraft launch.
     * Propagates shared settings into instance options.txt, converting formats for the target Minecraft version.
     */
    fun syncToInstance(instanceDir: File, gameVersion: String = "") {
        initIfMissing()
        if (!sharedOptionsFile.exists() || sharedOptionsFile.length() < 20L) return

        val instOptionsFile = File(instanceDir, "options.txt")
        val ver = parseVersionInfo(gameVersion)
        val isLegacy = ver.isLegacyPre17 || LegacyResourceService.isLegacyVersion(gameVersion, null)

        try {
            val sharedMap = parseOptions(sharedOptionsFile)
            val instMap = if (instOptionsFile.exists()) {
                parseOptions(instOptionsFile).toMutableMap()
            } else {
                LinkedHashMap()
            }

            if (!instOptionsFile.exists() && !isLegacy && !ver.isPre113) {
                sharedOptionsFile.copyTo(instOptionsFile, overwrite = true)
                preLaunchSnapshots[instanceDir.absolutePath] = parseOptions(instOptionsFile)
                return
            }

            for ((key, rawValue) in sharedMap) {
                if (key == "version" || key == "lastServer") continue

                if (key.startsWith("key_")) {
                    val isModernKey = rawValue.startsWith("key.keyboard.") || rawValue.startsWith("key.mouse.")
                    if (ver.isPre113 && isModernKey) continue
                    if (!ver.isPre113 && !isModernKey && rawValue.toIntOrNull() != null) continue
                    instMap[key] = rawValue
                    continue
                }

                if (key.startsWith("soundCategory_")) {
                    if (isLegacy) continue
                    instMap[key] = rawValue
                    continue
                }

                when (key) {
                    "renderDistance" -> {
                        val num = rawValue.toIntOrNull()
                        if (num != null) {
                            instMap[key] = if (isLegacy) {
                                // If sharedMap somehow has legacy 0..3, keep; if chunks (>3), convert to 0..3
                                val chunks = if (num <= 3) legacyRenderDistanceToChunks(num) else num
                                chunksToLegacyRenderDistance(chunks).toString()
                            } else {
                                // Modern expects chunks (>= 2). Avoid writing legacy 0/1 as 0/1 chunks.
                                val chunks = if (num <= 3) legacyRenderDistanceToChunks(num) else num
                                chunks.toString()
                            }
                        }
                    }
                    "lang" -> {
                        instMap[key] = formatLangForVersion(rawValue, ver.isPre111)
                    }
                    "sound", "music" -> {
                        if (isLegacy) {
                            instMap[key] = rawValue
                        }
                    }
                    else -> {
                        instMap[key] = rawValue
                    }
                }
            }

            if (isLegacy) {
                sharedMap["soundCategory_master"]?.let { instMap["sound"] = it }
                sharedMap["soundCategory_music"]?.let { instMap["music"] = it }
            }

            writeOptions(instOptionsFile, instMap)
            preLaunchSnapshots[instanceDir.absolutePath] = HashMap(instMap)
        } catch (_: Exception) {}
    }

    /**
     * Called when Minecraft process exits.
     * Saves only settings actually modified during the session back to shared_options.txt,
     * converting version-specific values back to canonical format.
     */
    fun syncFromInstance(instanceDir: File, gameVersion: String = "") {
        val instOptionsFile = File(instanceDir, "options.txt")
        if (!instOptionsFile.exists() || instOptionsFile.length() < 20L) return

        val ver = parseVersionInfo(gameVersion)
        val isLegacy = ver.isLegacyPre17 || LegacyResourceService.isLegacyVersion(gameVersion, null)

        try {
            val instMap = parseOptions(instOptionsFile)
            val preMap = preLaunchSnapshots.remove(instanceDir.absolutePath)
            val sharedMap = if (sharedOptionsFile.exists()) {
                parseOptions(sharedOptionsFile).toMutableMap()
            } else {
                LinkedHashMap()
            }

            for ((key, value) in instMap) {
                if (key == "version" || key == "lastServer") continue

                // Only sync back keys that actually changed during this game session (if we have a snapshot)
                if (preMap != null && preMap[key] == value) continue

                when (key) {
                    "renderDistance" -> {
                        val num = value.toIntOrNull() ?: continue
                        val canonicalChunks = if (isLegacy && num in 0..3) {
                            legacyRenderDistanceToChunks(num)
                        } else {
                            num
                        }
                        sharedMap[key] = canonicalChunks.toString()
                    }
                    "lang" -> {
                        sharedMap[key] = formatLangForVersion(value, isPre111 = false)
                    }
                    "sound" -> {
                        if (isLegacy) {
                            sharedMap["soundCategory_master"] = value
                        } else {
                            sharedMap[key] = value
                        }
                    }
                    "music" -> {
                        if (isLegacy) {
                            sharedMap["soundCategory_music"] = value
                        } else {
                            sharedMap[key] = value
                        }
                    }
                    else -> {
                        sharedMap[key] = value
                    }
                }
            }

            writeOptions(sharedOptionsFile, sharedMap)
        } catch (_: Exception) {}
    }

    private fun parseOptions(file: File): LinkedHashMap<String, String> {
        val map = LinkedHashMap<String, String>()
        try {
            file.forEachLine { line ->
                val trimmed = line.trim()
                if (trimmed.isNotEmpty() && !trimmed.startsWith("#")) {
                    val colonIdx = trimmed.indexOf(':')
                    if (colonIdx > 0) {
                        val k = trimmed.substring(0, colonIdx).trim()
                        val v = trimmed.substring(colonIdx + 1).trim()
                        map[k] = v
                    }
                }
            }
        } catch (_: Exception) {}
        return map
    }

    private fun writeOptions(file: File, map: Map<String, String>) {
        try {
            val content = map.entries.joinToString("\n") { "${it.key}:${it.value}" }
            file.writeText(content + "\n")
        } catch (_: Exception) {}
    }
}
