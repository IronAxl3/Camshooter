package com.camshooter.mvp.model

enum class Weapon(
    val id: String,
    val displayName: String,
    val shortLabel: String,
    val baseDamage: Int,
    val fireIntervalMs: Long,
    val magSize: Int,
    val reloadMs: Long,
    val spreadRadiusNorm: Float,
    val zoomRatio: Float,
    val isAutomatic: Boolean,
    val closeRangeBonus: Boolean
) {
    PISTOL(
        id = "PISTOL",
        displayName = "Pistola",
        shortLabel = "PST",
        baseDamage = 25,
        fireIntervalMs = 320L,
        magSize = 12,
        reloadMs = 1200L,
        spreadRadiusNorm = 0.032f,
        zoomRatio = 1.0f,
        isAutomatic = false,
        closeRangeBonus = false
    ),
    SHOTGUN(
        id = "SHOTGUN",
        displayName = "Escopeta",
        shortLabel = "ESC",
        baseDamage = 62,
        fireIntervalMs = 900L,
        magSize = 6,
        reloadMs = 2100L,
        spreadRadiusNorm = 0.135f,
        zoomRatio = 1.0f,
        isAutomatic = false,
        closeRangeBonus = true
    ),
    SMG(
        id = "SMG",
        displayName = "Subfusil",
        shortLabel = "SMG",
        baseDamage = 14,
        fireIntervalMs = 125L,
        magSize = 28,
        reloadMs = 1600L,
        spreadRadiusNorm = 0.055f,
        zoomRatio = 1.0f,
        isAutomatic = true,
        closeRangeBonus = false
    ),
    RIFLE(
        id = "RIFLE",
        displayName = "Fusil",
        shortLabel = "FSL",
        baseDamage = 42,
        fireIntervalMs = 480L,
        magSize = 20,
        reloadMs = 1850L,
        spreadRadiusNorm = 0.022f,
        zoomRatio = 2.2f,
        isAutomatic = false,
        closeRangeBonus = false
    );

    companion object {
        fun fromId(id: String?): Weapon = entries.firstOrNull { it.id == id } ?: PISTOL
    }
}
