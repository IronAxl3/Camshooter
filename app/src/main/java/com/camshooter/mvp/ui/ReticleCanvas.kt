package com.camshooter.mvp.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import com.camshooter.mvp.model.HitZone
import com.camshooter.mvp.model.Weapon
import kotlin.math.min

@Composable
fun ReticleCanvas(
    weapon: Weapon,
    aimedZone: String,
    showHitMarker: Boolean,
    lastHitWasHeadshot: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val baseColor = when (aimedZone) {
            HitZone.HEAD -> Color(0xFFFFD166)
            HitZone.TORSO, HitZone.LIMB -> Color(0xFF00FF88)
            else -> Color(0xFFE6EDF3)
        }
        val stroke = 3f

        when (weapon) {
            Weapon.PISTOL -> {
                val gap = 14f
                val len = 26f
                drawLine(baseColor, Offset(cx - gap - len, cy), Offset(cx - gap, cy), stroke)
                drawLine(baseColor, Offset(cx + gap, cy), Offset(cx + gap + len, cy), stroke)
                drawLine(baseColor, Offset(cx, cy - gap - len), Offset(cx, cy - gap), stroke)
                drawLine(baseColor, Offset(cx, cy + gap), Offset(cx, cy + gap + len), stroke)
                drawCircle(baseColor, radius = 4f, center = Offset(cx, cy))
            }

            Weapon.SHOTGUN -> {
                val r = min(size.width, size.height) * weapon.spreadRadiusNorm
                drawCircle(
                    color = baseColor.copy(alpha = 0.85f),
                    radius = r,
                    center = Offset(cx, cy),
                    style = Stroke(width = 3.5f)
                )
                drawCircle(baseColor, radius = 5f, center = Offset(cx, cy))
            }

            Weapon.SMG -> {
                val r = min(size.width, size.height) * weapon.spreadRadiusNorm * 0.9f
                drawCircle(
                    color = baseColor.copy(alpha = 0.60f),
                    radius = r,
                    center = Offset(cx, cy),
                    style = Stroke(width = 2.5f)
                )
                val gap = 10f
                val len = 20f
                drawLine(baseColor, Offset(cx - gap - len, cy), Offset(cx - gap, cy), stroke)
                drawLine(baseColor, Offset(cx + gap, cy), Offset(cx + gap + len, cy), stroke)
                drawLine(baseColor, Offset(cx, cy - gap - len), Offset(cx, cy - gap), stroke)
                drawLine(baseColor, Offset(cx, cy + gap), Offset(cx, cy + gap + len), stroke)
            }

            Weapon.RIFLE -> {
                val scopeR = min(size.width, size.height) * 0.24f
                drawCircle(
                    color = baseColor.copy(alpha = 0.75f),
                    radius = scopeR,
                    center = Offset(cx, cy),
                    style = Stroke(width = 2.5f)
                )
                drawLine(baseColor.copy(alpha = 0.7f), Offset(cx - scopeR, cy), Offset(cx + scopeR, cy), 1.8f)
                drawLine(baseColor.copy(alpha = 0.7f), Offset(cx, cy - scopeR), Offset(cx, cy + scopeR), 1.8f)
                drawCircle(Color(0xFFFF3B30), radius = 4.5f, center = Offset(cx, cy))
            }
        }

        if (showHitMarker) {
            val hmColor = if (lastHitWasHeadshot) Color(0xFFFFD166) else Color(0xFFFF3B30)
            val d1 = 14f
            val d2 = if (lastHitWasHeadshot) 42f else 34f
            drawLine(hmColor, Offset(cx - d2, cy - d2), Offset(cx - d1, cy - d1), 5.5f)
            drawLine(hmColor, Offset(cx + d1, cy - d1), Offset(cx + d2, cy - d2), 5.5f)
            drawLine(hmColor, Offset(cx - d2, cy + d2), Offset(cx - d1, cy + d1), 5.5f)
            drawLine(hmColor, Offset(cx + d1, cy + d1), Offset(cx + d2, cy + d2), 5.5f)
        }
    }
}
