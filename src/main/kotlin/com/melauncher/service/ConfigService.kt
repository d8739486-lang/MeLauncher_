package com.melauncher.service

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.melauncher.model.Account
import com.melauncher.model.AccountType
import com.melauncher.model.Instance
import com.melauncher.model.ModLoader
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
data class LauncherConfig(
    val selectedInstanceId: String? = null,
    val selectedAccountId: String? = null,
    val instances: List<Instance> = emptyList(),
    val accounts: List<Account> = emptyList(),
    val allocatedMemoryMb: Int = 4096,
    val javaPath: String? = null,
    val autoJava: Boolean = true,
    val closeOnLaunch: Boolean = false,
    val jvmArgs: String = "-XX:+UseG1GC",
    val windowWidth: Int = 925,
    val windowHeight: Int = 530,
    val startFullscreen: Boolean = false,
    val autoOpenConsole: Boolean = true,
    val customInstancesDir: String? = null,
    val enableDiscordRpc: Boolean = true,
    val syncSharedWorlds: Boolean = false,
    val syncSharedServers: Boolean = false,
    val externalSyncSourceDir: String? = null,
    val autoCheckUpdates: Boolean = true,
    val advancedSettings: Boolean = false,
    val selectedFrameId: String = "wood",
    val questPlayMinutes: Long = 0,
    val questLaunchCount: Int = 0,
    val questCatalogInstalls: Int = 0,
    val questModpackInstalls: Int = 0,
    val claimedQuestIds: Set<String> = emptySet(),
    val uiScale: Float = 1.0f
)

object ConfigService {
    val dataDir: File = resolveDataDir()

    private fun resolveDataDir(): File {
        val home = System.getProperty("user.home")
        val target = File(home, ".melauncher")
        val legacy = File(home, ".el_launcher")
        if (!File(target, "config.json").exists() && legacy.exists() && legacy.isDirectory) {
            try {
                target.mkdirs()
                legacy.copyRecursively(target, overwrite = false)
            } catch (_: Exception) {}
        }
        return target.apply { mkdirs() }
    }
    val instancesDir: File
        get() = if (!config.customInstancesDir.isNullOrBlank()) {
            File(config.customInstancesDir).apply { mkdirs() }
        } else {
            File(dataDir, "instances").apply { mkdirs() }
        }
    val skinsDir: File = File(dataDir, "skins").apply { mkdirs() }
    private val configFile: File = File(dataDir, "config.json")
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    var config: LauncherConfig = loadConfig()
        private set

    var isSettingsOpen: Boolean by mutableStateOf(false)
    var uiScaleState: Float by mutableStateOf(config.uiScale.coerceIn(0.75f, 2.0f))

    fun updateUiScale(scale: Float) {
        val clamped = scale.coerceIn(0.75f, 2.0f)
        uiScaleState = clamped
        save(config.copy(uiScale = clamped))
    }

    private fun loadConfig(): LauncherConfig {
        if (!configFile.exists()) {
            val defaultAccount = Account(
                id = "default",
                username = "Player",
                type = AccountType.OFFLINE,
                uuid = UUID.randomUUID().toString()
            )
            val initial = LauncherConfig(
                selectedInstanceId = null,
                selectedAccountId = defaultAccount.id,
                instances = emptyList(),
                accounts = listOf(defaultAccount)
            )
            save(initial)
            return initial
        }

        return try {
            json.decodeFromString<LauncherConfig>(configFile.readText())
        } catch (e: Exception) {
            val fallback = LauncherConfig()
            save(fallback)
            fallback
        }
    }

    fun save(newConfig: LauncherConfig = config) {
        if (javax.swing.SwingUtilities.isEventDispatchThread()) {
            config = newConfig
        } else {
            javax.swing.SwingUtilities.invokeLater { config = newConfig }
        }
        configFile.writeText(json.encodeToString(newConfig))
    }

    fun updateSettings(
        allocatedMemoryMb: Int = config.allocatedMemoryMb,
        javaPath: String? = config.javaPath,
        autoJava: Boolean = config.autoJava,
        closeOnLaunch: Boolean = config.closeOnLaunch,
        jvmArgs: String = config.jvmArgs,
        windowWidth: Int = config.windowWidth,
        windowHeight: Int = config.windowHeight,
        startFullscreen: Boolean = config.startFullscreen,
        autoOpenConsole: Boolean = config.autoOpenConsole,
        customInstancesDir: String? = config.customInstancesDir,
        enableDiscordRpc: Boolean = config.enableDiscordRpc
    ) {
        save(config.copy(
            allocatedMemoryMb = allocatedMemoryMb,
            javaPath = javaPath,
            autoJava = autoJava,
            closeOnLaunch = closeOnLaunch,
            jvmArgs = jvmArgs,
            windowWidth = windowWidth,
            windowHeight = windowHeight,
            startFullscreen = startFullscreen,
            autoOpenConsole = autoOpenConsole,
            customInstancesDir = customInstancesDir,
            enableDiscordRpc = enableDiscordRpc
        ))
    }

    fun selectInstance(id: String) {
        save(config.copy(selectedInstanceId = id))
    }

    fun selectAccount(id: String) {
        save(config.copy(selectedAccountId = id))
    }

    fun addAccount(account: Account) {
        val updated = config.accounts.filter { it.id != account.id } + account
        save(config.copy(accounts = updated, selectedAccountId = account.id))
    }

    fun deleteAccount(id: String) {
        val updated = config.accounts.filter { it.id != id }
        val newSelected = if (config.selectedAccountId == id) {
            updated.firstOrNull()?.id
        } else {
            config.selectedAccountId
        }
        save(config.copy(accounts = updated, selectedAccountId = newSelected))
    }

    fun addInstance(instance: Instance) {
        val updated = config.instances.filter { it.id != instance.id } + instance
        save(config.copy(instances = updated, selectedInstanceId = instance.id))
        File(instancesDir, instance.id).mkdirs()
    }

    fun updateInstance(instance: Instance) {
        val updated = config.instances.map { if (it.id == instance.id) instance else it }
        save(config.copy(instances = updated))
    }

    fun deleteInstance(id: String) {
        val updated = config.instances.filter { it.id != id }
        val newSelected = if (config.selectedInstanceId == id) {
            updated.firstOrNull()?.id
        } else {
            config.selectedInstanceId
        }
        save(config.copy(instances = updated, selectedInstanceId = newSelected))
        try {
            File(instancesDir, id).deleteRecursively()
        } catch (_: Exception) {}
    }
}

