package com.el_launcher.service

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URI
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class JavaInstallation(
    val majorVersion: Int,
    val name: String,
    val path: String,
    val isInstalled: Boolean,
    val isSystem: Boolean = false
)

object JavaService {
    var isDownloading by mutableStateOf(false)
        private set

    var downloadProgress by mutableStateOf(0f)
        private set

    var downloadStatusText by mutableStateOf("")
        private set

    var downloadingMajorVersion by mutableStateOf<Int?>(null)
        private set

    private val json = Json { ignoreUnknownKeys = true }

    fun getTotalSystemMemoryMb(): Int {
        return try {
            val osBean = java.lang.management.ManagementFactory.getOperatingSystemMXBean()
            if (osBean is com.sun.management.OperatingSystemMXBean) {
                (osBean.totalMemorySize / (1024 * 1024)).toInt()
            } else {
                16384
            }
        } catch (_: Exception) {
            16384
        }
    }

    fun getDetectedJavaInstallations(): List<JavaInstallation> {
        val list = mutableListOf<JavaInstallation>()

        // 1. Check Mojang runtimes in runtimeDir
        val runtimeDir = File(ConfigService.dataDir, "runtime")

        // Java 21
        val j21 = File(runtimeDir, "java-runtime-delta/bin/java")
        list.add(
            JavaInstallation(
                majorVersion = 21,
                name = "Java 21 (Minecraft 1.20.5+)",
                path = if (j21.exists() && j21.canExecute()) j21.absolutePath else "",
                isInstalled = j21.exists() && j21.canExecute()
            )
        )

        // Java 17
        val j17 = File(runtimeDir, "java-runtime-gamma/bin/java")
        list.add(
            JavaInstallation(
                majorVersion = 17,
                name = "Java 17 (Minecraft 1.17 – 1.20.4)",
                path = if (j17.exists() && j17.canExecute()) j17.absolutePath else "",
                isInstalled = j17.exists() && j17.canExecute()
            )
        )

        // Java 8
        val j8 = File(runtimeDir, "jre-legacy/bin/java")
        list.add(
            JavaInstallation(
                majorVersion = 8,
                name = "Java 8 (Minecraft 1.12 – 1.16.5)",
                path = if (j8.exists() && j8.canExecute()) j8.absolutePath else "",
                isInstalled = j8.exists() && j8.canExecute()
            )
        )

        // 2. Scan system Java installations
        val seenPaths = mutableSetOf<String>()
        val isWin = System.getProperty("os.name").lowercase().contains("win")

        if (isWin) {
            val winRoots = listOf(
                File("C:\\Program Files\\Java"),
                File("C:\\Program Files\\Eclipse Adoptium"),
                File("C:\\Program Files\\Microsoft")
            )
            for (root in winRoots) {
                if (root.exists() && root.isDirectory) {
                    root.listFiles()?.forEach { dir ->
                        val binJava = File(dir, "bin\\javaw.exe").takeIf { it.exists() }
                            ?: File(dir, "bin\\java.exe").takeIf { it.exists() }
                        if (binJava != null) {
                            val canonical = try { binJava.canonicalPath } catch (_: Exception) { binJava.absolutePath }
                            if (seenPaths.add(canonical)) {
                                val sysVer = detectJavaMajorVersion(binJava.absolutePath)
                                list.add(
                                    JavaInstallation(
                                        majorVersion = sysVer,
                                        name = "Java $sysVer (${dir.name})",
                                        path = binJava.absolutePath,
                                        isInstalled = true,
                                        isSystem = true
                                    )
                                )
                            }
                        }
                    }
                }
            }
            val currentHome = System.getProperty("java.home")
            if (!currentHome.isNullOrBlank()) {
                val curJava = File(currentHome, "bin\\javaw.exe").takeIf { it.exists() }
                    ?: File(currentHome, "bin\\java.exe").takeIf { it.exists() }
                if (curJava != null) {
                    val canonical = try { curJava.canonicalPath } catch (_: Exception) { curJava.absolutePath }
                    if (seenPaths.add(canonical)) {
                        val sysVer = detectJavaMajorVersion(curJava.absolutePath)
                        list.add(
                            JavaInstallation(
                                majorVersion = sysVer,
                                name = "Системная Java $sysVer",
                                path = curJava.absolutePath,
                                isInstalled = true,
                                isSystem = true
                            )
                        )
                    }
                }
            }
        } else {
            val jvmDir = File("/usr/lib/jvm")
            if (jvmDir.exists() && jvmDir.isDirectory) {
                jvmDir.listFiles()?.forEach { dir ->
                    val binJava = File(dir, "bin/java")
                    if (binJava.exists() && binJava.canExecute()) {
                        val canonical = try { binJava.canonicalPath } catch (_: Exception) { binJava.absolutePath }
                        if (seenPaths.add(canonical)) {
                            val sysVer = detectJavaMajorVersion(binJava.absolutePath)
                            list.add(
                                JavaInstallation(
                                    majorVersion = sysVer,
                                    name = "Java $sysVer (${dir.name})",
                                    path = binJava.absolutePath,
                                    isInstalled = true,
                                    isSystem = true
                                )
                            )
                        }
                    }
                }
            }

            val sysJava = File("/usr/bin/java")
            if (sysJava.exists() && sysJava.canExecute()) {
                val canonical = try { sysJava.canonicalPath } catch (_: Exception) { sysJava.absolutePath }
                if (seenPaths.add(canonical)) {
                    val sysVer = detectJavaMajorVersion(sysJava.absolutePath)
                    list.add(
                        JavaInstallation(
                            majorVersion = sysVer,
                            name = "Системная Java $sysVer (/usr/bin/java)",
                            path = sysJava.absolutePath,
                            isInstalled = true,
                            isSystem = true
                        )
                    )
                }
            }
        }

        return list
    }

    suspend fun downloadAllMissing(versions: List<Int>): Boolean = withContext(Dispatchers.IO) {
        var allOk = true
        for (v in versions) {
            val ok = downloadJava(v)
            if (!ok) allOk = false
        }
        allOk
    }

    fun detectJavaMajorVersion(path: String): Int {
        return try {
            val process = ProcessBuilder(path, "-version")
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader().readText()
            process.waitFor()
            parseJavaVersionString(output)
        } catch (_: Exception) {
            17
        }
    }

    private fun parseJavaVersionString(versionStr: String): Int {
        val firstLine = versionStr.lineSequence().firstOrNull() ?: return 17
        val regex = Regex("\"([0-9._]+)\"")
        val match = regex.find(firstLine) ?: return 17
        val ver = match.groupValues[1]
        return if (ver.startsWith("1.")) {
            ver.substring(2, 3).toIntOrNull() ?: 8
        } else {
            ver.substringBefore(".").toIntOrNull() ?: 17
        }
    }

    suspend fun downloadJava(majorVersion: Int): Boolean = withContext(Dispatchers.IO) {
        if (isDownloading) return@withContext false
        isDownloading = true
        downloadingMajorVersion = majorVersion
        downloadProgress = 0f
        downloadStatusText = "Подготовка к загрузке Java $majorVersion..."

        try {
            val component = when (majorVersion) {
                21 -> "java-runtime-delta"
                17 -> "java-runtime-gamma"
                16 -> "java-runtime-alpha"
                else -> "jre-legacy"
            }

            val runtimeDir = File(ConfigService.dataDir, "runtime").apply { mkdirs() }
            val targetDir = File(runtimeDir, component).apply { mkdirs() }

            downloadStatusText = "Получение манифеста Java $majorVersion..."
            val allManifestUrl = URI("https://launchermeta.mojang.com/v1/products/java-runtime/2ec0cc96c44e5a76b9c8b7c39df7210883d12871/all.json").toURL()
            val allText = allManifestUrl.readText()
            val allJson = json.parseToJsonElement(allText).jsonObject
            val linuxObj = allJson["linux"]?.jsonObject
            val compArr = linuxObj?.get(component)?.jsonArray
            val compManifestUrl = compArr?.firstOrNull()?.jsonObject?.get("manifest")?.jsonObject?.get("url")?.jsonPrimitive?.content
                ?: return@withContext false

            val compManifestText = URI(compManifestUrl).toURL().readText()
            val compManifest = json.decodeFromString<MojangRuntimeManifest>(compManifestText)

            val fileEntries = compManifest.files.entries.toList()

            // Create directories
            fileEntries.filter { it.value.type == "directory" }.forEach { (relPath, _) ->
                File(targetDir, relPath).mkdirs()
            }

            // Download files
            val rawFiles = fileEntries.filter { it.value.type == "file" }
            val totalNeeded = rawFiles.size
            var downloaded = 0

            downloadStatusText = "Загрузка файлов Java ($totalNeeded файлов)..."

            val client = java.net.http.HttpClient.newBuilder()
                .followRedirects(java.net.http.HttpClient.Redirect.ALWAYS)
                .build()

            for (entry in rawFiles) {
                val relPath = entry.key
                val targetFile = File(targetDir, relPath)
                val rawUrl = entry.value.downloads?.raw?.url

                if (rawUrl != null && (!targetFile.exists() || targetFile.length() == 0L)) {
                    targetFile.parentFile?.mkdirs()
                    try {
                        val req = java.net.http.HttpRequest.newBuilder()
                            .uri(URI(rawUrl))
                            .GET()
                            .build()
                        val resp = client.send(req, java.net.http.HttpResponse.BodyHandlers.ofFile(targetFile.toPath()))
                        if (resp.statusCode() == 200 && entry.value.executable == true) {
                            targetFile.setExecutable(true, false)
                        }
                    } catch (_: Exception) {}
                }

                downloaded++
                if (downloaded % 15 == 0 || downloaded == totalNeeded) {
                    downloadProgress = downloaded.toFloat() / totalNeeded
                    downloadStatusText = "Загрузка Java $majorVersion: $downloaded / $totalNeeded"
                }
            }

            val javaExe = File(targetDir, "bin/java")
            if (javaExe.exists()) {
                javaExe.setExecutable(true, false)
            }

            downloadStatusText = "Java $majorVersion успешно установлена"
            downloadProgress = 1.0f
            true
        } catch (e: Exception) {
            downloadStatusText = "Ошибка загрузки Java $majorVersion"
            false
        } finally {
            isDownloading = false
            downloadingMajorVersion = null
        }
    }
}
