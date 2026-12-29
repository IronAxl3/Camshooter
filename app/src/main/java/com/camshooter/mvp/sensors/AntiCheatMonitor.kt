package com.camshooter.mvp.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class AntiCheatMonitor(
    context: Context,
    private val onViolation: (String) -> Unit
) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val proximitySensor = sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)
    private val accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private var active = false
    private var proximityBlockedSinceMs: Long? = null
    private var hiddenTiltSinceMs: Long? = null
    private var violationSent = false

    private val _warningText = MutableStateFlow<String?>(null)
    val warningText = _warningText.asStateFlow()

    fun start() {
        if (active) return
        active = true
        violationSent = false
        proximityBlockedSinceMs = null
        hiddenTiltSinceMs = null
        _warningText.value = null

        proximitySensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
        accelerometer?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
    }

    fun stop() {
        if (!active) return
        active = false
        sensorManager.unregisterListener(this)
        proximityBlockedSinceMs = null
        hiddenTiltSinceMs = null
        _warningText.value = null
    }

    fun rearm() {
        violationSent = false
        proximityBlockedSinceMs = null
        hiddenTiltSinceMs = null
        _warningText.value = null
    }

    fun notifyAppBackgrounded() {
        if (active && !violationSent) {
            violationSent = true
            onViolation("PANTALLA APAGADA O APP MINIMIZADA")
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (!active || violationSent) return
        val now = System.currentTimeMillis()

        when (event.sensor.type) {
            Sensor.TYPE_PROXIMITY -> {
                val maxRange = event.sensor.maximumRange
                val isBlocked = event.values[0] < maxRange && event.values[0] < 3.0f
                if (isBlocked) {
                    if (proximityBlockedSinceMs == null) proximityBlockedSinceMs = now
                    val elapsed = now - (proximityBlockedSinceMs ?: now)
                    _warningText.value = "NO TAPES EL TELEFONO (${((1200 - elapsed).coerceAtLeast(0)) / 1000f}s)"
                    if (elapsed >= 1200L) {
                        trigger("TELEFONO CUBIERTO O EN BOLSILLO")
                    }
                } else {
                    proximityBlockedSinceMs = null
                    if (hiddenTiltSinceMs == null) _warningText.value = null
                }
            }

            Sensor.TYPE_ACCELEROMETER -> {
                val y = event.values[1]
                val z = event.values[2]
                val isHiddenPosture = z < -7.5f || y < -7.0f
                if (isHiddenPosture) {
                    if (hiddenTiltSinceMs == null) hiddenTiltSinceMs = now
                    val elapsed = now - (hiddenTiltSinceMs ?: now)
                    _warningText.value = "MANTEN EL TELEFONO EN POSICION DE JUEGO"
                    if (elapsed >= 1500L) {
                        trigger("TELEFONO VOLTEADO O BOCA ABAJO")
                    }
                } else {
                    hiddenTiltSinceMs = null
                    if (proximityBlockedSinceMs == null) _warningText.value = null
                }
            }
        }
    }

    private fun trigger(reason: String) {
        violationSent = true
        _warningText.value = reason
        onViolation(reason)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
