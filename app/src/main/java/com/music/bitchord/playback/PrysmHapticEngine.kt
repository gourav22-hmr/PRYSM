package com.music.bitchord.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.audiofx.PresetReverb
import android.media.audiofx.Virtualizer
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.music.bitchord.ui.player.PrysmHapticsBridge
import kotlinx.coroutines.flow.StateFlow

object PrysmHapticEngine {

    val hapticsEnabled: StateFlow<Boolean>
        get() = PrysmHapticsBridge.hapticsEnabled

    val instaPunchEnabled: StateFlow<Boolean>
        get() = PrysmHapticsBridge.instaPunchEnabled

    @Volatile private var vibrator: Vibrator? = null
    @Volatile private var supportsThud = false
    @Volatile private var supportsLowTick = false
    @Volatile private var lastPulseMs = 0L
    @Volatile private var virtualizer: Virtualizer? = null
    @Volatile private var reverb: PresetReverb? = null

    private val mediaAudioAttrs: AudioAttributes by lazy {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
    }

    fun init(context: Context) {
        if (vibrator == null) {
            val appCtx = context.applicationContext
            val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (appCtx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                appCtx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            vibrator = vib
            if (vib != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                supportsThud = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    vib.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_THUD)
                } else false
                supportsLowTick = vib.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_LOW_TICK)
            }
        }
        PrysmHapticsBridge.onToggleHapticsHook = { enabled ->
            if (enabled) fireKickPulse(strength = 0.85f, bypassCooldown = true)
        }
    }

    fun attachSpatialEffects(audioSessionId: Int) {
        if (audioSessionId <= 0) return
        runCatching {
            virtualizer?.release()
            virtualizer = Virtualizer(0, audioSessionId).apply { enabled = false }
        }
        runCatching {
            reverb?.release()
            reverb = PresetReverb(0, audioSessionId).apply { enabled = false }
        }
    }

    fun setSpatialMode(enabled: Boolean, strengthPercent: Int = 75) {
        runCatching {
            virtualizer?.let { v ->
                if (v.strengthSupported) v.setStrength((strengthPercent.coerceIn(0, 100) * 10).toShort())
                v.enabled = enabled
            }
        }
    }

    fun setHallReverb(preset: Int) {
        runCatching {
            reverb?.let { r ->
                when (preset) {
                    1 -> { r.preset = PresetReverb.PRESET_SMALLROOM; r.enabled = true }
                    2 -> { r.preset = PresetReverb.PRESET_MEDIUMHALL; r.enabled = true }
                    3 -> { r.preset = PresetReverb.PRESET_LARGEHALL; r.enabled = true }
                    else -> r.enabled = false
                }
            }
        }
    }

    fun fireKickPulse(strength: Float, bypassCooldown: Boolean = false) {
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        val now = SystemClock.elapsedRealtime()
        if (!bypassCooldown && now - lastPulseMs < 105L) return
        lastPulseMs = now

        val clamped = strength.coerceIn(0.30f, 1.0f)
        val effect = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && supportsThud ->
                VibrationEffect.startComposition().addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, clamped).compose()
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsLowTick ->
                VibrationEffect.startComposition().addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, clamped).compose()
            else ->
                VibrationEffect.createOneShot(20L, (95 + (clamped * 160f)).toInt().coerceIn(80, 255))
        }

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                vib.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_MEDIA))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(effect, mediaAudioAttrs)
            }
        }
    }
}
