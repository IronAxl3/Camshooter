package com.camshooter.mvp.network

import com.camshooter.mvp.model.GameJson
import com.camshooter.mvp.model.HitZone
import com.camshooter.mvp.model.MsgType
import com.camshooter.mvp.model.NetMessage
import com.camshooter.mvp.model.PlayerState
import com.camshooter.mvp.model.RoomSnapshot
import com.camshooter.mvp.model.ShirtColor
import com.camshooter.mvp.model.Weapon
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.ApplicationEngine
import io.ktor.server.engine.embeddedServer
import io.ktor.server.routing.routing
import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.timeout
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import java.time.Duration
import kotlin.math.roundToInt

class LocalGameServer(private val port: Int = 8080) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private var engine: ApplicationEngine? = null

    private data class ConnectedClient(
        val id: String,
        var state: PlayerState,
        val session: DefaultWebSocketServerSession,
        var lastShotMs: Long = 0L
    )

    private val clients = linkedMapOf<String, ConnectedClient>()
    private var nextPlayerNumber = 1
    private var matchActive = false
    private var strictAntiCheat = true
    private var headshotsOnly = false
    private var lastEvent = "Esperando jugadores..."
    private var winnerName: String? = null
    private val killsToWin = 5

    fun start() {
        if (engine != null) return
        engine = embeddedServer(CIO, host = "0.0.0.0", port = port) {
            install(WebSockets) {
                pingPeriod = Duration.ofSeconds(5)
                timeout = Duration.ofSeconds(12)
                maxFrameSize = Long.MAX_VALUE
                masking = false
            }
            routing {
                webSocket("/game") {
                    var assignedId: String? = null
                    try {
                        for (frame in incoming) {
                            if (frame is Frame.Text) {
                                val text = frame.readText()
                                val msg = runCatching {
                                    GameJson.decodeFromString<NetMessage>(text)
                                }.getOrNull() ?: continue

                                when (msg.type) {
                                    MsgType.JOIN -> {
                                        assignedId = handleJoin(
                                            msg.playerName.orEmpty(),
                                            msg.shirtColorId,
                                            this
                                        )
                                    }
                                    MsgType.START_MATCH -> handleStartMatch()
                                    MsgType.RESET_MATCH -> handleResetMatch()
                                    MsgType.SET_ANTICHEAT -> {
                                        handleSetAntiCheat(msg.strictAntiCheat ?: true)
                                    }
                                    MsgType.SET_HEADSHOTS_ONLY -> {
                                        handleSetHeadshotsOnly(msg.headshotsOnly ?: false)
                                    }
                                    MsgType.SET_SHIRT_COLOR -> {
                                        assignedId?.let { handleSetShirtColor(it, msg.shirtColorId) }
                                    }
                                    MsgType.SWITCH_WEAPON -> {
                                        assignedId?.let { handleSwitchWeapon(it, msg.weaponId) }
                                    }
                                    MsgType.SHOOT -> {
                                        assignedId?.let { handleShoot(it, msg) }
                                    }
                                    MsgType.CHEAT_PENALTY -> {
                                        assignedId?.let {
                                            handleCheatPenalty(it, msg.reason ?: "INFRACCION")
                                        }
                                    }
                                }
                            }
                        }
                    } finally {
                        assignedId?.let { handleDisconnect(it) }
                    }
                }
            }
        }.start(wait = false)
    }

    fun stop() {
        engine?.stop(300, 800)
        engine = null
        scope.cancel()
    }

    private suspend fun handleJoin(
        rawName: String,
        shirtColorId: String?,
        session: DefaultWebSocketServerSession
    ): String {
        val id: String
        val name: String
        mutex.withLock {
            id = "P${nextPlayerNumber++}"
            name = rawName.trim().ifEmpty { "Jugador $id" }.take(14)
            val color = ShirtColor.fromId(shirtColorId)
            clients[id] = ConnectedClient(
                id = id,
                state = PlayerState(id = id, name = name, shirtColorId = color.id),
                session = session
            )
            lastEvent = "$name ($id) entro a la sala"
        }

        sendToSession(
            session,
            NetMessage(
                type = MsgType.WELCOME,
                playerId = id,
                playerName = name,
                snapshot = buildSnapshot()
            )
        )
        broadcastState()
        return id
    }

    private suspend fun handleDisconnect(playerId: String) {
        mutex.withLock {
            val removed = clients.remove(playerId)
            if (removed != null) {
                lastEvent = "${removed.state.name} se desconecto"
            }
        }
        broadcastState()
    }

    private suspend fun handleStartMatch() {
        mutex.withLock {
            matchActive = true
            winnerName = null
            clients.values.forEach { c ->
                c.state = c.state.copy(hp = 100, alive = true, kills = 0, deaths = 0, respawnInSec = 0)
                c.lastShotMs = 0L
            }
            val modeTxt = if (headshotsOnly) "SOLO CABEZA" else "CUERPO COMPLETO"
            lastEvent = "Partida iniciada ($modeTxt | a $killsToWin bajas)"
        }
        broadcastState()
    }

    private suspend fun handleResetMatch() {
        mutex.withLock {
            matchActive = false
            winnerName = null
            clients.values.forEach { c ->
                c.state = c.state.copy(hp = 100, alive = true, kills = 0, deaths = 0, respawnInSec = 0)
            }
            lastEvent = "Sala reiniciada"
        }
        broadcastState()
    }

    private suspend fun handleSetAntiCheat(enabled: Boolean) {
        mutex.withLock {
            strictAntiCheat = enabled
            lastEvent = if (enabled) "Anti-trampa estricto: ACTIVO" else "Anti-trampa estricto: DESACTIVADO"
        }
        broadcastState()
    }

    private suspend fun handleSetHeadshotsOnly(enabled: Boolean) {
        mutex.withLock {
            headshotsOnly = enabled
            lastEvent = if (enabled) "Regla: SOLO DISPAROS A LA CABEZA" else "Regla: Cabeza x2 / Torso x1 / Extremidad x0.65"
        }
        broadcastState()
    }

    private suspend fun handleSetShirtColor(playerId: String, shirtColorId: String?) {
        val color = ShirtColor.fromId(shirtColorId)
        mutex.withLock {
            val client = clients[playerId] ?: return
            client.state = client.state.copy(shirtColorId = color.id)
        }
        broadcastState()
    }

    private suspend fun handleSwitchWeapon(playerId: String, weaponId: String?) {
        val weapon = Weapon.fromId(weaponId)
        mutex.withLock {
            val client = clients[playerId] ?: return
            client.state = client.state.copy(weaponId = weapon.id)
        }
        broadcastState()
    }

    private suspend fun handleShoot(shooterId: String, msg: NetMessage) {
        val now = System.currentTimeMillis()
        var hitNotification: NetMessage? = null
        var eliminatedTargetId: String? = null

        mutex.withLock {
            if (!matchActive) return
            val shooter = clients[shooterId] ?: return
            if (!shooter.state.alive) return

            val weapon = Weapon.fromId(msg.weaponId ?: shooter.state.weaponId)
            val minInterval = (weapon.fireIntervalMs * 0.80).toLong()
            if (now - shooter.lastShotMs < minInterval) return
            shooter.lastShotMs = now

            val zone = msg.hitZone ?: HitZone.NONE
            if (zone == HitZone.NONE) return
            if (headshotsOnly && zone != HitZone.HEAD) return

            val aliveOpponents = clients.values.filter { it.id != shooterId && it.state.alive }
            if (aliveOpponents.isEmpty()) return

            // En 1 vs 1 no hace falta identificar color; con 3+ jugadores se resuelve por color de prenda en el torso
            val target = if (aliveOpponents.size == 1) {
                aliveOpponents.first()
            } else {
                val h = msg.sampleHue
                val s = msg.sampleSat
                val v = msg.sampleVal
                if (h != null && s != null && v != null) {
                    aliveOpponents.minByOrNull { opp ->
                        ShirtColor.fromId(opp.state.shirtColorId).distanceToSample(h, s, v)
                    } ?: aliveOpponents.first()
                } else {
                    aliveOpponents.first()
                }
            }

            val zoneMultiplier = when (zone) {
                HitZone.HEAD -> 2.0f
                HitZone.TORSO -> 1.0f
                HitZone.LIMB -> 0.65f
                else -> 0f
            }

            val accuracy = (msg.accuracyFactor ?: 1.0f).coerceIn(0.45f, 1.0f)
            val bodyScale = (msg.bodyScaleNorm ?: 0.22f).coerceIn(0.05f, 0.75f)

            val distanceMultiplier = if (weapon.closeRangeBonus) {
                // Escopeta: maxima letalidad cuando los hombros ocupan buena parte del encuadre
                (bodyScale / 0.24f).coerceIn(0.28f, 1.25f)
            } else if (weapon == Weapon.RIFLE) {
                1.0f
            } else {
                (0.75f + bodyScale * 0.9f).coerceIn(0.75f, 1.05f)
            }

            val damage = (weapon.baseDamage * zoneMultiplier * accuracy * distanceMultiplier)
                .roundToInt()
                .coerceAtLeast(6)

            val zoneLabel = when (zone) {
                HitZone.HEAD -> "CABEZA"
                HitZone.TORSO -> "TORSO"
                else -> "EXTREMIDAD"
            }

            val newHp = (target.state.hp - damage).coerceAtLeast(0)
            if (newHp == 0) {
                val newKills = shooter.state.kills + 1
                shooter.state = shooter.state.copy(kills = newKills)
                target.state = target.state.copy(
                    hp = 0,
                    alive = false,
                    deaths = target.state.deaths + 1,
                    respawnInSec = 4
                )
                eliminatedTargetId = target.id
                if (newKills >= killsToWin) {
                    matchActive = false
                    winnerName = shooter.state.name
                    lastEvent = "${shooter.state.name} gano la partida ($zoneLabel - ${weapon.displayName})"
                } else {
                    lastEvent = "${shooter.state.name} elimino a ${target.state.name} [$zoneLabel/${weapon.shortLabel}]"
                }
            } else {
                target.state = target.state.copy(hp = newHp)
                lastEvent = "${shooter.state.name} -> ${target.state.name} [$zoneLabel -$damage]"
            }

            hitNotification = NetMessage(
                type = MsgType.HIT_EVENT,
                playerId = shooter.id,
                targetId = target.id,
                weaponId = weapon.id,
                hitZone = zone,
                damage = damage
            )
        }

        hitNotification?.let { broadcastMessage(it) }
        broadcastState()
        eliminatedTargetId?.let { scheduleRespawn(it, 4) }
    }

    private suspend fun handleCheatPenalty(offenderId: String, reason: String) {
        var shouldRespawn = false
        mutex.withLock {
            if (!matchActive || !strictAntiCheat) return
            val offender = clients[offenderId] ?: return
            if (!offender.state.alive) return
            offender.state = offender.state.copy(
                hp = 0,
                alive = false,
                deaths = offender.state.deaths + 1,
                respawnInSec = 5
            )
            lastEvent = "${offender.state.name} penalizado: $reason"
            shouldRespawn = true
        }
        broadcastState()
        if (shouldRespawn) scheduleRespawn(offenderId, 5)
    }

    private fun scheduleRespawn(playerId: String, seconds: Int = 4) {
        scope.launch {
            for (sec in seconds downTo 1) {
                mutex.withLock {
                    val c = clients[playerId] ?: return@launch
                    if (!matchActive || c.state.alive) return@launch
                    c.state = c.state.copy(respawnInSec = sec)
                }
                broadcastState()
                delay(1000L)
            }
            mutex.withLock {
                val c = clients[playerId] ?: return@launch
                if (!matchActive) return@launch
                c.state = c.state.copy(hp = 100, alive = true, respawnInSec = 0)
                lastEvent = "${c.state.name} reaparecio"
            }
            broadcastState()
        }
    }

    private suspend fun buildSnapshot(): RoomSnapshot = mutex.withLock {
        RoomSnapshot(
            matchActive = matchActive,
            strictAntiCheat = strictAntiCheat,
            headshotsOnly = headshotsOnly,
            players = clients.values.map { it.state },
            lastEvent = lastEvent,
            winnerName = winnerName
        )
    }

    private suspend fun broadcastState() {
        val snap = buildSnapshot()
        broadcastMessage(NetMessage(type = MsgType.STATE, snapshot = snap))
    }

    private suspend fun broadcastMessage(msg: NetMessage) {
        val payload = GameJson.encodeToString(msg)
        val sessions = mutex.withLock { clients.values.map { it.session } }
        sessions.forEach { session ->
            runCatching { session.send(Frame.Text(payload)) }
        }
    }

    private suspend fun sendToSession(session: DefaultWebSocketServerSession, msg: NetMessage) {
        val payload = GameJson.encodeToString(msg)
        runCatching { session.send(Frame.Text(payload)) }
    }
}
