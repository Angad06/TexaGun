package dev.lelonio.square.playback

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Shared studio-grade Bass Boost + Volume Boost DSP used across BOTH playback
 * paths: Spotify/Soloist ([AudioOutput]) and YouTube Music / Local Files /
 * Spotify Web Playback / Yuma Dual Deck ([EqualizerAudioProcessor]).
 *
 * Designed specifically to eliminate distortion on modern 0 dBFS mastered music:
 * 1. Tight 75 Hz biquad low-shelf (+0..+8.5 dB) instead of muddy 95 Hz (+12 dB).
 * 2. Automatic preamp headroom trim (-0.45 × bassDb) so bass hits deep and full
 *    without slamming vocals or snares into clipping.
 * 3. Smooth parameter ramping (de-zipper) so moving sliders never clicks/crackles.
 * 4. Stereo-linked envelope-following peak limiter (fast attack ~1.2 ms, smooth
 *    release ~120 ms, ceiling 0.94) instead of memoryless sample-by-sample tanh
 *    waveshaping — eliminates harmonic fuzz and crackle on loud kicks.
 */
internal class SoftwareBoostFilter {

    private var lastBassStrength = -1
    private var lastSampleRate = -1

    // Biquad low-shelf coefficients
    private var b0 = 1.0
    private var b1 = 0.0
    private var b2 = 0.0
    private var a1 = 0.0
    private var a2 = 0.0

    // Per-channel filter state (supports up to 8 channels)
    private val x1 = DoubleArray(8)
    private val x2 = DoubleArray(8)
    private val y1 = DoubleArray(8)
    private val y2 = DoubleArray(8)

    // Smooth gain + stereo-linked limiter envelope
    private var smoothedGain = 1.0
    private var limiterGain = 1.0
    private var limiterAttack = 0.0
    private var limiterRelease = 0.0
    private var gainRampCoeff = 0.004

    // Reusable per-frame scratch buffer (avoids allocations on audio thread)
    private var frameScratch = DoubleArray(8)

    private fun updateTiming(sampleRate: Int) {
        if (sampleRate <= 0 || sampleRate == lastSampleRate) return
        val sr = sampleRate.toDouble()
        limiterAttack = 1.0 - Math.exp(-1.0 / (0.0012 * sr))
        limiterRelease = 1.0 - Math.exp(-1.0 / (0.120 * sr))
        gainRampCoeff = 1.0 - Math.exp(-1.0 / (0.015 * sr))
    }

    private fun updateCoefficients(strength: Int, sampleRate: Int) {
        if (strength == lastBassStrength && sampleRate == lastSampleRate) return
        updateTiming(sampleRate)
        lastBassStrength = strength
        lastSampleRate = sampleRate
        if (strength <= 0 || sampleRate <= 0) {
            b0 = 1.0; b1 = 0.0; b2 = 0.0; a1 = 0.0; a2 = 0.0
            x1.fill(0.0); x2.fill(0.0); y1.fill(0.0); y2.fill(0.0)
            return
        }
        // Tight 75 Hz sub-bass shelf up to +8.5 dB for deep punch without mid-bass mud.
        val gainDb = (strength / 1000.0) * 8.5
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * Math.PI * 75.0 / sampleRate.toDouble()
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val slope = 0.90
        val alpha = (sinW0 / 2.0) * sqrt((a + 1.0 / a) * (1.0 / slope - 1.0) + 2.0)
        val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
        val a0 = (a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha
        b0 = (a * ((a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha)) / a0
        b1 = (2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0)) / a0
        b2 = (a * ((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha)) / a0
        a1 = (-2.0 * ((a - 1.0) + (a + 1.0) * cosW0)) / a0
        a2 = ((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha) / a0
    }

    fun apply(data: ByteBuffer, sizeInBytes: Int, channels: Int, sampleRate: Int) {
        val bass = AudioEffects.bassBoost.value.coerceIn(0, 1000)
        val gainMb = AudioEffects.outputGainMb.value.coerceIn(-1500, 1500)
        if (bass == 0 && gainMb == 0 && abs(smoothedGain - 1.0) < 0.001 && limiterGain > 0.999) {
            return
        }
        if (channels <= 0 || sampleRate <= 0 || sizeInBytes <= 1) return

        val ch = channels.coerceIn(1, x1.size)
        updateCoefficients(bass, sampleRate)

        // Headroom trim proportional to bass boost so full-scale tracks stay clean.
        val bassHeadroomDb = -(bass / 1000.0) * 3.8
        // Musical volume boost curve: exact attenuation below 0, smooth clean boost up to +10 dB above 0.
        val userGainDb = if (gainMb <= 0) {
            gainMb / 100.0
        } else {
            (gainMb / 1500.0) * 10.0
        }
        val targetGain = 10.0.pow((userGainDb + bassHeadroomDb) / 20.0)

        val buf = data.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val start = buf.position()
        val totalSamples = sizeInBytes / 2
        val frames = totalSamples / ch
        val ceiling = 0.94

        var frame = 0
        while (frame < frames) {
            // De-zipper target gain smoothly per frame
            smoothedGain += (targetGain - smoothedGain) * gainRampCoeff

            var framePeak = 0.0
            val baseSample = frame * ch
            for (c in 0 until ch) {
                val offset = start + (baseSample + c) * 2
                var x = buf.getShort(offset) / 32768.0
                if (bass > 0) {
                    val y = b0 * x + b1 * x1[c] + b2 * x2[c] - a1 * y1[c] - a2 * y2[c]
                    x2[c] = x1[c]
                    x1[c] = x
                    y2[c] = y1[c]
                    y1[c] = y
                    x = y
                }
                x *= smoothedGain
                frameScratch[c] = x
                val a = abs(x)
                if (a > framePeak) framePeak = a
            }

            // Stereo-linked soft peak limiter (prevents clipping fuzz & preserves image)
            val neededGain = if (framePeak > ceiling) ceiling / framePeak else 1.0
            val coeff = if (neededGain < limiterGain) limiterAttack else limiterRelease
            limiterGain += (neededGain - limiterGain) * coeff
            val finalGain = if (limiterGain * framePeak > 0.992) 0.992 / max(0.992, framePeak) else limiterGain

            for (c in 0 until ch) {
                val offset = start + (baseSample + c) * 2
                val out = (frameScratch[c] * finalGain).coerceIn(-0.995, 0.995)
                buf.putShort(offset, (out * 32767.0).toInt().toShort())
            }
            frame++
        }
    }

    fun reset() {
        x1.fill(0.0)
        x2.fill(0.0)
        y1.fill(0.0)
        y2.fill(0.0)
        limiterGain = 1.0
        smoothedGain = 1.0
        lastBassStrength = -1
    }
}
