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
 * PRYSM Audio & Haptics Engine v4 (Bass-Duration Aware, Samsung Galaxy A56 tuned).
 *
 * - Short kick (< 90ms): tight transient hardware tick/click.
 * - Long bass / 808 sustain (>= 90ms): smooth amplitude-envelope waveform scaled to
 *   the actual bass sustain duration so long bass feels long and short kicks feel short.
 * - Tiered presets driven cleanly by `PrysmHapticsBridge.hapticStrength`:
 *     Low    (<= 0.65f): soft sweet low-volume feel (peak amp ~115 / LOW_TICK)
 *     High   (0.66..0.90f): crisp balanced punch (peak amp ~195 / CLICK)
 *     Strong (>= 0.95f): deep double-attack subwoofer feel (peak amp 255 / HEAVY_CLICK)
 * - Single-slot debounce prevents One UI throttling/dropouts mid-song.
 * - Keeps `mediaAudioAttrs` `by lazy` so JVM unit tests never crash in <clinit>.
 */
object PrysmHapticEngine {

    val hapticsEnabled: StateFlow<Boolean>
        get() = PrysmHapticsBridge.hapticsEnabled

    val instaPunchEnabled: StateFlow<Boolean>
        get() = PrysmHapticsBridge.instaPunchEnabled

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var vibrator: Vibrator? = null

    @Volatile
    private var supportsClick = false

    @Volatile
    private var supportsTick = false

    @Volatile
    private var supportsLowTick = false

    @Volatile
    private var hasAmplitudeControl = false

    @Volatile
    private var lastPulseMs = 0L

    @Volatile
    private var lastPulseDurationMs = 0L

    @Volatile
    private var pendingRunnable: Runnable? = null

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

    private fun resolveVibrator(ctx: Context): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        if (vibrator == null) {
            val vib = resolveVibrator(ctx)
            vibrator = vib
            if (vib != null) {
                hasAmplitudeControl = vib.hasAmplitudeControl()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    supportsClick = vib.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK)
                    supportsTick = vib.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        supportsLowTick = vib.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_LOW_TICK)
                    }
                }
            }
        }
        PrysmHapticsBridge.onToggleHapticsHook = { enabled ->
            pendingRunnable?.let { mainHandler.removeCallbacks(it) }
            pendingRunnable = null
            lastPulseMs = 0L
            lastPulseDurationMs = 0L
            if (enabled) {
                val previewDur = if (PrysmHapticsBridge.hapticStrength.value >= 0.95f) 115L else 0L
                dispatchPulse(strength = 0.92f, durationMs = previewDur, bypassCooldown = true)
            }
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
                if (v.strengthSupported) {
                    v.setStrength((strengthPercent.coerceIn(0, 100) * 10).toShort())
                }
                v.enabled = enabled
            }
        }
    }

    /** preset: 0 = Off, 1 = Studio, 2 = Medium Hall, 3 = Large Hall */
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
     * Schedules a kick or sustained bass pulse aligned to ExoPlayer's audio-buffer delay.
     * - `strength`: 0.0f..1.0f normalized kick energy.
     * - `durationMs`: 0L for short transient kicks; 90..260L for sustained 808/sub-bass drops.
     */
    fun fireKickPulse(strength: Float, bypassCooldown: Boolean = false, durationMs: Long = 0L) {
        if (!hapticsEnabled.value && !bypassCooldown) return
        val delayMs = if (bypassCooldown) 0L else PrysmHapticsBridge.hapticDelayMs.value.toLong().coerceIn(0L, 350L)
        if (delayMs <= 0L) {
            dispatchPulse(strength, durationMs, bypassCooldown)
            return
        }
        runCatching {
            pendingRunnable?.let { mainHandler.removeCallbacks(it) }
            val next = Runnable {
                pendingRunnable = null
                if (hapticsEnabled.value) {
                    dispatchPulse(strength, durationMs, bypassCooldown = false)
                }
            }
            pendingRunnable = next
            mainHandler.postDelayed(next, delayMs)
        }
    }

    private fun dispatchPulse(strength: Float, durationMs: Long, bypassCooldown: Boolean) {
        val vib = vibrator ?: appContext?.let(::resolveVibrator)?.also { vibrator = it } ?: return
        if (!vib.hasVibrator()) return

        val now = SystemClock.elapsedRealtime()
        if (now < lastPulseMs || now - lastPulseMs > 2000L) {
            lastPulseMs = 0L
            lastPulseDurationMs = 0L
        }

        val userGain = PrysmHapticsBridge.hapticStrength.value.coerceIn(0.35f, 1.35f)
        val isLow = userGain <= 0.65f
        val isStrong = userGain >= 0.95f

        val minCooldown = if (lastPulseDurationMs >= 90L) {
            (lastPulseDurationMs * 0.72f).toLong().coerceIn(115L, 210L)
        } else if (isStrong) {
            110L
        } else {
            130L
        }
        if (!bypassCooldown && now - lastPulseMs < minCooldown) return
        lastPulseMs = now

        val clamped = (strength * userGain).coerceIn(0.30f, 1.0f)
        val isLongBass = durationMs >= 90L
        lastPulseDurationMs = if (isLongBass) durationMs.coerceIn(90L, 240L) else 0L

        val effect = if (isLongBass) {
            buildLongBassWaveform(clamped, lastPulseDurationMs, isLow, isStrong)
        } else {
            buildShortKickEffect(clamped, isLow, isStrong)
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

    private fun buildShortKickEffect(clamped: Float, isLow: Boolean, isStrong: Boolean): VibrationEffect {
        return when {
            isStrong && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsClick -> {
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, (0.78f * clamped).coerceIn(0.55f, 1.0f), 12)
                    .compose()
            }
            isStrong && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)
            }
            isLow && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && supportsLowTick -> {
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, (0.55f + clamped * 0.40f).coerceIn(0.45f, 0.90f))
                    .compose()
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsClick -> {
                val clickScale = if (isLow) (clamped * 0.72f).coerceIn(0.40f, 0.75f) else (clamped * 1.05f).coerceIn(0.60f, 1.0f)
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, clickScale)
                    .compose()
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsTick -> {
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, clamped)
                    .compose()
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                VibrationEffect.createPredefined(
                    if (isLow) VibrationEffect.EFFECT_TICK else VibrationEffect.EFFECT_CLICK,
                )
            }
            else -> {
                val ms = if (isStrong) 18L else if (isLow) 8L else 12L
                val amp = if (isStrong) 255 else if (isLow) 115 else 190
                VibrationEffect.createOneShot(ms, amp)
            }
        }
    }

    /**
     * Smooth attack -> sustain -> decay waveform mirroring real 808 / sub-bass envelope.
     */
    private fun buildLongBassWaveform(
        clamped: Float,
        durationMs: Long,
        isLow: Boolean,
        isStrong: Boolean,
    ): VibrationEffect {
        val peakAmp = when {
            isStrong -> 255
            isLow -> (90 + (clamped * 45f)).toInt().coerceIn(80, 135)
            else -> (155 + (clamped * 60f)).toInt().coerceIn(145, 215)
        }
        if (!hasAmplitudeControl || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return VibrationEffect.createOneShot(durationMs.coerceIn(70L, 180L), peakAmp)
        }
        val attackMs = (durationMs * 0.16f).toLong().coerceIn(12L, 30L)
        val sustainMs = (durationMs * 0.44f).toLong().coerceIn(36L, 110L)
        val releaseMs = (durationMs - attackMs - sustainMs).coerceIn(28L, 100L)

        val midAmp = (peakAmp * 0.78f).toInt().coerceIn(45, 255)
        val tailAmp = (peakAmp * 0.35f).toInt().coerceIn(25, 180)
        val timings = longArrayOf(attackMs, sustainMs, releaseMs)
        val amplitudes = intArrayOf(peakAmp, midAmp, tailAmp)
        return VibrationEffect.createWaveform(timings, amplitudes, -1)
    }
}
