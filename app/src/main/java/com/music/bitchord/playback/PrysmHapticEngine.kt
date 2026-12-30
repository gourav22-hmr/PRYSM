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
 * PRYSM Audio & Haptics Engine v3 (Samsung Galaxy A56 / One UI tuned).
 *
 * Fixes mid-song dropouts + adds crisp Low / High / Strong feel:
 * - Drops queued stale runnables instead of flooding the main thread (less lag & no throttling).
 * - Resets cooldown guard safely after idle gaps or clock jumps.
 * - Uses tiered hardware pulses mapped from `PrysmHapticsBridge.hapticStrength`:
 *     Low    (<= 0.65f): soft crisp click/tick (sweet low-volume feel)
 *     High   (0.66..0.90f): crisp punchy click
 *     Strong (> 0.90f): deep double-layered click / EFFECT_HEAVY_CLICK
 * - Keeps mediaAudioAttrs `by lazy` so JVM unit tests never crash in <clinit>.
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
    private var lastPulseMs = 0L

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
            if (vib != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                supportsClick = vib.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK)
                supportsTick = vib.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    supportsLowTick = vib.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_LOW_TICK)
                }
            }
        }
        PrysmHapticsBridge.onToggleHapticsHook = { enabled ->
            pendingRunnable?.let { mainHandler.removeCallbacks(it) }
            pendingRunnable = null
            lastPulseMs = 0L
            if (enabled) {
                dispatchPulse(strength = 0.90f, bypassCooldown = true)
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
     * Schedules a single crisp pulse compensated for ExoPlayer's audio-buffer delay.
     * Replaces any queued pulse if it's stronger or overdue so One UI never throttles.
     */
    fun fireKickPulse(strength: Float, bypassCooldown: Boolean = false) {
        if (!hapticsEnabled.value && !bypassCooldown) return
        val delayMs = if (bypassCooldown) 0L else PrysmHapticsBridge.hapticDelayMs.value.toLong().coerceIn(0L, 350L)
        if (delayMs <= 0L) {
            dispatchPulse(strength, bypassCooldown)
            return
        }
        runCatching {
            val prev = pendingRunnable
            if (prev != null) {
                mainHandler.removeCallbacks(prev)
            }
            val next = Runnable {
                pendingRunnable = null
                if (hapticsEnabled.value) {
                    dispatchPulse(strength, bypassCooldown = false)
                }
            }
            pendingRunnable = next
            mainHandler.postDelayed(next, delayMs)
        }
    }

    private fun dispatchPulse(strength: Float, bypassCooldown: Boolean) {
        val vib = vibrator ?: appContext?.let(::resolveVibrator)?.also { vibrator = it } ?: return
        if (!vib.hasVibrator()) return

        val now = SystemClock.elapsedRealtime()
        if (now < lastPulseMs || now - lastPulseMs > 2000L) {
            lastPulseMs = 0L
        }
        val userGain = PrysmHapticsBridge.hapticStrength.value.coerceIn(0.35f, 1.35f)
        val isLow = userGain <= 0.65f
        val isStrong = userGain >= 0.95f
        val minCooldown = if (isStrong) 115L else 135L
        if (!bypassCooldown && now - lastPulseMs < minCooldown) return
        lastPulseMs = now

        val clamped = (strength * userGain).coerceIn(0.35f, 1.0f)

        val effect = when {
            isStrong && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsClick -> {
                // Tight double-layered transient click for punchy bass without loose buzz
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, (0.70f * clamped).coerceIn(0.5f, 1.0f), 14)
                    .compose()
            }
            isStrong && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)
            }
            isLow && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && supportsLowTick -> {
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, (0.65f + clamped * 0.35f).coerceIn(0.45f, 1.0f))
                    .compose()
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsClick -> {
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, (clamped * 1.08f).coerceIn(0.45f, 1.0f))
                    .compose()
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsTick -> {
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, (clamped * 1.08f).coerceIn(0.45f, 1.0f))
                    .compose()
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                VibrationEffect.createPredefined(
                    if (isLow) VibrationEffect.EFFECT_TICK else VibrationEffect.EFFECT_CLICK,
                )
            }
            else -> {
                val ms = if (isStrong) 16L else if (isLow) 8L else 12L
                val amp = if (isStrong) 255 else (150 + (clamped * 105f)).toInt().coerceIn(130, 255)
                VibrationEffect.createOneShot(ms, amp)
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
}
