package com.music.bitchord.playback

import com.music.bitchord.playback.audio.AudioBlock
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Dial loudness normalization + peak limiter + PRYSM real-time PCM Kick-Bass Haptics
 * and optional "Insta Punch" speaker warmth mode.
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
        fastEnv = 0f
        slowEnv = 0f
        prevFastEnv = 0f
        blockEnergySum = 0.0
        blockFrames = 0
    }

    /**
     * Keeps DspChain feeding audio blocks whenever PRYSM Music Haptics or Insta Punch is ON.
     * Remains bit-exact idle when all features are OFF.
     */
    val isIdle: Boolean
        get() = !PrysmHapticEngine.hapticsEnabled.value &&
            !PrysmHapticEngine.instaPunchEnabled.value &&
            !holdLimiter && !snap && currentGain == 1f && currentTrim == 1f &&
            reduction == 1f && trimTarget >= 1f && targetGain() == 1f

    fun process(block: AudioBlock) {
        val frames = block.frameCount
        val channels = channelCount
        if (frames == 0 || channels < 1 || sampleRate <= 0) return

        val hapticsOn = PrysmHapticEngine.hapticsEnabled.value
        val instaPunchOn = PrysmHapticEngine.instaPunchEnabled.value

        val targetGain = targetGain() * if (instaPunchOn) INSTA_MAKEUP_GAIN else 1f
        val targetTrim = trimTarget
        if (snap) {
            currentGain = targetGain
            currentTrim = targetTrim
            snap = false
        }

        if (!hapticsOn && !instaPunchOn && !holdLimiter && targetGain == 1f && targetTrim >= 1f &&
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
        blockEnergySum = eSum
        blockFrames = eCount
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
        private const val INSTA_MAKEUP_GAIN = 1.18f
        private const val INSTA_BASS_AMOUNT = 0.34f
    }
}
