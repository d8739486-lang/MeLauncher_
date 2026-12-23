package com.el_launcher.service

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.loadImageBitmap
import com.el_launcher.model.Instance
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

@Serializable
data class McpackManifest(
    val name: String,
    val gameVersion: String,
    val loader: String,
    val loaderVersion: String? = null,
    val coverPath: String? = null,
    val coverEntryName: String? = null,
    val projects: List<InstalledEntry> = emptyList()
)

data class McpackPreview(
    val file: File,
    val manifest: McpackManifest?,
    val coverBitmap: ImageBitmap?
)

object McpackService {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val scope = CoroutineScope(Dispatchers.IO)

    // instanceId -> current status text
    val importingStatus = mutableStateMapOf<String, String>()

    fun isImporting(instanceId: String): Boolean = importingStatus.containsKey(instanceId)

    fun exportMcpack(instance: Instance, outputFile: File): Result<File> {
        return try {
            val instDir = File(ConfigService.instancesDir, instance.id)
            val installed = ModrinthService.getInstalledProjects(instance).values.toList()
            val trackedFilenames = installed.map { it.filename }.toSet()

            val coverSourceFile: File? = instance.iconPath?.let { path ->
                val f = File(path)
                if (f.isAbsolute && f.exists() && f.isFile) f
                else ResourceService.getFile(path).takeIf { it.exists() && it.isFile }
            }
            val coverEntryName = coverSourceFile?.let {
                "cover.${it.extension.ifBlank { "png" }.lowercase()}"
            }

            val manifest = McpackManifest(
                name = instance.name,
                gameVersion = instance.gameVersion,
                loader = instance.loader.name,
                loaderVersion = instance.loaderVersion,
                coverPath = instance.iconPath?.takeIf { !File(it).isAbsolute },
                coverEntryName = coverEntryName,
                projects = installed
            )

            outputFile.parentFile?.mkdirs()
            ZipOutputStream(FileOutputStream(outputFile)).use { zos ->
                // 1. Write manifest
                zos.putNextEntry(ZipEntry("mcpack_manifest.json"))
                zos.write(json.encodeToString(manifest).toByteArray(Charsets.UTF_8))
                zos.closeEntry()

                // 1.5 Write custom cover (without frame)
                if (coverSourceFile != null && coverEntryName != null) {
                    zos.putNextEntry(ZipEntry(coverEntryName))
                    coverSourceFile.inputStream().use { it.copyTo(zos) }
                    zos.closeEntry()
                }

                // 2. Write config/ and untracked files in mods/resourcepacks/shaderpacks
                val dirsToCheck = listOf("config", "mods", "resourcepacks", "shaderpacks")
                for (sub in dirsToCheck) {
                    val subDir = File(instDir, sub)
                    if (!subDir.exists() || !subDir.isDirectory) continue
                    subDir.walkTopDown().filter { it.isFile }.forEach { file ->
                        if (sub != "config" && trackedFilenames.contains(file.name)) return@forEach
                        val rel = file.relativeTo(instDir).invariantSeparatorsPath
                        zos.putNextEntry(ZipEntry("overrides/$rel"))
                        file.inputStream().use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                }
            }
            Result.success(outputFile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun inspectMcpack(mcpackFile: File): McpackPreview {
        var manifest: McpackManifest? = null
        var coverBitmap: ImageBitmap? = null
        try {
            ZipFile(mcpackFile).use { zip ->
                val manifestEntry = zip.getEntry("mcpack_manifest.json")
                if (manifestEntry != null) {
                    val text = zip.getInputStream(manifestEntry).bufferedReader().use { it.readText() }
                    manifest = json.decodeFromString<McpackManifest>(text)
                }
                val coverEntry = manifest?.coverEntryName?.let { zip.getEntry(it) }
                    ?: listOf("cover.png", "cover.jpg", "cover.jpeg", "cover.webp").firstNotNullOfOrNull { zip.getEntry(it) }
                if (coverEntry != null) {
                    coverBitmap = try {
                        zip.getInputStream(coverEntry).use { loadImageBitmap(it) }
                    } catch (_: Exception) {
                        null
                    }
                } else if (!manifest?.coverPath.isNullOrBlank()) {
                    coverBitmap = ResourceService.loadBitmap(manifest!!.coverPath!!)
                }
            }
        } catch (_: Exception) {}
        return McpackPreview(mcpackFile, manifest, coverBitmap)
    }

    fun startImportMcpack(instance: Instance, mcpackFile: File, onFinished: () -> Unit = {}) {
        if (isImporting(instance.id)) return
        importingStatus[instance.id] = "Чтение архива..."

        scope.launch {
            try {
                val instDir = File(ConfigService.instancesDir, instance.id).apply { mkdirs() }
                var manifest: McpackManifest? = null

                ZipFile(mcpackFile).use { zip ->
                    val manifestEntry = zip.getEntry("mcpack_manifest.json")
                    if (manifestEntry != null) {
                        val text = zip.getInputStream(manifestEntry).bufferedReader().use { it.readText() }
                        manifest = json.decodeFromString<McpackManifest>(text)
                    }

                    // Extract cover if present (without frame)
                    val coverEntry = manifest?.coverEntryName?.let { zip.getEntry(it) }
                        ?: listOf("cover.png", "cover.jpg", "cover.jpeg", "cover.webp").firstNotNullOfOrNull { zip.getEntry(it) }
                    var importedCoverPath: String? = manifest?.coverPath
                    if (coverEntry != null) {
                        val ext = File(coverEntry.name).extension.ifBlank { "png" }
                        val coversDir = File(ConfigService.dataDir, "covers").apply { mkdirs() }
                        val destCover = File(coversDir, "mcpack_${instance.id}_${System.currentTimeMillis()}.$ext")
                        zip.getInputStream(coverEntry).use { inp ->
                            destCover.outputStream().use { out -> inp.copyTo(out) }
                        }
                        importedCoverPath = destCover.absolutePath
                    }
                    if (!importedCoverPath.isNullOrBlank()) {
                        val cfg = ConfigService.config
                        val updated = cfg.instances.map { inst ->
                            if (inst.id == instance.id) inst.copy(iconPath = importedCoverPath) else inst
                        }
                        ConfigService.save(cfg.copy(instances = updated))
                    }

                    // Extract overrides
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        if (entry.isDirectory || !entry.name.startsWith("overrides/")) continue
                        val rel = entry.name.removePrefix("overrides/")
                        if (rel.isBlank() || rel.contains("..")) continue
                        val outFile = File(instDir, rel)
                        outFile.parentFile?.mkdirs()
                        zip.getInputStream(entry).use { inp ->
                            outFile.outputStream().use { out -> inp.copyTo(out) }
                        }
                    }
                }

                val projects = manifest?.projects ?: emptyList()
                val total = projects.size
                projects.forEachIndexed { idx, entry ->
                    importingStatus[instance.id] = "Загрузка (${idx + 1}/$total): ${entry.title}"
                    try {
                        val ver = ModrinthService.getVersion(entry.versionId)
                            ?: ModrinthService.getCompatibleVersion(entry.projectId, instance.gameVersion, null)
                        if (ver != null) {
                            val hit = ModrinthHit(
                                project_id = entry.projectId,
                                project_type = entry.projectType,
                                slug = entry.slug,
                                author = entry.author,
                                title = entry.title,
                                description = "",
                                icon_url = entry.iconUrl
                            )
                            ModrinthService.installSpecificVersion(hit, ver, instance)
                        }
                    } catch (_: Exception) {}
                }
            } catch (_: Exception) {
            } finally {
                importingStatus.remove(instance.id)
                withContext(Dispatchers.Main) {
                    onFinished()
                }
            }
        }
    }
}
