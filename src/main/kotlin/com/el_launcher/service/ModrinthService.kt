package com.el_launcher.service

import androidx.compose.runtime.mutableStateMapOf
import com.el_launcher.model.Instance
import com.el_launcher.model.ModLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder

@Serializable
data class ModrinthSearchResult(
    val hits: List<ModrinthHit> = emptyList(),
    val offset: Int = 0,
    val limit: Int = 20,
    val total_hits: Int = 0
)

@Serializable
data class ModrinthHit(
    val project_id: String,
    val project_type: String = "mod",
    val slug: String,
    val author: String? = null,
    val title: String,
    val description: String = "",
    val categories: List<String> = emptyList(),
    val versions: List<String> = emptyList(),
    val downloads: Long = 0,
    val follows: Long = 0,
    val icon_url: String? = null,
    val gallery: List<String> = emptyList()
)

@Serializable
data class ModrinthProject(
    val id: String,
    val slug: String,
    val title: String,
    val description: String = "",
    val body: String = "",
    val project_type: String = "mod",
    val icon_url: String? = null,
    val team: String? = null,
    val issues_url: String? = null,
    val source_url: String? = null,
    val wiki_url: String? = null,
    val discord_url: String? = null,
    val donation_urls: List<ModrinthDonation> = emptyList(),
    val gallery: List<ModrinthGalleryItem> = emptyList()
)

@Serializable
data class ModrinthGalleryItem(
    val url: String,
    val featured: Boolean = false,
    val title: String? = null,
    val description: String? = null,
    val ordering: Int = 0
)

@Serializable
data class ModrinthDonation(
    val id: String? = null,
    val platform: String? = null,
    val url: String
)

@Serializable
data class ModrinthTeamMember(
    val role: String = "Member",
    val user: ModrinthUser
)

@Serializable
data class ModrinthUser(
    val id: String? = null,
    val username: String,
    val avatar_url: String? = null
)

@Serializable
data class ModrinthDependency(
    val version_id: String? = null,
    val project_id: String? = null,
    val file_name: String? = null,
    val dependency_type: String = "required"
)

@Serializable
data class ModrinthVersion(
    val id: String,
    val project_id: String? = null,
    val name: String,
    val version_number: String? = null,
    val version_type: String? = null,
    val game_versions: List<String> = emptyList(),
    val loaders: List<String> = emptyList(),
    val files: List<ModrinthFile> = emptyList(),
    val dependencies: List<ModrinthDependency> = emptyList()
)

@Serializable
data class ModrinthFile(
    val url: String,
    val filename: String,
    val primary: Boolean = false,
    val size: Long = 0
)

@Serializable
data class InstalledEntry(
    val projectId: String,
    val slug: String,
    val title: String,
    val projectType: String,
    val filename: String,
    val versionId: String,
    val iconUrl: String? = null,
    val versionName: String? = null,
    val author: String? = null
)

object ModrinthService {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; prettyPrint = true }
    private const val BASE_URL = "https://api.modrinth.com/v2"
    val installingProjects = mutableStateMapOf<String, Boolean>()

    private fun getInstalledRecordFile(instance: Instance): File {
        return File(ConfigService.instancesDir, "${instance.id}/modrinth_installed.json")
    }

    fun getInstalledProjects(instance: Instance): Map<String, InstalledEntry> {
        val file = getInstalledRecordFile(instance)
        if (!file.exists()) return emptyMap()
        return try {
            val list = json.decodeFromString<List<InstalledEntry>>(file.readText())
            list.associateBy { it.projectId }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun saveInstalledProjects(instance: Instance, entries: List<InstalledEntry>) {
        val file = getInstalledRecordFile(instance)
        try {
            file.writeText(json.encodeToString(entries))
        } catch (_: Exception) {}
    }

    suspend fun search(
        query: String = "",
        projectType: String = "mod",
        gameVersion: String? = null,
        loader: String? = null,
        offset: Int = 0,
        limit: Int = 20
    ): ModrinthSearchResult = withContext(Dispatchers.IO) {
        try {
            val facetsList = mutableListOf<String>()
            facetsList.add("[\"project_type:$projectType\"]")
            if (!gameVersion.isNullOrBlank()) {
                facetsList.add("[\"versions:$gameVersion\"]")
            }
            if (!loader.isNullOrBlank() && projectType == "mod") {
                val l = loader.lowercase()
                facetsList.add("[\"categories:$l\"]")
            }
            val facetsJson = "[${facetsList.joinToString(",")}]"
            val encodedFacets = URLEncoder.encode(facetsJson, "UTF-8")
            val trimmedQuery = query.trim()
            val encodedQuery = URLEncoder.encode(trimmedQuery, "UTF-8")
            val sortIndex = if (trimmedQuery.isNotEmpty()) "relevance" else "downloads"

            val urlStr = "$BASE_URL/search?query=$encodedQuery&facets=$encodedFacets&offset=$offset&limit=$limit&index=$sortIndex"
            val conn = (URI(urlStr).toURL().openConnection() as HttpURLConnection).apply {
                setRequestProperty("User-Agent", "MeLauncher/1.0 (ModrinthClient)")
                connectTimeout = 5000
                readTimeout = 6000
            }

            if (conn.responseCode in 200..299) {
                val content = conn.inputStream.bufferedReader().use { it.readText() }
                val res = json.decodeFromString<ModrinthSearchResult>(content)
                if (trimmedQuery.isNotEmpty() && offset == 0) {
                    val qLower = trimmedQuery.lowercase()
                    val sortedHits = res.hits.sortedBy { hit ->
                        val t = hit.title.lowercase()
                        val s = hit.slug.lowercase()
                        when {
                            t == qLower || s == qLower -> 0
                            t.startsWith(qLower) || s.startsWith(qLower) -> 1
                            else -> 2
                        }
                    }
                    res.copy(hits = sortedHits)
                } else {
                    res
                }
            } else {
                ModrinthSearchResult()
            }
        } catch (e: Exception) {
            ModrinthSearchResult()
        }
    }

    suspend fun getProject(idOrSlug: String): ModrinthProject? = withContext(Dispatchers.IO) {
        try {
            val urlStr = "$BASE_URL/project/$idOrSlug"
            val conn = (URI(urlStr).toURL().openConnection() as HttpURLConnection).apply {
                setRequestProperty("User-Agent", "MeLauncher/1.0 (ModrinthClient)")
                connectTimeout = 8000
                readTimeout = 8000
            }

            if (conn.responseCode in 200..299) {
                val content = conn.inputStream.bufferedReader().use { it.readText() }
                json.decodeFromString<ModrinthProject>(content)
            } else null
        } catch (_: Exception) {
            null
        }
    }

    suspend fun getTeam(teamId: String): List<ModrinthTeamMember> = withContext(Dispatchers.IO) {
        try {
            val urlStr = "$BASE_URL/team/$teamId/members"
            val conn = (URI(urlStr).toURL().openConnection() as HttpURLConnection).apply {
                setRequestProperty("User-Agent", "MeLauncher/1.0 (ModrinthClient)")
                connectTimeout = 8000
                readTimeout = 8000
            }

            if (conn.responseCode in 200..299) {
                val content = conn.inputStream.bufferedReader().use { it.readText() }
                json.decodeFromString<List<ModrinthTeamMember>>(content)
            } else emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private val forgeTokenRegex = Regex("""(^|[-_+])forge([-_+.]|$)""")
    private val neoforgeTokenRegex = Regex("""(^|[-_+])neoforge([-_+.]|$)""")

    private fun isForgeOnlyJar(v: ModrinthVersion): Boolean {
        val primary = v.files.firstOrNull { it.primary } ?: v.files.firstOrNull()
        val fname = primary?.filename?.lowercase() ?: ""
        if (forgeTokenRegex.containsMatchIn(fname) && !neoforgeTokenRegex.containsMatchIn(fname)) return true
        val hasForgeLoader = v.loaders.any { it.equals("forge", ignoreCase = true) }
        val hasNeoForgeLoader = v.loaders.any { it.equals("neoforge", ignoreCase = true) }
        return hasForgeLoader && !hasNeoForgeLoader
    }

    private fun filterVersionsForLoader(versions: List<ModrinthVersion>, loader: String?): List<ModrinthVersion> {
        if (loader.isNullOrBlank()) return versions
        val l = loader.lowercase()
        val matchingLoader = versions.filter { v ->
            v.loaders.isEmpty() || v.loaders.any { it.equals(l, ignoreCase = true) }
        }
        if (l == "neoforge") {
            // Never pick a Forge-only jar (e.g. *-forge-*.jar without "neoforge") on NeoForge
            val nonForge = matchingLoader.filter { !isForgeOnlyJar(it) }
            // Prefer versions explicitly tagged only neoforge or with neoforge in filename
            return nonForge.sortedBy { v ->
                val primary = v.files.firstOrNull { it.primary } ?: v.files.firstOrNull()
                val fname = primary?.filename?.lowercase() ?: ""
                when {
                    fname.contains("neoforge") -> 0
                    v.loaders.none { it.equals("forge", ignoreCase = true) } -> 1
                    else -> 2
                }
            }
        }
        if (l == "forge") {
            return matchingLoader.filter { v ->
                val primary = v.files.firstOrNull { it.primary } ?: v.files.firstOrNull()
                val fname = primary?.filename?.lowercase() ?: ""
                !fname.contains("neoforge")
            }
        }
        return matchingLoader
    }

    suspend fun getCompatibleVersion(
        projectId: String,
        gameVersion: String?,
        loader: String?,
        installed: Map<String, InstalledEntry> = emptyMap()
    ): ModrinthVersion? = withContext(Dispatchers.IO) {
        try {
            val params = mutableListOf<String>()
            if (!gameVersion.isNullOrBlank()) {
                val gvJson = "[\"$gameVersion\"]"
                params.add("game_versions=${URLEncoder.encode(gvJson, "UTF-8")}")
            }
            if (!loader.isNullOrBlank()) {
                val loaderJson = "[\"${loader.lowercase()}\"]"
                params.add("loaders=${URLEncoder.encode(loaderJson, "UTF-8")}")
            }

            val query = if (params.isNotEmpty()) "?" + params.joinToString("&") else ""
            val urlStr = "$BASE_URL/project/$projectId/version$query"
            val conn = (URI(urlStr).toURL().openConnection() as HttpURLConnection).apply {
                setRequestProperty("User-Agent", "MeLauncher/1.0 (ModrinthClient)")
                connectTimeout = 8000
                readTimeout = 8000
            }

            if (conn.responseCode in 200..299) {
                val content = conn.inputStream.bufferedReader().use { it.readText() }
                val rawVersions = json.decodeFromString<List<ModrinthVersion>>(content)
                val versions = filterVersionsForLoader(rawVersions, loader)
                val releases = versions.filter { it.version_type.equals("release", ignoreCase = true) }
                val pool = releases.ifEmpty { versions }

                if (installed.isNotEmpty()) {
                    val matchingInstalled = pool.firstOrNull { ver ->
                        ver.dependencies
                            .filter { it.dependency_type.equals("required", ignoreCase = true) && !it.project_id.isNullOrBlank() && !it.version_id.isNullOrBlank() }
                            .all { dep ->
                                val existing = installed[dep.project_id]
                                existing == null || existing.versionId == dep.version_id
                            }
                    }
                    if (matchingInstalled != null) return@withContext matchingInstalled
                }

                pool.firstOrNull()
            } else null
        } catch (_: Exception) {
            null
        }
    }

    suspend fun getCompatibleVersions(
        projectId: String,
        gameVersion: String?,
        loader: String?
    ): List<ModrinthVersion> = withContext(Dispatchers.IO) {
        try {
            val params = mutableListOf<String>()
            if (!gameVersion.isNullOrBlank()) {
                val gvJson = "[\"$gameVersion\"]"
                params.add("game_versions=${URLEncoder.encode(gvJson, "UTF-8")}")
            }
            if (!loader.isNullOrBlank()) {
                val loaderJson = "[\"${loader.lowercase()}\"]"
                params.add("loaders=${URLEncoder.encode(loaderJson, "UTF-8")}")
            }

            val query = if (params.isNotEmpty()) "?" + params.joinToString("&") else ""
            val urlStr = "$BASE_URL/project/$projectId/version$query"
            val conn = (URI(urlStr).toURL().openConnection() as HttpURLConnection).apply {
                setRequestProperty("User-Agent", "MeLauncher/1.0 (ModrinthClient)")
                connectTimeout = 8000
                readTimeout = 8000
            }

            if (conn.responseCode in 200..299) {
                val content = conn.inputStream.bufferedReader().use { it.readText() }
                val rawVersions = json.decodeFromString<List<ModrinthVersion>>(content)
                filterVersionsForLoader(rawVersions, loader)
            } else emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun getVersion(versionId: String): ModrinthVersion? = withContext(Dispatchers.IO) {
        try {
            val urlStr = "$BASE_URL/version/$versionId"
            val conn = (URI(urlStr).toURL().openConnection() as HttpURLConnection).apply {
                setRequestProperty("User-Agent", "MeLauncher/1.0 (ModrinthClient)")
                connectTimeout = 8000
                readTimeout = 8000
            }
            if (conn.responseCode in 200..299) {
                val content = conn.inputStream.bufferedReader().use { it.readText() }
                json.decodeFromString<ModrinthVersion>(content)
            } else null
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun installDependencies(
        version: ModrinthVersion,
        instance: Instance,
        visitedProjects: MutableSet<String>
    ) {
        val requiredDeps = version.dependencies.filter { it.dependency_type.equals("required", ignoreCase = true) }
        if (requiredDeps.isEmpty()) return

        for (dep in requiredDeps) {
            val depProjectId = dep.project_id ?: continue
            val installed = getInstalledProjects(instance)
            val existingEntry = installed[depProjectId]
            val needsSpecificMismatchFix = existingEntry != null && !dep.version_id.isNullOrBlank() && existingEntry.versionId != dep.version_id
            if (visitedProjects.contains(depProjectId) || (existingEntry != null && !needsSpecificMismatchFix)) {
                continue
            }
            visitedProjects.add(depProjectId)

            try {
                val depProject = getProject(depProjectId) ?: continue
                val loaderParam = if (depProject.project_type == "mod") {
                    if (instance.loader == ModLoader.VANILLA) null else instance.loader.name.lowercase()
                } else null

                var depVer: ModrinthVersion? = null
                if (!dep.version_id.isNullOrBlank()) {
                    val candidate = getVersion(dep.version_id)
                    if (candidate != null) {
                        val gvOk = candidate.game_versions.isEmpty() || candidate.game_versions.contains(instance.gameVersion)
                        val loaderOk = loaderParam == null || candidate.loaders.isEmpty() ||
                            candidate.loaders.any { it.equals(loaderParam, ignoreCase = true) }
                        val notWrongForgeJar = !(loaderParam.equals("neoforge", ignoreCase = true) && isForgeOnlyJar(candidate))
                        if (gvOk && loaderOk && notWrongForgeJar) {
                            depVer = candidate
                        }
                    }
                }
                if (depVer == null) {
                    if (existingEntry != null) continue
                    depVer = getCompatibleVersion(depProjectId, instance.gameVersion, loaderParam, installed)
                }

                if (depVer != null) {
                    val depHit = ModrinthHit(
                        project_id = depProject.id,
                        project_type = depProject.project_type,
                        slug = depProject.slug,
                        author = depProject.team ?: "Unknown",
                        title = depProject.title,
                        description = depProject.description,
                        icon_url = depProject.icon_url
                    )
                    internalInstallVersion(depHit, depVer, instance, visitedProjects)
                }
            } catch (_: Exception) {}
        }
    }

    private suspend fun internalInstallVersion(
        hit: ModrinthHit,
        version: ModrinthVersion,
        instance: Instance,
        visitedProjects: MutableSet<String>
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            // Install required dependencies first
            installDependencies(version, instance, visitedProjects)

            val fileToDownload = version.files.firstOrNull { it.primary } ?: version.files.firstOrNull()
                ?: return@withContext Result.failure(Exception("Файл для загрузки не найден"))

            val subDirName = when (hit.project_type) {
                "resourcepack" -> "resourcepacks"
                "shader" -> "shaderpacks"
                else -> "mods"
            }

            val targetDir = File(ConfigService.instancesDir, "${instance.id}/$subDirName").apply { mkdirs() }
            val targetFile = File(targetDir, fileToDownload.filename)
            val partFile = File(targetDir, "${fileToDownload.filename}.part")

            try {
                var downloaded = false
                var lastEx: Exception? = null
                repeat(3) {
                    if (downloaded) return@repeat
                    try {
                        if (partFile.exists()) partFile.delete()
                        val conn = (URI(fileToDownload.url).toURL().openConnection() as HttpURLConnection).apply {
                            setRequestProperty("User-Agent", "MeLauncher/1.0 (ModrinthClient)")
                            connectTimeout = 10000
                            readTimeout = 60000
                            instanceFollowRedirects = true
                        }
                        if (conn.responseCode !in 200..299) {
                            throw IllegalStateException("Ошибка сервера: ${conn.responseCode}")
                        }
                        val expectedLen = conn.contentLengthLong
                        conn.inputStream.use { input ->
                            partFile.outputStream().use { output ->
                                input.copyTo(output)
                            }
                        }
                        if (expectedLen > 0 && partFile.length() != expectedLen) {
                            throw IllegalStateException("Файл скачан не полностью (${partFile.length()} из $expectedLen байт)")
                        }
                        if (fileToDownload.filename.endsWith(".jar", ignoreCase = true) ||
                            fileToDownload.filename.endsWith(".zip", ignoreCase = true)
                        ) {
                            java.util.zip.ZipFile(partFile).use { zip ->
                                if (zip.size() == 0) throw IllegalStateException("Пустой архив")
                            }
                        }
                        java.nio.file.Files.move(
                            partFile.toPath(),
                            targetFile.toPath(),
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING
                        )
                        downloaded = true
                    } catch (e: Exception) {
                        if (partFile.exists()) partFile.delete()
                        lastEx = e
                    }
                }
                if (!downloaded) {
                    return@withContext Result.failure(lastEx ?: Exception("Не удалось скачать ${fileToDownload.filename}"))
                }
            } finally {
                if (partFile.exists()) partFile.delete()
            }

            // Auto-install kotlinforforge if mod's neoforge.mods.toml/mods.toml declares modLoader="kotlinforforge"
            if (hit.project_type == "mod" && fileToDownload.filename.endsWith(".jar", ignoreCase = true) &&
                !visitedProjects.contains("ordsPcFz") &&
                (instance.loader == ModLoader.NEOFORGE || instance.loader == ModLoader.FORGE)
            ) {
                val needsKff = try {
                    java.util.zip.ZipFile(targetFile).use { zip ->
                        val tomlEntry = zip.getEntry("META-INF/neoforge.mods.toml") ?: zip.getEntry("META-INF/mods.toml")
                        if (tomlEntry != null) {
                            val txt = zip.getInputStream(tomlEntry).bufferedReader().use { it.readText() }
                            txt.contains("kotlinforforge", ignoreCase = true)
                        } else false
                    }
                } catch (_: Exception) { false }

                if (needsKff) {
                    val alreadyHasKff = targetDir.listFiles()?.any {
                        it.isFile && it.name.contains("kotlinforforge", ignoreCase = true) && !it.name.endsWith(".part")
                    } == true
                    if (!alreadyHasKff) {
                        visitedProjects.add("ordsPcFz")
                        try {
                            val kffProject = getProject("ordsPcFz")
                            if (kffProject != null) {
                                val kffVer = getCompatibleVersion(
                                    kffProject.id,
                                    instance.gameVersion,
                                    instance.loader.name.lowercase(),
                                    getInstalledProjects(instance)
                                )
                                if (kffVer != null) {
                                    val kffHit = ModrinthHit(
                                        project_id = kffProject.id,
                                        project_type = "mod",
                                        slug = kffProject.slug,
                                        author = kffProject.team ?: "thedarkcolour",
                                        title = kffProject.title,
                                        description = kffProject.description,
                                        icon_url = kffProject.icon_url
                                    )
                                    internalInstallVersion(kffHit, kffVer, instance, visitedProjects)
                                }
                            }
                        } catch (_: Exception) {}
                    }
                }
            }

            // Remove previous jar of the same project if filename changed (prevents duplicate/incompatible mod jars)
            val prevMap = getInstalledProjects(instance)
            val prevEntry = prevMap[hit.project_id]
            if (prevEntry != null && prevEntry.filename != fileToDownload.filename) {
                File(targetDir, prevEntry.filename).delete()
                File(targetDir, "${prevEntry.filename}.disabled").delete()
            }

            // Update record
            val current = prevMap.values.filter { it.projectId != hit.project_id }
            val newEntry = InstalledEntry(
                projectId = hit.project_id,
                slug = hit.slug,
                title = hit.title,
                projectType = hit.project_type,
                filename = fileToDownload.filename,
                versionId = version.id,
                iconUrl = hit.icon_url,
                versionName = version.version_number ?: version.name,
                author = hit.author
            )
            saveInstalledProjects(instance, current + newEntry)
            if (visitedProjects.size == 1) {
                try { QuestService.recordCatalogInstall() } catch (_: Exception) {}
            }

            Result.success(fileToDownload.filename)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun installSpecificVersion(
        hit: ModrinthHit,
        version: ModrinthVersion,
        instance: Instance
    ): Result<String> {
        return internalInstallVersion(hit, version, instance, mutableSetOf(hit.project_id))
    }

    suspend fun installProject(
        hit: ModrinthHit,
        instance: Instance
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val loaderParam = if (hit.project_type == "mod") {
                if (instance.loader == ModLoader.VANILLA) null else instance.loader.name.lowercase()
            } else null

            val installed = getInstalledProjects(instance)
            val version = getCompatibleVersion(hit.project_id, instance.gameVersion, loaderParam, installed)
                ?: return@withContext Result.failure(Exception("Совместимая версия не найдена"))

            internalInstallVersion(hit, version, instance, mutableSetOf(hit.project_id))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun removeInstalledProject(instance: Instance, projectId: String) {
        val current = getInstalledProjects(instance)
        val entry = current[projectId] ?: return
        val subDirName = when (entry.projectType) {
            "resourcepack" -> "resourcepacks"
            "shader" -> "shaderpacks"
            else -> "mods"
        }
        val targetDir = File(ConfigService.instancesDir, "${instance.id}/$subDirName")
        File(targetDir, entry.filename).delete()
        File(targetDir, "${entry.filename}.disabled").delete()
        saveInstalledProjects(instance, current.values.filter { it.projectId != projectId })
    }

    fun clearInstalledModsRecord(instance: Instance) {
        val current = getInstalledProjects(instance)
        if (current.isEmpty()) return
        val remaining = current.values.filter { it.projectType != "mod" }
        saveInstalledProjects(instance, remaining)
    }

    fun deleteInstalledFile(instance: Instance, projectType: String, filename: String) {
        val targetDir = File(ConfigService.instancesDir, "${instance.id}/$projectType")
        File(targetDir, filename).delete()
        val rawName = filename.removeSuffix(".disabled")
        File(targetDir, rawName).delete()
        File(targetDir, "$rawName.disabled").delete()

        val current = getInstalledProjects(instance)
        val matched = current.values.firstOrNull { it.filename == filename || it.filename == rawName }
        if (matched != null) {
            saveInstalledProjects(instance, current.values.filter { it.projectId != matched.projectId })
        }
    }
}
