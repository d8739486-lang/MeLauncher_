package com.el_launcher.service

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.File
import java.io.RandomAccessFile
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.SocketChannel
import java.util.UUID

object DiscordRpcService {
    private const val DEFAULT_CLIENT_ID = "1571817113130107020"
    private val clientId: String
        get() = DEFAULT_CLIENT_ID
    private const val WEBSITE_URL = "https://melauncher.vercel.app"
    private val largeImageKey: String
        get() = "melauncher_icon"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val isWindows = System.getProperty("os.name").lowercase().contains("windows")

    private var pipe: RandomAccessFile? = null
    private var unixChannel: SocketChannel? = null
    private var connected = false
    private var startTimestamp = System.currentTimeMillis() / 1000L

    private var currentDetails = "В главном меню"
    private var currentState: String? = "Выбирает сборку"

    fun start() {
        if (!ConfigService.config.enableDiscordRpc) return
        scope.launch {
            if (!connected) {
                connect()
            }
            if (connected) {
                sendActivity(currentDetails, currentState)
            }
        }
    }

    fun setInMenu() {
        currentDetails = "В главном меню"
        currentState = "Выбирает сборку"
        startTimestamp = System.currentTimeMillis() / 1000L
        update()
    }

    fun setPlaying(instanceName: String, gameVersion: String) {
        currentDetails = "Играет: $instanceName"
        currentState = if (gameVersion.isNotBlank()) "Minecraft $gameVersion" else "Minecraft"
        startTimestamp = System.currentTimeMillis() / 1000L
        update()
    }

    fun setEnabled(enabled: Boolean) {
        if (enabled) {
            start()
        } else {
            stop()
        }
    }

    fun stop() {
        scope.launch {
            if (connected) {
                try {
                    sendClearActivity()
                } catch (_: Exception) {}
            }
            closeConnection()
        }
    }

    private fun update() {
        if (!ConfigService.config.enableDiscordRpc) return
        scope.launch {
            if (!connected) {
                connect()
            }
            if (connected) {
                sendActivity(currentDetails, currentState)
            }
        }
    }

    private fun connect() {
        closeConnection()
        try {
            if (isWindows) {
                for (i in 0..9) {
                    try {
                        val raf = RandomAccessFile("\\\\.\\pipe\\discord-ipc-$i", "rw")
                        pipe = raf
                        sendHandshake()
                        connected = true
                        return
                    } catch (_: Exception) {}
                }
            } else {
                val dirs = listOfNotNull(
                    System.getenv("XDG_RUNTIME_DIR"),
                    System.getenv("TMPDIR"),
                    System.getenv("TMP"),
                    "/tmp"
                ).distinct()

                for (dir in dirs) {
                    for (i in 0..9) {
                        val socketFile = File(dir, "discord-ipc-$i")
                        if (!socketFile.exists()) continue
                        try {
                            val addr = UnixDomainSocketAddress.of(socketFile.toPath())
                            val ch = SocketChannel.open(StandardProtocolFamily.UNIX)
                            ch.connect(addr)
                            unixChannel = ch
                            sendHandshake()
                            connected = true
                            return
                        } catch (_: Exception) {
                            closeConnection()
                        }
                    }
                }
            }
        } catch (_: Exception) {
            closeConnection()
        }
    }

    private fun sendHandshake() {
        val json = buildJsonObject {
            put("v", 1)
            put("client_id", clientId)
        }
        sendFrame(0, json.toString())
        readFrame()
    }

    private fun sendActivity(details: String, state: String?) {
        try {
            val payload = buildJsonObject {
                put("cmd", "SET_ACTIVITY")
                putJsonObject("args") {
                    put("pid", ProcessHandle.current().pid())
                    putJsonObject("activity") {
                        put("details", details)
                        if (!state.isNullOrBlank()) put("state", state)
                        putJsonObject("timestamps") {
                            put("start", startTimestamp)
                        }
                        putJsonObject("assets") {
                            put("large_image", largeImageKey)
                            put("large_text", "MeLauncher")
                        }
                        putJsonArray("buttons") {
                            addJsonObject {
                                put("label", "Официальный сайт")
                                put("url", WEBSITE_URL)
                            }
                        }
                    }
                }
                put("nonce", UUID.randomUUID().toString())
            }

            sendFrame(1, payload.toString())
            readFrame()
        } catch (_: Exception) {
            closeConnection()
        }
    }

    private fun sendClearActivity() {
        val payload = buildJsonObject {
            put("cmd", "SET_ACTIVITY")
            putJsonObject("args") {
                put("pid", ProcessHandle.current().pid())
                put("activity", JsonNull)
            }
            put("nonce", UUID.randomUUID().toString())
        }
        sendFrame(1, payload.toString())
        readFrame()
    }

    private fun sendFrame(opcode: Int, json: String) {
        val data = json.toByteArray(Charsets.UTF_8)
        val buffer = ByteBuffer.allocate(8 + data.size).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(opcode)
        buffer.putInt(data.size)
        buffer.put(data)
        val bytes = buffer.array()

        if (isWindows) {
            pipe?.write(bytes)
        } else {
            val ch = unixChannel ?: return
            val buf = ByteBuffer.wrap(bytes)
            while (buf.hasRemaining()) {
                ch.write(buf)
            }
        }
    }

    private fun readFrame() {
        val header = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        if (isWindows) {
            val raf = pipe ?: return
            val hdrBytes = ByteArray(8)
            raf.readFully(hdrBytes)
            header.put(hdrBytes)
            header.flip()
            header.int // opcode
            val len = header.int
            if (len in 1..65536) {
                val body = ByteArray(len)
                raf.readFully(body)
            }
        } else {
            val ch = unixChannel ?: return
            while (header.hasRemaining()) {
                if (ch.read(header) < 0) break
            }
            header.flip()
            if (header.remaining() < 8) return
            header.int // opcode
            val len = header.int
            if (len in 1..65536) {
                val body = ByteBuffer.allocate(len)
                while (body.hasRemaining()) {
                    if (ch.read(body) < 0) break
                }
            }
        }
    }

    private fun closeConnection() {
        connected = false
        try {
            pipe?.close()
        } catch (_: Exception) {}
        pipe = null
        try {
            unixChannel?.close()
        } catch (_: Exception) {}
        unixChannel = null
    }
}
