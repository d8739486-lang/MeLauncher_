package com.el_launcher.service

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipFile

@Serializable
data class VersionPackage(
    val id: String,
    val inheritsFrom: String? = null,
    val type: String = "release",
    val mainClass: String = "net.minecraft.client.main.Main",
    val downloads: VersionDownloads? = null,
    val libraries: List<LibraryItem> = emptyList(),
    val assetIndex: AssetIndexRef? = null,
    val assets: String? = null,
    val javaVersion: JavaVersionSpec? = null,
    val minecraftArguments: String? = null,
    val arguments: VersionArguments? = null,
    val logging: LoggingSpec? = null
)

@Serializable
data class LoggingSpec(
    val client: LoggingClient? = null
)

@Serializable
data class LoggingClient(
    val argument: String? = null,
    val file: DownloadArtifact? = null,
    val type: String? = null
)

@Serializable
data class VersionDownloads(
    val client: DownloadArtifact? = null,
    val server: DownloadArtifact? = null
)

@Serializable
data class DownloadArtifact(
    val url: String = "",
    val sha1: String? = null,
    val size: Long = 0,
    val path: String? = null,
    val id: String? = null
)

@Serializable
data class LibraryItem(
    val name: String,
    val downloads: LibraryDownloads? = null,
    val rules: List<RuleItem>? = null,
    val natives: Map<String, String>? = null,
    val url: String? = null
)

@Serializable
data class LibraryDownloads(
    val artifact: DownloadArtifact? = null,
    val classifiers: Map<String, DownloadArtifact>? = null
)

@Serializable
data class RuleItem(
    val action: String = "allow",
    val os: OsRule? = null,
    val features: Map<String, Boolean>? = null
)

@Serializable
data class OsRule(
    val name: String? = null,
    val arch: String? = null,
    val version: String? = null
)

@Serializable
data class AssetIndexRef(
    val id: String,
    val url: String,
    val sha1: String? = null,
    val size: Long = 0,
    val totalSize: Long = 0
)

@Serializable
data class AssetIndex(
    val map_to_resources: Boolean? = false,
    val virtual: Boolean? = false,
    val objects: Map<String, AssetObject> = emptyMap()
)

@Serializable
data class AssetObject(
    val hash: String,
    val size: Long
)

@Serializable
data class JavaVersionSpec(
    val component: String,
    val majorVersion: Int
)

@Serializable
data class VersionArguments(
    val game: List<JsonElement> = emptyList(),
    val jvm: List<JsonElement> = emptyList()
)

@Serializable
data class MojangRuntimeManifest(
    val files: Map<String, RuntimeFileEntry> = emptyMap()
)

@Serializable
data class RuntimeFileEntry(
    val type: String, // "file" or "directory"
    val executable: Boolean = false,
    val downloads: RuntimeDownloads? = null
)

@Serializable
data class RuntimeDownloads(
    val raw: DownloadArtifact? = null
)

object MinecraftDownloadService {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    var isDownloading by mutableStateOf(false)
        private set
    var downloadProgress by mutableStateOf(0f)
        private set
    var downloadStatusText by mutableStateOf("")
        private set
    var downloadingVersionId by mutableStateOf<String?>(null)
        private set

    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var downloadJob: Job? = null
    @Volatile
    private var isCancelledFlag = false

    val dataDir: File = ConfigService.dataDir
    val versionsDir = File(dataDir, "versions").apply { mkdirs() }
    val librariesDir = File(dataDir, "libraries").apply { mkdirs() }
    val assetsDir = File(dataDir, "assets").apply { mkdirs() }
    val indexesDir = File(assetsDir, "indexes").apply { mkdirs() }
    val objectsDir = File(assetsDir, "objects").apply { mkdirs() }
    val runtimeDir = File(dataDir, "runtime").apply { mkdirs() }
    val authlibInjectorFile = File(dataDir, "authlib-injector.jar")

    fun startInstanceDownload(instance: com.el_launcher.model.Instance, onFinished: (Boolean) -> Unit) {
        if (isDownloading) return
        val effectiveVerId = ModLoaderService.getLoaderVersionId(instance.gameVersion, instance.loader, instance.loaderVersion)
        isDownloading = true
        downloadingVersionId = instance.gameVersion
        downloadProgress = 0f
        downloadStatusText = "Подготовка к загрузке ${instance.loader.displayName}..."
        isCancelledFlag = false

        downloadJob = serviceScope.launch {
            val baseOk = try {
                downloadVersion(
                    versionId = instance.gameVersion,
                    onProgress = { p, txt ->
                        downloadProgress = p * 0.75f
                        downloadStatusText = txt
                    },
                    isCancelled = { isCancelledFlag }
                )
            } catch (_: Exception) {
                false
            }

            if (!baseOk || isCancelledFlag) {
                isDownloading = false
                downloadingVersionId = null
                withContext(Dispatchers.Main) { onFinished(false) }
                return@launch
            }

            // Install ModLoader if needed
            val loaderOk = if (instance.loader != com.el_launcher.model.ModLoader.VANILLA) {
                downloadStatusText = "Установка модлоадера ${instance.loader.displayName}..."
                downloadProgress = 0.80f
                when (instance.loader) {
                    com.el_launcher.model.ModLoader.FABRIC -> {
                        val ok = ModLoaderService.installFabric(instance.gameVersion) { p, txt ->
                            downloadProgress = 0.80f + p * 0.15f
                            downloadStatusText = txt
                        }
                        if (ok) {
                            // Download fabric loader libraries
                            val targetJson = File(versionsDir, "fabric-${instance.gameVersion}/fabric-${instance.gameVersion}.json")
                            if (targetJson.exists()) {
                                try {
                                    val fPkg = json.decodeFromString<VersionPackage>(targetJson.readText())
                                    val fLibs = fPkg.libraries
                                    fLibs.forEachIndexed { i, lib ->
                                        val frac = 0.85f + (i.toFloat() / fLibs.size.coerceAtLeast(1)) * 0.14f
                                        downloadStatusText = "Загрузка библиотек Fabric (${i + 1}/${fLibs.size})..."
                                        downloadProgress = frac
                                        val targetFile = getLibraryFile(lib)
                                        val artifactUrl = lib.downloads?.artifact?.url?.ifBlank { null }
                                            ?: if (lib.url != null && targetFile != null) "${lib.url.trimEnd('/')}/${targetFile.relativeTo(librariesDir).invariantSeparatorsPath}" else null
                                        if (artifactUrl != null && targetFile != null && (!targetFile.exists() || targetFile.length() < 10L)) {
                                            targetFile.parentFile?.mkdirs()
                                            try { downloadFile(artifactUrl, targetFile) } catch (_: Exception) {}
                                        }
                                    }
                                } catch (_: Exception) {}
                            }
                        }
                        ok
                    }
                    com.el_launcher.model.ModLoader.FORGE -> {
                        val verJson = File(versionsDir, "${instance.gameVersion}/${instance.gameVersion}.json")
                        val pkg = if (verJson.exists()) try { json.decodeFromString<VersionPackage>(verJson.readText()) } catch (_: Exception) { null } else null
                        val fallbackJava = File(System.getProperty("java.home"), if (isWindows) "bin/java.exe" else "bin/java")
                        val jExe = pkg?.let { getJavaExecutableForVersion(it) } ?: fallbackJava
                        ModLoaderService.installForge(instance.gameVersion, jExe) { p, txt ->
                            downloadProgress = 0.80f + p * 0.18f
                            downloadStatusText = txt
                        }
                    }
                    com.el_launcher.model.ModLoader.NEOFORGE -> {
                        val verJson = File(versionsDir, "${instance.gameVersion}/${instance.gameVersion}.json")
                        val pkg = if (verJson.exists()) try { json.decodeFromString<VersionPackage>(verJson.readText()) } catch (_: Exception) { null } else null
                        val fallbackJava = File(System.getProperty("java.home"), if (isWindows) "bin/java.exe" else "bin/java")
                        val jExe = pkg?.let { getJavaExecutableForVersion(it) } ?: fallbackJava
                        ModLoaderService.installNeoForge(instance.gameVersion, jExe) { p, txt ->
                            downloadProgress = 0.80f + p * 0.18f
                            downloadStatusText = txt
                        }
                    }
                    else -> true
                }
            } else true

            downloadProgress = 1f
            downloadStatusText = if (loaderOk) "Готово!" else "Ошибка установки модлоадера"
            isDownloading = false
            downloadingVersionId = null

            withContext(Dispatchers.Main) {
                onFinished(loaderOk && !isCancelledFlag)
            }
        }
    }

    fun startDownload(versionId: String, onFinished: (Boolean) -> Unit) {
        if (isDownloading) return
        isDownloading = true
        downloadingVersionId = versionId
        downloadProgress = 0f
        downloadStatusText = "Подготовка к загрузке..."
        isCancelledFlag = false

        downloadJob = serviceScope.launch {
            val ok = try {
                downloadVersion(
                    versionId = versionId,
                    onProgress = { p, txt ->
                        downloadProgress = p
                        downloadStatusText = txt
                    },
                    isCancelled = { isCancelledFlag }
                )
            } catch (_: Exception) {
                false
            }

            isDownloading = false
            downloadingVersionId = null

            withContext(Dispatchers.Main) {
                onFinished(ok && !isCancelledFlag)
            }
        }
    }

    fun cancelDownload() {
        isCancelledFlag = true
        downloadJob?.cancel()
        isDownloading = false
        downloadingVersionId = null
        downloadProgress = 0f
        downloadStatusText = ""
    }

    suspend fun ensureAuthlibInjector(): File? = withContext(Dispatchers.IO) {
        if (authlibInjectorFile.exists() && authlibInjectorFile.length() > 50_000L) {
            return@withContext authlibInjectorFile
        }
        val url = "https://github.com/yushijinhun/authlib-injector/releases/download/v1.2.8/authlib-injector-1.2.8.jar"
        try {
            downloadFile(url, authlibInjectorFile)
            if (authlibInjectorFile.exists() && authlibInjectorFile.length() > 50_000L) {
                return@withContext authlibInjectorFile
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        if (authlibInjectorFile.exists() && authlibInjectorFile.length() > 1000L) authlibInjectorFile else null
    }

    fun checkInstanceInstalled(instance: com.el_launcher.model.Instance): Boolean {
        val effectiveVerId = ModLoaderService.getLoaderVersionId(instance.gameVersion, instance.loader, instance.loaderVersion)
        if (effectiveVerId != instance.gameVersion) {
            val loaderDir = File(versionsDir, effectiveVerId)
            val loaderJson = File(loaderDir, "$effectiveVerId.json")
            if (!loaderJson.exists()) return false
        }
        return checkVersionInstalled(instance.gameVersion)
    }

    fun checkVersionInstalled(versionId: String): Boolean {
        val verDir = File(versionsDir, versionId)
        val jarFile = File(verDir, "$versionId.jar")
        val jsonFile = File(verDir, "$versionId.json")
        if (!jarFile.exists() || jarFile.length() < 1000L || !jsonFile.exists()) {
            return false
        }

        try {
            val pkg = json.decodeFromString<VersionPackage>(jsonFile.readText())
            val assetIdxId = pkg.assets ?: pkg.assetIndex?.id ?: pkg.id
            val assetIdxFile = File(indexesDir, "$assetIdxId.json")
            if (!assetIdxFile.exists() || assetIdxFile.length() < 10L) {
                return false
            }

            // Quick validation of asset objects (check sample across index)
            try {
                val assetIndex = json.decodeFromString<AssetIndex>(assetIdxFile.readText())
                val objs = assetIndex.objects.values.toList()
                if (objs.isNotEmpty()) {
                    val step = (objs.size / 15).coerceAtLeast(1)
                    for (i in objs.indices step step) {
                        val obj = objs[i]
                        val sub = obj.hash.take(2)
                        val target = File(objectsDir, "$sub/${obj.hash}")
                        if (!target.exists() || target.length() != obj.size) {
                            return false
                        }
                    }
                }
            } catch (_: Exception) {
                return false
            }

            // Check Java requirement
            val javaExe = getJavaExecutableForVersion(pkg)
            if (javaExe == null || !javaExe.exists() || !javaExe.canExecute()) {
                return false
            }

            // Check at least a few critical libraries
            var checked = 0
            for (lib in pkg.libraries) {
                if (!isAllowedOnLinux(lib.rules)) continue
                val libFile = getLibraryFile(lib) ?: continue
                if (!libFile.exists()) return false
                checked++
                if (checked >= 5) break // Fast check passed
            }

            // Verify Forge fmlcore/language modules exist if this is a Forge package
            for (relPath in getRequiredForgeModulePaths(pkg)) {
                val f = File(librariesDir, relPath)
                if (!f.exists() || f.length() < 10L) return false
            }
            return true
        } catch (_: Exception) {
            return false
        }
    }

    fun getRequiredMajorJavaVersion(pkg: VersionPackage): Int {
        if (pkg.javaVersion != null) {
            return pkg.javaVersion.majorVersion
        }
        val id = pkg.id
        return when {
            id.startsWith("1.20.") -> {
                val minor = id.removePrefix("1.20.").toIntOrNull() ?: 0
                if (minor >= 5) 21 else 17
            }
            id.startsWith("1.21") || id.startsWith("26.") -> 21
            id.startsWith("1.18") || id.startsWith("1.19") || id.startsWith("1.20") -> 17
            id.startsWith("1.17") -> 16
            else -> 8
        }
    }

    val isWindows: Boolean = System.getProperty("os.name").lowercase().contains("windows")

    fun getJavaExecutableForVersion(pkg: VersionPackage): File? {
        val reqMajor = getRequiredMajorJavaVersion(pkg)
        val component = pkg.javaVersion?.component ?: when {
            reqMajor >= 25 -> "java-runtime-epsilon"
            reqMajor == 21 -> "java-runtime-delta"
            reqMajor == 17 -> "java-runtime-gamma"
            reqMajor == 16 -> "java-runtime-alpha"
            reqMajor > 8 -> "java-$reqMajor"
            else -> "jre-legacy"
        }

        val javaExeName = if (isWindows) "javaw.exe" else "java"
        val javaConsoleExeName = if (isWindows) "java.exe" else "java"

        // 1. Check local runtime component in ~/.el_launcher/runtime/<component>/bin/java
        val compDir = File(runtimeDir, component)
        val altDir = File(runtimeDir, "java-$reqMajor")
        val localJava = listOf(
            File(compDir, "bin/$javaExeName"),
            File(compDir, "bin/$javaConsoleExeName"),
            File(altDir, "bin/$javaExeName"),
            File(altDir, "bin/$javaConsoleExeName")
        ).firstOrNull { it.exists() && (isWindows || it.canExecute()) }
        if (localJava != null) {
            return localJava
        }

        // 2. Bundled runtime in app directory (Java 21; only use if reqMajor <= 21)
        if (isWindows && reqMajor <= 21) {
            val selfLocation = try {
                File(MinecraftDownloadService::class.java.protectionDomain.codeSource.location.toURI())
            } catch (_: Exception) { null }
            val appDir = if (selfLocation != null && selfLocation.isFile) selfLocation.parentFile else File(System.getProperty("user.dir"))
            val bundledJava = listOf(
                File(appDir, "runtime/bin/javaw.exe"),
                File(appDir, "runtime/bin/java.exe"),
                File(ConfigService.dataDir, "runtime/bin/javaw.exe"),
                File(ConfigService.dataDir, "runtime/bin/java.exe")
            ).firstOrNull { it.exists() }
            if (bundledJava != null) {
                return bundledJava
            }
        }

        // 3. System Java installations check (Linux)
        if (!isWindows) {
            if (reqMajor == 21) {
                val sysJava = File("/usr/bin/java")
                if (sysJava.exists() && sysJava.canExecute()) return sysJava
            } else if (reqMajor == 8) {
                val sysJava8 = File("/usr/lib/jvm/java-8-openjdk/bin/java")
                if (sysJava8.exists() && sysJava8.canExecute()) return sysJava8
            } else if (reqMajor == 17) {
                val sysJava17 = File("/usr/lib/jvm/java-17-openjdk/bin/java")
                if (sysJava17.exists() && sysJava17.canExecute()) return sysJava17
            }
        }

        return File(compDir, "bin/$javaExeName")
    }

    fun isAllowedOnLinux(rules: List<RuleItem>?, activeFeatures: Map<String, Boolean> = emptyMap()): Boolean {
        if (rules.isNullOrEmpty()) return true
        val currentOs = if (isWindows) "windows" else "linux"
        val arch = System.getProperty("os.arch").lowercase()
        val currentArch = when {
            arch.contains("64") -> "x86_64"
            arch.contains("arm") -> "arm64"
            else -> "x86"
        }

        var allowed = false
        for (r in rules) {
            val osMatch = if (r.os != null) {
                val nameMatch = r.os.name == null || r.os.name == currentOs || (currentOs == "windows" && r.os.name == "windows")
                val archMatch = r.os.arch == null || r.os.arch == currentArch || (currentArch == "x86_64" && r.os.arch in listOf("x86_64", "amd64"))
                nameMatch && archMatch
            } else {
                true
            }

            val featMatch = if (!r.features.isNullOrEmpty()) {
                r.features.all { (k, v) -> activeFeatures[k] == v }
            } else {
                true
            }

            if (osMatch && featMatch) {
                allowed = (r.action == "allow")
            }
        }
        return allowed
    }

    private fun getRequiredForgeModulePaths(pkg: VersionPackage): List<String> {
        val fmlLoaderLib = pkg.libraries.firstOrNull {
            it.name.startsWith("net.minecraftforge:fmlloader:")
        } ?: return emptyList()
        val ver = fmlLoaderLib.name.substringAfter("net.minecraftforge:fmlloader:").substringBefore(":").trim()
        if (ver.isBlank()) return emptyList()
        return listOf("fmlcore", "javafmllanguage", "lowcodelanguage", "mclanguage").map { mod ->
            "net/minecraftforge/$mod/$ver/$mod-$ver.jar"
        }
    }

    fun getLibraryFile(lib: LibraryItem): File? {
        val path = lib.downloads?.artifact?.path ?: run {
            // Maven name parse: group:artifact:version[:classifier]@ext
            val parts = lib.name.split(":")
            if (parts.size < 3) return null
            val groupPath = parts[0].replace('.', '/')
            val artifact = parts[1]
            val version = parts[2]
            val classifier = if (parts.size > 3) "-${parts[3]}" else ""
            "$groupPath/$artifact/$version/$artifact-$version$classifier.jar"
        }
        return File(librariesDir, path)
    }

    suspend fun repairVersion(
        versionId: String,
        onProgress: (Float, String) -> Unit,
        isCancelled: () -> Boolean = { false }
    ): Boolean = withContext(Dispatchers.IO) {
        downloadVersion(versionId, onProgress, isCancelled)
    }

    suspend fun downloadVersion(
        versionId: String,
        onProgress: (Float, String) -> Unit,
        isCancelled: () -> Boolean
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            onProgress(0.02f, "Получение манифеста версии $versionId...")

            val verDir = File(versionsDir, versionId).apply { mkdirs() }
            val verJsonFile = File(verDir, "$versionId.json")

            // 1. Version JSON
            if (!verJsonFile.exists() || verJsonFile.length() < 100L) {
                val manifestList = MinecraftVersionService.getVersions()
                val manifestEntry = manifestList.find { it.id == versionId }
                val packageUrl = manifestEntry?.url ?: run {
                    val manifestUrl = URI("https://launchermeta.mojang.com/mc/game/version_manifest_v2.json").toURL()
                    val manifestText = manifestUrl.readText()
                    val root = json.parseToJsonElement(manifestText)
                    val versionsArr = root.jsonObjectOrNull()?.get("versions")?.jsonArrayOrNull()
                    versionsArr?.find { it.jsonObjectOrNull()?.get("id")?.jsonPrimitive?.content == versionId }
                        ?.jsonObjectOrNull()?.get("url")?.jsonPrimitive?.content
                }

                if (packageUrl.isNullOrBlank()) {
                    throw IllegalStateException("Не удалось найти ссылку на версию $versionId в манифесте Mojang")
                }
                downloadFile(packageUrl, verJsonFile)
            }

            if (isCancelled()) return@withContext false
            val pkg = json.decodeFromString<VersionPackage>(verJsonFile.readText())

            // 2. Client JAR
            onProgress(0.08f, "Скачивание клиента игры ($versionId.jar)...")
            val clientJar = File(verDir, "$versionId.jar")
            val clientUrl = pkg.downloads?.client?.url
            if (clientUrl != null && (!clientJar.exists() || clientJar.length() < 1000L)) {
                downloadFile(clientUrl, clientJar)
            }

            if (isCancelled()) return@withContext false

            // 3. Libraries & Natives
            val linuxLibs = pkg.libraries.filter { isAllowedOnLinux(it.rules) }
            val nativesDir = File(verDir, "natives").apply { mkdirs() }

            val totalLibs = linuxLibs.size.coerceAtLeast(1)
            linuxLibs.forEachIndexed { idx, lib ->
                if (isCancelled()) return@withContext false
                val frac = 0.15f + (idx.toFloat() / totalLibs) * 0.35f
                onProgress(frac, "Загрузка библиотек... (${idx + 1}/$totalLibs)")

                // Main artifact
                val artifact = lib.downloads?.artifact
                val targetFile = getLibraryFile(lib)
                val downloadUrl = artifact?.url?.ifBlank { null }
                    ?: if (lib.url != null && targetFile != null) "${lib.url.trimEnd('/')}/${targetFile.relativeTo(librariesDir).invariantSeparatorsPath}" else null

                if (downloadUrl != null && targetFile != null) {
                    if (!targetFile.exists() || targetFile.length() < 10L) {
                        targetFile.parentFile?.mkdirs()
                        try {
                            downloadFile(downloadUrl, targetFile)
                        } catch (_: Exception) {}
                    }
                }

                // Native classifiers for Linux / Windows
                val nativeOsKey = if (isWindows) "windows" else "linux"
                val nativeClassifierKey = lib.natives?.get(nativeOsKey)
                val resolvedKey = nativeClassifierKey?.replace("\${arch}", "64")
                val nativeArt = resolvedKey?.let { lib.downloads?.classifiers?.get(it) }
                    ?: if (isWindows) {
                        lib.downloads?.classifiers?.get("natives-windows")
                            ?: lib.downloads?.classifiers?.get("natives-windows-64")
                            ?: lib.downloads?.classifiers?.get("natives-windows-x86_64")
                    } else {
                        lib.downloads?.classifiers?.get("natives-linux")
                            ?: lib.downloads?.classifiers?.get("natives-linux-64")
                    }

                if (nativeArt != null && nativeArt.url.isNotBlank()) {
                    val targetPath = nativeArt.path ?: "natives-${lib.name.replace(':', '_')}.jar"
                    val nativeZip = File(librariesDir, targetPath)
                    nativeZip.parentFile?.mkdirs()
                    if (!nativeZip.exists() || nativeZip.length() < 10L) {
                        try {
                            downloadFile(nativeArt.url, nativeZip)
                        } catch (_: Exception) {}
                    }
                    // Extract native library files (.so on Linux, .dll on Windows) to nativesDir
                    val nativeExt = if (isWindows) ".dll" else ".so"
                    if (nativeZip.exists()) {
                        try {
                            ZipFile(nativeZip).use { zip ->
                                val entries = zip.entries()
                                while (entries.hasMoreElements()) {
                                    val entry = entries.nextElement()
                                    if ((entry.name.endsWith(nativeExt) || entry.name.endsWith(".dylib")) && !entry.name.contains("META-INF")) {
                                        val dest = File(nativesDir, File(entry.name).name)
                                        zip.getInputStream(entry).use { input ->
                                            dest.outputStream().use { output -> input.copyTo(output) }
                                        }
                                        dest.setExecutable(true, false)
                                        dest.setReadable(true, false)
                                    }
                                }
                            }
                        } catch (_: Exception) {}
                    }
                }
            }

            // Ensure Forge fmlcore/language modules are present in libraries/
            for (relPath in getRequiredForgeModulePaths(pkg)) {
                if (isCancelled()) return@withContext false
                val targetFile = File(librariesDir, relPath)
                if (!targetFile.exists() || targetFile.length() < 10L) {
                    targetFile.parentFile?.mkdirs()
                    try {
                        downloadFile("https://maven.minecraftforge.net/$relPath", targetFile)
                    } catch (_: Exception) {}
                }
            }

            if (isCancelled()) return@withContext false

            // 4. Asset Index & Objects
            val assetRef = pkg.assetIndex
            val assetIdxId = pkg.assets ?: assetRef?.id ?: pkg.id
            val assetIdxFile = File(indexesDir, "$assetIdxId.json")

            if (assetRef?.url != null && (!assetIdxFile.exists() || assetIdxFile.length() < 100L)) {
                onProgress(0.52f, "Загрузка индекса ресурсов...")
                downloadFile(assetRef.url, assetIdxFile)
            }

            if (assetIdxFile.exists() && assetIdxFile.length() > 50L) {
                val assetIndex = json.decodeFromString<AssetIndex>(assetIdxFile.readText())
                val objects = assetIndex.objects.entries.toList()
                val totalObjects = objects.size.coerceAtLeast(1)

                // Filter objects that need downloading
                val needed = objects.filter { (_, obj) ->
                    val sub = obj.hash.take(2)
                    val f = File(objectsDir, "$sub/${obj.hash}")
                    !f.exists() || f.length() != obj.size
                }

                val neededTotal = needed.size

                if (neededTotal > 0) {
                    val semaphore = Semaphore(8)
                    val completedCounter = AtomicInteger(0)
                    var failedCriticalCount = 0

                    val jobs = needed.map { (relPath, obj) ->
                        async(Dispatchers.IO) {
                            if (isCancelled()) return@async
                            semaphore.withPermit {
                                if (isCancelled()) return@withPermit
                                val sub = obj.hash.take(2)
                                val target = File(objectsDir, "$sub/${obj.hash}")
                                target.parentFile?.mkdirs()
                                val url = "https://resources.download.minecraft.net/$sub/${obj.hash}"
                                var success = false
                                for (attempt in 1..2) {
                                    try {
                                        downloadFile(url, target)
                                        if (target.exists() && target.length() == obj.size) {
                                            success = true
                                            break
                                        }
                                    } catch (_: Exception) {
                                        kotlinx.coroutines.delay(attempt * 80L)
                                    }
                                }

                                if (!success && (!target.exists() || target.length() == 0L)) {
                                    if (relPath.startsWith("minecraft/textures/gui/title/background/panorama") || relPath == "pack.mcmeta") {
                                        failedCriticalCount++
                                    }
                                }

                                val done = completedCounter.incrementAndGet()
                                if (done % 10 == 0 || done == neededTotal) {
                                    val frac = 0.55f + (done.toFloat() / neededTotal) * 0.35f
                                    onProgress(frac, "Загрузка текстур и звуков... ($done/$neededTotal)")
                                }
                            }
                        }
                    }
                    jobs.awaitAll()

                    if (failedCriticalCount > 0) {
                        return@withContext false
                    }
                }

                // If virtual or map_to_resources is set, populate virtual structure
                if (assetIndex.virtual == true || assetIndex.map_to_resources == true || assetIdxId == "pre-1.6" || assetIdxId == "legacy") {
                    val virtualDir = File(assetsDir, "virtual/$assetIdxId").apply { mkdirs() }
                    val legacyDir = File(assetsDir, "virtual/legacy").apply { mkdirs() }
                    for ((relPath, obj) in assetIndex.objects) {
                        val sub = obj.hash.take(2)
                        val src = File(objectsDir, "$sub/${obj.hash}")
                        if (src.exists()) {
                            // Populate virtual/$assetIdxId (e.g. virtual/pre-1.6)
                            val targetV = File(virtualDir, relPath)
                            targetV.parentFile?.mkdirs()
                            if (!targetV.exists()) {
                                try {
                                    Files.createSymbolicLink(targetV.toPath(), src.toPath())
                                } catch (_: Exception) {
                                    try { Files.copy(src.toPath(), targetV.toPath(), StandardCopyOption.REPLACE_EXISTING) } catch (_: Exception) {}
                                }
                            }
                            // Also populate virtual/legacy for legacy resources mapping
                            val targetL = File(legacyDir, relPath)
                            targetL.parentFile?.mkdirs()
                            if (!targetL.exists()) {
                                try {
                                    Files.createSymbolicLink(targetL.toPath(), src.toPath())
                                } catch (_: Exception) {
                                    try { Files.copy(src.toPath(), targetL.toPath(), StandardCopyOption.REPLACE_EXISTING) } catch (_: Exception) {}
                                }
                            }
                        }
                    }
                }
            }

            if (isCancelled()) return@withContext false

            // 4b. Logging config if specified
            val logFile = pkg.logging?.client?.file
            if (logFile?.url?.isNotBlank() == true) {
                val logDir = File(assetsDir, "log_configs").apply { mkdirs() }
                val targetLog = File(logDir, logFile.id ?: "client.xml")
                if (!targetLog.exists() || targetLog.length() < 10L) {
                    try {
                        downloadFile(logFile.url, targetLog)
                    } catch (_: Exception) {}
                }
            }

            if (isCancelled()) return@withContext false

            // 5. Java Runtime check and download
            val reqMajor = getRequiredMajorJavaVersion(pkg)
            val javaExe = getJavaExecutableForVersion(pkg)
            if (javaExe == null || !javaExe.exists()) {
                onProgress(0.86f, "Загрузка среды выполнения Java $reqMajor...")
                downloadMojangJavaRuntime(reqMajor, pkg.javaVersion?.component, isCancelled) { p, text ->
                    onProgress(0.86f + p * 0.13f, text)
                }
            }

            onProgress(1.0f, "Загрузка завершена!")
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    private suspend fun downloadMojangJavaRuntime(
        reqMajor: Int,
        componentOverride: String?,
        isCancelled: () -> Boolean,
        onSubProgress: (Float, String) -> Unit
    ) = withContext(Dispatchers.IO) {
        try {
            val component = componentOverride ?: when {
                reqMajor >= 25 -> "java-runtime-epsilon"
                reqMajor == 21 -> "java-runtime-delta"
                reqMajor == 17 -> "java-runtime-gamma"
                reqMajor == 16 -> "java-runtime-alpha"
                reqMajor > 8 -> "java-$reqMajor"
                else -> "jre-legacy"
            }

            val targetDir = File(runtimeDir, component).apply { mkdirs() }
            val javaExeName = if (isWindows) "javaw.exe" else "java"
            val checkExe = listOf(
                File(targetDir, "bin/$javaExeName"),
                File(targetDir, "bin/java.exe"),
                File(targetDir, "bin/java")
            ).firstOrNull { it.exists() && (isWindows || it.canExecute()) }
            if (checkExe != null) return@withContext

            onSubProgress(0.05f, "Получение манифеста Java ($component)...")
            val allManifestUrl = URI("https://launchermeta.mojang.com/v1/products/java-runtime/2ec0cc96c44e5a76b9c8b7c39df7210883d12871/all.json").toURL()
            val allText = allManifestUrl.readText()
            val allJson = json.parseToJsonElement(allText).jsonObjectOrNull()
            val osKey = if (isWindows) "windows-x64" else "linux"
            val osObj = allJson?.get(osKey)?.jsonObjectOrNull()
            val compArr = osObj?.get(component)?.jsonArrayOrNull()
                ?: allJson?.get("linux")?.jsonObjectOrNull()?.get(component)?.jsonArrayOrNull()
            val compManifestUrl = compArr?.firstOrNull()?.jsonObjectOrNull()?.get("manifest")?.jsonObjectOrNull()?.get("url")?.jsonPrimitive?.content
            if (compManifestUrl == null) {
                // Fallback to Adoptium Temurin JRE for newer Java versions (e.g. Java 25)
                val osAdoptium = if (isWindows) "windows" else "linux"
                val ext = if (isWindows) "zip" else "tar.gz"
                val adoptiumUrl = "https://api.adoptium.net/v3/binary/latest/$reqMajor/ga/$osAdoptium/x64/jre/hotspot/normal/eclipse"
                val archiveFile = File(runtimeDir, "adoptium-$reqMajor.$ext")
                onSubProgress(0.2f, "Загрузка Java $reqMajor (Adoptium)...")
                downloadFile(adoptiumUrl, archiveFile)
                onSubProgress(0.7f, "Распаковка Java $reqMajor...")
                if (isWindows) {
                    java.util.zip.ZipFile(archiveFile).use { zip ->
                        val entries = zip.entries().toList()
                        val topDir = entries.firstOrNull()?.name?.substringBefore('/') ?: ""
                        for (entry in entries) {
                            if (entry.isDirectory) continue
                            val rel = if (topDir.isNotEmpty() && entry.name.startsWith("$topDir/")) entry.name.removePrefix("$topDir/") else entry.name
                            if (rel.isEmpty()) continue
                            val dest = File(targetDir, rel)
                            dest.parentFile?.mkdirs()
                            zip.getInputStream(entry).use { inp -> dest.outputStream().use { out -> inp.copyTo(out) } }
                        }
                    }
                } else {
                    ProcessBuilder("tar", "-xzf", archiveFile.absolutePath, "--strip-components=1", "-C", targetDir.absolutePath)
                        .start().waitFor()
                }
                archiveFile.delete()
                onSubProgress(1.0f, "Java $reqMajor установлена.")
                return@withContext
            }

            val compManifestText = URI(compManifestUrl).toURL().readText()
            val compManifest = json.decodeFromString<MojangRuntimeManifest>(compManifestText)

            val fileEntries = compManifest.files.entries.toList()

            // 1. Create directories
            fileEntries.filter { it.value.type == "directory" }.forEach { (relPath, _) ->
                File(targetDir, relPath).mkdirs()
            }

            // 2. Download files in parallel batches
            val neededFiles = fileEntries.filter {
                it.value.type == "file" && it.value.downloads?.raw?.url != null
            }.filter { (relPath, _) ->
                val dest = File(targetDir, relPath)
                !dest.exists() || dest.length() < 1L
            }

            val totalNeeded = neededFiles.size.coerceAtLeast(1)
            var downloaded = 0

            neededFiles.chunked(20).forEach { chunk ->
                if (isCancelled()) return@withContext
                val f = (downloaded.toFloat() / totalNeeded)
                onSubProgress(f, "Загрузка файлов Java ($downloaded/$totalNeeded)...")

                val jobs = chunk.map { (relPath, entry) ->
                    async(Dispatchers.IO) {
                        val dest = File(targetDir, relPath)
                        dest.parentFile?.mkdirs()
                        val rawUrl = entry.downloads?.raw?.url ?: return@async
                        try {
                            downloadFile(rawUrl, dest)
                            if (entry.executable) {
                                dest.setExecutable(true, false)
                            }
                        } catch (_: Exception) {}
                    }
                }
                jobs.awaitAll()
                downloaded += chunk.size
            }

            val finalJava = listOf(File(targetDir, "bin/java"), File(targetDir, "bin/java.exe"), File(targetDir, "bin/javaw.exe")).firstOrNull { it.exists() }
            finalJava?.setExecutable(true, false)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun downloadFile(urlStr: String, destFile: File) {
        val temp = File(destFile.parentFile, "${destFile.name}.tmp")
        val url = URI(urlStr).toURL()
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 5000
            readTimeout = 7000
            requestMethod = "GET"
            setRequestProperty("User-Agent", "MeLauncher/1.0 (Linux; x86_64)")
            setRequestProperty("Connection", "keep-alive")
        }

        if (conn.responseCode in 200..299) {
            conn.inputStream.use { input ->
                FileOutputStream(temp).use { output ->
                    input.copyTo(output, bufferSize = 16384)
                }
            }
            if (destFile.exists()) destFile.delete()
            temp.renameTo(destFile)
        } else {
            temp.delete()
            throw RuntimeException("HTTP ${conn.responseCode} downloading $urlStr")
        }
    }

    private fun JsonElement.jsonObjectOrNull() = try {
        this as? kotlinx.serialization.json.JsonObject
    } catch (_: Exception) { null }

    private fun JsonElement.jsonArrayOrNull() = try {
        this as? kotlinx.serialization.json.JsonArray
    } catch (_: Exception) { null }
}

