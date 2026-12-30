package com.music.bitchord.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.audiofx.PresetReverb
import android.media.audiofx.Virtualizer
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.music.bitchord.ui.player.PrysmHapticsBridge
import kotlinx.coroutines.flow.StateFlow

/**
 * PRYSM Audio & Haptics Engine v2 (tuned for crisp Samsung Galaxy A56 / One UI motors).
 *
 * - Uses sharp PRIMITIVE_CLICK / EFFECT_CLICK / 9ms crisp OneShot instead of dull
 *   PRIMITIVE_THUD / loose 20ms pulses that buzz loudly on Samsung linear motors.
 * - Uses a real audio-buffer sync delay queue (default 180ms, adjustable in Audio Lab)
 *   so pulses land ON the audible kick-bass instead of firing early during PCM decode.
 * - Keeps mediaAudioAttrs `by lazy` so JVM unit tests never crash in <clinit>.
 * - Hosts optional Spatial 3D Virtualizer + Hall/Studio PresetReverb.
 */
object PrysmHapticEngine {

    val hapticsEnabled: StateFlow<Boolean>
        get() = PrysmHapticsBridge.hapticsEnabled

    val instaPunchEnabled: StateFlow<Boolean>
        get() = PrysmHapticsBridge.instaPunchEnabled

    @Volatile
    private var vibrator: Vibrator? = null

    @Volatile
    private var supportsClick = false

    @Volatile
    private var supportsTick = false

    @Volatile
    private var lastPulseMs = 0L

    @Volatile
    private var virtualizer: Virtualizer? = null

    @Volatile
    private var reverb: PresetReverb? = null

    private val mainHandler: Handler by lazy { Handler(Looper.getMainLooper()) }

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
                supportsClick = vib.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK)
                supportsTick = vib.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK)
            }
        }
        // Crisp single confirmation tap when toggled ON
        PrysmHapticsBridge.onToggleHapticsHook = { enabled ->
            if (enabled) {
                dispatchPulse(strength = 0.85f, bypassCooldown = true)
            }
        }
    }

    /**
     * Attaches Android Spatial Virtualizer & Hall/Studio Reverb to an audio session id.
     * Safe no-op if the device hardware does not expose the effect.
     */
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
                if (v.strengthSupported) {
                    v.setStrength((strengthPercent.coerceIn(0, 100) * 10).toShort())
                }
                v.enabled = enabled
            }
        }
    }

    /** preset: 0 = Off, 1 = Studio (Small Room), 2 = Medium Hall, 3 = Large Concert Hall */
    fun setHallReverb(preset: Int) {
        runCatching {
            reverb?.let { r ->
                when (preset) {
                    1 -> {
                        r.preset = PresetReverb.PRESET_SMALLROOM
                        r.enabled = true
                    }
                    2 -> {
                        r.preset = PresetReverb.PRESET_MEDIUMHALL
                        r.enabled = true
                    }
                    3 -> {
                        r.preset = PresetReverb.PRESET_LARGEHALL
                        r.enabled = true
                    }
                    else -> r.enabled = false
                }
            }
        }
    }

    /**
     * Schedules a crisp haptic pulse compensated for ExoPlayer's audio-buffer lead time.
     * Tune `syncDelayMs` in PRYSM Audio Lab for speaker vs. Bluetooth earbuds.
     */
    fun fireKickPulse(strength: Float, bypassCooldown: Boolean = false) {
        val delayMs = if (bypassCooldown) 0L else PrysmHapticsBridge.hapticDelayMs.value.toLong()
        if (delayMs <= 0L) {
            dispatchPulse(strength, bypassCooldown)
        } else {
            runCatching {
                mainHandler.postDelayed({
                    if (hapticsEnabled.value) {
                        dispatchPulse(strength, bypassCooldown = false)
                    }
                }, delayMs)
            }
        }
    }

    private fun dispatchPulse(strength: Float, bypassCooldown: Boolean) {
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        val now = SystemClock.elapsedRealtime()
        if (!bypassCooldown && now - lastPulseMs < MIN_COOLDOWN_MS) return
        lastPulseMs = now

        val userGain = PrysmHapticsBridge.hapticStrength.value.coerceIn(0.35f, 1.25f)
        val clamped = (strength * userGain).coerceIn(0.30f, 1.0f)

        val effect = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsClick -> {
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, clamped)
                    .compose()
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsTick -> {
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, clamped)
                    .compose()
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                VibrationEffect.createPredefined(
                    if (clamped >= 0.72f) VibrationEffect.EFFECT_CLICK else VibrationEffect.EFFECT_TICK,
                )
            }
            else -> {
                // Tight 9ms transient tap (no dull rattling buzz on Samsung motors)
                val amp = (130 + (clamped * 125f)).toInt().coerceIn(110, 255)
                VibrationEffect.createOneShot(9L, amp)
            }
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

    // Slightly wider cooldown prevents rapid muddy buzzing between kicks
    private const val MIN_COOLDOWN_MS = 140L
}
