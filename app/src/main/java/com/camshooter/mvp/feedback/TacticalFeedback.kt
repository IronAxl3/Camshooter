package com.camshooter.mvp.feedback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.camshooter.mvp.model.Weapon
import java.util.concurrent.ConcurrentHashMap

class TacticalFeedback(context: Context) {

    private enum class Sfx(val resName: String, val volume: Float = 0.9f, val rate: Float = 1.0f) {
        SHOT_PISTOL("sfx_shot_pistol", 0.95f),
        SHOT_SHOTGUN("sfx_shot_shotgun", 1.0f),
        SHOT_SMG("sfx_shot_smg", 0.85f),
        SHOT_RIFLE("sfx_shot_rifle", 1.0f),
        RELOAD("sfx_reload", 0.85f),
        EMPTY("sfx_empty", 0.8f),
        SWITCH("sfx_switch", 0.7f),
        HIT("sfx_hit", 0.9f),
        HEADSHOT("sfx_headshot", 1.0f),
        DAMAGE("sfx_damage", 0.95f)
    }

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        manager?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private val tone: ToneGenerator? = runCatching {
        ToneGenerator(AudioManager.STREAM_MUSIC, 80)
    }.getOrNull()

    private val loadedIds = ConcurrentHashMap.newKeySet<Int>()
    private val sfxToSoundId = HashMap<Sfx, Int>()

    private val soundPool: SoundPool? = runCatching {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        SoundPool.Builder()
            .setMaxStreams(8)
            .setAudioAttributes(attrs)
            .build()
            .also { pool ->
                pool.setOnLoadCompleteListener { _, sampleId, status ->
                    if (status == 0) {
                        loadedIds.add(sampleId)
                    }
                }
                val pkg = context.packageName
                Sfx.entries.forEach { sfx ->
                    val resId = context.resources.getIdentifier(sfx.resName, "raw", pkg)
                    if (resId != 0) {
                        val soundId = pool.load(context, resId, 1)
                        if (soundId != 0) sfxToSoundId[sfx] = soundId
                    }
                }
            }
    }.getOrNull()

    fun onShoot(weapon: Weapon) {
        vibrate(if (weapon == Weapon.SHOTGUN) 45L else 25L)
        val sfx = when (weapon) {
            Weapon.PISTOL -> Sfx.SHOT_PISTOL
            Weapon.SHOTGUN -> Sfx.SHOT_SHOTGUN
            Weapon.SMG -> Sfx.SHOT_SMG
            Weapon.RIFLE -> Sfx.SHOT_RIFLE
        }
        playOrFallback(sfx, ToneGenerator.TONE_PROP_BEEP, 45)
    }

    fun onHitConfirmed(isHeadshot: Boolean = false) {
        vibrate(if (isHeadshot) 80L else 50L)
        if (isHeadshot) {
            playOrFallback(Sfx.HEADSHOT, ToneGenerator.TONE_PROP_BEEP2, 100)
        } else {
            playOrFallback(Sfx.HIT, ToneGenerator.TONE_PROP_ACK, 80)
        }
    }

    fun onDamaged() {
        vibrate(140L)
        playOrFallback(Sfx.DAMAGE, ToneGenerator.TONE_PROP_NACK, 130)
    }

    fun onReload() {
        playOrFallback(Sfx.RELOAD, ToneGenerator.TONE_PROP_BEEP2, 110)
    }

    fun onEmpty() {
        vibrate(18L)
        playOrFallback(Sfx.EMPTY, ToneGenerator.TONE_SUP_ERROR, 60)
    }

    fun onWeaponSwitch() {
        playOrFallback(Sfx.SWITCH, ToneGenerator.TONE_PROP_BEEP, 30)
    }

    private fun playOrFallback(sfx: Sfx, fallbackTone: Int, fallbackDurationMs: Int) {
        val pool = soundPool
        val soundId = sfxToSoundId[sfx]
        if (pool != null && soundId != null && loadedIds.contains(soundId)) {
            pool.play(soundId, sfx.volume, sfx.volume, 1, 0, sfx.rate)
        } else {
            runCatching { tone?.startTone(fallbackTone, fallbackDurationMs) }
        }
    }

    private fun vibrate(ms: Long) {
        val v = vibrator ?: return
        runCatching {
            v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }

    fun release() {
        loadedIds.clear()
        sfxToSoundId.clear()
        runCatching { soundPool?.release() }
        runCatching { tone?.release() }
    }
}
