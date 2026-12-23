package com.el_launcher.service

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.el_launcher.util.AppInfo
import com.el_launcher.util.ManifestSecurity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.jar.JarFile
import kotlin.system.exitProcess

@Serializable
data class UpdateManifest(
    val version: String,
    val downloadUrl: String = AppInfo.DEFAULT_JAR_DOWNLOAD_URL,
    val changelog: String = "",
    val coreUrl: String = "",
    val coreSha256: String = "",
    val libsUrl: String = "",
    val libsSha256: String = "",
    val libsWindowsUrl: String = "",
    val libsWindowsSha256: String = "",
    val signature: String = ""
)

data class UpdateCheckResult(
    val hasUpdate: Boolean,
    val latestVersion: String,
    val downloadUrl: String,
    val changelog: String,
    val error: String? = null,
    val manifest: UpdateManifest? = null
)

object SelfUpdateService {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    var availableUpdate by mutableStateOf<UpdateCheckResult?>(null)
    var dismissedVersion by mutableStateOf<String?>(null)
    var isChecking by mutableStateOf(false)
    var isLaunchingUpdate by mutableStateOf(false)
    var lastCheckStatus by mutableStateOf<String?>(null)

    private val isWindows: Boolean
        get() = System.getProperty("os.name").lowercase().contains("win")

    /** Removes leftovers of a previous update (delayed so a still-exiting updater JVM can release its files). */
    fun cleanupTempFiles() {
        Thread {
            try { Thread.sleep(8000) } catch (_: InterruptedException) {}
            try {
                val tmpDir = File(System.getProperty("java.io.tmpdir"))
                File(tmpDir, "melauncher_updater.jar").delete()
                File(tmpDir, "melauncher_updater").deleteRecursively()
                getCurrentJarFile()?.let { jar ->
                    File(jar.parentFile, "${jar.name}.tmp").delete()
                    File(jar.parentFile, "lib/MeLauncher-libs.jar.tmp").delete()
                }
            } catch (_: Exception) {}
        }.apply {
            isDaemon = true
            name = "update-cleanup"
        }.start()
    }

    fun getCurrentJarFile(): File? {
        val fromDomain = try {
            val loc = SelfUpdateService::class.java.protectionDomain.codeSource?.location
            val file = loc?.toURI()?.let { File(it) }
            if (file != null && file.isFile && file.name.endsWith(".jar", ignoreCase = true)) file else null
        } catch (_: Exception) {
            null
        }
        if (fromDomain != null) return fromDomain

        val cwd = File(System.getProperty("user.dir"))
        return listOf(
            File(cwd, "MeLauncher.jar"),
            File(cwd, "build/libs/MeLauncher-1.0.0.jar")
        ).firstOrNull { it.exists() && it.isFile }
    }

    /** Thin jar = launcher code only, dependencies are loaded from lib/MeLauncher-libs.jar via manifest Class-Path. */
    private fun isThinJar(jar: File): Boolean {
        return try {
            JarFile(jar).use { it.manifest?.mainAttributes?.getValue("Class-Path")?.contains("lib/") == true }
        } catch (_: Exception) {
            false
        }
    }

    fun isNewerVersion(remote: String, current: String): Boolean {
        fun parseParts(ver: String): Pair<List<Int>, List<Int>> {
            val clean = ver.trim().removePrefix("v")
            val split = clean.split("_p", limit = 2)
            val base = split[0].split(".").map { it.toIntOrNull() ?: 0 }
            val patch = if (split.size > 1) split[1].split(".").map { it.toIntOrNull() ?: 0 } else emptyList()
            return base to patch
        }
        val (rBase, rPatch) = parseParts(remote)
        val (cBase, cPatch) = parseParts(current)
        val maxBase = maxOf(rBase.size, cBase.size)
        for (i in 0 until maxBase) {
            val r = rBase.getOrElse(i) { 0 }
            val c = cBase.getOrElse(i) { 0 }
            if (r > c) return true
            if (r < c) return false
        }
        val maxPatch = maxOf(rPatch.size, cPatch.size)
        for (i in 0 until maxPatch) {
            val r = rPatch.getOrElse(i) { 0 }
            val c = cPatch.getOrElse(i) { 0 }
            if (r > c) return true
            if (r < c) return false
        }
        return false
    }

    suspend fun checkForUpdates(silent: Boolean = false): UpdateCheckResult = withContext(Dispatchers.IO) {
        withContext(Dispatchers.Main) { isChecking = true }
        try {
            val ts = System.currentTimeMillis()
            val urls = listOf(
                AppInfo.UPDATE_MANIFEST_URL,
                AppInfo.VDS_MANIFEST_URL,
                AppInfo.FALLBACK_MANIFEST_URL
            ).filter { it.isNotBlank() }.map { "$it?t=$ts" }
            var body: String? = null
            var lastCode = 0
            var lastErr: Exception? = null
            for (u in urls) {
                try {
                    val conn = (URI(u).toURL().openConnection() as HttpURLConnection).apply {
                        connectTimeout = 8000
                        readTimeout = 8000
                        instanceFollowRedirects = true
                        setRequestProperty("Cache-Control", "no-cache")
                        setRequestProperty("User-Agent", "MeLauncher/${AppInfo.VERSION}")
                    }
                    lastCode = conn.responseCode
                    if (lastCode in 200..299) {
                        body = conn.inputStream.bufferedReader().use { it.readText() }
                        break
                    }
                } catch (e: Exception) {
                    lastErr = e
                }
            }
            if (body == null) {
                val msg = if (lastCode != 0) "HTTP $lastCode" else (lastErr?.message ?: "нет сети")
                val res = UpdateCheckResult(false, AppInfo.VERSION, AppInfo.DEFAULT_JAR_DOWNLOAD_URL, "", msg)
                withContext(Dispatchers.Main) {
                    if (!silent) lastCheckStatus = "Ошибка проверки: $msg"
                }
                return@withContext res
            }
            val manifest = json.decodeFromString<UpdateManifest>(body)
            val validSig = ManifestSecurity.verifySignature(
                version = manifest.version,
                downloadUrl = manifest.downloadUrl,
                coreSha256 = manifest.coreSha256,
                libsSha256 = manifest.libsSha256,
                libsWindowsSha256 = manifest.libsWindowsSha256,
                changelog = manifest.changelog,
                signatureBase64 = manifest.signature
            )
            if (!validSig) {
                val res = UpdateCheckResult(false, AppInfo.VERSION, AppInfo.DEFAULT_JAR_DOWNLOAD_URL, "", "Неверная подпись манифеста")
                withContext(Dispatchers.Main) {
                    if (!silent) lastCheckStatus = "Ошибка проверки подписи обновления"
                }
                return@withContext res
            }
            val newer = isNewerVersion(manifest.version, AppInfo.VERSION)
            val res = UpdateCheckResult(
                hasUpdate = newer,
                latestVersion = manifest.version,
                downloadUrl = manifest.downloadUrl.ifBlank { AppInfo.DEFAULT_JAR_DOWNLOAD_URL },
                changelog = manifest.changelog,
                manifest = manifest
            )
            withContext(Dispatchers.Main) {
                availableUpdate = if (newer) res else null
                lastCheckStatus = if (newer) "Доступна версия ${manifest.version}" else "Установлена последняя версия (${AppInfo.VERSION})"
            }
            res
        } catch (e: Exception) {
            val res = UpdateCheckResult(false, AppInfo.VERSION, AppInfo.DEFAULT_JAR_DOWNLOAD_URL, "", e.message)
            withContext(Dispatchers.Main) {
                if (!silent) lastCheckStatus = "Не удалось проверить: ${e.message ?: "нет сети"}"
            }
            res
        } finally {
            withContext(Dispatchers.Main) { isChecking = false }
        }
    }

    private fun optArg(value: String?): String = value?.takeIf { it.isNotBlank() } ?: "-"

    fun launchSelfUpdate(downloadUrl: String): Boolean {
        if (isLaunchingUpdate) return true
        val currentJar = getCurrentJarFile()
        if (currentJar == null) {
            lastCheckStatus = "Не найден JAR-файл лаунчера для обновления"
            return false
        }
        isLaunchingUpdate = true
        Thread({
            try {
                // Updater runs from a temp copy of the launcher so the real jar (and lib/) can be replaced on Windows.
                val updDir = File(System.getProperty("java.io.tmpdir"), "melauncher_updater")
                updDir.deleteRecursively()
                updDir.mkdirs()
                val updaterJar = File(updDir, "MeLauncher.jar")
                Files.copy(currentJar.toPath(), updaterJar.toPath(), StandardCopyOption.REPLACE_EXISTING)
                if (isThinJar(currentJar)) {
                    val libs = File(currentJar.parentFile, "lib/MeLauncher-libs.jar")
                    if (!libs.exists()) throw IllegalStateException("Не найден lib/MeLauncher-libs.jar")
                    val libDst = File(updDir, "lib").apply { mkdirs() }
                    Files.copy(libs.toPath(), File(libDst, "MeLauncher-libs.jar").toPath(), StandardCopyOption.REPLACE_EXISTING)
                }

                val javaHome = System.getProperty("java.home")
                val javaBin = if (isWindows) {
                    File(javaHome, "bin/javaw.exe").takeIf { it.exists() }
                        ?: File(javaHome, "bin/java.exe").takeIf { it.exists() }
                        ?: File("java.exe")
                } else {
                    File(javaHome, "bin/java").takeIf { it.exists() } ?: File("java")
                }

                val exeSibling = if (isWindows) File(currentJar.parentFile, "MeLauncher.exe").takeIf { it.exists() } else null
                val m = availableUpdate?.manifest
                val libsUrl = if (isWindows && !m?.libsWindowsUrl.isNullOrBlank()) m?.libsWindowsUrl else m?.libsUrl
                val libsSha = if (isWindows && !m?.libsWindowsSha256.isNullOrBlank()) m?.libsWindowsSha256 else m?.libsSha256

                val cmd = mutableListOf(
                    javaBin.absolutePath,
                    "-jar",
                    updaterJar.absolutePath,
                    "--self-update",
                    currentJar.absolutePath,
                    downloadUrl,
                    optArg(exeSibling?.absolutePath),
                    optArg(m?.coreUrl),
                    optArg(m?.coreSha256),
                    optArg(libsUrl),
                    optArg(libsSha)
                )

                val logFile = File(ConfigService.dataDir, "updater.log")
                ProcessBuilder(cmd)
                    .directory(currentJar.parentFile)
                    .redirectErrorStream(true)
                    .redirectOutput(logFile)
                    .start()

                try { DiscordRpcService.stop() } catch (_: Exception) {}
                // Immediate halt so Skiko/AWT shutdown hooks never block exit or lock launcher.lock
                Runtime.getRuntime().halt(0)
            } catch (e: Exception) {
                isLaunchingUpdate = false
                val msg = "Ошибка запуска обновления: ${e.message}"
                lastCheckStatus = msg
                javax.swing.JOptionPane.showMessageDialog(null, msg, "MeLauncher", javax.swing.JOptionPane.ERROR_MESSAGE)
            }
        }, "self-update-launcher").start()
        return true
    }
}
