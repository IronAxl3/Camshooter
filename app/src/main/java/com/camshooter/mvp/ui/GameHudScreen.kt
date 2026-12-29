package com.camshooter.mvp.ui

import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.camshooter.mvp.feedback.TacticalFeedback
import com.camshooter.mvp.model.HitZone
import com.camshooter.mvp.model.RoomSnapshot
import com.camshooter.mvp.model.Weapon
import com.camshooter.mvp.model.WeaponLoadout
import com.camshooter.mvp.network.HitFeedbackEvent
import com.camshooter.mvp.vision.PoseTargetAnalyzer
import com.camshooter.mvp.vision.PoseTargetLock
import com.camshooter.mvp.vision.ShotEvaluation
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.roundToInt

private data class DamagePopup(
    val id: Int,
    val text: String,
    val color: Color
)

@Composable
fun GameHudScreen(
    isHost: Boolean,
    myPlayerId: String,
    snapshot: RoomSnapshot,
    warningText: String?,
    feedback: TacticalFeedback,
    hitEvents: SharedFlow<HitFeedbackEvent>,
    hardwareEvents: SharedFlow<HardwareButtonEvent>,
    onSwitchWeapon: (Weapon) -> Unit,
    onReload: () -> Unit,
    onShoot: (Weapon, ShotEvaluation, Float, Float?, Float?, Float?) -> Unit,
    onExitToLobby: () -> Unit
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    val me = snapshot.players.firstOrNull { it.id == myPlayerId }
    val latestSnapshot by rememberUpdatedState(snapshot)
    val latestMe by rememberUpdatedState(me)
    val latestMyPlayerId by rememberUpdatedState(myPlayerId)
    val latestOnSwitchWeapon by rememberUpdatedState(onSwitchWeapon)
    val latestOnReload by rememberUpdatedState(onReload)
    val latestOnShoot by rememberUpdatedState(onShoot)

    val loadout = remember {
        WeaponLoadout().also { ld ->
            me?.ammoByWeapon?.let { ld.syncFrom(it) }
        }
    }
    var currentWeapon by remember { mutableStateOf(loadout.current) }
    var uiTick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var lastLocalActionMs by remember { mutableLongStateOf(0L) }
    var adsActive by remember { mutableStateOf(false) }
    var bloomNorm by remember { mutableFloatStateOf(0f) }
    var triggerHeld by remember { mutableStateOf(false) }
    var autoJob by remember { mutableStateOf<Job?>(null) }
    var wasAlive by remember { mutableStateOf(me?.alive ?: true) }

    var latestPose by remember { mutableStateOf<PoseTargetLock?>(null) }
    var cameraRef by remember { mutableStateOf<Camera?>(null) }

    var showHitMarker by remember { mutableStateOf(false) }
    var lastHitWasHeadshot by remember { mutableStateOf(false) }
    var hitMarkerJob by remember { mutableStateOf<Job?>(null) }

    val recoilAnim = remember { Animatable(0f) }
    val damageVignetteAnim = remember { Animatable(0f) }
    val popups = remember { mutableStateListOf<DamagePopup>() }
    var nextPopupId by remember { mutableIntStateOf(0) }

    // Loop de cuadros para actualizar progreso de recarga, cambio de arma y decaimiento de bloom
    LaunchedEffect(Unit) {
        var lastFrameMs = 0L
        while (isActive) {
            withFrameMillis { frameMs ->
                val dtMs = if (lastFrameMs == 0L) 16L else (frameMs - lastFrameMs).coerceIn(1L, 100L)
                lastFrameMs = frameMs
                val nowWall = System.currentTimeMillis()
                loadout.tick(nowWall)
                uiTick = nowWall

                val w = loadout.current
                if (!triggerHeld && bloomNorm > 0f && w.maxBloomNorm > 0f && w.bloomRecoveryMs > 0L) {
                    val decay = w.maxBloomNorm * (dtMs.toFloat() / w.bloomRecoveryMs.toFloat())
                    bloomNorm = (bloomNorm - decay).coerceAtLeast(0f)
                }
            }
        }
    }

    // Reconciliación con el estado autoritativo del Host
    LaunchedEffect(me?.alive, me?.ammoByWeapon, me?.reloading) {
        val curMe = latestMe ?: return@LaunchedEffect
        val now = System.currentTimeMillis()
        if (!wasAlive && curMe.alive) {
            loadout.refillAll()
            adsActive = false
            bloomNorm = 0f
            triggerHeld = false
            autoJob?.cancel()
            autoJob = null
        }
        wasAlive = curMe.alive

        if (!loadout.isReloading() && !triggerHeld && (now - lastLocalActionMs) > 700L && curMe.ammoByWeapon.isNotEmpty()) {
            if (curMe.ammoByWeapon != loadout.ammoSnapshot()) {
                loadout.syncFrom(curMe.ammoByWeapon)
            }
        }
    }

    // Zoom suave ADS únicamente para el Rifle
    LaunchedEffect(cameraRef, currentWeapon, adsActive) {
        val cam = cameraRef ?: return@LaunchedEffect
        val zoomState = cam.cameraInfo.zoomState.value
        val minZ = zoomState?.minZoomRatio ?: 1.0f
        val maxZ = zoomState?.maxZoomRatio ?: 1.0f
        val currentZ = (zoomState?.zoomRatio ?: 1.0f).coerceIn(minZ, maxZ)
        val targetZ = if (currentWeapon == Weapon.RIFLE && adsActive) {
            currentWeapon.adsZoomRatio.coerceIn(minZ, maxZ)
        } else {
            1.0f.coerceIn(minZ, maxZ)
        }
        if (kotlin.math.abs(currentZ - targetZ) < 0.01f) {
            cam.cameraControl.setZoomRatio(targetZ)
            return@LaunchedEffect
        }
        val anim = Animatable(currentZ)
        anim.animateTo(targetZ, animationSpec = tween(durationMillis = 220)) {
            cam.cameraControl.setZoomRatio(value.coerceIn(minZ, maxZ))
        }
    }

    // Eventos de impacto desde el servidor
    LaunchedEffect(hitEvents) {
        hitEvents.collect { ev ->
            val myId = latestMyPlayerId
            if (ev.shooterId == myId) {
                val isHead = ev.hitZone == HitZone.HEAD
                lastHitWasHeadshot = isHead
                showHitMarker = true
                hitMarkerJob?.cancel()
                hitMarkerJob = scope.launch {
                    delay(180L)
                    showHitMarker = false
                }
                val baseTxt = if (isHead) "CABEZA -${ev.damage}" else "-${ev.damage}"
                val pelletsTxt = if (ev.pelletsHit > 1) " ×${ev.pelletsHit}" else ""
                val popup = DamagePopup(
                    id = nextPopupId++,
                    text = "$baseTxt$pelletsTxt",
                    color = if (isHead) Tac.Crit else Tac.Text
                )
                popups.add(popup)
                if (popups.size > 4) popups.removeAt(0)
                feedback.onHitConfirmed(isHead)
            }
            if (ev.targetId == myId) {
                feedback.onDamaged()
                scope.launch {
                    damageVignetteAnim.snapTo(1f)
                    damageVignetteAnim.animateTo(0f, animationSpec = tween(durationMillis = 500))
                }
            }
        }
    }

    val executor = remember { Executors.newSingleThreadExecutor() }
    val analyzer = remember {
        PoseTargetAnalyzer { lock ->
            latestPose = lock
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            autoJob?.cancel()
            hitMarkerJob?.cancel()
            analyzer.close()
            executor.shutdown()
        }
    }

    fun triggerReload() {
        val now = System.currentTimeMillis()
        if (loadout.startReload(now)) {
            lastLocalActionMs = now
            adsActive = false
            feedback.onReload()
            latestOnReload()
        }
    }

    fun switchWeapon(weapon: Weapon) {
        val now = System.currentTimeMillis()
        if (loadout.switchTo(weapon, now)) {
            lastLocalActionMs = now
            currentWeapon = weapon
            adsActive = false
            bloomNorm = 0f
            triggerHeld = false
            autoJob?.cancel()
            autoJob = null
            feedback.onWeaponSwitch()
            latestOnSwitchWeapon(weapon)
        }
    }

    fun fireOnce() {
        if (latestMe?.alive != true) return
        val now = System.currentTimeMillis()
        val w = loadout.current
        when (loadout.checkFire(now)) {
            WeaponLoadout.FireCheck.EMPTY -> {
                feedback.onEmpty()
                triggerReload()
                return
            }
            WeaponLoadout.FireCheck.SWITCHING,
            WeaponLoadout.FireCheck.RELOADING,
            WeaponLoadout.FireCheck.COOLDOWN -> return
            WeaponLoadout.FireCheck.OK -> Unit
        }

        val remaining = loadout.consumeShot(now)
        lastLocalActionMs = now
        feedback.onShoot(w)

        scope.launch {
            recoilAnim.animateTo(1f, animationSpec = tween(durationMillis = 40))
            recoilAnim.animateTo(0f, animationSpec = tween(durationMillis = 220))
        }

        val deviation = bloomNorm + if (w == Weapon.RIFLE && !adsActive) w.hipDeviationNorm else 0f
        if (w.bloomPerShotNorm > 0f) {
            bloomNorm = (bloomNorm + w.bloomPerShotNorm).coerceAtMost(w.maxBloomNorm)
        }

        val activePose = latestPose?.takeIf { now - it.timestampMs <= 350L }
        if (activePose != null) {
            val eval = activePose.evaluateShot(
                weapon = w,
                deviationNorm = deviation,
                headshotsOnly = latestSnapshot.headshotsOnly
            )
            latestOnShoot(
                w,
                eval,
                activePose.bodyScaleNorm,
                activePose.torsoHue,
                activePose.torsoSat,
                activePose.torsoVal
            )
        } else {
            latestOnShoot(w, ShotEvaluation.MISS, 0f, null, null, null)
        }

        if (remaining == 0) {
            triggerReload()
        }
    }

    fun pressTrigger() {
        if (triggerHeld) return
        triggerHeld = true
        fireOnce()
        if (loadout.current.isAutomatic) {
            autoJob?.cancel()
            autoJob = scope.launch {
                while (isActive && triggerHeld) {
                    delay(loadout.current.fireIntervalMs)
                    if (!triggerHeld) break
                    fireOnce()
                }
            }
        }
    }

    fun releaseTrigger() {
        triggerHeld = false
        autoJob?.cancel()
        autoJob = null
    }

    fun handleSecondaryHardwareButton() {
        val w = loadout.current
        if (w == Weapon.RIFLE && loadout.ammoOf(w) > 0 && !loadout.isReloading()) {
            adsActive = !adsActive
        } else {
            triggerReload()
        }
    }

    // Collector de botones físicos de volumen (VOL+ / VOL-)
    LaunchedEffect(hardwareEvents) {
        hardwareEvents.collect { ev ->
            when (ev) {
                HardwareButtonEvent.FIRE_DOWN -> pressTrigger()
                HardwareButtonEvent.FIRE_UP -> releaseTrigger()
                HardwareButtonEvent.SECONDARY_DOWN -> handleSecondaryHardwareButton()
            }
        }
    }

    // Referencia a uiTick para recomponer estado vivo del loadout
    val now = uiTick
    val isReloading = loadout.isReloading()
    val isSwitching = loadout.isSwitching(now)
    val currentAmmo = loadout.ammoOf(currentWeapon)
    val freshPose = latestPose?.takeIf { now - it.timestampMs <= 350L }
    val (aimedZone, _) = freshPose?.evaluateAim(
        spreadRadiusNorm = currentWeapon.spreadRadiusNorm,
        headshotsOnly = snapshot.headshotsOnly
    ) ?: (HitZone.NONE to 0f)

    val hp = me?.hp ?: 0
    val hpColor = if (hp > 35) Tac.Accent else Tac.Danger
    val lowHpVignette = if (hp in 1..35) 0.25f else 0f
    val vignetteAlpha = max(damageVignetteAnim.value, lowHpVignette)

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        // 1. Cámara trasera 100% limpia (sin siluetas, sin cajas ni esqueletos)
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

        // 2. Retícula táctica dinámica (recoil, bloom, ADS)
        ReticleCanvas(
            weapon = currentWeapon,
            aimedZone = aimedZone,
            recoil = recoilAnim.value,
            bloomNorm = bloomNorm,
            adsActive = adsActive && currentWeapon == Weapon.RIFLE,
            showHitMarker = showHitMarker,
            lastHitWasHeadshot = lastHitWasHeadshot
        )

        // 3. Popups flotantes de daño (arriba-derecha del centro, nunca tapan la cruz)
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            popups.forEach { popup ->
                DamagePopupItem(
                    popup = popup,
                    risePx = with(density) { 28.dp.toPx() },
                    onFinished = { popups.remove(popup) }
                )
            }
        }

        // 4. Viñeta perimetral roja al recibir daño (sin cegar el centro de la mira)
        if (vignetteAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val radius = max(size.width, size.height) * 0.75f
                        drawRect(
                            brush = Brush.radialGradient(
                                0.0f to Color.Transparent,
                                0.55f to Color.Transparent,
                                1.0f to Tac.Danger.copy(alpha = 0.60f * vignetteAlpha),
                                center = Offset(size.width / 2f, size.height / 2f),
                                radius = radius
                            )
                        )
                    }
            )
        }

        // 5. Barra superior táctica
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(Tac.Bg.copy(alpha = 0.67f))
                .border(width = 1.dp, color = Tac.Border)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                HudText(
                    text = "[$myPlayerId] HP $hp",
                    color = hpColor,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                HudText(
                    text = "K ${me?.kills ?: 0}/${snapshot.killLimit}  D ${me?.deaths ?: 0}",
                    color = Tac.Text,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (snapshot.timeLimitSec > 0) {
                        val mm = snapshot.matchRemainingSec / 60
                        val ss = snapshot.matchRemainingSec % 60
                        val clock = String.format(Locale.US, "%02d:%02d", mm, ss)
                        HudText(
                            text = clock,
                            color = if (snapshot.matchRemainingSec <= 30) Tac.Danger else Tac.Crit,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (snapshot.headshotsOnly) {
                        HudText(
                            text = "HEADSHOT",
                            color = Tac.Crit,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .border(1.dp, Tac.Crit)
                                .padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                    if (isHost) {
                        HudText(
                            text = "[FIN]",
                            color = Tac.Danger,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .border(1.dp, Tac.Danger)
                                .clickable { onExitToLobby() }
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            LinearProgressIndicator(
                progress = { (hp / 100f).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(5.dp),
                color = hpColor,
                trackColor = Tac.Border
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                HudText(
                    text = "> ${snapshot.lastEvent}",
                    color = Tac.Text.copy(alpha = 0.88f),
                    fontSize = 10.sp,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(6.dp))
                val volHint = if (currentWeapon == Weapon.RIFLE) {
                    "VOL+ DISPARO | VOL- ZOOM"
                } else {
                    "VOL+ DISPARO | VOL- RECARGA"
                }
                HudText(
                    text = volHint,
                    color = Tac.Muted,
                    fontSize = 9.sp,
                    maxLines = 1
                )
            }

            if (me?.spawnProtected == true && me.alive) {
                HudText(
                    text = "PROTECCIÓN 2s ACTIVA",
                    color = Tac.Accent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .border(1.dp, Tac.Accent)
                        .background(Tac.Accent.copy(alpha = 0.14f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }

            if (!warningText.isNullOrBlank()) {
                HudText(
                    text = "ALERTA SENSOR: $warningText",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Tac.Danger.copy(alpha = 0.85f))
                        .border(1.dp, Color.White)
                        .padding(6.dp)
                )
            }
        }

        // 6. Overlay de eliminado / respawn
        if (me != null && !me.alive) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Tac.Bg.copy(alpha = 0.72f)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .background(Tac.Panel)
                        .border(1.dp, Tac.Danger)
                        .padding(horizontal = 28.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    HudText(
                        text = "ELIMINADO",
                        color = Tac.Danger,
                        fontWeight = FontWeight.Bold,
                        fontSize = 28.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    HudText(
                        text = "Reaparición en ${me.respawnInSec}s...",
                        color = Tac.Text,
                        fontSize = 14.sp
                    )
                }
            }
        }

        // 7. Controles inferiores: Selector de armas + Panel equipado + ADS / Recarga / FIRE
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(Tac.Bg.copy(alpha = 0.74f))
                .border(width = 1.dp, color = Tac.Border)
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Selector de arsenal con ícono (sin tintar, listo para PNGs a color), nombre limpio y munición propia
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Weapon.entries.forEach { w ->
                    val selected = w == currentWeapon
                    val wAmmo = loadout.ammoOf(w)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .background(if (selected) Tac.Accent.copy(alpha = 0.15f) else Tac.Panel)
                            .border(1.dp, if (selected) Tac.Accent else Tac.Border)
                            .clickable { switchWeapon(w) }
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Image(
                            painter = painterResource(id = w.iconRes),
                            contentDescription = w.displayName,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(26.dp)
                        )
                        HudText(
                            text = w.displayName,
                            color = if (selected) Tac.Accent else Tac.Text,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        HudText(
                            text = "$wAmmo/${w.magSize}",
                            color = if (wAmmo == 0) Tac.Danger else Tac.Muted,
                            fontSize = 9.sp,
                            maxLines = 1
                        )
                    }
                }
            }

            // Panel inferior del arma equipada + acciones + gatillo
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Image(
                        painter = painterResource(id = currentWeapon.iconRes),
                        contentDescription = currentWeapon.displayName,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(width = 56.dp, height = 44.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        HudText(
                            text = currentWeapon.displayName.uppercase(),
                            color = Tac.Text,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                        val ammoColor = when {
                            isReloading -> Tac.Crit
                            currentAmmo <= (currentWeapon.magSize / 4).coerceAtLeast(1) -> Tac.Danger
                            else -> Tac.Accent
                        }
                        HudText(
                            text = when {
                                isSwitching -> "CAMBIANDO..."
                                isReloading -> "RECARGANDO..."
                                else -> "$currentAmmo / ${currentWeapon.magSize}"
                            },
                            color = ammoColor,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                        if (isReloading) {
                            LinearProgressIndicator(
                                progress = { loadout.reloadProgress(now) },
                                modifier = Modifier.width(100.dp).height(4.dp),
                                color = Tac.Crit,
                                trackColor = Tac.Border
                            )
                        } else if (aimedZone != HitZone.NONE) {
                            val zoneTxt = when (aimedZone) {
                                HitZone.HEAD -> "EN MIRA: CABEZA (x2)"
                                HitZone.TORSO -> "EN MIRA: TORSO"
                                else -> "EN MIRA: EXTREMIDAD"
                            }
                            HudText(
                                text = zoneTxt,
                                color = if (aimedZone == HitZone.HEAD) Tac.Crit else Tac.Accent,
                                fontSize = 10.sp
                            )
                        }
                    }
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalAlignment = Alignment.End,
                    modifier = Modifier.padding(end = 8.dp)
                ) {
                    if (currentWeapon == Weapon.RIFLE) {
                        Box(
                            modifier = Modifier
                                .background(if (adsActive) Tac.Accent.copy(alpha = 0.22f) else Tac.Panel)
                                .border(1.dp, if (adsActive) Tac.Accent else Tac.Border)
                                .clickable { adsActive = !adsActive }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            HudText(
                                text = if (adsActive) "ADS 2.2x" else "ADS 1.0x",
                                color = if (adsActive) Tac.Accent else Tac.Text,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    val canReload = !isReloading && !isSwitching && currentAmmo < currentWeapon.magSize
                    Box(
                        modifier = Modifier
                            .background(if (canReload) Tac.Panel else Tac.Bg)
                            .border(1.dp, if (canReload) Tac.Border else Tac.Border.copy(alpha = 0.4f))
                            .clickable(enabled = canReload) { triggerReload() }
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        HudText(
                            text = "RECARGAR",
                            color = if (canReload) Tac.Text else Tac.Muted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(84.dp)
                        .clip(CircleShape)
                        .background(if (me?.alive == true) Tac.Danger else Color(0xFF2B3138))
                        .border(2.dp, if (me?.alive == true) Color.White else Tac.Border, CircleShape)
                        .pointerInput(me?.alive) {
                            detectTapGestures(
                                onPress = {
                                    pressTrigger()
                                    try {
                                        tryAwaitRelease()
                                    } finally {
                                        releaseTrigger()
                                    }
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    HudText(
                        text = "FIRE",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun DamagePopupItem(
    popup: DamagePopup,
    risePx: Float,
    onFinished: () -> Unit
) {
    val progress = remember(popup.id) { Animatable(0f) }
    LaunchedEffect(popup.id) {
        progress.animateTo(1f, animationSpec = tween(durationMillis = 450))
        onFinished()
    }
    val offsetY = (-46f - risePx * progress.value).roundToInt()
    HudText(
        text = popup.text,
        color = popup.color,
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp,
        modifier = Modifier
            .offset { IntOffset(x = 76, y = offsetY) }
            .alpha(1f - progress.value)
    )
}
