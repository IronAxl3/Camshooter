package com.camshooter.mvp.model

import kotlin.math.abs
import kotlin.math.min

enum class ShirtColor(
    val id: String,
    val label: String,
    val previewHex: Long,
    val refHue: Float,
    val isAchromatic: Boolean,
    val refVal: Float
) {
    BLACK("BLACK", "Negro", 0xFF1F242A, 0f, true, 0.15f),
    WHITE("WHITE", "Blanco", 0xFFEDF2F7, 0f, true, 0.90f),
    RED("RED", "Rojo", 0xFFE53935, 0f, false, 0.65f),
    BLUE("BLUE", "Azul", 0xFF1E88E5, 220f, false, 0.60f),
    GREEN("GREEN", "Verde", 0xFF2E7D32, 130f, false, 0.55f),
    YELLOW("YELLOW", "Amarillo", 0xFFFDD835, 55f, false, 0.85f),
    ORANGE("ORANGE", "Naranja", 0xFFFB8C00, 28f, false, 0.80f),
    PURPLE("PURPLE", "Morado", 0xFF8E24AA, 285f, false, 0.55f);

    fun distanceToSample(hue: Float, sat: Float, value: Float): Float {
        return if (isAchromatic) {
            val satPenalty = sat * 1.4f
            val valDiff = abs(value - refVal) * 2.2f
            satPenalty + valDiff
        } else {
            val rawHueDiff = abs(hue - refHue)
            val circularHue = min(rawHueDiff, 360f - rawHueDiff) / 180f
            val lowSatPenalty = if (sat < 0.22f) (0.22f - sat) * 3.0f else 0f
            circularHue * 2.4f + lowSatPenalty + abs(value - refVal) * 0.35f
        }
    }

    companion object {
        fun fromId(id: String?): ShirtColor = entries.firstOrNull { it.id == id } ?: BLACK
    }
}
