package com.camshooter.mvp.network

import com.camshooter.mvp.model.GameJson
import com.camshooter.mvp.model.HitZone
import com.camshooter.mvp.model.MsgType
import com.camshooter.mvp.model.NetMessage
import com.camshooter.mvp.model.PlayerState
import com.camshooter.mvp.model.RoomSnapshot
import com.camshooter.mvp.model.ShirtColor
import com.camshooter.mvp.model.Weapon
import com.camshooter.mvp.model.WeaponLoadout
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
import kotlinx.coroutines.Job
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

/**
 * Servidor autoritativo embebido (sin dependencias de Android para facilitar Fase 4).
 */
class LocalGameServer(private val port: Int = 8080) {

    private companion object {
        const val SERVER_TOL = 0.80f
        const val RELOAD_TOL = 0.85f
        const val SPAWN_PROTECTION_MS = 2000L
        const val RESPAWN_SEC = 4
        const val CHEAT_RESPAWN_SEC = 5
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private var engine: ApplicationEngine? = null

    private data class ConnectedClient(
        val id: String,
        var state: PlayerState,
        val session: DefaultWebSocketServerSession,
        val loadout: WeaponLoadout = WeaponLoadout(),
        var spawnProtectedUntilMs: Long = 0L
    )

    private val clients = linkedMapOf<String, ConnectedClient>()
    private var nextPlayerNumber = 1
    private var matchActive = false
    private var matchEnded = false
    private var strictAntiCheat = true
    private var headshotsOnly = false
    private var killLimit = 5
    private var timeLimitSec = 0
    private var matchRemainingSec = 0
    private var lastEvent = "Esperando jugadores..."
    private var winnerName: String? = null
    private var endReason: String? = null
    private var matchGeneration = 0
    private var timerJob: Job? = null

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
                                    MsgType.SET_MATCH_RULES -> {
                                        handleSetMatchRules(msg.killLimit, msg.timeLimitSec)
                                    }
                                    MsgType.SET_SHIRT_COLOR -> {
                                        assignedId?.let { handleSetShirtColor(it, msg.shirtColorId) }
                                    }
                                    MsgType.SWITCH_WEAPON -> {
                                        assignedId?.let { handleSwitchWeapon(it, msg.weaponId) }
                                    }
                                    MsgType.RELOAD -> {
                                        assignedId?.let { handleReload(it) }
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
        timerJob?.cancel()
        timerJob = null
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
        val now = System.currentTimeMillis()
        mutex.withLock {
            id = "P${nextPlayerNumber++}"
            name = rawName.trim().ifEmpty { "Jugador $id" }.take(14)
            val color = ShirtColor.fromId(shirtColorId)
            val loadout = WeaponLoadout()
            clients[id] = ConnectedClient(
                id = id,
                state = PlayerState(
                    id = id,
                    name = name,
                    shirtColorId = color.id,
                    weaponId = loadout.current.id,
                    ammoByWeapon = loadout.ammoSnapshot()
                ),
                session = session,
                loadout = loadout,
                spawnProtectedUntilMs = if (matchActive) now + SPAWN_PROTECTION_MS else 0L
            )
            lastEvent = "$name ($id) entró a la sala"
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
                lastEvent = "${removed.state.name} se desconectó"
            }
        }
        broadcastState()
    }

    private suspend fun handleStartMatch() {
        val now = System.currentTimeMillis()
        val gen: Int
        val protectedIds = mutableListOf<Pair<String, Long>>()
        val startTimerSec: Int

        mutex.withLock {
            matchGeneration += 1
            gen = matchGeneration
            timerJob?.cancel()
            timerJob = null

            matchActive = true
            matchEnded = false
            winnerName = null
            endReason = null
            matchRemainingSec = timeLimitSec
            startTimerSec = timeLimitSec

            val protectUntil = now + SPAWN_PROTECTION_MS
            clients.values.forEach { c ->
                c.loadout.refillAll()
                c.spawnProtectedUntilMs = protectUntil
                protectedIds.add(c.id to protectUntil)
                c.state = c.state.copy(
                    hp = 100,
                    alive = true,
                    kills = 0,
                    deaths = 0,
                    headshots = 0,
                    shotsFired = 0,
                    shotsHit = 0,
                    weaponId = c.loadout.current.id,
                    ammoByWeapon = c.loadout.ammoSnapshot(),
                    reloading = false,
                    spawnProtected = true,
                    respawnInSec = 0
                )
            }
            val modeTxt = if (headshotsOnly) "SOLO CABEZA" else "CUERPO COMPLETO"
            val timeTxt = if (timeLimitSec > 0) " | ${timeLimitSec / 60} min" else ""
            lastEvent = "Partida iniciada ($modeTxt | a $killLimit bajas$timeTxt)"
        }

        broadcastState()
        protectedIds.forEach { (id, until) -> scheduleSpawnProtectionClear(id, until, gen) }
        if (startTimerSec > 0) {
            startMatchTimer(gen)
        }
    }

    private suspend fun handleResetMatch() {
        mutex.withLock {
            matchGeneration += 1
            timerJob?.cancel()
            timerJob = null

            matchActive = false
            matchEnded = false
            winnerName = null
            endReason = null
            matchRemainingSec = 0

            clients.values.forEach { c ->
                c.loadout.refillAll()
                c.spawnProtectedUntilMs = 0L
                c.state = c.state.copy(
                    hp = 100,
                    alive = true,
                    kills = 0,
                    deaths = 0,
                    headshots = 0,
                    shotsFired = 0,
                    shotsHit = 0,
                    weaponId = c.loadout.current.id,
                    ammoByWeapon = c.loadout.ammoSnapshot(),
                    reloading = false,
                    spawnProtected = false,
                    respawnInSec = 0
                )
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

    private suspend fun handleSetMatchRules(newKillLimit: Int?, newTimeLimitSec: Int?) {
        mutex.withLock {
            if (matchActive) return
            newKillLimit?.let { killLimit = it.coerceIn(1, 50) }
            newTimeLimitSec?.let { timeLimitSec = it.coerceIn(0, 3600) }
            val timeTxt = if (timeLimitSec > 0) "${timeLimitSec / 60} min" else "sin límite"
            lastEvent = "Reglas: $killLimit bajas | Tiempo: $timeTxt"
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
        val now = System.currentTimeMillis()
        var changed = false
        mutex.withLock {
            val client = clients[playerId] ?: return
            client.loadout.tick(now, RELOAD_TOL)
            changed = client.loadout.switchTo(weapon, now)
        }
        if (changed) broadcastState()
    }

    private suspend fun handleReload(playerId: String) {
        val now = System.currentTimeMillis()
        var startedWeapon: Weapon? = null
        mutex.withLock {
            if (!matchActive) return
            val client = clients[playerId] ?: return
            if (!client.state.alive) return
            client.loadout.tick(now, RELOAD_TOL)
            if (client.loadout.startReload(now)) {
                startedWeapon = client.loadout.current
            }
        }
        startedWeapon?.let { w ->
            broadcastState()
            scheduleReloadBroadcast(w.reloadMs)
        }
    }

    private suspend fun handleShoot(shooterId: String, msg: NetMessage) {
        val now = System.currentTimeMillis()
        var hitNotification: NetMessage? = null
        var eliminatedTargetId: String? = null
        var autoReloadMs: Long? = null
        var matchGen = 0
        var shouldBroadcast = false

        mutex.withLock {
            if (!matchActive) return
            matchGen = matchGeneration
            val shooter = clients[shooterId] ?: return
            if (!shooter.state.alive) return

            val equipped = shooter.loadout.current
            if (msg.weaponId != null && msg.weaponId != equipped.id) {
                shouldBroadcast = true
                return@withLock
            }

            shooter.loadout.tick(now, RELOAD_TOL)
            val check = shooter.loadout.checkFire(now, SERVER_TOL)
            if (check != WeaponLoadout.FireCheck.OK) {
                shouldBroadcast = true
                return@withLock
            }

            val remainingAmmo = shooter.loadout.consumeShot(now)
            shouldBroadcast = true

            // Disparar cancela la propia protección de reaparición
            if (shooter.spawnProtectedUntilMs > now) {
                shooter.spawnProtectedUntilMs = 0L
            }

            shooter.state = shooter.state.copy(shotsFired = shooter.state.shotsFired + 1)

            if (remainingAmmo == 0 && shooter.loadout.startReload(now)) {
                autoReloadMs = equipped.reloadMs
            }

            val rawZones = msg.pelletZones?.take(equipped.pelletCount)
                ?: listOf(msg.hitZone ?: HitZone.NONE)

            val validZones = rawZones.filter { z ->
                when {
                    z == HitZone.NONE -> false
                    headshotsOnly -> z == HitZone.HEAD
                    else -> z == HitZone.HEAD || z == HitZone.TORSO || z == HitZone.LIMB
                }
            }

            if (validZones.isEmpty()) return@withLock

            val aliveOpponents = clients.values.filter { it.id != shooterId && it.state.alive }
            if (aliveOpponents.isEmpty()) return@withLock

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

            if (now < target.spawnProtectedUntilMs) {
                lastEvent = "${target.state.name} tiene protección de reaparición"
                return@withLock
            }

            fun zoneMult(zone: String): Float = when (zone) {
                HitZone.HEAD -> 2.0f
                HitZone.TORSO -> 1.0f
                HitZone.LIMB -> 0.65f
                else -> 0f
            }

            val primaryZone = when {
                validZones.contains(HitZone.HEAD) -> HitZone.HEAD
                validZones.contains(HitZone.TORSO) -> HitZone.TORSO
                else -> HitZone.LIMB
            }

            val accuracy = (msg.accuracyFactor ?: 1.0f).coerceIn(0.45f, 1.0f)
            val bodyScale = (msg.bodyScaleNorm ?: 0.22f).coerceIn(0.05f, 0.75f)

            val rawDamage = if (equipped.pelletCount > 1) {
                val pelletSum = validZones.sumOf { (equipped.baseDamage * zoneMult(it)).toDouble() }.toFloat()
                val distanceMult = (bodyScale / 0.24f).coerceIn(0.50f, 1.15f)
                pelletSum * distanceMult
            } else {
                val distanceMult = if (equipped == Weapon.RIFLE) {
                    1.0f
                } else {
                    (0.75f + bodyScale * 0.9f).coerceIn(0.75f, 1.05f)
                }
                equipped.baseDamage * zoneMult(primaryZone) * accuracy * distanceMult
            }

            val damage = rawDamage.roundToInt().coerceAtLeast(6)

            val zoneLabel = when (primaryZone) {
                HitZone.HEAD -> "CABEZA"
                HitZone.TORSO -> "TORSO"
                else -> "EXTREMIDAD"
            }

            val headshotInc = if (primaryZone == HitZone.HEAD) 1 else 0
            shooter.state = shooter.state.copy(
                shotsHit = shooter.state.shotsHit + 1,
                headshots = shooter.state.headshots + headshotInc
            )

            val newHp = (target.state.hp - damage).coerceAtLeast(0)
            if (newHp == 0) {
                val newKills = shooter.state.kills + 1
                shooter.state = shooter.state.copy(kills = newKills)
                target.state = target.state.copy(
                    hp = 0,
                    alive = false,
                    deaths = target.state.deaths + 1,
                    respawnInSec = RESPAWN_SEC
                )
                target.spawnProtectedUntilMs = 0L
                eliminatedTargetId = target.id

                if (newKills >= killLimit) {
                    matchActive = false
                    matchEnded = true
                    winnerName = shooter.state.name
                    endReason = "LÍMITE DE BAJAS"
                    timerJob?.cancel()
                    timerJob = null
                    lastEvent = "${shooter.state.name} ganó la partida ($zoneLabel - ${equipped.displayName})"
                } else {
                    lastEvent = "${shooter.state.name} eliminó a ${target.state.name} [$zoneLabel / ${equipped.displayName}]"
                }
            } else {
                target.state = target.state.copy(hp = newHp)
                val pelletsTag = if (equipped.pelletCount > 1 && validZones.size > 1) " x${validZones.size}" else ""
                lastEvent = "${shooter.state.name} -> ${target.state.name} [$zoneLabel -$damage$pelletsTag]"
            }

            hitNotification = NetMessage(
                type = MsgType.HIT_EVENT,
                playerId = shooter.id,
                targetId = target.id,
                weaponId = equipped.id,
                hitZone = primaryZone,
                pelletsHit = validZones.size,
                damage = damage
            )
        }

        hitNotification?.let { broadcastMessage(it) }
        if (shouldBroadcast) broadcastState()
        autoReloadMs?.let { scheduleReloadBroadcast(it) }
        eliminatedTargetId?.let { scheduleRespawn(it, RESPAWN_SEC, matchGen) }
    }

    private suspend fun handleCheatPenalty(offenderId: String, reason: String) {
        var shouldRespawn = false
        var gen = 0
        mutex.withLock {
            if (!matchActive || !strictAntiCheat) return
            gen = matchGeneration
            val offender = clients[offenderId] ?: return
            if (!offender.state.alive) return
            offender.state = offender.state.copy(
                hp = 0,
                alive = false,
                deaths = offender.state.deaths + 1,
                respawnInSec = CHEAT_RESPAWN_SEC
            )
            offender.spawnProtectedUntilMs = 0L
            lastEvent = "${offender.state.name} penalizado: $reason"
            shouldRespawn = true
        }
        broadcastState()
        if (shouldRespawn) scheduleRespawn(offenderId, CHEAT_RESPAWN_SEC, gen)
    }

    private fun startMatchTimer(gen: Int) {
        timerJob?.cancel()
        timerJob = scope.launch {
            while (true) {
                delay(1000L)
                var finished = false
                mutex.withLock {
                    if (!matchActive || matchGeneration != gen) return@launch
                    matchRemainingSec = (matchRemainingSec - 1).coerceAtLeast(0)
                    if (matchRemainingSec == 0) {
                        finished = true
                        matchActive = false
                        matchEnded = true
                        endReason = "TIEMPO AGOTADO"
                        val ranked = clients.values.sortedWith(
                            compareByDescending<ConnectedClient> { it.state.kills }
                                .thenBy { it.state.deaths }
                        )
                        val best = ranked.firstOrNull()
                        val second = ranked.getOrNull(1)
                        if (best != null && second != null &&
                            best.state.kills == second.state.kills &&
                            best.state.deaths == second.state.deaths
                        ) {
                            winnerName = null
                            endReason = "TIEMPO AGOTADO - EMPATE"
                            lastEvent = "Tiempo agotado: empate en la cima"
                        } else {
                            winnerName = best?.state?.name
                            lastEvent = if (winnerName != null) {
                                "Tiempo agotado: ganó $winnerName"
                            } else {
                                "Tiempo agotado"
                            }
                        }
                    }
                }
                broadcastState()
                if (finished) return@launch
            }
        }
    }

    private fun scheduleReloadBroadcast(reloadMs: Long) {
        scope.launch {
            delay((reloadMs * RELOAD_TOL).toLong() + 25L)
            broadcastState()
        }
    }

    private fun scheduleSpawnProtectionClear(playerId: String, untilMs: Long, gen: Int) {
        scope.launch {
            val waitMs = (untilMs - System.currentTimeMillis()).coerceAtLeast(0L) + 20L
            delay(waitMs)
            val changed = mutex.withLock {
                if (matchGeneration != gen) return@withLock false
                val c = clients[playerId] ?: return@withLock false
                if (c.spawnProtectedUntilMs == untilMs) {
                    c.spawnProtectedUntilMs = 0L
                    true
                } else {
                    false
                }
            }
            if (changed) broadcastState()
        }
    }

    private fun scheduleRespawn(playerId: String, seconds: Int, gen: Int) {
        scope.launch {
            for (sec in seconds downTo 1) {
                mutex.withLock {
                    if (!matchActive || matchGeneration != gen) return@launch
                    val c = clients[playerId] ?: return@launch
                    if (c.state.alive) return@launch
                    c.state = c.state.copy(respawnInSec = sec)
                }
                broadcastState()
                delay(1000L)
            }
            val protectUntil: Long
            mutex.withLock {
                if (!matchActive || matchGeneration != gen) return@launch
                val c = clients[playerId] ?: return@launch
                c.loadout.refillAll()
                protectUntil = System.currentTimeMillis() + SPAWN_PROTECTION_MS
                c.spawnProtectedUntilMs = protectUntil
                c.state = c.state.copy(
                    hp = 100,
                    alive = true,
                    respawnInSec = 0,
                    reloading = false,
                    spawnProtected = true,
                    ammoByWeapon = c.loadout.ammoSnapshot()
                )
                lastEvent = "${c.state.name} reapareció"
            }
            broadcastState()
            scheduleSpawnProtectionClear(playerId, protectUntil, gen)
        }
    }

    private suspend fun buildSnapshot(): RoomSnapshot = mutex.withLock {
        val now = System.currentTimeMillis()
        val playerList = clients.values.map { c ->
            c.loadout.tick(now, RELOAD_TOL)
            c.state = c.state.copy(
                weaponId = c.loadout.current.id,
                ammoByWeapon = c.loadout.ammoSnapshot(),
                reloading = c.loadout.isReloading(),
                spawnProtected = now < c.spawnProtectedUntilMs
            )
            c.state
        }
        RoomSnapshot(
            matchActive = matchActive,
            matchEnded = matchEnded,
            strictAntiCheat = strictAntiCheat,
            headshotsOnly = headshotsOnly,
            killLimit = killLimit,
            timeLimitSec = timeLimitSec,
            matchRemainingSec = matchRemainingSec,
            endReason = endReason,
            players = playerList,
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
