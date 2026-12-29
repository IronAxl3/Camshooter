package com.camshooter.mvp

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.camshooter.mvp.feedback.TacticalFeedback
import com.camshooter.mvp.model.ShirtColor
import com.camshooter.mvp.network.GameClient
import com.camshooter.mvp.network.LocalGameServer
import com.camshooter.mvp.network.NetworkUtils
import com.camshooter.mvp.sensors.AntiCheatMonitor
import com.camshooter.mvp.ui.GameHudScreen
import com.camshooter.mvp.ui.HardwareButtonBus
import com.camshooter.mvp.ui.HardwareButtonEvent
import com.camshooter.mvp.ui.LobbyScreen
import com.camshooter.mvp.ui.MatchSummaryScreen
import com.camshooter.mvp.ui.Tac
import com.camshooter.mvp.ui.TacticalTheme

class MainActivity : ComponentActivity() {

    private var hasCameraPermission by mutableStateOf(false)
    private var isHost by mutableStateOf(false)
    private var hostWsUrl by mutableStateOf("")

    private var localServer: LocalGameServer? = null
    private lateinit var gameClient: GameClient
    private lateinit var feedback: TacticalFeedback
    private lateinit var antiCheat: AntiCheatMonitor

    private val hardwareBus = HardwareButtonBus()

    @Volatile
    private var volumeKeysActive = false

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        hasCameraPermission = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        gameClient = GameClient()
        feedback = TacticalFeedback(this)
        antiCheat = AntiCheatMonitor(this) { reason ->
            gameClient.sendCheatPenalty(reason)
            feedback.onDamaged()
        }

        if (!hasCameraPermission) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }

        setContent {
            TacticalTheme {
                val connected by gameClient.connected.collectAsState()
                val myPlayerId by gameClient.myPlayerId.collectAsState()
                val snapshot by gameClient.snapshot.collectAsState()
                val errorText by gameClient.error.collectAsState()
                val warningText by antiCheat.warningText.collectAsState()

                val inActiveMatch = connected && snapshot.matchActive && myPlayerId != null
                val myAlive = snapshot.players.firstOrNull { it.id == myPlayerId }?.alive ?: true
                var previousAlive by remember { mutableStateOf(true) }

                LaunchedEffect(inActiveMatch, snapshot.strictAntiCheat) {
                    volumeKeysActive = inActiveMatch
                    setMatchScreenMode(inActiveMatch)
                    if (inActiveMatch && snapshot.strictAntiCheat) {
                        antiCheat.start()
                    } else {
                        antiCheat.stop()
                    }
                }

                // Re-arma el monitor anti-trampa al reaparecer durante la partida
                LaunchedEffect(inActiveMatch, myAlive) {
                    if (inActiveMatch && !previousAlive && myAlive) {
                        antiCheat.rearm()
                    }
                    previousAlive = myAlive
                }

                val leaveRoom: () -> Unit = {
                    antiCheat.stop()
                    gameClient.disconnect()
                    stopHostServer()
                    isHost = false
                }

                if (!hasCameraPermission) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Tac.Bg)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "Se requiere permiso de CÁMARA para usar la mira táctica y detectar impactos.",
                            color = Tac.Text,
                            fontFamily = FontFamily.Monospace
                        )
                        Button(
                            onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                            shape = RoundedCornerShape(2.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Tac.Accent),
                            modifier = Modifier.padding(top = 16.dp)
                        ) {
                            Text(
                                "OTORGAR PERMISO",
                                color = Color.Black,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                } else if (inActiveMatch && myPlayerId != null) {
                    GameHudScreen(
                        isHost = isHost,
                        myPlayerId = myPlayerId!!,
                        snapshot = snapshot,
                        warningText = warningText,
                        feedback = feedback,
                        hitEvents = gameClient.hitEvents,
                        hardwareEvents = hardwareBus.events,
                        onSwitchWeapon = { w -> gameClient.switchWeapon(w) },
                        onReload = { gameClient.reload() },
                        onShoot = { w, shot, scale, h, s, v ->
                            gameClient.sendShot(w, shot, scale, h, s, v)
                        },
                        onExitToLobby = { gameClient.resetMatch() }
                    )
                } else if (connected && snapshot.matchEnded && myPlayerId != null) {
                    MatchSummaryScreen(
                        isHost = isHost,
                        myPlayerId = myPlayerId!!,
                        snapshot = snapshot,
                        onRematch = { gameClient.startMatch() },
                        onBackToLobby = { gameClient.resetMatch() },
                        onLeave = leaveRoom
                    )
                } else {
                    LobbyScreen(
                        isHost = isHost,
                        connected = connected,
                        hostWsUrl = hostWsUrl,
                        myPlayerId = myPlayerId,
                        snapshot = snapshot,
                        errorText = errorText,
                        onCreateHost = { name, color -> startHostAndConnect(name, color) },
                        onJoinRoom = { url, name, color ->
                            stopHostServer()
                            isHost = false
                            gameClient.connect(url, name, color)
                        },
                        onStartMatch = { gameClient.startMatch() },
                        onToggleAntiCheat = { enabled -> gameClient.setStrictAntiCheat(enabled) },
                        onToggleHeadshotsOnly = { enabled -> gameClient.setHeadshotsOnly(enabled) },
                        onSetMatchRules = { killLimit, timeLimitSec ->
                            gameClient.setMatchRules(killLimit, timeLimitSec)
                        },
                        onChangeShirtColor = { color -> gameClient.setShirtColor(color) },
                        onDisconnect = leaveRoom
                    )
                }
            }
        }
    }

    /**
     * Equivale a onKeyDown/onKeyUp pero intercepta las teclas físicas de volumen
     * antes que Jetpack Compose durante la partida activa (evita mostrar la barra de volumen).
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (volumeKeysActive) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_VOLUME_UP -> {
                    when (event.action) {
                        KeyEvent.ACTION_DOWN -> {
                            if (event.repeatCount == 0) {
                                hardwareBus.emit(HardwareButtonEvent.FIRE_DOWN)
                            }
                            return true
                        }
                        KeyEvent.ACTION_UP -> {
                            hardwareBus.emit(HardwareButtonEvent.FIRE_UP)
                            return true
                        }
                    }
                    return true
                }
                KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                        hardwareBus.emit(HardwareButtonEvent.SECONDARY_DOWN)
                    }
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun startHostAndConnect(playerName: String, shirtColor: ShirtColor) {
        stopHostServer()
        val server = LocalGameServer(port = 8080)
        server.start()
        localServer = server
        isHost = true
        val localIp = NetworkUtils.getLocalIpv4Address()
        hostWsUrl = "ws://$localIp:8080/game"

        window.decorView.postDelayed({
            gameClient.connect("ws://127.0.0.1:8080/game", playerName, shirtColor)
        }, 250L)
    }

    private fun stopHostServer() {
        localServer?.stop()
        localServer = null
    }

    private fun setMatchScreenMode(active: Boolean) {
        val params = window.attributes
        if (active) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            params.screenBrightness = 1.0f
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            params.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
        window.attributes = params
    }

    override fun onPause() {
        super.onPause()
        antiCheat.notifyAppBackgrounded()
    }

    override fun onDestroy() {
        super.onDestroy()
        volumeKeysActive = false
        antiCheat.stop()
        gameClient.close()
        stopHostServer()
        feedback.release()
    }
}
