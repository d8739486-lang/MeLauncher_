package com.el_launcher.service

import com.el_launcher.model.Account
import com.el_launcher.model.AccountType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

data class ExternalLauncherSource(
    val id: String,
    val name: String,
    val gameDir: File,
    val accountFiles: List<File>,
    val worldCount: Int,
    val hasServersDat: Boolean,
    val hasResourcePacks: Boolean,
    val hasShaderPacks: Boolean
)

data class ImportedAccountCandidate(
    val username: String,
    val uuid: String,
    val type: AccountType,
    val accessToken: String?,
    val sourceName: String
)

data class MigrationResult(
    val copiedWorlds: Int,
    val skippedWorlds: Int,
    val copiedServersDat: Boolean,
    val copiedResourcePacks: Int,
    val copiedShaderPacks: Int
)

object LauncherMigrationService {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val validNickRegex = Regex("^[a-zA-Z0-9_.-]{2,20}$")

    val sharedDataDir: File
        get() = File(ConfigService.dataDir, "shared").apply { mkdirs() }

    val sharedSavesDir: File
        get() = File(sharedDataDir, "saves").apply { mkdirs() }

    val sharedServersDat: File
        get() = File(sharedDataDir, "servers.dat")

    private fun isWindows(): Boolean = System.getProperty("os.name").lowercase().contains("win")

    fun detectExternalLaunchers(): List<ExternalLauncherSource> {
        val home = System.getProperty("user.home")
        val appData = System.getenv("APPDATA") ?: home
        val isWin = isWindows()

        val candidates = mutableListOf<Triple<String, String, File>>()
        if (isWin) {
            candidates.add(Triple("legacy", "Legacy Launcher", File(appData, ".tlauncher/legacy/Minecraft/game")))
            candidates.add(Triple("legacy_base", "Legacy Launcher", File(appData, ".tlauncher/legacy/Minecraft")))
            candidates.add(Triple("tlauncher", "TLauncher", File(appData, ".minecraft")))
            candidates.add(Triple("tlauncher_dir", "TLauncher", File(appData, ".tlauncher")))
            candidates.add(Triple("prism", "Prism Launcher", File(appData, "PrismLauncher")))
            candidates.add(Triple("multimc", "MultiMC", File(appData, "MultiMC")))
            candidates.add(Triple("sklauncher", "SKlauncher", File(appData, ".sklauncher")))
            candidates.add(Triple("modrinth", "Modrinth App", File(appData, "ModrinthApp")))
        } else {
            candidates.add(Triple("legacy", "Legacy Launcher", File(home, ".tlauncher/legacy/Minecraft/game")))
            candidates.add(Triple("legacy_base", "Legacy Launcher", File(home, ".tlauncher/legacy/Minecraft")))
            candidates.add(Triple("tlauncher", "TLauncher", File(home, ".tlauncher/minecraft")))
            candidates.add(Triple("tlauncher_dir", "TLauncher", File(home, ".tlauncher")))
            candidates.add(Triple("minecraft", "Minecraft (.minecraft)", File(home, ".minecraft")))
            candidates.add(Triple("prism", "Prism Launcher", File(home, ".local/share/PrismLauncher")))
            candidates.add(Triple("prism_flatpak", "Prism Launcher", File(home, ".var/app/org.prismlauncher.PrismLauncher/data/PrismLauncher")))
            candidates.add(Triple("multimc", "MultiMC", File(home, ".local/share/multimc")))
            candidates.add(Triple("sklauncher", "SKlauncher", File(home, ".sklauncher")))
            candidates.add(Triple("modrinth", "Modrinth App", File(home, ".config/ModrinthApp")))
        }

        val seenPaths = HashSet<String>()
        val result = mutableListOf<ExternalLauncherSource>()

        for ((id, name, dir) in candidates) {
            if (!dir.exists() || !dir.isDirectory) continue
            val canonical = try { dir.canonicalPath } catch (_: Exception) { dir.absolutePath }
            if (!seenPaths.add(canonical)) continue

            val accountFiles = findAccountFiles(dir, id)
            val savesDir = File(dir, "saves")
            val worldCount = savesDir.listFiles()?.count { it.isDirectory && File(it, "level.dat").exists() } ?: 0
            val hasServers = File(dir, "servers.dat").exists()
            val hasRes = File(dir, "resourcepacks").listFiles()?.isNotEmpty() == true
            val hasShaders = File(dir, "shaderpacks").listFiles()?.isNotEmpty() == true

            val resolvedName = if (name == "TLauncher" && (File(dir, "launcher_accounts.json").exists() || File(dir, "tlauncher_profiles.json").exists())) {
                val parts = mutableListOf<String>()
                if (File(dir, "TlauncherProfiles.json").exists()) parts.add("TLauncher")
                if (File(dir, "tlauncher_profiles.json").exists()) parts.add("Legacy")
                if (File(dir, "launcher_accounts.json").exists()) parts.add("Official")
                if (parts.isNotEmpty()) parts.joinToString(" / ") else name
            } else {
                name
            }

            if (accountFiles.isNotEmpty() || worldCount > 0 || hasServers || hasRes || hasShaders) {
                result.add(
                    ExternalLauncherSource(
                        id = id,
                        name = resolvedName,
                        gameDir = dir,
                        accountFiles = accountFiles,
                        worldCount = worldCount,
                        hasServersDat = hasServers,
                        hasResourcePacks = hasRes,
                        hasShaderPacks = hasShaders
                    )
                )
            }
        }
        return result
    }

    private fun findAccountFiles(dir: File, launcherId: String): List<File> {
        val home = System.getProperty("user.home")
        val appData = System.getenv("APPDATA") ?: home
        val isWin = isWindows()

        val possible = mutableListOf(
            File(dir, "TlauncherProfiles.json"),
            File(dir, "tlauncher_profiles.json"),
            File(dir, "launcher_accounts.json"),
            File(dir, "launcher_profiles.json"),
            File(dir, "accounts.json"),
            File(dir, "sklauncher_profiles.json")
        )
        if (launcherId.startsWith("legacy")) {
            val base = if (isWin) File(appData, ".tlauncher/legacy/Minecraft") else File(home, ".tlauncher/legacy/Minecraft")
            possible.add(File(base, "TlauncherProfiles.json"))
            possible.add(File(base, "tlauncher_profiles.json"))
            possible.add(File(base, "accounts.json"))
        }
        return possible.filter { it.exists() && it.isFile }.distinctBy {
            try { it.canonicalPath } catch (_: Exception) { it.absolutePath }
        }
    }

    private fun collectAllAccountFiles(): List<Pair<File, String>> {
        val home = System.getProperty("user.home")
        val appData = System.getenv("APPDATA") ?: home
        val isWin = isWindows()

        val checks = mutableListOf<Pair<File, String>>()
        val dirs = if (isWin) {
            listOf(
                File(appData, ".tlauncher/legacy/Minecraft") to "Legacy Launcher",
                File(appData, ".tlauncher/legacy/Minecraft/game") to "Legacy Launcher",
                File(appData, ".tlauncher") to "TLauncher",
                File(appData, ".minecraft") to ".minecraft",
                File(appData, "PrismLauncher") to "Prism Launcher",
                File(appData, "MultiMC") to "MultiMC",
                File(appData, ".sklauncher") to "SKlauncher"
            )
        } else {
            listOf(
                File(home, ".tlauncher/legacy/Minecraft") to "Legacy Launcher",
                File(home, ".tlauncher/legacy/Minecraft/game") to "Legacy Launcher",
                File(home, ".tlauncher") to "TLauncher",
                File(home, ".tlauncher/minecraft") to "TLauncher",
                File(home, ".minecraft") to ".minecraft",
                File(home, ".local/share/PrismLauncher") to "Prism Launcher",
                File(home, ".var/app/org.prismlauncher.PrismLauncher/data/PrismLauncher") to "Prism Launcher",
                File(home, ".local/share/multimc") to "MultiMC",
                File(home, ".sklauncher") to "SKlauncher"
            )
        }

        val fileMap = listOf(
            "tlauncher_profiles.json" to "Legacy Launcher",
            "TlauncherProfiles.json" to "TLauncher",
            "launcher_accounts.json" to "Official Launcher",
            "accounts.json" to null,
            "sklauncher_profiles.json" to "SKlauncher"
        )

        val seen = HashSet<String>()
        for ((dir, dirLabel) in dirs) {
            if (!dir.exists() || !dir.isDirectory) continue
            for ((fileName, overrideLabel) in fileMap) {
                val f = File(dir, fileName)
                if (f.exists() && f.isFile) {
                    val canon = try { f.canonicalPath } catch (_: Exception) { f.absolutePath }
                    if (seen.add(canon)) {
                        val label = overrideLabel ?: dirLabel
                        checks.add(f to label)
                    }
                }
            }
        }
        return checks
    }

    fun scanAccounts(sources: List<ExternalLauncherSource> = detectExternalLaunchers()): List<ImportedAccountCandidate> {
        val found = mutableListOf<ImportedAccountCandidate>()
        val seenKeys = HashSet<String>()

        val filesToScan = mutableListOf<Pair<File, String>>()
        filesToScan.addAll(collectAllAccountFiles())
        for (source in sources) {
            for (file in source.accountFiles) {
                filesToScan.add(file to source.name)
            }
        }

        val scannedPaths = HashSet<String>()
        for ((file, sourceLabel) in filesToScan) {
            val canon = try { file.canonicalPath } catch (_: Exception) { file.absolutePath }
            if (!scannedPaths.add(canon)) continue

            val parsed = parseAccountFile(file, sourceLabel)
            for (acc in parsed) {
                val key = "${acc.username.lowercase()}:${acc.type.name}"
                if (seenKeys.add(key)) {
                    found.add(acc)
                }
            }
        }
        return found
    }

    private fun isValidNick(nick: String?): Boolean {
        if (nick.isNullOrBlank()) return false
        val trimmed = nick.trim()
        if (trimmed.length < 2 || trimmed.length > 24) return false
        if (trimmed.contains("@") || trimmed.contains(" ") || trimmed.contains("=") || trimmed.contains(";")) return false
        if (trimmed.any { it.isISOControl() }) return false
        return validNickRegex.matches(trimmed) || trimmed.all { it.isLetterOrDigit() || it == '_' || it == '-' || it == '.' }
    }

    private fun extractNick(obj: JsonObject): String? {
        val mcProfile = obj["minecraftProfile"] as? JsonObject
        val prismProfile = obj["profile"] as? JsonObject

        val directCandidates = mutableListOf<String?>(
            mcProfile?.get("name")?.jsonPrimitive?.contentOrNull,
            prismProfile?.get("name")?.jsonPrimitive?.contentOrNull,
            obj["displayName"]?.jsonPrimitive?.contentOrNull,
            obj["nick"]?.jsonPrimitive?.contentOrNull,
            obj["name"]?.jsonPrimitive?.contentOrNull
        )

        // TLauncher / Legacy Profiles sub-map: profiles -> { uuid: { displayName: "..." } }
        val profilesObj = obj["profiles"] as? JsonObject
        if (profilesObj != null) {
            for ((_, pVal) in profilesObj) {
                val pObj = pVal as? JsonObject ?: continue
                directCandidates.add(pObj["displayName"]?.jsonPrimitive?.contentOrNull)
                directCandidates.add(pObj["name"]?.jsonPrimitive?.contentOrNull)
            }
        }

        // Fallback to username ONLY if it's a valid nick (not an email or encrypted token)
        directCandidates.add(obj["username"]?.jsonPrimitive?.contentOrNull)

        return directCandidates.firstOrNull { isValidNick(it) }?.trim()
    }

    private fun detectIsElyBy(obj: JsonObject, keyHint: String = ""): Boolean {
        val typeFields = listOf(
            obj["type"]?.jsonPrimitive?.contentOrNull,
            obj["provider"]?.jsonPrimitive?.contentOrNull,
            obj["authProvider"]?.jsonPrimitive?.contentOrNull,
            obj["authType"]?.jsonPrimitive?.contentOrNull,
            obj["accountType"]?.jsonPrimitive?.contentOrNull,
            obj["authServer"]?.jsonPrimitive?.contentOrNull,
            keyHint
        ).filterNotNull().joinToString(" ").lowercase()

        if (typeFields.contains("ely")) return true
        if (obj.containsKey("ely") || obj.containsKey("elyToken")) return true

        val ygg = obj["ygg"] as? JsonObject
        if (ygg != null) {
            val extra = (ygg["extra"] as? JsonObject)?.toString()?.lowercase() ?: ""
            if (extra.contains("ely")) return true
        }

        val rawStr = obj.toString().lowercase()
        if (rawStr.contains("ely.by")) return true

        return false
    }

    private fun parseAccountFile(file: File, sourceName: String): List<ImportedAccountCandidate> {
        val result = mutableListOf<ImportedAccountCandidate>()
        val text = try { file.readText() } catch (_: Exception) { return result }
        val root = try { json.parseToJsonElement(text).jsonObject } catch (_: Exception) { return result }

        // 1. TlauncherProfiles.json / tlauncher_profiles.json / launcher_profiles.json -> authenticationDatabase
        val authDb = root["authenticationDatabase"] as? JsonObject
        if (authDb != null) {
            for ((key, value) in authDb) {
                val obj = value as? JsonObject ?: continue
                val username = extractNick(obj) ?: continue
                val uuid = obj["uuid"]?.jsonPrimitive?.contentOrNull
                    ?: obj["userid"]?.jsonPrimitive?.contentOrNull
                    ?: key
                val token = obj["accessToken"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                val isEly = detectIsElyBy(obj, key)
                result.add(
                    ImportedAccountCandidate(
                        username = username,
                        uuid = normalizeUuid(uuid, username),
                        type = if (isEly) AccountType.ELY_BY else AccountType.OFFLINE,
                        accessToken = token,
                        sourceName = sourceName
                    )
                )
            }
        }

        // 2. launcher_accounts.json -> accounts (Map)
        val accountsObj = root["accounts"] as? JsonObject
        if (accountsObj != null) {
            for ((key, value) in accountsObj) {
                val obj = value as? JsonObject ?: continue
                val username = extractNick(obj) ?: continue
                val mcProfile = obj["minecraftProfile"] as? JsonObject
                val uuid = mcProfile?.get("id")?.jsonPrimitive?.contentOrNull
                    ?: obj["localId"]?.jsonPrimitive?.contentOrNull
                    ?: obj["uuid"]?.jsonPrimitive?.contentOrNull
                    ?: key
                val token = obj["accessToken"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                val isEly = detectIsElyBy(obj, key)
                result.add(
                    ImportedAccountCandidate(
                        username = username,
                        uuid = normalizeUuid(uuid, username),
                        type = if (isEly) AccountType.ELY_BY else AccountType.OFFLINE,
                        accessToken = token,
                        sourceName = sourceName
                    )
                )
            }
        }

        // 3. Prism Launcher / MultiMC / Legacy Array -> accounts (Array)
        val accountsArr = root["accounts"] as? JsonArray
        if (accountsArr != null) {
            for (elem in accountsArr) {
                val obj = elem as? JsonObject ?: continue
                val username = extractNick(obj) ?: continue
                val prismProfile = obj["profile"] as? JsonObject
                val ygg = obj["ygg"] as? JsonObject
                val uuid = prismProfile?.get("id")?.jsonPrimitive?.contentOrNull
                    ?: obj["uuid"]?.jsonPrimitive?.contentOrNull
                    ?: ""
                val token = (obj["accessToken"]?.jsonPrimitive?.contentOrNull
                    ?: ygg?.get("token")?.jsonPrimitive?.contentOrNull)?.takeIf { it.isNotBlank() }
                val isEly = detectIsElyBy(obj)
                result.add(
                    ImportedAccountCandidate(
                        username = username,
                        uuid = normalizeUuid(uuid, username),
                        type = if (isEly) AccountType.ELY_BY else AccountType.OFFLINE,
                        accessToken = token,
                        sourceName = sourceName
                    )
                )
            }
        }

        return result
    }

    private fun normalizeUuid(raw: String, username: String): String {
        val clean = raw.trim().replace("-", "")
        if (clean.length == 32 && clean.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
            return "${clean.substring(0, 8)}-${clean.substring(8, 12)}-${clean.substring(12, 16)}-${clean.substring(16, 20)}-${clean.substring(20)}"
        }
        return UUID.nameUUIDFromBytes("OfflinePlayer:$username".toByteArray()).toString()
    }

    fun importAccount(candidate: ImportedAccountCandidate): Account {
        val acc = Account(
            id = UUID.randomUUID().toString(),
            username = candidate.username,
            type = candidate.type,
            uuid = candidate.uuid,
            accessToken = candidate.accessToken
        )
        ConfigService.addAccount(acc)
        return acc
    }

    fun migrateData(
        sourceDir: File,
        targetDir: File,
        copyWorlds: Boolean = true,
        copyServers: Boolean = true,
        copyResourcePacks: Boolean = false,
        copyShaderPacks: Boolean = false,
        overwriteExisting: Boolean = false
    ): MigrationResult {
        var copiedWorlds = 0
        var skippedWorlds = 0
        var copiedServersDat = false
        var copiedRes = 0
        var copiedShaders = 0

        if (copyWorlds) {
            val srcSaves = File(sourceDir, "saves")
            val dstSaves = File(targetDir, "saves").apply { mkdirs() }
            if (srcSaves.exists() && srcSaves.isDirectory) {
                srcSaves.listFiles()?.filter { it.isDirectory }?.forEach { world ->
                    val dstWorld = File(dstSaves, world.name)
                    if (dstWorld.exists() && !overwriteExisting) {
                        skippedWorlds++
                    } else {
                        copyDirectory(world, dstWorld, overwriteExisting)
                        copiedWorlds++
                    }
                }
            }
        }

        if (copyServers) {
            val srcServers = File(sourceDir, "servers.dat")
            val dstServers = File(targetDir, "servers.dat")
            if (srcServers.exists() && (!dstServers.exists() || overwriteExisting)) {
                dstServers.parentFile?.mkdirs()
                Files.copy(srcServers.toPath(), dstServers.toPath(), StandardCopyOption.REPLACE_EXISTING)
                copiedServersDat = true
            }
        }

        if (copyResourcePacks) {
            copiedRes = copyFolderContents(File(sourceDir, "resourcepacks"), File(targetDir, "resourcepacks"), overwriteExisting)
        }

        if (copyShaderPacks) {
            copiedShaders = copyFolderContents(File(sourceDir, "shaderpacks"), File(targetDir, "shaderpacks"), overwriteExisting)
        }

        return MigrationResult(copiedWorlds, skippedWorlds, copiedServersDat, copiedRes, copiedShaders)
    }

    fun syncToInstance(instanceDir: File) {
        val cfg = ConfigService.config
        if (!cfg.syncSharedWorlds && !cfg.syncSharedServers) return

        val extDir = cfg.externalSyncSourceDir?.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.exists() && it.isDirectory }

        if (cfg.syncSharedWorlds) {
            if (extDir != null) {
                syncSavesByNewest(File(extDir, "saves"), sharedSavesDir)
            }
            syncSavesByNewest(sharedSavesDir, File(instanceDir, "saves"))
        }

        if (cfg.syncSharedServers) {
            val extServers = extDir?.let { File(it, "servers.dat") }?.takeIf { it.exists() }
            if (extServers != null && (!sharedServersDat.exists() || extServers.lastModified() > sharedServersDat.lastModified())) {
                Files.copy(extServers.toPath(), sharedServersDat.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            val instServers = File(instanceDir, "servers.dat")
            if (sharedServersDat.exists() && (!instServers.exists() || sharedServersDat.lastModified() > instServers.lastModified())) {
                Files.copy(sharedServersDat.toPath(), instServers.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        }
    }

    fun syncFromInstance(instanceDir: File) {
        val cfg = ConfigService.config
        if (!cfg.syncSharedWorlds && !cfg.syncSharedServers) return

        val extDir = cfg.externalSyncSourceDir?.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.exists() && it.isDirectory }

        if (cfg.syncSharedWorlds) {
            syncSavesByNewest(File(instanceDir, "saves"), sharedSavesDir)
            if (extDir != null) {
                syncSavesByNewest(sharedSavesDir, File(extDir, "saves"))
            }
        }

        if (cfg.syncSharedServers) {
            val instServers = File(instanceDir, "servers.dat")
            if (instServers.exists() && (!sharedServersDat.exists() || instServers.lastModified() > sharedServersDat.lastModified())) {
                Files.copy(instServers.toPath(), sharedServersDat.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            val extServers = extDir?.let { File(it, "servers.dat") }
            if (extDir != null && extServers != null && sharedServersDat.exists() && (!extServers.exists() || sharedServersDat.lastModified() > extServers.lastModified())) {
                Files.copy(sharedServersDat.toPath(), extServers.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        }
    }

    private fun syncSavesByNewest(srcSaves: File, dstSaves: File) {
        if (!srcSaves.exists() || !srcSaves.isDirectory) return
        dstSaves.mkdirs()
        srcSaves.listFiles()?.filter { it.isDirectory }?.forEach { srcWorld ->
            val dstWorld = File(dstSaves, srcWorld.name)
            val srcLevel = File(srcWorld, "level.dat")
            val dstLevel = File(dstWorld, "level.dat")
            val shouldCopy = !dstWorld.exists() ||
                (srcLevel.exists() && (!dstLevel.exists() || srcLevel.lastModified() > dstLevel.lastModified() + 1000L))
            if (shouldCopy) {
                copyDirectory(srcWorld, dstWorld, overwrite = true)
            }
        }
    }

    private fun copyFolderContents(src: File, dst: File, overwrite: Boolean): Int {
        if (!src.exists() || !src.isDirectory) return 0
        dst.mkdirs()
        var count = 0
        src.listFiles()?.forEach { item ->
            val target = File(dst, item.name)
            if (item.isDirectory) {
                if (!target.exists() || overwrite) {
                    copyDirectory(item, target, overwrite)
                    count++
                }
            } else if (!target.exists() || overwrite) {
                Files.copy(item.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                count++
            }
        }
        return count
    }

    private fun copyDirectory(src: File, dst: File, overwrite: Boolean) {
        if (!src.exists()) return
        dst.mkdirs()
        src.listFiles()?.forEach { file ->
            val target = File(dst, file.name)
            if (file.isDirectory) {
                copyDirectory(file, target, overwrite)
            } else if (!target.exists() || overwrite) {
                Files.copy(file.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        }
    }
}
