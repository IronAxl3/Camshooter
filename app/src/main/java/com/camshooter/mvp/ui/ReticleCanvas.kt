package com.camshooter.mvp.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.camshooter.mvp.model.HitZone
import com.camshooter.mvp.model.Weapon
import kotlin.math.min

private fun DrawScope.outlinedLine(
    color: Color,
    start: Offset,
    end: Offset,
    strokeWidth: Float,
    outlineWidthExtra: Float = 3f
) {
    val outline = Color.Black.copy(alpha = 0.65f)
    drawLine(outline, start, end, strokeWidth = strokeWidth + outlineWidthExtra, cap = StrokeCap.Round)
    drawLine(color, start, end, strokeWidth = strokeWidth, cap = StrokeCap.Round)
}

private fun DrawScope.outlinedCircleStroke(
    color: Color,
    radius: Float,
    center: Offset,
    strokeWidth: Float,
    outlineWidthExtra: Float = 3f
) {
    val outline = Color.Black.copy(alpha = 0.65f)
    drawCircle(outline, radius = radius, center = center, style = Stroke(width = strokeWidth + outlineWidthExtra))
    drawCircle(color, radius = radius, center = center, style = Stroke(width = strokeWidth))
}

private fun DrawScope.outlinedDot(
    color: Color,
    radius: Float,
    center: Offset
) {
    drawCircle(Color.Black.copy(alpha = 0.70f), radius = radius + 2f, center = center)
    drawCircle(color, radius = radius, center = center)
}

@Composable
fun ReticleCanvas(
    weapon: Weapon,
    aimedZone: String,
    recoil: Float,
    bloomNorm: Float,
    adsActive: Boolean,
    showHitMarker: Boolean,
    lastHitWasHeadshot: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val minDim = min(size.width, size.height)
        val kickPx = recoil * weapon.recoilKickDp.dp.toPx()
        val cx = size.width / 2f
        val cy = (size.height / 2f) - kickPx
        val center = Offset(cx, cy)
        val expand = 1f + 0.35f * recoil

        val baseColor = when (aimedZone) {
            HitZone.HEAD -> Tac.Crit
            HitZone.TORSO, HitZone.LIMB -> Tac.Accent
            else -> Tac.Text
        }

        when (weapon) {
            Weapon.PISTOL -> {
                val gap = 14f * expand
                val len = 24f
                val stroke = 3f
                outlinedLine(baseColor, Offset(cx - gap - len, cy), Offset(cx - gap, cy), stroke)
                outlinedLine(baseColor, Offset(cx + gap, cy), Offset(cx + gap + len, cy), stroke)
                outlinedLine(baseColor, Offset(cx, cy - gap - len), Offset(cx, cy - gap), stroke)
                outlinedLine(baseColor, Offset(cx, cy + gap), Offset(cx, cy + gap + len), stroke)
                outlinedDot(baseColor, radius = 3.8f, center = center)
            }

            Weapon.SHOTGUN -> {
                val r = minDim * weapon.spreadRadiusNorm * (1f + 0.14f * recoil)
                outlinedCircleStroke(
                    color = baseColor.copy(alpha = 0.90f),
                    radius = r,
                    center = center,
                    strokeWidth = 3.2f
                )
                // Pequeñas marcas cardinales para lectura rápida bajo el sol
                val tick = 10f
                outlinedLine(baseColor, Offset(cx - r - tick, cy), Offset(cx - r + tick * 0.4f, cy), 2.5f)
                outlinedLine(baseColor, Offset(cx + r - tick * 0.4f, cy), Offset(cx + r + tick, cy), 2.5f)
                outlinedLine(baseColor, Offset(cx, cy - r - tick), Offset(cx, cy - r + tick * 0.4f), 2.5f)
                outlinedLine(baseColor, Offset(cx, cy + r - tick * 0.4f), Offset(cx, cy + r + tick), 2.5f)
                outlinedDot(baseColor, radius = 4.2f, center = center)
            }

            Weapon.SMG -> {
                val bloomPx = bloomNorm * minDim
                val circleR = (minDim * weapon.spreadRadiusNorm * 0.72f + bloomPx * 0.55f) * expand
                drawCircle(
                    color = baseColor.copy(alpha = 0.45f),
                    radius = circleR,
                    center = center,
                    style = Stroke(width = 2f)
                )
                val gap = (10f + bloomPx * 0.65f) * expand
                val len = 18f
                val stroke = 2.8f
                outlinedLine(baseColor, Offset(cx - gap - len, cy), Offset(cx - gap, cy), stroke)
                outlinedLine(baseColor, Offset(cx + gap, cy), Offset(cx + gap + len, cy), stroke)
                outlinedLine(baseColor, Offset(cx, cy - gap - len), Offset(cx, cy - gap), stroke)
                outlinedLine(baseColor, Offset(cx, cy + gap), Offset(cx, cy + gap + len), stroke)
                outlinedDot(baseColor, radius = 3.2f, center = center)
            }

            Weapon.RIFLE -> {
                if (adsActive) {
                    val scopeR = minDim * 0.32f
                    val maskPath = Path().apply {
                        fillType = PathFillType.EvenOdd
                        addRect(Rect(0f, 0f, size.width, size.height))
                        addOval(Rect(cx - scopeR, cy - scopeR, cx + scopeR, cy + scopeR))
                    }
                    drawPath(maskPath, color = Color.Black.copy(alpha = 0.35f))

                    outlinedCircleStroke(
                        color = baseColor.copy(alpha = 0.90f),
                        radius = scopeR,
                        center = center,
                        strokeWidth = 3f
                    )
                    outlinedLine(
                        color = baseColor.copy(alpha = 0.85f),
                        start = Offset(cx - scopeR, cy),
                        end = Offset(cx + scopeR, cy),
                        strokeWidth = 1.8f,
                        outlineWidthExtra = 2f
                    )
                    outlinedLine(
                        color = baseColor.copy(alpha = 0.85f),
                        start = Offset(cx, cy - scopeR),
                        end = Offset(cx, cy + scopeR),
                        strokeWidth = 1.8f,
                        outlineWidthExtra = 2f
                    )
                    // Mil-dots
                    val step = scopeR * 0.22f
                    for (i in 1..3) {
                        val d = i * step
                        val tick = if (i == 2) 10f else 6f
                        outlinedLine(baseColor, Offset(cx - d, cy - tick), Offset(cx - d, cy + tick), 1.6f, 2f)
                        outlinedLine(baseColor, Offset(cx + d, cy - tick), Offset(cx + d, cy + tick), 1.6f, 2f)
                        outlinedLine(baseColor, Offset(cx - tick, cy - d), Offset(cx + tick, cy - d), 1.6f, 2f)
                        outlinedLine(baseColor, Offset(cx - tick, cy + d), Offset(cx + tick, cy + d), 1.6f, 2f)
                    }
                    outlinedDot(Tac.Danger, radius = 4.5f, center = center)
                } else {
                    // Disparo desde cadera: cruz compacta sin zoom forzado
                    val gap = 18f * expand
                    val len = 18f
                    val stroke = 2.8f
                    outlinedLine(baseColor, Offset(cx - gap - len, cy), Offset(cx - gap, cy), stroke)
                    outlinedLine(baseColor, Offset(cx + gap, cy), Offset(cx + gap + len, cy), stroke)
                    outlinedLine(baseColor, Offset(cx, cy - gap - len), Offset(cx, cy - gap), stroke)
                    outlinedLine(baseColor, Offset(cx, cy + gap), Offset(cx, cy + gap + len), stroke)
                    outlinedDot(Tac.Danger.copy(alpha = 0.9f), radius = 3.5f, center = center)
                }
            }
        }

        if (showHitMarker) {
            val hmColor = if (lastHitWasHeadshot) Tac.Crit else Tac.Danger
            val d1 = 14f
            val d2 = if (lastHitWasHeadshot) 44f else 34f
            val w = if (lastHitWasHeadshot) 6f else 5f
            outlinedLine(hmColor, Offset(cx - d2, cy - d2), Offset(cx - d1, cy - d1), w, 3.5f)
            outlinedLine(hmColor, Offset(cx + d1, cy - d1), Offset(cx + d2, cy - d2), w, 3.5f)
            outlinedLine(hmColor, Offset(cx - d2, cy + d2), Offset(cx - d1, cy + d1), w, 3.5f)
            outlinedLine(hmColor, Offset(cx + d1, cy + d1), Offset(cx + d2, cy + d2), w, 3.5f)
        }
    }
}
