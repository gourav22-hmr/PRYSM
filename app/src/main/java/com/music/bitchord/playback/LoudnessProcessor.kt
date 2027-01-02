package com.music.bitchord.playback

import com.music.bitchord.playback.audio.AudioBlock
import com.music.bitchord.ui.player.PrysmHapticsBridge
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tanh
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Shared real-time state for PRYSM Audio Lab's 3D Audio draggable sound-stage orb
 * and 8D Orbit panner. Lives in the same app module so both LoudnessProcessor DSP
 * and SettingsSheet UI read/write it with zero overhead.
 */
object PrysmSpatialState {
    private var prefs: android.content.SharedPreferences? = null

    private val _posX = MutableStateFlow(0f)
    val posX: StateFlow<Float> = _posX.asStateFlow()

    private val _posY = MutableStateFlow(0f)
    val posY: StateFlow<Float> = _posY.asStateFlow()

    private val _orbitEnabled = MutableStateFlow(false)
    val orbitEnabled: StateFlow<Boolean> = _orbitEnabled.asStateFlow()

    private val _locked = MutableStateFlow(false)
    val locked: StateFlow<Boolean> = _locked.asStateFlow()

    fun attach(context: android.content.Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences("prysm_audio_lab_prefs", android.content.Context.MODE_PRIVATE)
        prefs = p
        _posX.value = p.getFloat("pos_x", 0f).coerceIn(-1f, 1f)
        _posY.value = p.getFloat("pos_y", 0f).coerceIn(-1f, 1f)
        _orbitEnabled.value = p.getBoolean("orbit_on", false)
        _locked.value = p.getBoolean("locked", false)
    }

    private fun save() {
        prefs?.edit()
            ?.putFloat("pos_x", _posX.value)
            ?.putFloat("pos_y", _posY.value)
            ?.putBoolean("orbit_on", _orbitEnabled.value)
            ?.putBoolean("locked", _locked.value)
            ?.apply()
    }

    fun setPosition(x: Float, y: Float) {
        if (_locked.value) return
        _posX.value = x.coerceIn(-1f, 1f)
        _posY.value = y.coerceIn(-1f, 1f)
        save()
    }

    internal fun updateOrbitPosition(x: Float, y: Float) {
        _posX.value = x.coerceIn(-1f, 1f)
        _posY.value = y.coerceIn(-1f, 1f)
    }

    fun toggleOrbit() {
        if (_locked.value) return
        _orbitEnabled.value = !_orbitEnabled.value
        save()
    }

    fun toggleLocked() {
        _locked.value = !_locked.value
        save()
    }

    fun resetToCenter() {
        _orbitEnabled.value = false
        _locked.value = false
        _posX.value = 0f
        _posY.value = 0f
        save()
    }
}

/**
 * Dial loudness normalization + peak limiter + PRYSM real-time PCM Kick-Bass Haptics,
 * "Insta Punch" speaker warmth mode, and "PRYSM Spatial HD" Float32 3D earphone DSP
 * (sub-bass punch, anti-mud, silky air sheen, Mid/Side stereo widener, soft-knee limiter).
 */
class LoudnessProcessor {

    @Volatile
    var gainFor: (String) -> Float = { 1f }

    @Volatile
    var mediaId: String? = null

    @Volatile
    var nextMediaId: String? = null

    @Volatile
    private var trimTarget = 1f

    var holdLimiter = false

    private var sampleRate = 0
    private var channelCount = 0
    private var currentGain = 1f
    private var currentTrim = 1f
    private var reduction = 1f
    private var glideCoef = 1f
    private var releaseCoef = 1f

    // PRYSM 2-pole cascaded one-pole low-pass filter (~95Hz) for kick-drum isolation
    private var lp1 = 0f
    private var lp2 = 0f
    private var lpCoef = 0f

    // PRYSM adaptive onset detector state (tracks song loudness automatically)
    private var fastEnv = 0f
    private var slowEnv = 0f
    private var prevFastEnv = 0f
    private var blockEnergySum = 0.0
    private var blockFrames = 0

    // PRYSM Insta Punch low-mid warmth filter (~140Hz)
    private var punchLp = 0f
    private var punchCoef = 0f

    // PRYSM Spatial HD Float32 earphone DSP states (per-channel L/R)
    private var subLpL = 0f
    private var subLpR = 0f
    private var mudLpL = 0f
    private var mudLpR = 0f
    private var mudHpL = 0f
    private var mudHpR = 0f
    private var airLpL = 0f
    private var airLpR = 0f
    private var sideBassLp = 0f
    private var orbitPhaseRad = 0.0
    private var subCoef = 0f
    private var mudLoCoef = 0f
    private var mudHiCoef = 0f
    private var airCoef = 0f
    private var sideBassCoef = 0f

    @Volatile
    private var snap = true

    fun track(mediaId: String?, nextMediaId: String?) {
        this.mediaId = mediaId
        this.nextMediaId = nextMediaId
    }

    fun setBlendTrim(value: Float) {
        trimTarget = value.coerceIn(MIN_TRIM, 1f)
    }

    fun onStreamBoundary() {
        nextMediaId?.let { mediaId = it }
        snap = true
    }

    fun configure(sampleRate: Int, channelCount: Int) {
        this.sampleRate = sampleRate
        this.channelCount = channelCount
        glideCoef = coefficient(GLIDE_SECONDS, sampleRate)
        releaseCoef = coefficient(RELEASE_SECONDS, sampleRate)
        lpCoef = onePoleCoef(HAPTIC_CUTOFF_HZ, sampleRate)
        punchCoef = onePoleCoef(PUNCH_CUTOFF_HZ, sampleRate)
        subCoef = onePoleCoef(SPATIAL_SUB_HZ, sampleRate)
        mudLoCoef = onePoleCoef(SPATIAL_MUD_LO_HZ, sampleRate)
        mudHiCoef = onePoleCoef(SPATIAL_MUD_HI_HZ, sampleRate)
        airCoef = onePoleCoef(SPATIAL_AIR_HZ, sampleRate)
        sideBassCoef = onePoleCoef(SPATIAL_SIDE_MONO_HZ, sampleRate)
        resetHapticState()
        snap = true
    }

    fun flush() {
        reduction = 1f
        resetHapticState()
        snap = true
    }

    fun reset() {
        sampleRate = 0
        channelCount = 0
        reduction = 1f
        resetHapticState()
        snap = true
    }

    private fun resetHapticState() {
        lp1 = 0f
        lp2 = 0f
        punchLp = 0f
        subLpL = 0f
        subLpR = 0f
        mudLpL = 0f
        mudLpR = 0f
        mudHpL = 0f
        mudHpR = 0f
        airLpL = 0f
        airLpR = 0f
        sideBassLp = 0f
        fastEnv = 0f
        slowEnv = 0f
        prevFastEnv = 0f
        blockEnergySum = 0.0
        blockFrames = 0
    }

    /**
     * Keeps DspChain feeding audio blocks whenever PRYSM Music Haptics, Insta Punch, or Spatial HD is ON.
     * Remains bit-exact idle when all features are OFF.
     */
    val isIdle: Boolean
        get() = !PrysmHapticEngine.hapticsEnabled.value &&
            !PrysmHapticEngine.instaPunchEnabled.value &&
            !PrysmHapticsBridge.spatialEnabled.value &&
            !PrysmSpatialState.orbitEnabled.value &&
            abs(PrysmSpatialState.posX.value) < 0.02f &&
            abs(PrysmSpatialState.posY.value) < 0.02f &&
            !holdLimiter && !snap && currentGain == 1f && currentTrim == 1f &&
            reduction == 1f && trimTarget >= 1f && targetGain() == 1f

    fun process(block: AudioBlock) {
        val frames = block.frameCount
        val channels = channelCount
        if (frames == 0 || channels < 1 || sampleRate <= 0) return

        val hapticsOn = PrysmHapticEngine.hapticsEnabled.value
        val instaPunchOn = PrysmHapticEngine.instaPunchEnabled.value
        val spatialOn = PrysmHapticsBridge.spatialEnabled.value
        val orbitOn = PrysmSpatialState.orbitEnabled.value && !PrysmSpatialState.locked.value
        val panActive = spatialOn || orbitOn ||
            abs(PrysmSpatialState.posX.value) >= 0.02f ||
            abs(PrysmSpatialState.posY.value) >= 0.02f
        val orbitStep = if (orbitOn && sampleRate > 0) (2.0 * Math.PI) / (sampleRate.toDouble() * 8.0) else 0.0

        val targetGain = targetGain() * if (instaPunchOn) INSTA_MAKEUP_GAIN else 1f
        val targetTrim = trimTarget
        if (snap) {
            currentGain = targetGain
            currentTrim = targetTrim
            snap = false
        }

        if (!hapticsOn && !instaPunchOn && !panActive && !holdLimiter && targetGain == 1f && targetTrim >= 1f &&
            abs(currentGain - 1f) < SETTLED && currentTrim >= 1f - SETTLED && reduction >= PARK_REDUCTION
        ) {
            currentGain = 1f
            currentTrim = 1f
            reduction = 1f
            return
        }

        val samples = block.samples
        var gain = currentGain
        var trim = currentTrim
        var gr = reduction
        var index = 0
        var l1 = lp1
        var l2 = lp2
        var pLp = punchLp
        var sSubL = subLpL
        var sSubR = subLpR
        var sMudLoL = mudLpL
        var sMudLoR = mudLpR
        var sMudHiL = mudHpL
        var sMudHiR = mudHpR
        var sAirL = airLpL
        var sAirR = airLpR
        var sSideBass = sideBassLp
        var eSum = blockEnergySum
        var eCount = blockFrames

        val hopFrames = (sampleRate / 60).coerceAtLeast(128) // ~16.6ms beat analysis window

        for (frame in 0 until frames) {
            if (instaPunchOn) {
                var mono = 0f
                for (c in 0 until channels) mono += samples[index + c]
                mono /= channels
                pLp += (mono - pLp) * punchCoef
                val bassBoost = pLp * INSTA_BASS_AMOUNT
                for (c in 0 until channels) samples[index + c] += bassBoost
            }

            if (panActive && channels >= 2) {
                var left = samples[index] * SPATIAL_HEADROOM
                var right = samples[index + 1] * SPATIAL_HEADROOM

                if (orbitOn) {
                    orbitPhaseRad += orbitStep
                    if (orbitPhaseRad >= 2.0 * Math.PI) orbitPhaseRad -= 2.0 * Math.PI
                }
                val effX = if (orbitOn) (sin(orbitPhaseRad) * 0.80).toFloat() else PrysmSpatialState.posX.value
                val effY = if (orbitOn) (cos(orbitPhaseRad) * 0.55).toFloat() else PrysmSpatialState.posY.value

                if (spatialOn) {
                    // Tight sub-bass shelf (~85 Hz)
                    sSubL += (left - sSubL) * subCoef
                    sSubR += (right - sSubR) * subCoef

                    // Gentle anti-mud band dip (~180-360 Hz) so vocals stay crystal clear
                    sMudLoL += (left - sMudLoL) * mudLoCoef
                    sMudLoR += (right - sMudLoR) * mudLoCoef
                    sMudHiL += (left - sMudHiL) * mudHiCoef
                    sMudHiR += (right - sMudHiR) * mudHiCoef
                    val mudL = sMudHiL - sMudLoL
                    val mudR = sMudHiR - sMudLoR

                    // Silky high-frequency air sheen (~8.5 kHz)
                    sAirL += (left - sAirL) * airCoef
                    sAirR += (right - sAirR) * airCoef
                    val airL = left - sAirL
                    val airR = right - sAirR
                    val heightBoost = 1f

                    left += sSubL * SPATIAL_SUB_GAIN - mudL * SPATIAL_MUD_DIP - airL * (SPATIAL_AIR_TAME * heightBoost)
                    right += sSubR * SPATIAL_SUB_GAIN - mudR * SPATIAL_MUD_DIP - airR * (SPATIAL_AIR_TAME * heightBoost)

                    // Dynamic Mid/Side 3D stereo widener (keeps sub-bass mono-tight in center)
                    val mid = (left + right) * 0.5f
                    val side = (left - right) * 0.5f
                    sSideBass += (side - sSideBass) * sideBassCoef
                    val sideHigh = side - sSideBass
                    val wideSide = sSideBass * 0.80f + sideHigh * SPATIAL_WIDTH
                    left = mid + wideSide
                    right = mid - wideSide
                }

                // Real equal-power 3D stereo panning + distance depth attenuation
                val panAngle = ((effX.coerceIn(-1f, 1f) + 1f) * 0.25 * Math.PI)
                val panGainL = (cos(panAngle) * 1.41421356).toFloat()
                val panGainR = (sin(panAngle) * 1.41421356).toFloat()
                val depthAtten = 1f - abs(effY) * 0.18f

                samples[index] = softKnee(left * panGainL * depthAtten)
                samples[index + 1] = softKnee(right * panGainR * depthAtten)
            }

            if (hapticsOn) {
                var mono = 0f
                for (c in 0 until channels) mono += samples[index + c]
                mono /= channels
                l1 += (mono - l1) * lpCoef
                l2 += (l1 - l2) * lpCoef
                eSum += (l2 * l2).toDouble()
                eCount++
                if (eCount >= hopFrames) {
                    val rms = sqrt(eSum / eCount).toFloat()
                    eSum = 0.0
                    eCount = 0
                    fastEnv = rms * 0.65f + fastEnv * 0.35f
                    slowEnv = rms * 0.045f + slowEnv * 0.955f
                    val rising = fastEnv > prevFastEnv * RISING_RATIO
                    val threshold = (slowEnv * ONSET_RATIO).coerceAtLeast(MIN_KICK_RMS)
                    if (rising && fastEnv > threshold) {
                        val ratio = ((fastEnv - threshold) / (threshold * 0.85f + 0.001f)).coerceIn(0f, 1f)
                        val isHeavyBassDrop = ratio >= 0.68f && fastEnv > slowEnv * 1.60f
                        val bassDurationMs = if (isHeavyBassDrop) {
                            (105L + (ratio * 95f).toLong()).coerceIn(105L, 200L)
                        } else {
                            0L
                        }
                        PrysmHapticEngine.fireKickPulse(0.42f + ratio * 0.58f, durationMs = bassDurationMs)
                    }
                    prevFastEnv = fastEnv
                }
            }

            gain += (targetGain - gain) * glideCoef
            trim += (targetTrim - trim) * glideCoef
            val scale = gain * trim
            var peak = 0f
            for (channel in 0 until channels) {
                val magnitude = abs(samples[index + channel])
                if (magnitude > peak) peak = magnitude
            }
            peak *= scale
            val wanted = if (peak > LIMIT) LIMIT / peak else 1f
            gr = if (wanted < gr) wanted else gr + (wanted - gr) * releaseCoef
            val applied = scale * gr
            for (channel in 0 until channels) {
                samples[index + channel] *= applied
            }
            index += channels
        }
        currentGain = gain
        currentTrim = trim
        reduction = gr
        lp1 = l1
        lp2 = l2
        punchLp = pLp
        subLpL = sSubL
        subLpR = sSubR
        mudLpL = sMudLoL
        mudLpR = sMudLoR
        mudHpL = sMudHiL
        mudHpR = sMudHiR
        airLpL = sAirL
        airLpR = sAirR
        sideBassLp = sSideBass
        if (orbitOn) {
            PrysmSpatialState.updateOrbitPosition(
                (sin(orbitPhaseRad) * 0.80).toFloat(),
                (cos(orbitPhaseRad) * 0.55).toFloat(),
            )
        }
        blockEnergySum = eSum
        blockFrames = eCount
    }

    private fun softKnee(x: Float): Float {
        val ax = abs(x)
        if (ax <= SOFT_KNEE) return x
        val sign = if (x >= 0f) 1f else -1f
        val excess = (ax - SOFT_KNEE) / (1f - SOFT_KNEE + 0.0001f)
        return sign * (SOFT_KNEE + (1f - SOFT_KNEE) * tanh(excess.toDouble()).toFloat())
    }

    private fun targetGain(): Float = mediaId?.let { runCatching { gainFor(it) }.getOrNull() } ?: 1f

    private fun coefficient(seconds: Double, rate: Int): Float =
        if (rate <= 0) 1f else (1.0 - exp(-1.0 / (seconds * rate))).toFloat()

    private fun onePoleCoef(cutoffHz: Double, rate: Int): Float =
        if (rate <= 0) 0f else (1.0 - exp(-2.0 * PI * cutoffHz / rate)).toFloat()

    companion object {
        private const val LIMIT = 0.985f
        private const val MIN_TRIM = 0.5f
        private const val GLIDE_SECONDS = 0.04
        private const val RELEASE_SECONDS = 0.08
        private const val SETTLED = 1e-4f
        private const val PARK_REDUCTION = 0.97f

        // PRYSM tuned constants for YouTube Music audio
        private const val HAPTIC_CUTOFF_HZ = 95.0
        private const val PUNCH_CUTOFF_HZ = 140.0
        private const val RISING_RATIO = 1.05f
        private const val ONSET_RATIO = 1.28f
        private const val MIN_KICK_RMS = 0.022f
        private const val INSTA_MAKEUP_GAIN = 1.00f
        private const val INSTA_BASS_AMOUNT = 0.12f

        // PRYSM Spatial HD (Float32 Dolby-style earphone DSP)
        private const val SPATIAL_HEADROOM = 0.82f // clean dynamic headroom for panning swings
        private const val SPATIAL_SUB_HZ = 85.0
        private const val SPATIAL_SUB_GAIN = 0.08f
        private const val SPATIAL_MUD_LO_HZ = 180.0
        private const val SPATIAL_MUD_HI_HZ = 360.0
        private const val SPATIAL_MUD_DIP = 0.02f
        private const val SPATIAL_AIR_HZ = 9500.0
        private const val SPATIAL_AIR_TAME = 0.06f // gently smooths 120kbps shrill/metallic highs
        private const val SPATIAL_SIDE_MONO_HZ = 120.0
        private const val SPATIAL_WIDTH = 1.06f
        private const val SOFT_KNEE = 0.94f
    }
}
