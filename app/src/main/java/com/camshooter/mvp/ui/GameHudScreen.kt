package com.camshooter.mvp.ui

import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.camshooter.mvp.feedback.TacticalFeedback
import com.camshooter.mvp.model.HitZone
import com.camshooter.mvp.model.RoomSnapshot
import com.camshooter.mvp.model.Weapon
import com.camshooter.mvp.vision.PoseTargetAnalyzer
import com.camshooter.mvp.vision.PoseTargetLock
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

@Composable
fun GameHudScreen(
    isHost: Boolean,
    myPlayerId: String,
    snapshot: RoomSnapshot,
    warningText: String?,
    hitMarkerTrigger: Int,
    lastHitWasHeadshot: Boolean,
    damageFlashTrigger: Int,
    feedback: TacticalFeedback,
    onSwitchWeapon: (Weapon) -> Unit,
    onShoot: (Weapon, String, Float, Float, Float?, Float?, Float?) -> Unit,
    onExitToLobby: () -> Unit
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val me = snapshot.players.firstOrNull { it.id == myPlayerId }
    var currentWeapon by remember { mutableStateOf(Weapon.PISTOL) }
    var ammo by remember { mutableIntStateOf(currentWeapon.magSize) }
    var reloading by remember { mutableStateOf(false) }
    var lastShotMs by remember { mutableLongStateOf(0L) }

    var latestPose by remember { mutableStateOf<PoseTargetLock?>(null) }
    var cameraRef by remember { mutableStateOf<Camera?>(null) }

    var showHitMarker by remember { mutableStateOf(false) }
    var showDamageFlash by remember { mutableStateOf(false) }

    LaunchedEffect(hitMarkerTrigger) {
        if (hitMarkerTrigger > 0) {
            showHitMarker = true
            delay(180L)
            showHitMarker = false
        }
    }

    LaunchedEffect(damageFlashTrigger) {
        if (damageFlashTrigger > 0) {
            showDamageFlash = true
            delay(220L)
            showDamageFlash = false
        }
    }

    LaunchedEffect(currentWeapon, cameraRef) {
        val cam = cameraRef ?: return@LaunchedEffect
        val maxZoom = cam.cameraInfo.zoomState.value?.maxZoomRatio ?: 1.0f
        cam.cameraControl.setZoomRatio(currentWeapon.zoomRatio.coerceIn(1.0f, maxZoom))
    }

    val executor = remember { Executors.newSingleThreadExecutor() }
    val analyzer = remember {
        PoseTargetAnalyzer { lock ->
            latestPose = lock
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            analyzer.close()
            executor.shutdown()
        }
    }

    val now = System.currentTimeMillis()
    val freshPose = latestPose?.takeIf { now - it.timestampMs <= 350L }
    val (aimedZone, _) = freshPose?.evaluateAim(
        spreadRadiusNorm = currentWeapon.spreadRadiusNorm,
        headshotsOnly = snapshot.headshotsOnly
    ) ?: (HitZone.NONE to 0f)

    fun triggerReload() {
        if (reloading || ammo == currentWeapon.magSize) return
        reloading = true
        feedback.onReload()
        scope.launch {
            delay(currentWeapon.reloadMs)
            ammo = currentWeapon.magSize
            reloading = false
        }
    }

    fun fireOnce() {
        if (me?.alive != true || reloading) return
        val tNow = System.currentTimeMillis()
        if (tNow - lastShotMs < currentWeapon.fireIntervalMs) return
        if (ammo <= 0) {
            triggerReload()
            return
        }
        lastShotMs = tNow
        ammo -= 1
        feedback.onShoot()

        val activePose = latestPose?.takeIf { tNow - it.timestampMs <= 350L }
        if (activePose != null) {
            val (zone, acc) = activePose.evaluateAim(
                spreadRadiusNorm = currentWeapon.spreadRadiusNorm,
                headshotsOnly = snapshot.headshotsOnly
            )
            onShoot(
                currentWeapon,
                zone,
                acc,
                activePose.bodyScaleNorm,
                activePose.torsoHue,
                activePose.torsoSat,
                activePose.torsoVal
            )
        } else {
            onShoot(currentWeapon, HitZone.NONE, 0f, 0f, null, null, null)
        }

        if (ammo == 0) triggerReload()
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        // 1. Camara 100% limpia sin siluetas ni cajas dibujadas
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val previewView = PreviewView(ctx).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                }
                val providerFuture = ProcessCameraProvider.getInstance(ctx)
                providerFuture.addListener({
                    val provider = providerFuture.get()
                    val preview = Preview.Builder().build().also {
                        it.setSurfaceProvider(previewView.surfaceProvider)
                    }
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .also { it.setAnalyzer(executor, analyzer) }

                    provider.unbindAll()
                    cameraRef = provider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis
                    )
                }, ContextCompat.getMainExecutor(ctx))
                previewView
            }
        )

        // 2. Unicamente la mira del arma
        ReticleCanvas(
            weapon = currentWeapon,
            aimedZone = aimedZone,
            showHitMarker = showHitMarker,
            lastHitWasHeadshot = lastHitWasHeadshot
        )

        // 3. Destello rojo al recibir impacto
        if (showDamageFlash) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x55FF2A2A))
            )
        }

        // 4. Barra superior (Vida, Bajas, Regla activa y Feed)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(Color(0xAA0A0D10))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "[${myPlayerId}] HP: ${me?.hp ?: 0}/100",
                    color = if ((me?.hp ?: 0) > 35) Color(0xFF00FF88) else Color(0xFFFF4D4D),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Text(
                    text = "K:${me?.kills ?: 0}  D:${me?.deaths ?: 0}",
                    color = Color(0xFFE6EDF3),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (snapshot.headshotsOnly) {
                        Text(
                            text = "HEADSHOT",
                            color = Color(0xFFFFD166),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            modifier = Modifier
                                .border(1.dp, Color(0xFFFFD166))
                                .padding(horizontal = 5.dp, vertical = 3.dp)
                        )
                    }
                    if (isHost) {
                        Text(
                            text = "[FIN]",
                            color = Color(0xFFFF6B6B),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            modifier = Modifier
                                .border(1.dp, Color(0xFFFF6B6B))
                                .clickable { onExitToLobby() }
                                .padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            LinearProgressIndicator(
                progress = { ((me?.hp ?: 0) / 100f).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(5.dp),
                color = if ((me?.hp ?: 0) > 35) Color(0xFF00FF88) else Color(0xFFFF4D4D),
                trackColor = Color(0xFF26303D)
            )

            Text(
                text = "> ${snapshot.lastEvent}",
                color = Color(0xFFC9D1D9),
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp
            )

            if (!warningText.isNullOrBlank()) {
                Text(
                    text = "ALERTA SENSOR: $warningText",
                    color = Color.White,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xCCFF2A2A))
                        .padding(6.dp)
                )
            }
        }

        // 5. Overlay de eliminado / respawn
        if (me != null && !me.alive) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xAA0A0D10)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "ELIMINADO",
                        color = Color(0xFFFF4D4D),
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 30.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Reaparicion en ${me.respawnInSec}s...",
                        color = Color(0xFFE6EDF3),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 15.sp
                    )
                }
            }
        }

        // 6. Controles inferiores: Arsenal, Municion, Recarga y Gatillo
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(Color(0xBB0A0D10))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Weapon.entries.forEach { w ->
                    val selected = w == currentWeapon
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .background(if (selected) Color(0xFF00C86F) else Color(0xFF161D26))
                            .border(1.dp, if (selected) Color(0xFF00FF88) else Color(0xFF303B4A))
                            .clickable {
                                if (currentWeapon != w) {
                                    currentWeapon = w
                                    ammo = w.magSize
                                    reloading = false
                                    onSwitchWeapon(w)
                                }
                            }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = w.shortLabel,
                            color = if (selected) Color.Black else Color(0xFFE6EDF3),
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = currentWeapon.displayName.uppercase(),
                        color = Color(0xFFE6EDF3),
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    Text(
                        text = if (reloading) "RECARGANDO..." else "BALAS: $ammo / ${currentWeapon.magSize}",
                        color = if (ammo <= 3) Color(0xFFFF6B6B) else Color(0xFF00FF88),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp
                    )
                    if (aimedZone != HitZone.NONE) {
                        val zoneTxt = when (aimedZone) {
                            HitZone.HEAD -> "EN MIRA: CABEZA (x2)"
                            HitZone.TORSO -> "EN MIRA: TORSO"
                            else -> "EN MIRA: EXTREMIDAD"
                        }
                        Text(
                            text = zoneTxt,
                            color = if (aimedZone == HitZone.HEAD) Color(0xFFFFD166) else Color(0xFF00FF88),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp
                        )
                    }
                }

                Button(
                    onClick = { triggerReload() },
                    enabled = !reloading && ammo < currentWeapon.magSize,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF26303D))
                ) {
                    Text("RECARGAR", fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                }

                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .background(if (me?.alive == true) Color(0xFFD92B2B) else Color(0xFF3A3F47))
                        .border(2.dp, Color.White, CircleShape)
                        .pointerInput(currentWeapon, me?.alive, snapshot.headshotsOnly) {
                            detectTapGestures(
                                onPress = {
                                    fireOnce()
                                    if (currentWeapon.isAutomatic) {
                                        val autoJob = scope.launch {
                                            while (true) {
                                                delay(currentWeapon.fireIntervalMs)
                                                fireOnce()
                                            }
                                        }
                                        tryAwaitRelease()
                                        autoJob.cancel()
                                    } else {
                                        tryAwaitRelease()
                                    }
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "FIRE",
                        color = Color.White,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }
        }
    }
}
