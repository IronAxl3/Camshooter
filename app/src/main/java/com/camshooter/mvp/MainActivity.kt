package com.camshooter.mvp

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.camshooter.mvp.feedback.TacticalFeedback
import com.camshooter.mvp.model.HitZone
import com.camshooter.mvp.model.ShirtColor
import com.camshooter.mvp.network.GameClient
import com.camshooter.mvp.network.LocalGameServer
import com.camshooter.mvp.network.NetworkUtils
import com.camshooter.mvp.sensors.AntiCheatMonitor
import com.camshooter.mvp.ui.GameHudScreen
import com.camshooter.mvp.ui.LobbyScreen

class MainActivity : ComponentActivity() {

    private var hasCameraPermission by mutableStateOf(false)
    private var isHost by mutableStateOf(false)
    private var hostWsUrl by mutableStateOf("")

    private var localServer: LocalGameServer? = null
    private lateinit var gameClient: GameClient
    private lateinit var feedback: TacticalFeedback
    private lateinit var antiCheat: AntiCheatMonitor

    private var hitMarkerTrigger by mutableIntStateOf(0)
    private var lastHitWasHeadshot by mutableStateOf(false)
    private var damageFlashTrigger by mutableIntStateOf(0)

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
            MaterialTheme(colorScheme = darkColorScheme()) {
                val connected by gameClient.connected.collectAsState()
                val myPlayerId by gameClient.myPlayerId.collectAsState()
                val snapshot by gameClient.snapshot.collectAsState()
                val errorText by gameClient.error.collectAsState()
                val warningText by antiCheat.warningText.collectAsState()

                LaunchedEffect(Unit) {
                    gameClient.hitEvents.collect { ev ->
                        if (ev.shooterId == gameClient.myPlayerId.value) {
                            val isHead = ev.hitZone == HitZone.HEAD
                            lastHitWasHeadshot = isHead
                            hitMarkerTrigger += 1
                            feedback.onHitConfirmed(isHead)
                        }
                        if (ev.targetId == gameClient.myPlayerId.value) {
                            damageFlashTrigger += 1
                            feedback.onDamaged()
                        }
                    }
                }

                val inActiveMatch = connected && snapshot.matchActive && myPlayerId != null
                LaunchedEffect(inActiveMatch, snapshot.strictAntiCheat) {
                    setMatchScreenMode(inActiveMatch)
                    if (inActiveMatch && snapshot.strictAntiCheat) {
                        antiCheat.start()
                    } else {
                        antiCheat.stop()
                    }
                }

                if (!hasCameraPermission) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF0A0D10))
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "Se requiere permiso de CAMARA para usar la mira tactica y detectar impactos.",
                            color = Color(0xFFE6EDF3),
                            fontFamily = FontFamily.Monospace
                        )
                        Button(
                            onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                            modifier = Modifier.padding(top = 16.dp)
                        ) {
                            Text("OTORGAR PERMISO", fontFamily = FontFamily.Monospace)
                        }
                    }
                } else if (inActiveMatch && myPlayerId != null) {
                    GameHudScreen(
                        isHost = isHost,
                        myPlayerId = myPlayerId!!,
                        snapshot = snapshot,
                        warningText = warningText,
                        hitMarkerTrigger = hitMarkerTrigger,
                        lastHitWasHeadshot = lastHitWasHeadshot,
                        damageFlashTrigger = damageFlashTrigger,
                        feedback = feedback,
                        onSwitchWeapon = { w -> gameClient.switchWeapon(w) },
                        onShoot = { w, zone, acc, scale, h, s, v ->
                            gameClient.sendShot(w, zone, acc, scale, h, s, v)
                        },
                        onExitToLobby = { gameClient.resetMatch() }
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
                        onChangeShirtColor = { color -> gameClient.setShirtColor(color) },
                        onDisconnect = {
                            antiCheat.stop()
                            gameClient.disconnect()
                            stopHostServer()
                            isHost = false
                        }
                    )
                }
            }
        }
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
        antiCheat.stop()
        gameClient.close()
        stopHostServer()
        feedback.release()
    }
}
