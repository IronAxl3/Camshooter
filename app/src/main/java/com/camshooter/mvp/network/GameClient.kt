package com.camshooter.mvp.network

import com.camshooter.mvp.model.GameJson
import com.camshooter.mvp.model.HitZone
import com.camshooter.mvp.model.MsgType
import com.camshooter.mvp.model.NetMessage
import com.camshooter.mvp.model.RoomSnapshot
import com.camshooter.mvp.model.ShirtColor
import com.camshooter.mvp.model.Weapon
import com.camshooter.mvp.vision.ShotEvaluation
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

data class HitFeedbackEvent(
    val shooterId: String,
    val targetId: String,
    val hitZone: String,
    val damage: Int,
    val pelletsHit: Int = 1,
    val weaponId: String = Weapon.PISTOL.id
)

class GameClient {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val httpClient = HttpClient(CIO) {
        install(WebSockets)
    }

    private var socketJob: Job? = null
    private var activeSession: DefaultClientWebSocketSession? = null

    private val _connected = MutableStateFlow(false)
    val connected = _connected.asStateFlow()

    private val _myPlayerId = MutableStateFlow<String?>(null)
    val myPlayerId = _myPlayerId.asStateFlow()

    private val _snapshot = MutableStateFlow(RoomSnapshot())
    val snapshot = _snapshot.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    private val _hitEvents = MutableSharedFlow<HitFeedbackEvent>(
        extraBufferCapacity = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val hitEvents = _hitEvents.asSharedFlow()

    fun connect(wsUrl: String, playerName: String, shirtColor: ShirtColor) {
        disconnect()
        _error.value = null
        socketJob = scope.launch {
            try {
                httpClient.webSocket(urlString = wsUrl) {
                    activeSession = this
                    _connected.value = true
                    sendMessage(
                        NetMessage(
                            type = MsgType.JOIN,
                            playerName = playerName,
                            shirtColorId = shirtColor.id
                        )
                    )

                    for (frame in incoming) {
                        if (frame is Frame.Text) {
                            val msg = runCatching {
                                GameJson.decodeFromString<NetMessage>(frame.readText())
                            }.getOrNull() ?: continue

                            when (msg.type) {
                                MsgType.WELCOME -> {
                                    _myPlayerId.value = msg.playerId
                                    msg.snapshot?.let { _snapshot.value = it }
                                }
                                MsgType.STATE -> {
                                    msg.snapshot?.let { _snapshot.value = it }
                                }
                                MsgType.HIT_EVENT -> {
                                    val s = msg.playerId
                                    val t = msg.targetId
                                    val d = msg.damage ?: 0
                                    val z = msg.hitZone ?: HitZone.TORSO
                                    val pellets = msg.pelletsHit ?: 1
                                    val wId = msg.weaponId ?: Weapon.PISTOL.id
                                    if (s != null && t != null) {
                                        _hitEvents.tryEmit(
                                            HitFeedbackEvent(
                                                shooterId = s,
                                                targetId = t,
                                                hitZone = z,
                                                damage = d,
                                                pelletsHit = pellets,
                                                weaponId = wId
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                _error.value = "Error de conexión: ${e.message ?: "No se pudo conectar"}"
            } finally {
                activeSession = null
                _connected.value = false
            }
        }
    }

    fun disconnect() {
        socketJob?.cancel()
        socketJob = null
        activeSession = null
        _connected.value = false
        _myPlayerId.value = null
    }

    fun startMatch() = sendAsync(NetMessage(type = MsgType.START_MATCH))
    fun resetMatch() = sendAsync(NetMessage(type = MsgType.RESET_MATCH))
    fun setStrictAntiCheat(enabled: Boolean) = sendAsync(
        NetMessage(type = MsgType.SET_ANTICHEAT, strictAntiCheat = enabled)
    )

    fun setHeadshotsOnly(enabled: Boolean) = sendAsync(
        NetMessage(type = MsgType.SET_HEADSHOTS_ONLY, headshotsOnly = enabled)
    )

    fun setMatchRules(killLimit: Int, timeLimitSec: Int) = sendAsync(
        NetMessage(
            type = MsgType.SET_MATCH_RULES,
            killLimit = killLimit,
            timeLimitSec = timeLimitSec
        )
    )

    fun setShirtColor(color: ShirtColor) = sendAsync(
        NetMessage(type = MsgType.SET_SHIRT_COLOR, shirtColorId = color.id)
    )

    fun switchWeapon(weapon: Weapon) = sendAsync(
        NetMessage(type = MsgType.SWITCH_WEAPON, weaponId = weapon.id)
    )

    fun reload() = sendAsync(NetMessage(type = MsgType.RELOAD))

    fun sendShot(
        weapon: Weapon,
        shot: ShotEvaluation,
        bodyScaleNorm: Float,
        sampleHue: Float?,
        sampleSat: Float?,
        sampleVal: Float?
    ) = sendAsync(
        NetMessage(
            type = MsgType.SHOOT,
            weaponId = weapon.id,
            hitZone = shot.primaryZone,
            pelletZones = shot.pelletZones,
            accuracyFactor = shot.accuracy,
            bodyScaleNorm = bodyScaleNorm,
            sampleHue = sampleHue,
            sampleSat = sampleSat,
            sampleVal = sampleVal
        )
    )

    fun sendCheatPenalty(reason: String) = sendAsync(
        NetMessage(type = MsgType.CHEAT_PENALTY, reason = reason)
    )

    private fun sendAsync(msg: NetMessage) {
        scope.launch {
            sendMessage(msg)
        }
    }

    private suspend fun sendMessage(msg: NetMessage) {
        val session = activeSession ?: return
        runCatching {
            session.send(Frame.Text(GameJson.encodeToString(msg)))
        }
    }

    fun close() {
        disconnect()
        httpClient.close()
        scope.cancel()
    }
}
