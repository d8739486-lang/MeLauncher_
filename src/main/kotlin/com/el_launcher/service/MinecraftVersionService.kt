package com.el_launcher.service

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.net.HttpURLConnection
import java.net.URI

@Serializable
data class MojangVersion(
    val id: String,
    val type: String, // "release", "snapshot", "old_beta", "old_alpha"
    val url: String? = null,
    val releaseTime: String? = null
)

@Serializable
data class MojangVersionManifest(
    val latest: LatestVersion? = null,
    val versions: List<MojangVersion> = emptyList()
)

@Serializable
data class LatestVersion(
    val release: String? = null,
    val snapshot: String? = null
)

object MinecraftVersionService {
    private val json = Json { ignoreUnknownKeys = true }
    private val cacheFile = File(ConfigService.dataDir, "version_manifest.json")
    private var cachedManifest: MojangVersionManifest? = null

    // Fallback popular list if offline and no cache
    private val offlineFallbackReleases = listOf(
        "1.21.4", "1.21.3", "1.21.1", "1.21",
        "1.20.6", "1.20.4", "1.20.2", "1.20.1", "1.20",
        "1.19.4", "1.19.3", "1.19.2", "1.19",
        "1.18.2", "1.18.1", "1.18",
        "1.17.1", "1.16.5", "1.15.2", "1.14.4",
        "1.12.2", "1.8.9", "1.7.10"
    ).map { MojangVersion(id = it, type = "release") }

    fun getCachedVersionsFast(): List<MojangVersion> {
        if (cachedManifest != null && cachedManifest!!.versions.isNotEmpty()) {
            return cachedManifest!!.versions
        }
        if (cacheFile.exists()) {
            try {
                val cached = json.decodeFromString<MojangVersionManifest>(cacheFile.readText())
                if (cached.versions.isNotEmpty()) {
                    cachedManifest = cached
                    return cached.versions
                }
            } catch (_: Exception) {}
        }
        return offlineFallbackReleases
    }

    suspend fun getVersions(): List<MojangVersion> = withContext(Dispatchers.IO) {
        if (cachedManifest != null && cachedManifest!!.versions.isNotEmpty()) {
            return@withContext cachedManifest!!.versions
        }

        // Try load from local disk cache first
        if (cacheFile.exists()) {
            try {
                val cached = json.decodeFromString<MojangVersionManifest>(cacheFile.readText())
                if (cached.versions.isNotEmpty()) {
                    cachedManifest = cached
                }
            } catch (_: Exception) {}
        }

        // Try load from network in background / update cache
        try {
            val url = URI("https://launchermeta.mojang.com/mc/game/version_manifest_v2.json").toURL()
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 4000
                readTimeout = 4000
                requestMethod = "GET"
            }
            if (conn.responseCode == 200) {
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                val parsed = json.decodeFromString<MojangVersionManifest>(text)
                if (parsed.versions.isNotEmpty()) {
                    cachedManifest = parsed
                    try { cacheFile.writeText(text) } catch (_: Exception) {}
                    return@withContext parsed.versions
                }
            }
        } catch (_: Exception) {}

        return@withContext cachedManifest?.versions ?: offlineFallbackReleases
    }
}
