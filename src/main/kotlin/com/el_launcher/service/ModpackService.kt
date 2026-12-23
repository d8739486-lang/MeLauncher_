package com.el_launcher.service

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.el_launcher.model.Instance
import com.el_launcher.model.ModLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipFile

@Serializable
data class MrpackIndex(
    val formatVersion: Int = 1,
    val game: String = "minecraft",
    val versionId: String = "",
    val name: String = "",
    val summary: String? = null,
    val files: List<MrpackFile> = emptyList(),
    val dependencies: Map<String, String> = emptyMap()
)

@Serializable
data class MrpackFile(
    val path: String,
    val hashes: Map<String, String> = emptyMap(),
    val env: MrpackEnv? = null,
    val downloads: List<String> = emptyList(),
    val fileSize: Long = 0
)

@Serializable
data class MrpackEnv(
    val client: String? = null,
    val server: String? = null
)

enum class ModpackInstallStage {
    PREPARING,
    DOWNLOADING,
    EXTRACTING,
    COMPLETING,
    CANCELLING
}

data class ModpackInstallSession(
    val projectId: String,
    val title: String,
    val iconUrl: String?,
    val localCoverPath: String? = null,
    val gameVersion: String = "",
    val loader: ModLoader? = null,
    val stage: ModpackInstallStage = ModpackInstallStage.PREPARING,
    val progress: Float = 0f,
    val downloadedCount: Int = 0,
    val totalCount: Int = 0,
    val statusText: String = "Подготовка...",
    val error: String? = null
)

object ModpackService {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val scope = CoroutineScope(Dispatchers.IO)

    // projectId -> status text
    val installingModpacks = mutableStateMapOf<String, String>()

    // Active dedicated modal session in InstancesScreen (can ONLY be opened via startModpackInstall)
    var activeSession by mutableStateOf<ModpackInstallSession?>(null)
        private set

    // Notification title shown in HomeScreen for 10 seconds after completion
    var completedNotificationTitle by mutableStateOf<String?>(null)

    private var currentJob: Job? = null
    private var currentInstanceId: String? = null
    private var currentTmpFile: File? = null
    @Volatile
    private var cancelRequested = false

    fun isInstalling(projectId: String): Boolean = installingModpacks.containsKey(projectId)

    fun startModpackInstall(
        hit: ModrinthHit,
        version: ModrinthVersion? = null,
        onNavigateToInstances: () -> Unit = {},
        onNavigateToHome: () -> Unit = {}
    ) {
        if (activeSession != null || isInstalling(hit.project_id)) return

        cancelRequested = false
        installingModpacks[hit.project_id] = "Подготовка..."
        activeSession = ModpackInstallSession(
            projectId = hit.project_id,
            title = hit.title,
            iconUrl = hit.icon_url,
            stage = ModpackInstallStage.PREPARING,
            statusText = "Подготовка..."
        )

        onNavigateToInstances()

        currentJob = scope.launch {
            val instanceId = UUID.randomUUID().toString()
            val instDir = File(ConfigService.instancesDir, instanceId)
            val tmpMrpack = File(ConfigService.dataDir, "tmp_mrpack_${hit.project_id}_${System.currentTimeMillis()}.mrpack")
            currentInstanceId = instanceId
            currentTmpFile = tmpMrpack

            try {
                instDir.mkdirs()
                ensureActive()

                // 1. Download modpack avatar/cover first so it appears in the builder window
                val iconPath = downloadIconIfSupported(hit.icon_url, instDir)
                if (iconPath != null) {
                    updateSession { it.copy(localCoverPath = iconPath) }
                }
                ensureActive()

                // 2. Resolve version & .mrpack
                updateSession { it.copy(statusText = "Получение версии...") }
                val targetVersion = version ?: run {
                    val versions = ModrinthService.getCompatibleVersions(hit.project_id, null, null)
                    val releases = versions.filter { it.version_type.equals("release", ignoreCase = true) }
                    val pool = releases.ifEmpty { versions }
                    pool.firstOrNull { v -> v.files.any { it.filename.endsWith(".mrpack", ignoreCase = true) } }
                        ?: pool.firstOrNull()
                } ?: throw IllegalStateException("Версия модпака не найдена")

                val mrpackFile = targetVersion.files.firstOrNull {
                    it.primary && it.filename.endsWith(".mrpack", ignoreCase = true)
                } ?: targetVersion.files.firstOrNull {
                    it.filename.endsWith(".mrpack", ignoreCase = true)
                } ?: targetVersion.files.firstOrNull { it.primary }
                    ?: targetVersion.files.firstOrNull()
                    ?: throw IllegalStateException("Файл .mrpack не найден")

                ensureActive()
                updateSession { it.copy(statusText = "Скачивание архива...") }
                downloadToFile(mrpackFile.url, tmpMrpack)
                ensureActive()

                // 3. Parse modrinth.index.json and auto-populate version & loader
                val index: MrpackIndex = ZipFile(tmpMrpack).use { zip ->
                    val indexEntry = zip.getEntry("modrinth.index.json")
                        ?: throw IllegalStateException("modrinth.index.json не найден в архиве")
                    val text = zip.getInputStream(indexEntry).bufferedReader(Charsets.UTF_8).use { it.readText() }
                    json.decodeFromString<MrpackIndex>(text)
                }

                val deps = index.dependencies
                val gameVersion = deps["minecraft"]
                    ?: targetVersion.game_versions.firstOrNull()
                    ?: "1.21.1"
                val (loader, loaderVersion) = resolveLoader(deps, targetVersion.loaders)
                val baseName = hit.title.ifBlank { index.name.ifBlank { "Modpack" } }.trim()
                val instanceName = uniqueInstanceName(baseName)

                val clientFiles = index.files.filter { file ->
                    !file.env?.client.equals("unsupported", ignoreCase = true)
                }
                val total = clientFiles.size

                updateSession {
                    it.copy(
                        title = instanceName,
                        gameVersion = gameVersion,
                        loader = loader,
                        stage = ModpackInstallStage.DOWNLOADING,
                        progress = 0f,
                        downloadedCount = 0,
                        totalCount = total,
                        statusText = "Загрузка: 0/$total"
                    )
                }

                // 4. Download all client files in parallel with cancellation checks
                val doneCount = AtomicInteger(0)
                val semaphore = Semaphore(6)
                val instCanonical = instDir.canonicalPath + File.separator

                coroutineScope {
                    clientFiles.map { fileEntry ->
                        async(Dispatchers.IO) {
                            semaphore.withPermit {
                                ensureActive()
                                val safeRel = sanitizeRelativePath(fileEntry.path) ?: return@withPermit
                                val targetFile = File(instDir, safeRel)
                                if (!targetFile.canonicalPath.startsWith(instCanonical)) return@withPermit
                                targetFile.parentFile?.mkdirs()

                                var downloaded = false
                                for (url in fileEntry.downloads) {
                                    ensureActive()
                                    if (downloadWithRetries(url, targetFile, fileEntry.hashes)) {
                                        downloaded = true
                                        break
                                    }
                                }
                                if (!downloaded && fileEntry.downloads.isNotEmpty()) {
                                    throw IllegalStateException("Не удалось скачать ${fileEntry.path}")
                                }

                                val done = doneCount.incrementAndGet()
                                val frac = if (total > 0) done.toFloat() / total.toFloat() else 1f
                                val status = "Загрузка: $done/$total"
                                installingModpacks[hit.project_id] = status
                                updateSession {
                                    it.copy(
                                        downloadedCount = done,
                                        progress = frac * 0.90f,
                                        statusText = status
                                    )
                                }
                            }
                        }
                    }.awaitAll()
                }

                ensureActive()

                // 5. Extract overrides/ and client-overrides/ (configs, scripts, saves/worlds, resourcepacks, shaders)
                updateSession {
                    it.copy(
                        stage = ModpackInstallStage.EXTRACTING,
                        progress = 0.94f,
                        statusText = "Распаковка конфигов и миров..."
                    )
                }

                ZipFile(tmpMrpack).use { zip ->
                    extractPrefix(zip, "overrides/", instDir, instCanonical)
                    extractPrefix(zip, "client-overrides/", instDir, instCanonical)
                }

                ensureActive()

                // 6. Save instance as modpack
                val newInstance = Instance(
                    id = instanceId,
                    name = instanceName,
                    gameVersion = gameVersion,
                    loader = loader,
                    loaderVersion = loaderVersion,
                    iconPath = iconPath,
                    isModpack = true
                )

                withContext(Dispatchers.Main) {
                    ConfigService.addInstance(newInstance)
                    try { QuestService.recordModpackInstall() } catch (_: Exception) {}
                }

                // 7. Smooth progress bar hide (COMPLETING stage) then navigate to Home
                updateSession {
                    it.copy(
                        stage = ModpackInstallStage.COMPLETING,
                        progress = 1f,
                        statusText = "Готово"
                    )
                }
                delay(700)

                if (tmpMrpack.exists()) tmpMrpack.delete()

                withContext(Dispatchers.Main) {
                    installingModpacks.remove(hit.project_id)
                    completedNotificationTitle = newInstance.name
                    activeSession = null
                    currentInstanceId = null
                    currentTmpFile = null
                    onNavigateToHome()
                }
            } catch (e: CancellationException) {
                rollbackInstall(instanceId, tmpMrpack, hit.project_id)
                throw e
            } catch (e: Exception) {
                if (cancelRequested) {
                    rollbackInstall(instanceId, tmpMrpack, hit.project_id)
                } else {
                    if (tmpMrpack.exists()) tmpMrpack.delete()
                    try { instDir.deleteRecursively() } catch (_: Exception) {}
                    withContext(Dispatchers.Main) {
                        installingModpacks.remove(hit.project_id)
                        activeSession = activeSession?.copy(
                            error = e.message ?: "Ошибка установки",
                            statusText = e.message ?: "Ошибка установки"
                        )
                    }
                }
            }
        }
    }

    fun cancelActiveInstall() {
        val session = activeSession ?: return
        if (session.stage == ModpackInstallStage.CANCELLING || session.stage == ModpackInstallStage.COMPLETING) return

        // If already in error state, just close modal immediately
        if (session.error != null) {
            activeSession = null
            installingModpacks.remove(session.projectId)
            return
        }

        cancelRequested = true
        activeSession = session.copy(
            stage = ModpackInstallStage.CANCELLING,
            statusText = "Отмена..."
        )

        val job = currentJob
        val instId = currentInstanceId
        val tmpFile = currentTmpFile
        val projectId = session.projectId

        job?.cancel()
        scope.launch {
            try {
                job?.join()
            } catch (_: Exception) {}
            rollbackInstall(instId, tmpFile, projectId)
        }
    }

    private suspend fun rollbackInstall(instanceId: String?, tmpFile: File?, projectId: String) {
        try {
            if (tmpFile != null && tmpFile.exists()) tmpFile.delete()
        } catch (_: Exception) {}
        if (instanceId != null) {
            withContext(Dispatchers.Main) {
                if (ConfigService.config.instances.any { it.id == instanceId }) {
                    ConfigService.deleteInstance(instanceId)
                }
            }
            try {
                val dir = File(ConfigService.instancesDir, instanceId)
                if (dir.exists()) dir.deleteRecursively()
            } catch (_: Exception) {}
            McpackService.importingStatus.remove(instanceId)
        }
        withContext(Dispatchers.Main) {
            installingModpacks.remove(projectId)
            activeSession = null
            currentInstanceId = null
            currentTmpFile = null
        }
    }

    private suspend fun updateSession(transform: (ModpackInstallSession) -> ModpackInstallSession) {
        withContext(Dispatchers.Main) {
            val cur = activeSession ?: return@withContext
            if (cur.stage == ModpackInstallStage.CANCELLING) return@withContext
            activeSession = transform(cur)
        }
    }

    private fun resolveLoader(
        deps: Map<String, String>,
        versionLoaders: List<String>
    ): Pair<ModLoader, String?> {
        deps["neoforge"]?.let { return ModLoader.NEOFORGE to it }
        deps["forge"]?.let { return ModLoader.FORGE to it }
        deps["fabric-loader"]?.let { return ModLoader.FABRIC to it }
        if (deps.containsKey("quilt-loader")) return ModLoader.FABRIC to null

        val lowerLoaders = versionLoaders.map { it.lowercase() }
        return when {
            lowerLoaders.contains("neoforge") -> ModLoader.NEOFORGE to null
            lowerLoaders.contains("forge") -> ModLoader.FORGE to null
            lowerLoaders.contains("fabric") || lowerLoaders.contains("quilt") -> ModLoader.FABRIC to null
            else -> ModLoader.VANILLA to null
        }
    }

    private fun uniqueInstanceName(baseName: String): String {
        val existing = ConfigService.config.instances.map { it.name }.toSet()
        if (baseName !in existing) return baseName
        var idx = 2
        while ("$baseName ($idx)" in existing) {
            idx++
        }
        return "$baseName ($idx)"
    }

    private fun sanitizeRelativePath(rawPath: String): String? {
        val normalized = rawPath.replace('\\', '/').trimStart('/')
        if (normalized.isBlank()) return null
        val parts = normalized.split('/')
        if (parts.any { it == ".." || it.isBlank() }) return null
        return normalized
    }

    private fun extractPrefix(zip: ZipFile, prefix: String, instDir: File, instCanonical: String) {
        val entries = zip.entries()
        while (entries.hasMoreElements()) {
            if (cancelRequested) throw CancellationException("Cancelled")
            val entry = entries.nextElement()
            if (entry.isDirectory || !entry.name.startsWith(prefix)) continue
            val rel = sanitizeRelativePath(entry.name.removePrefix(prefix)) ?: continue
            val outFile = File(instDir, rel)
            if (!outFile.canonicalPath.startsWith(instCanonical)) continue
            outFile.parentFile?.mkdirs()
            zip.getInputStream(entry).use { inp ->
                outFile.outputStream().use { out -> inp.copyTo(out) }
            }
        }
    }

    private fun downloadIconIfSupported(iconUrl: String?, instDir: File): String? {
        if (iconUrl.isNullOrBlank()) return null
        val cleanUrl = iconUrl.substringBefore('?').lowercase()
        val ext = when {
            cleanUrl.endsWith(".png") -> "png"
            cleanUrl.endsWith(".jpg") || cleanUrl.endsWith(".jpeg") -> "jpg"
            cleanUrl.endsWith(".webp") -> "webp"
            else -> "png"
        }
        val iconFile = File(instDir, "modpack_icon.$ext")
        return try {
            downloadToFile(iconUrl, iconFile)
            if (iconFile.exists() && iconFile.length() > 0) iconFile.absolutePath else null
        } catch (_: Exception) {
            if (iconFile.exists()) iconFile.delete()
            null
        }
    }

    private fun downloadWithRetries(url: String, targetFile: File, hashes: Map<String, String>): Boolean {
        val expectedSha1 = hashes["sha1"]?.lowercase()
        val expectedSha512 = hashes["sha512"]?.lowercase()

        if (targetFile.exists() && targetFile.length() > 0) {
            if (verifyHash(targetFile, expectedSha1, expectedSha512)) return true
        }

        val partFile = File(targetFile.parentFile, "${targetFile.name}.part")
        repeat(2) {
            if (cancelRequested) throw CancellationException("Cancelled")
            try {
                if (partFile.exists()) partFile.delete()
                downloadToFile(url, partFile)
                if (!verifyHash(partFile, expectedSha1, expectedSha512)) {
                    throw IllegalStateException("Хэш файла не совпал")
                }
                Files.move(partFile.toPath(), targetFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
                return true
            } catch (e: CancellationException) {
                if (partFile.exists()) partFile.delete()
                throw e
            } catch (_: Exception) {
                if (partFile.exists()) partFile.delete()
            }
        }
        return false
    }

    private fun downloadToFile(url: String, destFile: File) {
        val conn = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
            setRequestProperty("User-Agent", "MeLauncher/1.2 (ModrinthClient)")
            connectTimeout = 15000
            readTimeout = 60000
            instanceFollowRedirects = true
        }
        if (conn.responseCode !in 200..299) {
            throw IllegalStateException("HTTP ${conn.responseCode}: $url")
        }
        val expectedLen = conn.contentLengthLong
        conn.inputStream.use { inp ->
            destFile.outputStream().use { out ->
                val buf = ByteArray(16384)
                var n = inp.read(buf)
                while (n >= 0) {
                    if (cancelRequested) {
                        conn.disconnect()
                        throw CancellationException("Cancelled")
                    }
                    if (n > 0) out.write(buf, 0, n)
                    n = inp.read(buf)
                }
            }
        }
        if (expectedLen > 0 && destFile.length() != expectedLen) {
            throw IllegalStateException("Неполная загрузка (${destFile.length()} из $expectedLen)")
        }
    }

    private fun verifyHash(file: File, expectedSha1: String?, expectedSha512: String?): Boolean {
        if (!expectedSha1.isNullOrBlank()) {
            return computeHash(file, "SHA-1").equals(expectedSha1, ignoreCase = true)
        }
        if (!expectedSha512.isNullOrBlank()) {
            return computeHash(file, "SHA-512").equals(expectedSha512, ignoreCase = true)
        }
        return file.length() > 0
    }

    private fun computeHash(file: File, algorithm: String): String {
        val md = MessageDigest.getInstance(algorithm)
        file.inputStream().use { inp ->
            val buf = ByteArray(8192)
            var n = inp.read(buf)
            while (n >= 0) {
                if (n > 0) md.update(buf, 0, n)
                n = inp.read(buf)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
