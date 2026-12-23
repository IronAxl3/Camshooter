package com.camshooter.mvp.feedback

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

class TacticalFeedback(context: Context) {

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        manager?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private val tone = runCatching {
        ToneGenerator(AudioManager.STREAM_MUSIC, 80)
    }.getOrNull()

    fun onShoot() {
        vibrate(25L)
        tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 45)
    }

    fun onHitConfirmed(isHeadshot: Boolean = false) {
        vibrate(if (isHeadshot) 80L else 50L)
        tone?.startTone(if (isHeadshot) ToneGenerator.TONE_PROP_BEEP2 else ToneGenerator.TONE_PROP_ACK, 100)
    }

    fun onDamaged() {
        vibrate(140L)
        tone?.startTone(ToneGenerator.TONE_PROP_NACK, 130)
    }

    fun onReload() {
        tone?.startTone(ToneGenerator.TONE_PROP_BEEP2, 110)
    }

    private fun vibrate(ms: Long) {
        val v = vibrator ?: return
        runCatching {
            v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }

    fun release() {
        runCatching { tone?.release() }
    }
}
