package com.el_launcher.service

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.el_launcher.model.Instance
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.InputStreamReader
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.swing.SwingUtilities

enum class ConsoleLogLevel {
    INFO,
    WARN,
    ERROR
}

data class ConsoleLogLine(
    val id: Long,
    val text: String,
    val level: ConsoleLogLevel,
    val timestamp: String
)

object GameConsoleService {
    var activeProcess: Process? = null
        private set

    var activeInstance: Instance? by mutableStateOf(null)
        private set

    var isGameRunning: Boolean by mutableStateOf(false)
        private set

    var isStopping: Boolean by mutableStateOf(false)
        private set

    var isConsoleOpen: Boolean by mutableStateOf(false)

    var exitCode: Int? by mutableStateOf(null)
        private set

    var hasCrashError: Boolean by mutableStateOf(false)

    var lastErrorMessage: String? by mutableStateOf(null)

    val logLines = mutableStateListOf<ConsoleLogLine>()

    @Volatile
    private var userRequestedStop: Boolean = false
    private val lineCounter = AtomicLong(0L)
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")
    private val pendingLogs = ConcurrentLinkedQueue<ConsoleLogLine>()
    private val flushScheduled = AtomicBoolean(false)

    private inline fun runOnMain(crossinline block: () -> Unit) {
        if (SwingUtilities.isEventDispatchThread()) {
            block()
        } else {
            SwingUtilities.invokeLater { block() }
        }
    }

    fun startLaunch(instance: Instance) {
        userRequestedStop = false
        pendingLogs.clear()
        runOnMain {
            activeInstance = instance
            isGameRunning = false
            isStopping = false
            isConsoleOpen = true
            exitCode = null
            hasCrashError = false
            lastErrorMessage = null
            logLines.clear()
        }
        appendLog("=== Подготовка к запуску Minecraft ${instance.gameVersion} (${instance.name}) ===", ConsoleLogLevel.INFO)
    }

    fun failLaunch(message: String) {
        runOnMain {
            isGameRunning = false
            isStopping = false
            exitCode = null
            hasCrashError = true
            lastErrorMessage = message
            isConsoleOpen = true
        }
        appendLog("=== Ошибка запуска: $message ===", ConsoleLogLevel.ERROR)
    }

    fun attachProcess(process: Process, instance: Instance) {
        activeProcess = process
        userRequestedStop = false
        runOnMain {
            activeInstance = instance
            isGameRunning = true
            isStopping = false
            isConsoleOpen = true
            exitCode = null
            hasCrashError = false
            lastErrorMessage = null
        }
        lastErrorMessage = null

        appendLog("=== Процесс Minecraft запущен ===", ConsoleLogLevel.INFO)
        val sessionStartMs = System.currentTimeMillis()
        runOnMain {
            try { QuestService.recordLaunch() } catch (_: Exception) {}
        }

        val scope = CoroutineScope(Dispatchers.IO)

        // Read stdout
        scope.launch {
            try {
                BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        val text = line ?: break
                        val cleaned = cleanLogLine(text) ?: continue
                        appendLog(cleaned, classifyLogLevel(cleaned, false))
                    }
                }
            } catch (_: Exception) {}
        }

        // Read stderr
        scope.launch {
            try {
                BufferedReader(InputStreamReader(process.errorStream)).use { reader ->
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        val text = line ?: break
                        val cleaned = cleanLogLine(text) ?: continue
                        appendLog(cleaned, classifyLogLevel(cleaned, true))
                    }
                }
            } catch (_: Exception) {}
        }

        // Wait for exit
        scope.launch {
            val code = try {
                process.waitFor()
            } catch (e: Exception) {
                -1
            }

            val wasUserStop = userRequestedStop || code == 143 || code == 130
            val crashReason = findCrashReportReason(instance)
            val isCrash = (code != 0 && !wasUserStop) || (crashReason != null && code != 0)

            val elapsedMs = (System.currentTimeMillis() - sessionStartMs).coerceAtLeast(0L)
            val playedMinutes = when {
                elapsedMs >= 60_000L -> elapsedMs / 60_000L
                elapsedMs >= 30_000L -> 1L
                else -> 0L
            }
            if (playedMinutes > 0L) {
                runOnMain {
                    try { QuestService.recordPlayMinutes(playedMinutes, instance.id) } catch (_: Exception) {}
                }
            }

            userRequestedStop = false
            activeProcess = null
            runOnMain {
                isGameRunning = false
                isStopping = false
                exitCode = code
            }

            // Stop legacy resource proxy if running
            try {
                LegacyResourceService.stopProxy()
            } catch (_: Exception) {}

            if (isCrash) {
                appendLog("=== Процесс игры завершился с кодом $code ===", ConsoleLogLevel.ERROR)
            } else {
                appendLog("=== Процесс игры завершился с кодом $code ===", ConsoleLogLevel.INFO)
            }

            // Save settings changed in-game back to shared_options.txt
            try {
                val instDir = java.io.File(ConfigService.instancesDir, instance.id)
                SharedOptionsService.syncFromInstance(instDir, instance.gameVersion)
                LauncherMigrationService.syncFromInstance(instDir)
            } catch (_: Exception) {}
            DiscordRpcService.setInMenu()

            if (!isCrash) {
                if (wasUserStop) {
                    appendLog("=== Игра остановлена ===", ConsoleLogLevel.INFO)
                }
                runOnMain {
                    hasCrashError = false
                    lastErrorMessage = null
                    isConsoleOpen = false
                }
            } else {
                // Crashed or non-zero exit: keep console open, notify HomeScreen
                val errMsg = if (crashReason != null) {
                    "$crashReason (код $code)"
                } else {
                    "Игра завершилась с ошибкой (код $code)"
                }
                runOnMain {
                    hasCrashError = true
                    lastErrorMessage = errMsg
                    isConsoleOpen = true
                }
                appendLog("=== Причина сбоя: $errMsg ===", ConsoleLogLevel.ERROR)
            }
        }
    }

    fun stopGame() {
        val proc = activeProcess ?: return
        userRequestedStop = true
        isStopping = true
        appendLog("=== Остановка игры... ===", ConsoleLogLevel.INFO)
        CoroutineScope(Dispatchers.IO).launch {
            try {
                proc.destroy()
            } catch (_: Exception) {}
        }
    }

    fun killGame() {
        val proc = activeProcess ?: return
        userRequestedStop = true
        isStopping = true
        appendLog("=== Принудительное завершение игры... ===", ConsoleLogLevel.WARN)
        CoroutineScope(Dispatchers.IO).launch {
            try {
                proc.destroyForcibly()
            } catch (_: Exception) {}
        }
    }

    private val ansiRegex = Regex("\u001B\\[[;?0-9]*[a-zA-Z]")

    private fun cleanLogLine(raw: String): String? {
        val noAnsi = raw.replace(ansiRegex, "").replace("\u001B", "").replace("\r", "").replace("❄", "*")
        val trimmed = noAnsi.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.contains("Failed to open device (/dev/input/event") ||
            trimmed.contains("Linux plugin claims to have found 0 controllers")
        ) {
            return null
        }
        if (trimmed.startsWith("<log4j:Event") ||
            trimmed == "</log4j:Event>" ||
            trimmed == "<log4j:Throwable>" ||
            trimmed == "</log4j:Throwable>" ||
            trimmed == "</log4j:Message>"
        ) {
            return null
        }
        if ("<![CDATA[" in trimmed) {
            val after = trimmed.substringAfter("<![CDATA[")
            return after.substringBefore("]]>")
        }
        return noAnsi
    }

    private fun classifyLogLevel(text: String, isStderr: Boolean): ConsoleLogLevel {
        val lower = text.lowercase()
        val isHarmless = lower.contains("flite") ||
                lower.contains("narrator") ||
                lower.contains("realms") ||
                lower.contains("client-rt.conf") ||
                lower.contains("background blur")

        if (isHarmless) {
            return if (lower.contains("warn") || lower.contains("error")) ConsoleLogLevel.WARN else ConsoleLogLevel.INFO
        }

        return when {
            text.contains("/ERROR") || text.contains("FATAL") || text.contains("CrashReport") -> ConsoleLogLevel.ERROR
            text.contains("/WARN") || text.contains("[WARN]") -> ConsoleLogLevel.WARN
            isStderr && (text.contains("Exception") || text.contains("Error")) -> ConsoleLogLevel.ERROR
            else -> ConsoleLogLevel.INFO
        }
    }

    fun closeConsole() {
        isConsoleOpen = false
    }

    fun openConsole() {
        isConsoleOpen = true
    }

    fun clearError() {
        hasCrashError = false
        lastErrorMessage = null
    }

    private fun findCrashReportReason(instance: Instance): String? {
        return try {
            val instDir = java.io.File(ConfigService.instancesDir, instance.id)
            val crashDir = java.io.File(instDir, "crash-reports")
            if (!crashDir.exists()) return null
            val latest = crashDir.listFiles { _, name -> name.startsWith("crash-") && name.endsWith(".txt") }
                ?.maxByOrNull { it.lastModified() } ?: return null

            if (System.currentTimeMillis() - latest.lastModified() > 40_000L) return null

            var reason: String? = null
            latest.forEachLine { line ->
                val tr = line.trim()
                if (tr.startsWith("Description:")) {
                    reason = tr.removePrefix("Description:").trim()
                } else if (tr.startsWith("Caused by:") && (reason == null || reason == "Unexpected error")) {
                    val cause = tr.removePrefix("Caused by:").trim()
                    if ("NoSuchFileException" in cause) {
                        val file = cause.substringAfterLast("/").substringAfterLast("\\")
                        reason = "Отсутствует необходимый файл ресурсов ($file)"
                    } else {
                        reason = cause
                    }
                }
            }
            reason
        } catch (_: Exception) {
            null
        }
    }

    private fun appendLog(text: String, level: ConsoleLogLevel) {
        val line = ConsoleLogLine(
            id = lineCounter.getAndIncrement(),
            text = text,
            level = level,
            timestamp = LocalTime.now().format(timeFormatter)
        )
        pendingLogs.add(line)
        if (flushScheduled.compareAndSet(false, true)) {
            SwingUtilities.invokeLater { flushPendingLogs() }
        }
    }

    private fun flushPendingLogs() {
        flushScheduled.set(false)
        val batch = ArrayList<ConsoleLogLine>()
        while (true) {
            val next = pendingLogs.poll() ?: break
            batch.add(next)
        }
        if (batch.isNotEmpty()) {
            logLines.addAll(batch)
            if (logLines.size > 2500) {
                logLines.removeRange(0, logLines.size - 2200)
            }
        }
        if (pendingLogs.isNotEmpty() && flushScheduled.compareAndSet(false, true)) {
            SwingUtilities.invokeLater { flushPendingLogs() }
        }
    }
}

