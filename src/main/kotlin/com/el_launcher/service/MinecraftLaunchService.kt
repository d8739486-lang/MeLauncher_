package com.el_launcher.service

import com.el_launcher.model.Account
import com.el_launcher.model.Instance
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.io.File

object MinecraftLaunchService {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun launch(
        instance: Instance,
        account: Account,
        allocatedMemoryMb: Int = 4096,
        customJavaPath: String? = null
    ): Result<Process> = withContext(Dispatchers.IO) {
        try {
            val activeAccount = ElyByAuthService.ensureValidToken(account).getOrElse {
                return@withContext Result.failure(it)
            }
            @Suppress("NAME_SHADOWING")
            val account = activeAccount
            val effectiveVerId = ModLoaderService.getLoaderVersionId(instance.gameVersion, instance.loader, instance.loaderVersion)
            val baseVerDir = File(MinecraftDownloadService.versionsDir, instance.gameVersion)
            val baseJsonFile = File(baseVerDir, "${instance.gameVersion}.json")
            val clientJar = File(baseVerDir, "${instance.gameVersion}.jar")

            if (!baseJsonFile.exists() || !clientJar.exists()) {
                return@withContext Result.failure(IllegalStateException("Версия ${instance.gameVersion} не скачана!"))
            }

            val basePkg = json.decodeFromString<VersionPackage>(baseJsonFile.readText())

            // If using modloader, read loader package
            val (pkg, effectiveVerDir) = if (effectiveVerId != instance.gameVersion) {
                val loaderDir = File(MinecraftDownloadService.versionsDir, effectiveVerId)
                val loaderJson = File(loaderDir, "$effectiveVerId.json")
                if (loaderJson.exists()) {
                    val lPkg = json.decodeFromString<VersionPackage>(loaderJson.readText())
                    Pair(lPkg, loaderDir)
                } else {
                    Pair(basePkg, baseVerDir)
                }
            } else {
                Pair(basePkg, baseVerDir)
            }

            // 1. Resolve Java executable
            val javaExe = if (!customJavaPath.isNullOrBlank() && File(customJavaPath).exists()) {
                File(customJavaPath)
            } else {
                MinecraftDownloadService.getJavaExecutableForVersion(basePkg)
            }

            if (javaExe == null || !javaExe.exists()) {
                return@withContext Result.failure(IllegalStateException("Не найден подходящий Java Runtime для версии ${instance.gameVersion}!"))
            }
            javaExe.setExecutable(true, false)

            // 2. Paths
            val instanceDir = File(ConfigService.instancesDir, instance.id).apply { mkdirs() }
            val nativesDir = File(baseVerDir, "natives").apply { mkdirs() }
            val assetsDir = MinecraftDownloadService.assetsDir
            val assetIndexId = basePkg.assets ?: basePkg.assetIndex?.id ?: basePkg.id

            // 3. Classpath: loader libraries + base libraries + client.jar
            val cpFiles = mutableListOf<File>()
            if (pkg != basePkg) {
                for (lib in pkg.libraries) {
                    if (!MinecraftDownloadService.isAllowedOnLinux(lib.rules)) continue
                    val libFile = MinecraftDownloadService.getLibraryFile(lib)
                    if (libFile != null && (!libFile.exists() || libFile.length() < 10L)) {
                        val artifactUrl = lib.downloads?.artifact?.url?.ifBlank { null }
                            ?: if (lib.url != null) "${lib.url.trimEnd('/')}/${libFile.relativeTo(MinecraftDownloadService.librariesDir).invariantSeparatorsPath}" else null
                        if (artifactUrl != null) {
                            libFile.parentFile?.mkdirs()
                            try { MinecraftDownloadService.downloadFile(artifactUrl, libFile) } catch (_: Exception) {}
                        }
                    }
                    if (libFile != null && libFile.exists() && !cpFiles.contains(libFile)) {
                        cpFiles.add(libFile)
                    }
                }
            }
            for (lib in basePkg.libraries) {
                if (!MinecraftDownloadService.isAllowedOnLinux(lib.rules)) continue
                val libFile = MinecraftDownloadService.getLibraryFile(lib)
                if (libFile != null && libFile.exists() && !cpFiles.contains(libFile)) {
                    cpFiles.add(libFile)
                }
            }
            // Modern Forge/NeoForge (BootstrapLauncher) loads its own patched client-srg jar via module layer;
            // putting vanilla clientJar on -cp causes ResolutionException: Modules minecraft and _1._21._1 export package...
            val usesBootstrapLauncher = pkg.mainClass.contains("bootstraplauncher", ignoreCase = true)
            if (!usesBootstrapLauncher) {
                cpFiles.add(clientJar)
            }
            val classPathString = cpFiles.joinToString(File.pathSeparator) { it.absolutePath }

            // 4. Command construction
            val cmd = mutableListOf<String>()
            cmd.add(javaExe.absolutePath)
            cmd.add("-Xmx${allocatedMemoryMb}M")
            cmd.add("-Xms512M")
            // Crucial fix: prevents "Comparison method violates its general contract!" crash in old versions
            cmd.add("-Djava.util.Arrays.useLegacyMergeSort=true")

            // Custom JVM arguments from settings
            val customJvmArgs = ConfigService.config.jvmArgs.trim()
            if (customJvmArgs.isNotBlank()) {
                customJvmArgs.split("\\s+".toRegex()).forEach { arg ->
                    if (arg.isNotBlank() && !cmd.contains(arg)) cmd.add(arg)
                }
            }

            // Window and native library configurations
            cmd.add("-Dawt.app.class=minecraft")
            cmd.add("-Dsun.java.command=Minecraft")
            cmd.add("-Dorg.lwjgl.librarypath=${nativesDir.absolutePath}")
            cmd.add("-Djna.boot.library.path=${nativesDir.absolutePath}")
            cmd.add("-Dnet.java.games.input.librarypath=${nativesDir.absolutePath}")

            // For Linux LWJGL 2, avoid controller crash if no /dev/input permissions
            if (!MinecraftDownloadService.isWindows) {
                cmd.add("-Dnet.java.games.input.useDefaultPlugin=false")
            }

            // Copy libjawt.so / jawt.dll into nativesDir if missing (required by LWJGL 2 on older versions)
            if (!MinecraftDownloadService.isWindows) {
                val jawtTarget = File(nativesDir, "libjawt.so")
                if (!jawtTarget.exists()) {
                    val jawtSource = javaExe.parentFile?.parentFile?.walkTopDown()?.firstOrNull { it.name == "libjawt.so" }
                    if (jawtSource != null && jawtSource.exists()) {
                        try {
                            java.nio.file.Files.copy(jawtSource.toPath(), jawtTarget.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                        } catch (_: Exception) {}
                    }
                }
            } else {
                val jawtTarget = File(nativesDir, "jawt.dll")
                if (!jawtTarget.exists()) {
                    val jawtSource = javaExe.parentFile?.parentFile?.walkTopDown()?.firstOrNull { it.name.equals("jawt.dll", ignoreCase = true) }
                    if (jawtSource != null && jawtSource.exists()) {
                        try {
                            java.nio.file.Files.copy(jawtSource.toPath(), jawtTarget.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                        } catch (_: Exception) {}
                    }
                }
            }

            // In-game Ely.by skins via authlib-injector (only for Ely.by accounts!)
            if (account.type == com.el_launcher.model.AccountType.ELY_BY) {
                val injectorJar = MinecraftDownloadService.ensureAuthlibInjector()
                if (injectorJar != null && injectorJar.exists()) {
                    cmd.add("-javaagent:${injectorJar.absolutePath}=https://account.ely.by/api/authlib-injector")
                }
            }

            // Sync shared options (FOV, sensitivity, language, keybindings, graphics)
            SharedOptionsService.syncToInstance(instanceDir, instance.gameVersion)
            LauncherMigrationService.syncToInstance(instanceDir)

            // Setup resources dir and proxy for legacy pre-1.6 versions
            val legacyVirtualDir = File(assetsDir, "virtual/legacy")
            val targetVirtualDir = File(assetsDir, "virtual/$assetIndexId")
            val effectiveAssetsDir = if (targetVirtualDir.exists() && !targetVirtualDir.list().isNullOrEmpty()) {
                targetVirtualDir
            } else if (legacyVirtualDir.exists()) {
                legacyVirtualDir
            } else {
                assetsDir
            }

            val isLegacy = LegacyResourceService.isLegacyVersion(instance.gameVersion, assetIndexId)
            if (isLegacy) {
                LegacyResourceService.ensureIconFiles(assetsDir, effectiveAssetsDir, instanceDir)
                LegacyResourceService.prepareResources(instanceDir, assetsDir, assetIndexId)
                val proxyPort = LegacyResourceService.startProxy(assetsDir, instanceDir, assetIndexId)
                cmd.add("-Dhttp.proxyHost=127.0.0.1")
                cmd.add("-Dhttp.proxyPort=$proxyPort")
                cmd.add("-Dsun.net.client.defaultConnectTimeout=5000")
                cmd.add("-Dsun.net.client.defaultReadTimeout=5000")
            }

            // Log4j config: convert LegacyXMLLayout to clean PatternLayout to avoid raw XML in console
            val logConfigId = pkg.logging?.client?.file?.id
            if (logConfigId != null) {
                val origXml = File(assetsDir, "log_configs/$logConfigId")
                val cleanXml = File(assetsDir, "log_configs/clean_$logConfigId")
                if (origXml.exists()) {
                    try {
                        val content = origXml.readText()
                        val modified = if ("LegacyXMLLayout" in content) {
                            content.replace("<LegacyXMLLayout />", "<PatternLayout pattern=\"[%d{HH:mm:ss}] [%t/%level]: %msg%n\" />")
                                .replace("<LegacyXMLLayout/>", "<PatternLayout pattern=\"[%d{HH:mm:ss}] [%t/%level]: %msg%n\" />")
                        } else content
                        cleanXml.writeText(modified)
                    } catch (_: Exception) {}
                }

                val targetXml = if (cleanXml.exists()) cleanXml else origXml
                if (targetXml.exists()) {
                    val logArg = pkg.logging.client?.argument ?: "-Dlog4j.configurationFile=\${path}"
                    cmd.add(logArg.replace("\${path}", targetXml.absolutePath))
                }
            }

            val jvmTokenMap = mapOf(
                "natives_directory" to nativesDir.absolutePath,
                "launcher_name" to "MeLauncher",
                "launcher_version" to com.el_launcher.util.AppInfo.VERSION,
                "classpath" to classPathString,
                "classpath_separator" to File.pathSeparator,
                "library_directory" to MinecraftDownloadService.librariesDir.absolutePath,
                "version_name" to effectiveVerId
            )

            val modernJvmArgs = pkg.arguments?.jvm
            if (!modernJvmArgs.isNullOrEmpty()) {
                var hasCpArg = false
                var hasLibPathArg = false
                for (elem in modernJvmArgs) {
                    when (elem) {
                        is JsonPrimitive -> {
                            val raw = elem.content
                            val expanded = expandToken(raw, jvmTokenMap)
                            if (expanded.isNotBlank()) {
                                if (expanded == "-cp" || expanded.startsWith("-Djava.class.path")) hasCpArg = true
                                if (expanded.startsWith("-Djava.library.path")) hasLibPathArg = true
                                cmd.add(expanded)
                            }
                        }
                        is JsonObject -> {
                            // Check rules if object has rules + value
                            val rules = try {
                                elem["rules"]?.let { json.decodeFromJsonElement<List<RuleItem>>(it) }
                            } catch (_: Exception) { null }
                            if (MinecraftDownloadService.isAllowedOnLinux(rules)) {
                                val value = elem["value"]
                                when (value) {
                                    is JsonPrimitive -> {
                                        val exp = expandToken(value.content, jvmTokenMap)
                                        if (exp.startsWith("-Djava.library.path")) hasLibPathArg = true
                                        cmd.add(exp)
                                    }
                                    is JsonArray -> {
                                        value.forEach { v ->
                                            v.jsonPrimitiveOrNull()?.content?.let {
                                                val exp = expandToken(it, jvmTokenMap)
                                                if (exp.startsWith("-Djava.library.path")) hasLibPathArg = true
                                                cmd.add(exp)
                                            }
                                        }
                                    }
                                    else -> {}
                                }
                            }
                        }
                        else -> {}
                    }
                }
                if (!hasLibPathArg) {
                    cmd.add("-Djava.library.path=${nativesDir.absolutePath}")
                }
                if (!hasCpArg) {
                    cmd.add("-cp")
                    cmd.add(classPathString)
                }
            } else {
                cmd.add("-Djava.library.path=${nativesDir.absolutePath}")
                cmd.add("-cp")
                cmd.add(classPathString)
            }

            cmd.add(pkg.mainClass)

            // Game arguments
            val playerUuid = if (account.type == com.el_launcher.model.AccountType.OFFLINE) {
                java.util.UUID.nameUUIDFromBytes("OfflinePlayer:${account.username}".toByteArray(Charsets.UTF_8)).toString()
            } else {
                account.uuid
            }

            val tokenMap = mapOf(
                "auth_player_name" to account.username,
                "version_name" to pkg.id,
                "game_directory" to instanceDir.absolutePath,
                "assets_root" to assetsDir.absolutePath,
                "assets_index_name" to assetIndexId,
                "auth_uuid" to playerUuid,
                "auth_access_token" to (account.accessToken ?: "0"),
                "user_type" to "mojang",
                "version_type" to pkg.type,
                "clientid" to "0",
                "auth_xuid" to "0",
                "user_properties" to "{}",
                "auth_session" to (account.accessToken ?: "0"),
                "game_assets" to effectiveAssetsDir.absolutePath
            )

            val modernGameArgs = buildList {
                if (pkg != basePkg) {
                    basePkg.arguments?.game?.let { addAll(it) }
                }
                pkg.arguments?.game?.let { addAll(it) }
            }
            if (modernGameArgs.isNotEmpty()) {
                for (elem in modernGameArgs) {
                    when (elem) {
                        is JsonPrimitive -> {
                            val exp = expandToken(elem.content, tokenMap)
                            if (exp.isNotBlank()) cmd.add(exp)
                        }
                        is JsonObject -> {
                            val rules = try {
                                elem["rules"]?.let { json.decodeFromJsonElement<List<RuleItem>>(it) }
                            } catch (_: Exception) { null }
                            if (MinecraftDownloadService.isAllowedOnLinux(rules)) {
                                val value = elem["value"]
                                when (value) {
                                    is JsonPrimitive -> cmd.add(expandToken(value.content, tokenMap))
                                    is JsonArray -> {
                                        value.forEach { v ->
                                            v.jsonPrimitiveOrNull()?.content?.let { cmd.add(expandToken(it, tokenMap)) }
                                        }
                                    }
                                    else -> {}
                                }
                            }
                        }
                        else -> {}
                    }
                }
            } else if (!pkg.minecraftArguments.isNullOrBlank()) {
                val tokens = pkg.minecraftArguments.split("\\s+".toRegex())
                for (token in tokens) {
                    if (token.isNotBlank()) {
                        cmd.add(expandToken(token, tokenMap))
                    }
                }
            } else {
                // Fallback default args
                cmd.addAll(listOf(
                    "--username", account.username,
                    "--version", pkg.id,
                    "--gameDir", instanceDir.absolutePath,
                    "--assetsDir", assetsDir.absolutePath,
                    "--assetIndex", assetIndexId,
                    "--uuid", account.uuid,
                    "--accessToken", account.accessToken ?: "0",
                    "--userType", "mojang",
                    "--versionType", pkg.type
                ))
            }

            // Resolution settings
            if (ConfigService.config.startFullscreen) {
                if (!cmd.contains("--fullscreen")) cmd.add("--fullscreen")
            } else {
                if (!cmd.contains("--width")) {
                    cmd.add("--width")
                    cmd.add(ConfigService.config.windowWidth.toString())
                }
                if (!cmd.contains("--height")) {
                    cmd.add("--height")
                    cmd.add(ConfigService.config.windowHeight.toString())
                }
            }

            val pb = ProcessBuilder(cmd)
            pb.directory(instanceDir)

            val proc = pb.start()
            GameConsoleService.attachProcess(proc, instance)
            DiscordRpcService.setPlaying(instance.name, instance.gameVersion)
            Result.success(proc)
        } catch (e: Exception) {
            e.printStackTrace()
            Result.failure(e)
        }
    }

    private fun expandToken(template: String, tokens: Map<String, String>): String {
        var res = template
        for ((k, v) in tokens) {
            res = res.replace("\${$k}", v)
        }
        return res
    }

    private fun kotlinx.serialization.json.JsonElement.jsonPrimitiveOrNull() = try {
        this as? kotlinx.serialization.json.JsonPrimitive
    } catch (_: Exception) { null }
}
