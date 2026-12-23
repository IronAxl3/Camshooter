package com.camshooter.mvp.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

val GameJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

@Serializable
data class PlayerState(
    val id: String,
    val name: String,
    val hp: Int = 100,
    val alive: Boolean = true,
    val kills: Int = 0,
    val deaths: Int = 0,
    val weaponId: String = Weapon.PISTOL.id,
    val respawnInSec: Int = 0
)

@Serializable
data class RoomSnapshot(
    val matchActive: Boolean = false,
    val strictAntiCheat: Boolean = true,
    val players: List<PlayerState> = emptyList(),
    val lastEvent: String = "Sala lista",
    val winnerName: String? = null
)

@Serializable
data class NetMessage(
    val type: String,
    val playerId: String? = null,
    val playerName: String? = null,
    val targetId: String? = null,
    val weaponId: String? = null,
    val accuracyFactor: Float? = null,
    val targetSizeNorm: Float? = null,
    val damage: Int? = null,
    val reason: String? = null,
    val strictAntiCheat: Boolean? = null,
    val snapshot: RoomSnapshot? = null
)

object MsgType {
    const val JOIN = "JOIN"
    const val WELCOME = "WELCOME"
    const val STATE = "STATE"
    const val START_MATCH = "START_MATCH"
    const val RESET_MATCH = "RESET_MATCH"
    const val SET_ANTICHEAT = "SET_ANTICHEAT"
    const val SWITCH_WEAPON = "SWITCH_WEAPON"
    const val SHOOT = "SHOOT"
    const val HIT_EVENT = "HIT_EVENT"
    const val CHEAT_PENALTY = "CHEAT_PENALTY"
}
