package com.camshooter.mvp.model

/**
 * Estado puro (sin dependencias de Android) del arsenal equipado de un jugador:
 * munición persistente por arma, recarga, tiempo de cambio de arma y cadencia.
 *
 * Reutilizado tanto en el Host (fuente de verdad) como en el cliente (predicción local).
 */
class WeaponLoadout(initialWeapon: Weapon = Weapon.PISTOL) {

    enum class FireCheck {
        OK,
        SWITCHING,
        RELOADING,
        EMPTY,
        COOLDOWN
    }

    var current: Weapon = initialWeapon
        private set

    private val ammo: MutableMap<Weapon, Int> = Weapon.entries.associateWith { it.magSize }.toMutableMap()
    private var switchStartedAtMs: Long = 0L
    private var reloadingWeapon: Weapon? = null
    private var reloadStartedAtMs: Long = 0L
    private var lastShotMs: Long = 0L

    fun ammoOf(weapon: Weapon = current): Int = ammo[weapon] ?: weapon.magSize

    fun isSwitching(now: Long, tolerance: Float = 1f): Boolean {
        if (switchStartedAtMs == 0L) return false
        val required = (Weapon.WEAPON_SWITCH_MS * tolerance).toLong()
        return now - switchStartedAtMs < required
    }

    fun isReloading(): Boolean = reloadingWeapon != null

    fun tick(now: Long, tolerance: Float = 1f): Boolean {
        val w = reloadingWeapon ?: return false
        val required = (w.reloadMs * tolerance).toLong()
        if (now >= reloadStartedAtMs + required) {
            ammo[w] = w.magSize
            reloadingWeapon = null
            reloadStartedAtMs = 0L
            return true
        }
        return false
    }

    /**
     * Cambia al arma indicada cancelando cualquier recarga en curso sin rellenar el cargador.
     */
    fun switchTo(weapon: Weapon, now: Long): Boolean {
        if (weapon == current) return false
        reloadingWeapon = null
        reloadStartedAtMs = 0L
        current = weapon
        switchStartedAtMs = now
        return true
    }

    fun checkFire(now: Long, tolerance: Float = 1f): FireCheck {
        tick(now, tolerance)
        if (isSwitching(now, tolerance)) return FireCheck.SWITCHING
        if (isReloading()) return FireCheck.RELOADING
        if (ammoOf(current) <= 0) return FireCheck.EMPTY
        val minInterval = (current.fireIntervalMs * tolerance).toLong()
        if (lastShotMs != 0L && now - lastShotMs < minInterval) return FireCheck.COOLDOWN
        return FireCheck.OK
    }

    fun consumeShot(now: Long): Int {
        val next = (ammoOf(current) - 1).coerceAtLeast(0)
        ammo[current] = next
        lastShotMs = now
        return next
    }

    fun startReload(now: Long): Boolean {
        if (isReloading() || isSwitching(now)) return false
        if (ammoOf(current) >= current.magSize) return false
        reloadingWeapon = current
        reloadStartedAtMs = now
        return true
    }

    fun refillAll() {
        Weapon.entries.forEach { ammo[it] = it.magSize }
        reloadingWeapon = null
        reloadStartedAtMs = 0L
        switchStartedAtMs = 0L
        lastShotMs = 0L
    }

    fun ammoSnapshot(): Map<String, Int> = Weapon.entries.associate { it.id to ammoOf(it) }

    fun reloadProgress(now: Long): Float {
        val w = reloadingWeapon ?: return 0f
        if (w.reloadMs <= 0L) return 1f
        return ((now - reloadStartedAtMs).toFloat() / w.reloadMs.toFloat()).coerceIn(0f, 1f)
    }

    fun syncFrom(ammoById: Map<String, Int>) {
        if (ammoById.isEmpty()) return
        Weapon.entries.forEach { w ->
            val v = ammoById[w.id]
            if (v != null) {
                ammo[w] = v.coerceIn(0, w.magSize)
            }
        }
    }
}
