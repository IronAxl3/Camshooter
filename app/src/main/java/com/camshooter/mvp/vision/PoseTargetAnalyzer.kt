package com.camshooter.mvp.vision

import android.graphics.Color as AndroidColor
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.camshooter.mvp.model.HitZone
import com.camshooter.mvp.model.Weapon
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.pose.Pose
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.PoseLandmark
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

data class Pt(val x: Float, val y: Float)

data class ShotEvaluation(
    val primaryZone: String,
    val accuracy: Float,
    val pelletZones: List<String>,
    val pelletsHit: Int
) {
    companion object {
        val MISS = ShotEvaluation(
            primaryZone = HitZone.NONE,
            accuracy = 0f,
            pelletZones = listOf(HitZone.NONE),
            pelletsHit = 0
        )
    }
}

data class PoseTargetLock(
    val headCenter: Pt?,
    val headRadiusNorm: Float,
    val torsoPolygon: List<Pt>,
    val limbSegments: List<Pair<Pt, Pt>>,
    val limbRadiusNorm: Float,
    val bodyScaleNorm: Float,
    val torsoHue: Float?,
    val torsoSat: Float?,
    val torsoVal: Float?,
    val timestampMs: Long
) {
    fun evaluateAim(
        spreadRadiusNorm: Float,
        headshotsOnly: Boolean
    ): Pair<String, Float> = evaluateAimAt(Pt(0.5f, 0.5f), spreadRadiusNorm, headshotsOnly)

    fun evaluateAimAt(
        aim: Pt,
        toleranceNorm: Float,
        headshotsOnly: Boolean
    ): Pair<String, Float> {
        // 1. Prioridad a la cabeza (critico x2)
        headCenter?.let { hc ->
            val d = hypot(aim.x - hc.x, aim.y - hc.y)
            val effectiveR = headRadiusNorm + toleranceNorm
            if (d <= effectiveR) {
                val acc = (1.0f - (d / (effectiveR * 1.35f))).coerceIn(0.55f, 1.0f)
                return HitZone.HEAD to acc
            }
        }

        if (headshotsOnly) return HitZone.NONE to 0f

        // 2. Torso (poligono hombros-caderas)
        if (torsoPolygon.size >= 3) {
            if (isPointInPolygon(aim, torsoPolygon)) {
                return HitZone.TORSO to 1.0f
            }
            val edgeDist = minDistanceToPolygonEdges(aim, torsoPolygon)
            if (edgeDist <= toleranceNorm) {
                val acc = (1.0f - (edgeDist / (toleranceNorm * 1.4f))).coerceIn(0.50f, 0.95f)
                return HitZone.TORSO to acc
            }
        }

        // 3. Extremidades (capsulas entre articulaciones)
        val limbTol = limbRadiusNorm + toleranceNorm
        var bestLimbDist = Float.MAX_VALUE
        for ((a, b) in limbSegments) {
            val d = distancePointToSegment(aim, a, b)
            if (d < bestLimbDist) bestLimbDist = d
        }
        if (bestLimbDist <= limbTol) {
            val acc = (1.0f - (bestLimbDist / (limbTol * 1.4f))).coerceIn(0.45f, 0.90f)
            return HitZone.LIMB to acc
        }

        return HitZone.NONE to 0f
    }

    /**
     * Evalúa un punto exacto sobre las hitboxes anatómicas sin tolerancia adicional.
     * Usado para cada perdigón individual de la Escopeta.
     */
    fun zoneAtPoint(p: Pt, headshotsOnly: Boolean): String {
        headCenter?.let { hc ->
            if (hypot(p.x - hc.x, p.y - hc.y) <= headRadiusNorm) {
                return HitZone.HEAD
            }
        }
        if (headshotsOnly) return HitZone.NONE

        if (torsoPolygon.size >= 3 && isPointInPolygon(p, torsoPolygon)) {
            return HitZone.TORSO
        }

        for ((a, b) in limbSegments) {
            if (distancePointToSegment(p, a, b) <= limbRadiusNorm) {
                return HitZone.LIMB
            }
        }

        return HitZone.NONE
    }

    /**
     * Evalúa un disparo completo:
     * - Multi-perdigón (Escopeta): patrón en espiral áurea con leve jitter dentro del cono.
     * - Proyectil único: aplica desvío aleatorio uniforme por bloom / disparo desde cadera.
     */
    fun evaluateShot(
        weapon: Weapon,
        deviationNorm: Float,
        headshotsOnly: Boolean,
        rng: Random = Random.Default
    ): ShotEvaluation {
        val center = Pt(0.5f, 0.5f)
        if (weapon.pelletCount > 1) {
            val n = weapon.pelletCount
            val rot = rng.nextFloat() * (2.0 * PI).toFloat()
            val goldenAngle = 2.39996f
            val zones = ArrayList<String>(n)
            for (i in 0 until n) {
                val angle = i * goldenAngle + rot
                val jitter = 0.85f + rng.nextFloat() * 0.30f
                val r = weapon.spreadRadiusNorm * sqrt((i + 0.5f) / n.toFloat()) * jitter
                val px = (center.x + cos(angle) * r).coerceIn(0f, 1f)
                val py = (center.y + sin(angle) * r).coerceIn(0f, 1f)
                zones.add(zoneAtPoint(Pt(px, py), headshotsOnly))
            }
            val hits = zones.count { it != HitZone.NONE }
            val primary = when {
                zones.contains(HitZone.HEAD) -> HitZone.HEAD
                zones.contains(HitZone.TORSO) -> HitZone.TORSO
                zones.contains(HitZone.LIMB) -> HitZone.LIMB
                else -> HitZone.NONE
            }
            return ShotEvaluation(
                primaryZone = primary,
                accuracy = hits.toFloat() / n.toFloat(),
                pelletZones = zones,
                pelletsHit = hits
            )
        }

        val aim = if (deviationNorm > 0f) {
            val angle = rng.nextFloat() * (2.0 * PI).toFloat()
            val r = deviationNorm * sqrt(rng.nextFloat())
            Pt(
                x = (center.x + cos(angle) * r).coerceIn(0f, 1f),
                y = (center.y + sin(angle) * r).coerceIn(0f, 1f)
            )
        } else {
            center
        }

        val (zone, acc) = evaluateAimAt(aim, weapon.spreadRadiusNorm, headshotsOnly)
        return ShotEvaluation(
            primaryZone = zone,
            accuracy = acc,
            pelletZones = listOf(zone),
            pelletsHit = if (zone != HitZone.NONE) 1 else 0
        )
    }

    companion object {
        private fun isPointInPolygon(p: Pt, poly: List<Pt>): Boolean {
            var inside = false
            var j = poly.lastIndex
            for (i in poly.indices) {
                val pi = poly[i]
                val pj = poly[j]
                val intersect = ((pi.y > p.y) != (pj.y > p.y)) &&
                    (p.x < (pj.x - pi.x) * (p.y - pi.y) / ((pj.y - pi.y).takeIf { abs(it) > 1e-6f } ?: 1e-6f) + pi.x)
                if (intersect) inside = !inside
                j = i
            }
            return inside
        }

        private fun minDistanceToPolygonEdges(p: Pt, poly: List<Pt>): Float {
            var best = Float.MAX_VALUE
            for (i in poly.indices) {
                val a = poly[i]
                val b = poly[(i + 1) % poly.size]
                val d = distancePointToSegment(p, a, b)
                if (d < best) best = d
            }
            return best
        }

        private fun distancePointToSegment(p: Pt, a: Pt, b: Pt): Float {
            val dx = b.x - a.x
            val dy = b.y - a.y
            val lenSq = dx * dx + dy * dy
            if (lenSq < 1e-7f) return hypot(p.x - a.x, p.y - a.y)
            val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq).coerceIn(0f, 1f)
            val projX = a.x + t * dx
            val projY = a.y + t * dy
            return hypot(p.x - projX, p.y - projY)
        }
    }
}

class PoseTargetAnalyzer(
    private val onPoseUpdated: (PoseTargetLock?) -> Unit
) : ImageAnalysis.Analyzer {

    private val detector = PoseDetection.getClient(
        PoseDetectorOptions.Builder()
            .setDetectorMode(PoseDetectorOptions.STREAM_MODE)
            .build()
    )

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {
        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            imageProxy.close()
            return
        }

        val rotation = imageProxy.imageInfo.rotationDegrees
        val inputImage = InputImage.fromMediaImage(mediaImage, rotation)
        val rotW = if (rotation == 90 || rotation == 270) imageProxy.height.toFloat() else imageProxy.width.toFloat()
        val rotH = if (rotation == 90 || rotation == 270) imageProxy.width.toFloat() else imageProxy.height.toFloat()

        detector.process(inputImage)
            .addOnSuccessListener { pose ->
                val lock = buildLockFromPose(pose, imageProxy, rotW, rotH, rotation)
                onPoseUpdated(lock)
            }
            .addOnFailureListener {
                onPoseUpdated(null)
            }
            .addOnCompleteListener {
                imageProxy.close()
            }
    }

    private fun buildLockFromPose(
        pose: Pose,
        imageProxy: ImageProxy,
        rotW: Float,
        rotH: Float,
        rotation: Int
    ): PoseTargetLock? {
        fun lm(type: Int, minConf: Float = 0.45f): Pt? {
            val p = pose.getPoseLandmark(type) ?: return null
            if (p.inFrameLikelihood < minConf) return null
            return Pt(p.position.x / rotW, p.position.y / rotH)
        }

        val nose = lm(PoseLandmark.NOSE, 0.40f)
        val lEye = lm(PoseLandmark.LEFT_EYE, 0.40f)
        val rEye = lm(PoseLandmark.RIGHT_EYE, 0.40f)
        val lEar = lm(PoseLandmark.LEFT_EAR, 0.35f)
        val rEar = lm(PoseLandmark.RIGHT_EAR, 0.35f)
        val lSh = lm(PoseLandmark.LEFT_SHOULDER, 0.45f)
        val rSh = lm(PoseLandmark.RIGHT_SHOULDER, 0.45f)
        val lHip = lm(PoseLandmark.LEFT_HIP, 0.35f)
        val rHip = lm(PoseLandmark.RIGHT_HIP, 0.35f)

        val headPoints = listOfNotNull(nose, lEye, rEye, lEar, rEar)
        if (headPoints.isEmpty() && (lSh == null || rSh == null)) {
            return null
        }

        val shoulderWidth = if (lSh != null && rSh != null) {
            hypot(lSh.x - rSh.x, lSh.y - rSh.y)
        } else {
            0.20f
        }

        // Cabeza
        val headCenter = if (headPoints.isNotEmpty()) {
            Pt(
                x = headPoints.map { it.x }.average().toFloat(),
                y = headPoints.map { it.y }.average().toFloat()
            )
        } else null

        val earSpan = if (lEar != null && rEar != null) hypot(lEar.x - rEar.x, lEar.y - rEar.y) else 0f
        val headRadius = max(earSpan * 0.65f, shoulderWidth * 0.34f).coerceIn(0.032f, 0.19f)

        // Torso (con extrapolacion si las caderas estan detras de un muro/mesa)
        val torsoPoly: List<Pt> = if (lSh != null && rSh != null) {
            val estTorsoH = (shoulderWidth * 1.35f).coerceIn(0.10f, 0.55f)
            val botLeft = lHip ?: Pt(lSh.x, (lSh.y + estTorsoH).coerceAtMost(0.99f))
            val botRight = rHip ?: Pt(rSh.x, (rSh.y + estTorsoH).coerceAtMost(0.99f))
            // Orden convexo: hombro izq -> hombro der -> cadera der -> cadera izq
            listOf(lSh, rSh, botRight, botLeft)
        } else {
            emptyList()
        }

        // Extremidades visibles
        val lElbow = lm(PoseLandmark.LEFT_ELBOW, 0.40f)
        val rElbow = lm(PoseLandmark.RIGHT_ELBOW, 0.40f)
        val lWrist = lm(PoseLandmark.LEFT_WRIST, 0.40f)
        val rWrist = lm(PoseLandmark.RIGHT_WRIST, 0.40f)
        val lKnee = lm(PoseLandmark.LEFT_KNEE, 0.40f)
        val rKnee = lm(PoseLandmark.RIGHT_KNEE, 0.40f)

        val limbs = mutableListOf<Pair<Pt, Pt>>()
        if (lSh != null && lElbow != null) limbs.add(lSh to lElbow)
        if (lElbow != null && lWrist != null) limbs.add(lElbow to lWrist)
        if (rSh != null && rElbow != null) limbs.add(rSh to rElbow)
        if (rElbow != null && rWrist != null) limbs.add(rElbow to rWrist)
        if (lHip != null && lKnee != null) limbs.add(lHip to lKnee)
        if (rHip != null && rKnee != null) limbs.add(rHip to rKnee)

        val limbRadius = (shoulderWidth * 0.18f).coerceIn(0.018f, 0.08f)

        // Muestreo rapido de color HSV en el centro del torso (para identificar jugadores en salas de 3+)
        val torsoColorHsv = if (torsoPoly.size == 4) {
            val cx = torsoPoly.map { it.x }.average().toFloat()
            val cy = torsoPoly.map { it.y }.average().toFloat()
            sampleTorsoHsv(imageProxy, cx, cy, rotation)
        } else null

        return PoseTargetLock(
            headCenter = headCenter,
            headRadiusNorm = headRadius,
            torsoPolygon = torsoPoly,
            limbSegments = limbs,
            limbRadiusNorm = limbRadius,
            bodyScaleNorm = shoulderWidth.coerceIn(0.05f, 0.75f),
            torsoHue = torsoColorHsv?.get(0),
            torsoSat = torsoColorHsv?.get(1),
            torsoVal = torsoColorHsv?.get(2),
            timestampMs = System.currentTimeMillis()
        )
    }

    private fun sampleTorsoHsv(
        imageProxy: ImageProxy,
        nx: Float,
        ny: Float,
        rotation: Int
    ): FloatArray? {
        return runCatching {
            val planes = imageProxy.planes
            if (planes.size < 3) return null

            val rawW = imageProxy.width
            val rawH = imageProxy.height
            val yPlane = planes[0]
            val uPlane = planes[1]
            val vPlane = planes[2]

            val yBuf = yPlane.buffer
            val uBuf = uPlane.buffer
            val vBuf = vPlane.buffer

            var sumR = 0
            var sumG = 0
            var sumB = 0
            var count = 0

            val offsets = floatArrayOf(-0.025f, 0f, 0.025f)
            for (ox in offsets) {
                for (oy in offsets) {
                    val sxNorm = (nx + ox).coerceIn(0.02f, 0.98f)
                    val syNorm = (ny + oy).coerceIn(0.02f, 0.98f)

                    val (rawX, rawY) = when (rotation) {
                        90 -> (syNorm * (rawW - 1)).toInt() to ((1f - sxNorm) * (rawH - 1)).toInt()
                        180 -> ((1f - sxNorm) * (rawW - 1)).toInt() to ((1f - syNorm) * (rawH - 1)).toInt()
                        270 -> ((1f - syNorm) * (rawW - 1)).toInt() to (sxNorm * (rawH - 1)).toInt()
                        else -> (sxNorm * (rawW - 1)).toInt() to (syNorm * (rawH - 1)).toInt()
                    }

                    val cx = rawX.coerceIn(0, rawW - 1)
                    val cy = rawY.coerceIn(0, rawH - 1)

                    val yIdx = cy * yPlane.rowStride + cx * yPlane.pixelStride
                    val uvX = cx / 2
                    val uvY = cy / 2
                    val uIdx = uvY * uPlane.rowStride + uvX * uPlane.pixelStride
                    val vIdx = uvY * vPlane.rowStride + uvX * vPlane.pixelStride

                    if (yIdx < yBuf.limit() && uIdx < uBuf.limit() && vIdx < vBuf.limit()) {
                        val yVal = (yBuf.get(yIdx).toInt() and 0xFF)
                        val uVal = (uBuf.get(uIdx).toInt() and 0xFF) - 128
                        val vVal = (vBuf.get(vIdx).toInt() and 0xFF) - 128

                        val r = (yVal + 1.370705f * vVal).toInt().coerceIn(0, 255)
                        val g = (yVal - 0.337633f * uVal - 0.698001f * vVal).toInt().coerceIn(0, 255)
                        val b = (yVal + 1.732446f * uVal).toInt().coerceIn(0, 255)

                        sumR += r
                        sumG += g
                        sumB += b
                        count += 1
                    }
                }
            }

            if (count == 0) return null
            val hsv = FloatArray(3)
            AndroidColor.RGBToHSV(sumR / count, sumG / count, sumB / count, hsv)
            hsv
        }.getOrNull()
    }

    fun close() {
        detector.close()
    }
}
