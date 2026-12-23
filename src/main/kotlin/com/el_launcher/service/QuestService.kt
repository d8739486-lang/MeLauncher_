package com.el_launcher.service

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

data class CoverFrameInfo(
    val id: String,
    val title: String
)

data class QuestDefinition(
    val id: String,
    val title: String,
    val description: String,
    val rewardFrame: CoverFrameInfo,
    val target: Long,
    val currentProvider: (LauncherConfig) -> Long
)

object QuestService {
    var selectedFrameId by mutableStateOf(ConfigService.config.selectedFrameId)
    var frameUpdateTick by mutableStateOf(0)

    val baseFrames = listOf(
        CoverFrameInfo("none", "Без рамки"),
        CoverFrameInfo("wood", "Деревянная")
    )

    val allFrames = baseFrames + listOf(
        CoverFrameInfo("dark", "Тёмная"),
        CoverFrameInfo("white", "Белая"),
        CoverFrameInfo("stone", "Каменная"),
        CoverFrameInfo("gold", "Золотая"),
        CoverFrameInfo("ruby", "Рубиновая"),
        CoverFrameInfo("diamond", "Алмазная"),
        CoverFrameInfo("netherite", "Незеритовая")
    )

    fun visibleFrames(cfg: LauncherConfig = ConfigService.config): List<CoverFrameInfo> {
        @Suppress("UNUSED_VARIABLE")
        val tick = frameUpdateTick
        return allFrames
    }

    val quests = listOf(
        QuestDefinition(
            id = "first_launch",
            title = "Первый запуск",
            description = "Запустить игру 1 раз",
            rewardFrame = CoverFrameInfo("dark", "Тёмная"),
            target = 1,
            currentProvider = { it.questLaunchCount.toLong() }
        ),
        QuestDefinition(
            id = "play_10m",
            title = "Разминка",
            description = "Наиграть 10 минут",
            rewardFrame = CoverFrameInfo("white", "Белая"),
            target = 10,
            currentProvider = { it.questPlayMinutes }
        ),
        QuestDefinition(
            id = "launch_3",
            title = "Возвращение",
            description = "Запустить игру 3 раза",
            rewardFrame = CoverFrameInfo("stone", "Каменная"),
            target = 3,
            currentProvider = { it.questLaunchCount.toLong() }
        ),
        QuestDefinition(
            id = "play_30m",
            title = "Игрок",
            description = "Наиграть 30 минут",
            rewardFrame = CoverFrameInfo("gold", "Золотая"),
            target = 30,
            currentProvider = { it.questPlayMinutes }
        ),
        QuestDefinition(
            id = "launch_5",
            title = "Частый гость",
            description = "Запустить игру 5 раз",
            rewardFrame = CoverFrameInfo("ruby", "Рубиновая"),
            target = 5,
            currentProvider = { it.questLaunchCount.toLong() }
        ),
        QuestDefinition(
            id = "play_120m",
            title = "Ветеран",
            description = "Наиграть 120 минут",
            rewardFrame = CoverFrameInfo("diamond", "Алмазная"),
            target = 120,
            currentProvider = { it.questPlayMinutes }
        ),
        QuestDefinition(
            id = "launch_10",
            title = "Мастер лаунчера",
            description = "Запустить игру 10 раз",
            rewardFrame = CoverFrameInfo("netherite", "Незеритовая"),
            target = 10,
            currentProvider = { it.questLaunchCount.toLong() }
        )
    )

    fun isQuestClaimed(questId: String, cfg: LauncherConfig = ConfigService.config): Boolean {
        @Suppress("UNUSED_VARIABLE")
        val tick = frameUpdateTick
        return questId in cfg.claimedQuestIds
    }

    fun isQuestAvailable(index: Int, cfg: LauncherConfig = ConfigService.config): Boolean {
        @Suppress("UNUSED_VARIABLE")
        val tick = frameUpdateTick
        for (i in 0 until index) {
            val prev = quests[i]
            if (prev.id !in cfg.claimedQuestIds) return false
        }
        return true
    }

    fun isQuestCompleted(index: Int, cfg: LauncherConfig = ConfigService.config): Boolean {
        if (index !in quests.indices) return false
        if (!isQuestAvailable(index, cfg)) return false
        val q = quests[index]
        return q.currentProvider(cfg) >= q.target
    }

    fun claimQuest(index: Int) {
        val cfg = ConfigService.config
        if (index !in quests.indices) return
        val q = quests[index]
        if (q.id in cfg.claimedQuestIds) return
        if (!isQuestCompleted(index, cfg)) return
        ConfigService.save(cfg.copy(claimedQuestIds = cfg.claimedQuestIds + q.id))
        frameUpdateTick++
    }

    fun isFrameUnlocked(frameId: String, cfg: LauncherConfig = ConfigService.config): Boolean {
        @Suppress("UNUSED_VARIABLE")
        val tick = frameUpdateTick
        if (baseFrames.any { it.id == frameId }) return true
        val q = quests.find { it.rewardFrame.id == frameId } ?: return false
        return q.id in cfg.claimedQuestIds
    }

    fun getFrameForInstance(instance: com.el_launcher.model.Instance?): String {
        @Suppress("UNUSED_VARIABLE")
        val tick = frameUpdateTick
        if (instance == null) return "wood"
        val latest = ConfigService.config.instances.find { it.id == instance.id } ?: instance
        return latest.coverFrameId ?: "wood"
    }

    fun selectFrame(frameId: String) {
        if (!isFrameUnlocked(frameId)) return
        selectedFrameId = frameId
        frameUpdateTick++
        ConfigService.save(ConfigService.config.copy(selectedFrameId = frameId))
    }

    fun selectFrameForInstance(instanceId: String?, frameId: String) {
        if (!isFrameUnlocked(frameId)) return
        if (instanceId == null) {
            selectFrame(frameId)
            return
        }
        val cfg = ConfigService.config
        val updated = cfg.instances.map { inst ->
            if (inst.id == instanceId) inst.copy(coverFrameId = frameId) else inst
        }
        ConfigService.save(cfg.copy(instances = updated))
        frameUpdateTick++
    }

    fun recordLaunch() {
        val cfg = ConfigService.config
        ConfigService.save(cfg.copy(questLaunchCount = cfg.questLaunchCount + 1))
    }

    fun recordPlayMinutes(minutes: Long, instanceId: String) {
        if (minutes <= 0) return
        val cfg = ConfigService.config
        val updatedInstances = cfg.instances.map { inst ->
            if (inst.id == instanceId) inst.copy(totalPlayTimeMinutes = inst.totalPlayTimeMinutes + minutes) else inst
        }
        ConfigService.save(
            cfg.copy(
                questPlayMinutes = cfg.questPlayMinutes + minutes,
                instances = updatedInstances
            )
        )
    }

    fun recordCatalogInstall() {
        val cfg = ConfigService.config
        ConfigService.save(cfg.copy(questCatalogInstalls = cfg.questCatalogInstalls + 1))
    }

    fun recordModpackInstall() {
        val cfg = ConfigService.config
        ConfigService.save(cfg.copy(questModpackInstalls = cfg.questModpackInstalls + 1))
    }
}
