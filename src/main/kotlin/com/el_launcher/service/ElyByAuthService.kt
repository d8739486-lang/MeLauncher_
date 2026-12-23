package com.el_launcher.service

import com.el_launcher.model.Account
import com.el_launcher.model.AccountType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.time.Instant
import java.util.Base64
import java.util.UUID

@Serializable
private data class AuthAgent(
    val name: String = "Minecraft",
    val version: Int = 1
)

@Serializable
private data class AuthRequest(
    val agent: AuthAgent = AuthAgent(),
    val username: String,
    val password: String,
    val clientToken: String = UUID.randomUUID().toString(),
    val requestUser: Boolean = true
)

@Serializable
private data class RefreshRequest(
    val accessToken: String,
    val clientToken: String,
    val requestUser: Boolean = true
)

@Serializable
private data class ProfileResponse(
    val id: String,
    val name: String
)

@Serializable
private data class AuthSuccessResponse(
    val accessToken: String,
    val clientToken: String? = null,
    val selectedProfile: ProfileResponse? = null
)

@Serializable
private data class AuthErrorResponse(
    val error: String? = null,
    val errorMessage: String? = null,
    val cause: String? = null
)

@Serializable
private data class TextureItem(
    val url: String? = null
)

@Serializable
private data class TexturesResponse(
    val SKIN: TextureItem? = null
)

sealed class ElyAuthResult {
    data class Success(
        val account: Account,
        val skinFile: File?
    ) : ElyAuthResult()

    data class Error(val message: String) : ElyAuthResult()
}

object ElyByAuthService {
    private val httpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun authenticate(loginOrEmail: String, password: String): ElyAuthResult = withContext(Dispatchers.IO) {
        val trimmedLogin = loginOrEmail.trim()
        val trimmedPass = password.trim()

        if (trimmedLogin.isEmpty() || trimmedPass.isEmpty()) {
            return@withContext ElyAuthResult.Error("Введите логин и пароль")
        }

        try {
            val generatedClientToken = UUID.randomUUID().toString()
            val reqPayload = json.encodeToString(
                AuthRequest.serializer(),
                AuthRequest(username = trimmedLogin, password = trimmedPass, clientToken = generatedClientToken)
            )

            val httpRequest = HttpRequest.newBuilder()
                .uri(URI.create("https://authserver.ely.by/auth/authenticate"))
                .header("Content-Type", "application/json; charset=UTF-8")
                .header("User-Agent", "MeLauncher/1.0.0")
                .timeout(Duration.ofSeconds(15))
                .POST(HttpRequest.BodyPublishers.ofString(reqPayload))
                .build()

            val response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString())

            if (response.statusCode() == 200) {
                val successData = json.decodeFromString(AuthSuccessResponse.serializer(), response.body())
                val profileName = successData.selectedProfile?.name ?: trimmedLogin
                val profileUuid = successData.selectedProfile?.id ?: UUID.randomUUID().toString()

                val account = Account(
                    id = UUID.randomUUID().toString(),
                    username = profileName,
                    type = AccountType.ELY_BY,
                    uuid = profileUuid,
                    accessToken = successData.accessToken,
                    clientToken = successData.clientToken ?: generatedClientToken
                )

                // Download skin
                val skinFile = downloadSkinForAccount(account)

                ElyAuthResult.Success(account = account, skinFile = skinFile)
            } else {
                val errorMsg = try {
                    val err = json.decodeFromString(AuthErrorResponse.serializer(), response.body())
                    when {
                        err.errorMessage != null && err.errorMessage.contains("Invalid credentials", ignoreCase = true) ->
                            "Неверный логин или пароль Ely.by"
                        err.errorMessage != null && err.errorMessage.contains("Two factor", ignoreCase = true) ->
                            "Требуется двухфакторная аутентификация (2FA)"
                        err.errorMessage != null -> err.errorMessage
                        else -> "Ошибка авторизации (${response.statusCode()})"
                    }
                } catch (_: Exception) {
                    "Ошибка сервера Ely.by (${response.statusCode()})"
                }
                ElyAuthResult.Error(errorMsg)
            }
        } catch (e: Exception) {
            ElyAuthResult.Error("Не удалось подключиться к Ely.by: ${e.localizedMessage ?: "ошибка сети"}")
        }
    }

    private fun isJwtExpired(token: String, leewaySeconds: Long = 300): Boolean {
        return try {
            val parts = token.split('.')
            if (parts.size < 2) return false
            val payloadBytes = Base64.getUrlDecoder().decode(parts[1])
            val payloadObj = json.parseToJsonElement(String(payloadBytes, Charsets.UTF_8)).jsonObject
            val exp = payloadObj["exp"]?.jsonPrimitive?.longOrNull ?: return false
            Instant.now().epochSecond >= (exp - leewaySeconds)
        } catch (_: Exception) {
            false
        }
    }

    suspend fun ensureValidToken(account: Account): Result<Account> = withContext(Dispatchers.IO) {
        if (account.type != AccountType.ELY_BY) {
            return@withContext Result.success(account)
        }

        val currentAccess = account.accessToken
        if (!currentAccess.isNullOrBlank() && !isJwtExpired(currentAccess)) {
            return@withContext Result.success(account)
        }

        val currentClient = account.clientToken
        if (currentAccess.isNullOrBlank() || currentClient.isNullOrBlank()) {
            return@withContext Result.failure(
                IllegalStateException("Сессия Ely.by для ${account.username} устарела. Удалите и заново добавьте аккаунт Ely.by в лаунчере.")
            )
        }

        try {
            val reqPayload = json.encodeToString(
                RefreshRequest.serializer(),
                RefreshRequest(accessToken = currentAccess, clientToken = currentClient)
            )
            val httpRequest = HttpRequest.newBuilder()
                .uri(URI.create("https://authserver.ely.by/auth/refresh"))
                .header("Content-Type", "application/json; charset=UTF-8")
                .header("User-Agent", "MeLauncher/1.0.0")
                .timeout(Duration.ofSeconds(15))
                .POST(HttpRequest.BodyPublishers.ofString(reqPayload))
                .build()

            val response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString())
            if (response.statusCode() == 200) {
                val successData = json.decodeFromString(AuthSuccessResponse.serializer(), response.body())
                val updated = account.copy(
                    username = successData.selectedProfile?.name ?: account.username,
                    uuid = successData.selectedProfile?.id ?: account.uuid,
                    accessToken = successData.accessToken,
                    clientToken = successData.clientToken ?: currentClient
                )
                ConfigService.addAccount(updated)
                Result.success(updated)
            } else {
                Result.failure(
                    IllegalStateException("Сессия Ely.by для ${account.username} истекла (${response.statusCode()}). Перезайдите в аккаунт Ely.by в лаунчере.")
                )
            }
        } catch (_: Exception) {
            // Network unavailable: keep existing account so offline play still works
            Result.success(account)
        }
    }

    suspend fun downloadSkinForAccount(account: Account): File? = withContext(Dispatchers.IO) {
        val targetFile = File(ConfigService.skinsDir, "${account.id}.png")
        val targetByName = File(ConfigService.skinsDir, "${account.username}.png")

        fun saveBoth(bytes: ByteArray): File {
            targetFile.parentFile?.mkdirs()
            targetFile.writeBytes(bytes)
            targetByName.writeBytes(bytes)
            return targetFile
        }

        val ts = System.currentTimeMillis()

        // 1. Try direct HTTPS URL from Ely.by (cache-busted so skin changes apply immediately)
        val directUrl = "https://skinsystem.ely.by/skins/${account.username}.png?t=$ts"
        val directBytes = fetchPngBytes(directUrl)
        if (directBytes != null) return@withContext saveBoth(directBytes)

        // 2. Try metadata endpoint https://skinsystem.ely.by/textures/{username}
        try {
            val req = HttpRequest.newBuilder()
                .uri(URI.create("https://skinsystem.ely.by/textures/${account.username}?t=$ts"))
                .header("User-Agent", "MeLauncher/1.0.0")
                .header("Cache-Control", "no-cache")
                .timeout(Duration.ofSeconds(10))
                .GET()
                .build()

            val resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString())
            if (resp.statusCode() == 200 && resp.body().isNotBlank()) {
                val textures = json.decodeFromString(TexturesResponse.serializer(), resp.body())
                val skinUrl = textures.SKIN?.url
                if (!skinUrl.isNullOrBlank()) {
                    val skinBytes = fetchPngBytes(skinUrl)
                    if (skinBytes != null) return@withContext saveBoth(skinBytes)
                }
            }
        } catch (_: Exception) {}

        // 3. Fallback to Minotar (Mojang/Universal skin repository for nickname)
        val minotarUrl = "https://minotar.net/skin/${account.username}"
        val minotarBytes = fetchPngBytes(minotarUrl)
        if (minotarBytes != null) return@withContext saveBoth(minotarBytes)

        if (targetFile.exists() && targetFile.length() > 0) targetFile
        else if (targetByName.exists() && targetByName.length() > 0) targetByName
        else null
    }

    private fun fetchPngBytes(url: String): ByteArray? {
        return try {
            val req = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("User-Agent", "MeLauncher/1.0.0")
                .header("Cache-Control", "no-cache")
                .timeout(Duration.ofSeconds(10))
                .GET()
                .build()

            val resp = httpClient.send(req, HttpResponse.BodyHandlers.ofByteArray())
            val bytes = resp.body()

            if (resp.statusCode() in 200..299 && bytes.size > 100 &&
                bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
                bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()
            ) {
                bytes
            } else null
        } catch (_: Exception) {
            null
        }
    }

    private fun tryDownloadTo(url: String, target: File): Boolean {
        val bytes = fetchPngBytes(url) ?: return false
        return try {
            target.parentFile?.mkdirs()
            target.writeBytes(bytes)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun getSkinFileForAccount(account: Account?): File {
        if (account != null) {
            val byId = File(ConfigService.skinsDir, "${account.id}.png")
            if (byId.exists() && byId.length() > 0) return byId

            val byName = File(ConfigService.skinsDir, "${account.username}.png")
            if (byName.exists() && byName.length() > 0) return byName
        }

        val defaultSkin = ResourceService.getFile("icons/steve_skin_64.png")
        return if (defaultSkin.exists() && defaultSkin.length() > 0L) defaultSkin else ResourceService.getFile("icons/steve.png")
    }
}

