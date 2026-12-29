package com.camshooter.mvp.model

import androidx.annotation.DrawableRes
import com.camshooter.mvp.R

/**
 * Definición de armas del juego.
 * Nota: [spreadRadiusNorm] representa el radio del cono de perdigones en armas
 * multi-perdigón (Escopeta) y la tolerancia de puntería en armas de proyectil único.
 */
enum class Weapon(
    val id: String,
    val displayName: String,
    @DrawableRes val iconRes: Int,
    val baseDamage: Int,
    val fireIntervalMs: Long,
    val magSize: Int,
    val reloadMs: Long,
    val spreadRadiusNorm: Float,
    val pelletCount: Int,
    val bloomPerShotNorm: Float,
    val maxBloomNorm: Float,
    val bloomRecoveryMs: Long,
    val hipDeviationNorm: Float,
    val adsZoomRatio: Float,
    val recoilKickDp: Float,
    val isAutomatic: Boolean,
    val closeRangeBonus: Boolean
) {
    PISTOL(
        id = "PISTOL",
        displayName = "Pistola",
        iconRes = R.drawable.ic_weapon_pistol,
        baseDamage = 25,
        fireIntervalMs = 300L,
        magSize = 12,
        reloadMs = 1100L,
        spreadRadiusNorm = 0.030f,
        pelletCount = 1,
        bloomPerShotNorm = 0.004f,
        maxBloomNorm = 0.012f,
        bloomRecoveryMs = 250L,
        hipDeviationNorm = 0f,
        adsZoomRatio = 1.0f,
        recoilKickDp = 8f,
        isAutomatic = false,
        closeRangeBonus = false
    ),
    SHOTGUN(
        id = "SHOTGUN",
        displayName = "Escopeta",
        iconRes = R.drawable.ic_weapon_shotgun,
        baseDamage = 11, // daño por perdigón
        fireIntervalMs = 900L,
        magSize = 6,
        reloadMs = 2100L,
        spreadRadiusNorm = 0.135f,
        pelletCount = 8,
        bloomPerShotNorm = 0f,
        maxBloomNorm = 0f,
        bloomRecoveryMs = 0L,
        hipDeviationNorm = 0f,
        adsZoomRatio = 1.0f,
        recoilKickDp = 18f,
        isAutomatic = false,
        closeRangeBonus = true
    ),
    SMG(
        id = "SMG",
        displayName = "Subfusil",
        iconRes = R.drawable.ic_weapon_smg,
        baseDamage = 14,
        fireIntervalMs = 110L,
        magSize = 30,
        reloadMs = 1600L,
        spreadRadiusNorm = 0.040f,
        pelletCount = 1,
        bloomPerShotNorm = 0.010f,
        maxBloomNorm = 0.110f,
        bloomRecoveryMs = 400L,
        hipDeviationNorm = 0f,
        adsZoomRatio = 1.0f,
        recoilKickDp = 6f,
        isAutomatic = true,
        closeRangeBonus = false
    ),
    RIFLE(
        id = "RIFLE",
        displayName = "Rifle",
        iconRes = R.drawable.ic_weapon_rifle,
        baseDamage = 42,
        fireIntervalMs = 480L,
        magSize = 20,
        reloadMs = 1850L,
        spreadRadiusNorm = 0.030f, // tolerancia de puntería
        pelletCount = 1,
        bloomPerShotNorm = 0f,
        maxBloomNorm = 0f,
        bloomRecoveryMs = 0L,
        hipDeviationNorm = 0.035f, // desvío solo cuando NO está en ADS
        adsZoomRatio = 2.2f,
        recoilKickDp = 12f,
        isAutomatic = false,
        closeRangeBonus = false
    );

    companion object {
        const val WEAPON_SWITCH_MS = 300L

        fun fromId(id: String?): Weapon = entries.firstOrNull { it.id == id } ?: PISTOL
    }
}
