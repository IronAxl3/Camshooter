package com.camshooter.mvp.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

val GameJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

object HitZone {
    const val NONE = "NONE"
    const val HEAD = "HEAD"
    const val TORSO = "TORSO"
    const val LIMB = "LIMB"
}

@Serializable
data class PlayerState(
    val id: String,
    val name: String,
    val shirtColorId: String = ShirtColor.BLACK.id,
    val hp: Int = 100,
    val alive: Boolean = true,
    val kills: Int = 0,
    val deaths: Int = 0,
    val headshots: Int = 0,
    val shotsFired: Int = 0,
    val shotsHit: Int = 0,
    val weaponId: String = Weapon.PISTOL.id,
    val ammoByWeapon: Map<String, Int> = emptyMap(),
    val reloading: Boolean = false,
    val spawnProtected: Boolean = false,
    val respawnInSec: Int = 0
)

@Serializable
data class RoomSnapshot(
    val matchActive: Boolean = false,
    val matchEnded: Boolean = false,
    val strictAntiCheat: Boolean = true,
    val headshotsOnly: Boolean = false,
    val killLimit: Int = 5,
    val timeLimitSec: Int = 0,
    val matchRemainingSec: Int = 0,
    val endReason: String? = null,
    val players: List<PlayerState> = emptyList(),
    val lastEvent: String = "Sala lista",
    val winnerName: String? = null
)

@Serializable
data class NetMessage(
    val type: String,
    val playerId: String? = null,
    val playerName: String? = null,
    val shirtColorId: String? = null,
    val targetId: String? = null,
    val weaponId: String? = null,
    val hitZone: String? = null,
    val pelletZones: List<String>? = null,
    val pelletsHit: Int? = null,
    val accuracyFactor: Float? = null,
    val bodyScaleNorm: Float? = null,
    val sampleHue: Float? = null,
    val sampleSat: Float? = null,
    val sampleVal: Float? = null,
    val damage: Int? = null,
    val reason: String? = null,
    val strictAntiCheat: Boolean? = null,
    val headshotsOnly: Boolean? = null,
    val killLimit: Int? = null,
    val timeLimitSec: Int? = null,
    val snapshot: RoomSnapshot? = null
)

object MsgType {
    const val JOIN = "JOIN"
    const val WELCOME = "WELCOME"
    const val STATE = "STATE"
    const val START_MATCH = "START_MATCH"
    const val RESET_MATCH = "RESET_MATCH"
    const val SET_ANTICHEAT = "SET_ANTICHEAT"
    const val SET_HEADSHOTS_ONLY = "SET_HEADSHOTS_ONLY"
    const val SET_MATCH_RULES = "SET_MATCH_RULES"
    const val SET_SHIRT_COLOR = "SET_SHIRT_COLOR"
    const val SWITCH_WEAPON = "SWITCH_WEAPON"
    const val RELOAD = "RELOAD"
    const val SHOOT = "SHOOT"
    const val HIT_EVENT = "HIT_EVENT"
    const val CHEAT_PENALTY = "CHEAT_PENALTY"
}
