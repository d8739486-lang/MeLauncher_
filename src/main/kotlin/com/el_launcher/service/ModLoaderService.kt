package com.el_launcher.service

import com.el_launcher.model.ModLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.net.HttpURLConnection
import java.net.URI

@Serializable
data class FabricLoaderEntry(
    val loader: FabricLoaderInfo,
    val intermediary: FabricMavenInfo? = null
)

@Serializable
data class FabricLoaderInfo(
    val version: String,
    val stable: Boolean = false
)

@Serializable
data class FabricMavenInfo(
    val version: String
)

@Serializable
data class ForgeVersionEntry(
    val build: Long? = null,
    val version: String,
    val mcversion: String
)

@Serializable
data class NeoForgeVersionEntry(
    val version: String,
    val mcversion: String? = null
)

object ModLoaderService {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun getLoaderVersionId(gameVersion: String, loader: ModLoader, customLoaderVersion: String? = null): String {
        return when (loader) {
            ModLoader.VANILLA -> gameVersion
            ModLoader.FABRIC -> "fabric-$gameVersion"
            ModLoader.FORGE -> "forge-$gameVersion"
            ModLoader.NEOFORGE -> "neoforge-$gameVersion"
        }
    }

    fun getSupportedLoadersForVersion(gameVersion: String): List<ModLoader> {
        val v = gameVersion.trim()
        if (v.isBlank()) return listOf(ModLoader.VANILLA)

        val lower = v.lowercase()
        // Old Alpha, Beta, Classic, Infdev, Indev, Pre-classic: strictly Vanilla only
        if (lower.startsWith("c") || lower.startsWith("a") || lower.startsWith("b") ||
            lower.startsWith("rd-") || lower.startsWith("inf-") || lower.startsWith("in-")) {
            return listOf(ModLoader.VANILLA)
        }

        // Check if weekly snapshot (e.g. 11w47a, 12w01a ... 18w43a ... 24w14a)
        val weekMatch = "^(\\d\\d)w(\\d\\d)".toRegex().find(lower)
        if (weekMatch != null) {
            val year = weekMatch.groupValues[1].toIntOrNull() ?: 0
            val week = weekMatch.groupValues[2].toIntOrNull() ?: 0
            // Fabric only supports snapshots starting from 18w43a (1.14 development cycle)
            return if (year > 18 || (year == 18 && week >= 43)) {
                listOf(ModLoader.VANILLA, ModLoader.FABRIC)
            } else {
                listOf(ModLoader.VANILLA)
            }
        }

        // Check release or pre/rc version numbers
        val versionNumberMatch = "^(\\d+)\\.(\\d+)(?:\\.(\\d+))?".toRegex().find(v)
        if (versionNumberMatch != null) {
            val major = versionNumberMatch.groupValues[1].toIntOrNull() ?: 1
            val minor = versionNumberMatch.groupValues[2].toIntOrNull() ?: 0
            val patch = versionNumberMatch.groupValues[3].toIntOrNull() ?: 0

            // If major > 1 (e.g. 26.x or future versions)
            if (major >= 2) {
                return listOf(ModLoader.VANILLA, ModLoader.FABRIC)
            }

            // Older than 1.7.10 is strictly Vanilla (modern Forge and Fabric do not exist)
            if (minor < 7 || (minor == 7 && patch < 10)) {
                return listOf(ModLoader.VANILLA)
            }

            // Pre-releases and Release Candidates
            val isPreRelease = lower.contains("pre") || lower.contains("rc") || lower.contains("snapshot") || lower.contains("exp")
            if (isPreRelease) {
                return if (minor >= 14) listOf(ModLoader.VANILLA, ModLoader.FABRIC) else listOf(ModLoader.VANILLA)
            }

            // Standard releases >= 1.7.10
            val result = mutableListOf(ModLoader.VANILLA)

            // Forge: supported for 1.7.10+
            result.add(ModLoader.FORGE)

            // Fabric: supported for 1.14+
            if (minor >= 14) {
                result.add(ModLoader.FABRIC)
            }

            // NeoForge: official fork starting 1.20.2
            if (minor > 20 || (minor == 20 && patch >= 2)) {
                result.add(ModLoader.NEOFORGE)
            }

            return result
        }

        return listOf(ModLoader.VANILLA)
    }

    suspend fun isFabricAvailable(gameVersion: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val url = URI("https://meta.fabricmc.net/v2/versions/loader/$gameVersion").toURL()
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 4000
                readTimeout = 4000
                setRequestProperty("User-Agent", "MeLauncher")
            }
            if (conn.responseCode == 200) {
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                val entries = json.decodeFromString<List<FabricLoaderEntry>>(text)
                return@withContext entries.isNotEmpty()
            }
        } catch (_: Exception) {}
        false
    }

    suspend fun isForgeAvailable(gameVersion: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val url = URI("https://files.minecraftforge.net/net/minecraftforge/forge/promotions_slim.json").toURL()
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 4000
                readTimeout = 4000
                setRequestProperty("User-Agent", "MeLauncher")
            }
            if (conn.responseCode == 200) {
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                return@withContext "\"$gameVersion-latest\"" in text || "\"$gameVersion-recommended\"" in text
            }
        } catch (_: Exception) {}
        false
    }

    suspend fun isNeoForgeAvailable(gameVersion: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val url = URI("https://bmclapi2.bangbang93.com/neoforge/list/$gameVersion").toURL()
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 4000
                readTimeout = 4000
                setRequestProperty("User-Agent", "MeLauncher")
            }
            if (conn.responseCode == 200) {
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                val entries = json.decodeFromString<List<NeoForgeVersionEntry>>(text)
                return@withContext entries.isNotEmpty()
            }
        } catch (_: Exception) {}
        false
    }

    suspend fun installFabric(
        gameVersion: String,
        onProgress: (Float, String) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            onProgress(0.1f, "Получение версии Fabric Loader...")
            val listUrl = URI("https://meta.fabricmc.net/v2/versions/loader/$gameVersion").toURL()
            val conn = (listUrl.openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 6000
                setRequestProperty("User-Agent", "MeLauncher")
            }
            if (conn.responseCode != 200) return@withContext false
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            val loaders = json.decodeFromString<List<FabricLoaderEntry>>(text)
            if (loaders.isEmpty()) return@withContext false

            val selectedLoader = loaders.find { it.loader.stable }?.loader?.version ?: loaders.first().loader.version
            onProgress(0.2f, "Загрузка профиля Fabric $selectedLoader...")

            val profileUrl = "https://meta.fabricmc.net/v2/versions/loader/$gameVersion/$selectedLoader/profile/json"
            val targetDir = File(MinecraftDownloadService.versionsDir, "fabric-$gameVersion").apply { mkdirs() }
            val targetJson = File(targetDir, "fabric-$gameVersion.json")

            MinecraftDownloadService.downloadFile(profileUrl, targetJson)
            if (!targetJson.exists() || targetJson.length() < 50L) return@withContext false

            // Fabric profile created successfully!
            onProgress(0.35f, "Профиль Fabric установлен.")
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    suspend fun installForge(
        gameVersion: String,
        javaExe: File,
        onProgress: (Float, String) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            onProgress(0.1f, "Определение версии Forge для $gameVersion...")
            val promoUrl = URI("https://files.minecraftforge.net/net/minecraftforge/forge/promotions_slim.json").toURL()
            val conn = (promoUrl.openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 6000
                setRequestProperty("User-Agent", "MeLauncher")
            }
            val forgeVersion = if (conn.responseCode == 200) {
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                val recKey = "\"$gameVersion-recommended\": \""
                val latKey = "\"$gameVersion-latest\": \""
                when {
                    recKey in text -> text.substringAfter(recKey).substringBefore("\"")
                    latKey in text -> text.substringAfter(latKey).substringBefore("\"")
                    else -> null
                }
            } else null

            if (forgeVersion.isNullOrBlank()) return@withContext false

            val installerUrl = "https://maven.minecraftforge.net/net/minecraftforge/forge/$gameVersion-$forgeVersion/forge-$gameVersion-$forgeVersion-installer.jar"
            val tempInstaller = File(MinecraftDownloadService.dataDir, "temp-forge-installer.jar")

            onProgress(0.2f, "Скачивание установщика Forge ($gameVersion-$forgeVersion)...")
            MinecraftDownloadService.downloadFile(installerUrl, tempInstaller)
            if (!tempInstaller.exists() || tempInstaller.length() < 10000L) return@withContext false

            onProgress(0.4f, "Установка Forge в фоновом режиме...")
            val profilesFile = File(MinecraftDownloadService.dataDir, "launcher_profiles.json")
            if (!profilesFile.exists()) {
                profilesFile.writeText("{\"profiles\":{}}")
            }

            val proc = ProcessBuilder(
                javaExe.absolutePath,
                "-jar",
                tempInstaller.absolutePath,
                "--installClient",
                MinecraftDownloadService.dataDir.absolutePath
            ).directory(MinecraftDownloadService.dataDir).redirectErrorStream(true).start()

            var lineCount = 0
            proc.inputStream.bufferedReader().use { reader ->
                while (reader.readLine() != null) {
                    lineCount++
                    val p = (0.4f + (lineCount.coerceAtMost(120) / 120f) * 0.5f).coerceAtMost(0.9f)
                    onProgress(p, "Установка Forge ($lineCount)...")
                }
            }
            if (!proc.waitFor(5, java.util.concurrent.TimeUnit.MINUTES)) {
                proc.destroyForcibly()
                tempInstaller.delete()
                return@withContext false
            }
            val exitCode = proc.exitValue()
            tempInstaller.delete()
            if (exitCode != 0) return@withContext false

            // Verify if a forge version directory was created
            val versions = MinecraftDownloadService.versionsDir.listFiles() ?: emptyArray()
            val createdForgeDir = versions.find { it.name.contains("forge", ignoreCase = true) && it.name.contains(gameVersion) }

            if (createdForgeDir != null && File(createdForgeDir, "${createdForgeDir.name}.json").exists()) {
                val targetDir = File(MinecraftDownloadService.versionsDir, "forge-$gameVersion")
                if (createdForgeDir.absolutePath != targetDir.absolutePath) {
                    targetDir.mkdirs()
                    File(createdForgeDir, "${createdForgeDir.name}.json").copyTo(File(targetDir, "forge-$gameVersion.json"), overwrite = true)
                }
                return@withContext true
            }

            false
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    suspend fun installNeoForge(
        gameVersion: String,
        javaExe: File,
        onProgress: (Float, String) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            onProgress(0.1f, "Получение версий NeoForge...")
            var selectedVer: String? = null
            try {
                val listUrl = URI("https://bmclapi2.bangbang93.com/neoforge/list/$gameVersion").toURL()
                val conn = (listUrl.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5000
                    readTimeout = 5000
                    setRequestProperty("User-Agent", "MeLauncher")
                }
                if (conn.responseCode == 200) {
                    val text = conn.inputStream.bufferedReader().use { it.readText() }
                    val entries = json.decodeFromString<List<NeoForgeVersionEntry>>(text)
                    val allVers = entries.map { it.version }.filter { it.isNotBlank() }
                    val stable = allVers.filter { !it.contains("-alpha", true) && !it.contains("-beta", true) }
                    val pool = stable.ifEmpty { allVers }
                    selectedVer = pool.maxByOrNull { ver ->
                        ver.substringBefore("-").split(".").map { it.toIntOrNull() ?: 0 }
                            .fold(0L) { acc, n -> acc * 10000L + n }
                    }
                }
            } catch (_: Exception) {}

            if (selectedVer.isNullOrBlank()) {
                // Fallback to official NeoForged Maven API
                val mavenUrl = URI("https://maven.neoforged.net/api/maven/versions/releases/net/neoforged/neoforge").toURL()
                val conn = (mavenUrl.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("User-Agent", "MeLauncher")
                }
                if (conn.responseCode == 200) {
                    val text = conn.inputStream.bufferedReader().use { it.readText() }
                    val parts = gameVersion.split(".")
                    val prefix = when {
                        parts.size >= 2 && parts[0] == "1" -> "${parts[1]}.${parts.getOrNull(2) ?: "0"}."
                        parts.size >= 2 -> "${parts[0]}.${parts[1]}."
                        else -> null
                    }
                    if (prefix != null) {
                        val allMatches = Regex("\"(${Regex.escape(prefix)}[^\"]+)\"")
                            .findAll(text)
                            .map { it.groupValues[1] }
                            .toList()
                        val stable = allMatches.filter { !it.contains("-alpha", true) && !it.contains("-beta", true) }
                        val pool = stable.ifEmpty { allMatches }
                        selectedVer = pool.maxByOrNull { ver ->
                            ver.substringBefore("-").split(".").map { it.toIntOrNull() ?: 0 }
                                .fold(0L) { acc, n -> acc * 10000L + n }
                        }
                    }
                }
            }

            if (selectedVer.isNullOrBlank()) return@withContext false
            val installerUrls = listOf(
                "https://maven.neoforged.net/releases/net/neoforged/neoforge/$selectedVer/neoforge-$selectedVer-installer.jar",
                "https://bmclapi2.bangbang93.com/maven/net/neoforged/neoforge/$selectedVer/neoforge-$selectedVer-installer.jar"
            )
            val tempInstaller = File(MinecraftDownloadService.dataDir, "temp-neoforge-installer.jar")
            if (tempInstaller.exists()) tempInstaller.delete()

            onProgress(0.2f, "Скачивание установщика NeoForge ($selectedVer)...")
            for (url in installerUrls) {
                try {
                    MinecraftDownloadService.downloadFile(url, tempInstaller)
                    if (tempInstaller.exists() && tempInstaller.length() >= 10000L) break
                } catch (_: Exception) {}
            }
            if (!tempInstaller.exists() || tempInstaller.length() < 10000L) return@withContext false

            onProgress(0.4f, "Установка NeoForge в фоновом режиме...")
            val profilesFile = File(MinecraftDownloadService.dataDir, "launcher_profiles.json")
            if (!profilesFile.exists()) {
                profilesFile.writeText("{\"profiles\":{}}")
            }

            // Prefer console java.exe over javaw.exe on Windows so installer stdout/exit works reliably
            val isWin = System.getProperty("os.name").contains("win", ignoreCase = true)
            val consoleJava = run {
                val candidate = if (javaExe.name.equals("javaw.exe", ignoreCase = true)) {
                    File(javaExe.parentFile, "java.exe").takeIf { it.exists() } ?: javaExe
                } else javaExe
                if (candidate.exists()) candidate
                else File(System.getProperty("java.home"), if (isWin) "bin/java.exe" else "bin/java")
            }

            val outputTail = mutableListOf<String>()
            fun runInstaller(extraArgs: List<String>): Int {
                outputTail.clear()
                val cmd = mutableListOf(
                    consoleJava.absolutePath,
                    "-jar",
                    tempInstaller.absolutePath,
                    "--install-client",
                    MinecraftDownloadService.dataDir.absolutePath
                )
                cmd.addAll(extraArgs)
                val proc = ProcessBuilder(cmd)
                    .directory(MinecraftDownloadService.dataDir)
                    .redirectErrorStream(true)
                    .start()
                var lineCount = 0
                proc.inputStream.bufferedReader().use { reader ->
                    var line = reader.readLine()
                    while (line != null) {
                        lineCount++
                        if (line.isNotBlank()) {
                            outputTail.add(line)
                            if (outputTail.size > 40) outputTail.removeAt(0)
                        }
                        val p = (0.4f + (lineCount.coerceAtMost(120) / 120f) * 0.5f).coerceAtMost(0.9f)
                        onProgress(p, "Установка NeoForge ($lineCount)...")
                        line = reader.readLine()
                    }
                }
                if (!proc.waitFor(5, java.util.concurrent.TimeUnit.MINUTES)) {
                    proc.destroyForcibly()
                    return -1
                }
                return proc.exitValue()
            }

            var exitCode = runInstaller(emptyList())
            if (exitCode != 0) {
                onProgress(0.45f, "Повтор установки NeoForge через зеркало...")
                exitCode = runInstaller(listOf("--mirror", "https://bmclapi2.bangbang93.com/maven/", "--skip-hash-check"))
            }
            tempInstaller.delete()
            if (exitCode != 0) {
                try {
                    File(MinecraftDownloadService.dataDir, "neoforge-install-error.log")
                        .writeText("exitCode=$exitCode\njava=${consoleJava.absolutePath}\n" + outputTail.joinToString("\n"))
                } catch (_: Exception) {}
                return@withContext false
            }

            // Verify if neoforge version was created (require actual .json file inside!)
            val exactDir = File(MinecraftDownloadService.versionsDir, "neoforge-$selectedVer")
            val versions = MinecraftDownloadService.versionsDir.listFiles() ?: emptyArray()
            val createdDir = if (exactDir.isDirectory && File(exactDir, "${exactDir.name}.json").exists()) {
                exactDir
            } else {
                versions.find { dir ->
                    dir.isDirectory &&
                        dir.name.contains("neoforge", ignoreCase = true) &&
                        (dir.name.contains(selectedVer) || dir.name.contains(gameVersion)) &&
                        File(dir, "${dir.name}.json").exists()
                }
            }

            if (createdDir != null && File(createdDir, "${createdDir.name}.json").exists()) {
                val targetDir = File(MinecraftDownloadService.versionsDir, "neoforge-$gameVersion")
                if (createdDir.absolutePath != targetDir.absolutePath) {
                    targetDir.mkdirs()
                    File(createdDir, "${createdDir.name}.json").copyTo(File(targetDir, "neoforge-$gameVersion.json"), overwrite = true)
                }
                return@withContext true
            }

            false
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }
}
