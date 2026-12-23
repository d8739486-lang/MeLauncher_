package com.el_launcher.model

import kotlinx.serialization.Serializable

@Serializable
enum class ModLoader(val displayName: String) {
    VANILLA("Vanilla"),
    FABRIC("Fabric"),
    NEOFORGE("NeoForge"),
    FORGE("Forge")
}

@Serializable
data class Instance(
    val id: String,
    val name: String,
    val gameVersion: String,
    val loader: ModLoader,
    val loaderVersion: String? = null,
    val iconPath: String? = null,
    val coverFrameId: String? = null,
    val isModpack: Boolean = false,
    val totalPlayTimeMinutes: Long = 0,
    val lastPlayed: Long = System.currentTimeMillis()
)

@Serializable
enum class AccountType(val displayName: String) {
    OFFLINE("Офлайн"),
    ELY_BY("Ely.by")
}

@Serializable
data class Account(
    val id: String,
    val username: String,
    val type: AccountType,
    val uuid: String,
    val accessToken: String? = null,
    val clientToken: String? = null
)

