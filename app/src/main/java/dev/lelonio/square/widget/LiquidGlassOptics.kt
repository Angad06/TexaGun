// Optical bevel profile, per-channel dispersion, tinted-glass medium, vibrancy
// curve, and dual directional specular lobes ported from QWEA0/Liquid-Glass-Android
// (GlassLensRenderer.kt & GlassRuntimeEffects.kt), MIT License:
//   https://github.com/QWEA0/Liquid-Glass-Android
//
// Android home-screen widgets run inside the launcher via RemoteViews and cannot
// attach LiquidGlassView or live AGSL shaders over the wallpaper, so the same
// physical equations are evaluated into a transparent ARGB_8888 slab with an
// iridescent bevel rim, album-art tint (or neutral grey when idle), and glowing
// synced lyric ink matching LyricsView.

package dev.lelonio.square.widget

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

internal object LiquidGlassOptics {

    data class SdfSample(
        /** Signed distance to the rounded-rect edge; negative inside, positive outside. */
        val distance: Float,
        /** Outward unit normal X component. */
        val nx: Float,
        /** Outward unit normal Y component. */
        val ny: Float,
    )

    data class AccentPair(
        val primaryRgb: Int,
        val secondaryRgb: Int,
    )

    data class SpecularSample(
        val hairline: Float,
        val inwardGlow: Float,
        val frontLobe: Float,
        val backLobe: Float,
    ) {
        val totalWhite: Float
            get() = hairline * 0.78f * (frontLobe + backLobe) + inwardGlow * 0.22f * frontLobe
    }

    /** Neutral translucent grey tint used when nothing is playing. */
    const val IDLE_GREY_RGB = 0x8A8E96

    val DEFAULT_ACCENTS = AccentPair(
        primaryRgb = IDLE_GREY_RGB,
        secondaryRgb = 0xA2A6AF,
    )

    /**
     * Exact signed distance and outward unit normal for a rounded rectangle
     * centred at (0, 0) with half-extents ([halfW], [halfH]) and corner [radius].
     */
    fun roundedRectSdf(
        px: Float,
        py: Float,
        halfW: Float,
        halfH: Float,
        radius: Float,
    ): SdfSample {
        val r = radius.coerceIn(0f, min(halfW, halfH))
        val bx = halfW - r
        val by = halfH - r
        val ax = abs(px)
        val ay = abs(py)
        val qx = ax - bx
        val qy = ay - by

        val sx = if (px >= 0f) 1f else -1f
        val sy = if (py >= 0f) 1f else -1f

        return if (qx > 0f || qy > 0f) {
            val ox = max(qx, 0f)
            val oy = max(qy, 0f)
            val len = hypot(ox, oy)
            val invLen = if (len > 1e-5f) 1f / len else 0f
            SdfSample(
                distance = len - r,
                nx = ox * invLen * sx,
                ny = oy * invLen * sy,
            )
        } else {
            val dist = max(qx, qy) - r
            if (qx > qy) {
                SdfSample(distance = dist, nx = sx, ny = 0f)
            } else {
                SdfSample(distance = dist, nx = 0f, ny = sy)
            }
        }
    }

    fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        if (edge0 == edge1) return if (x < edge0) 0f else 1f
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** Anti-aliased coverage across an SDF boundary (matching QWEA0's 1.5px feather). */
    fun edgeCoverage(signedDist: Float, aaWidth: Float = 1.5f): Float =
        ((0.5f - signedDist / max(aaWidth, 0.01f))).coerceIn(0f, 1f)

    /**
     * Inverse-power ("gravitational lens") bevel slope from QWEA0/Liquid-Glass-Android:
     * `slope = ((1 + 4t)^-falloff - 5^-falloff) / (1 - 5^-falloff)`.
     * Concentrates optical bending into the outer bevel pixels with a smooth tail inside.
     */
    fun bevelSlope(signedDist: Float, bezelWidth: Float, falloff: Float = 2.0f): Float {
        if (signedDist >= 0f || bezelWidth <= 1e-4f) return 0f
        val t = (-signedDist / bezelWidth).coerceIn(0f, 1f)
        if (falloff <= 0.001f) {
            val edge = 1f - t
            return edge * edge
        }
        val gB = 5f.pow(-falloff)
        return (((1f + 4f * t).pow(-falloff) - gB) / (1f - gB)).coerceIn(0f, 1f)
    }

    /**
     * Per-channel dispersion multipliers along the refracted bevel normal:
     * red bends least, green nominal, blue bends most.
     */
    fun dispersionFactors(slope: Float, dispersion: Float): Triple<Float, Float, Float> {
        val d = (dispersion * slope).coerceIn(0f, 0.95f)
        return Triple(1f - d, 1f, 1f + d)
    }

    /**
     * Dual symmetric directional specular lobes ported from QWEA0/Liquid-Glass-Android:
     * front-lit side carries both crisp hairline + inward glow; opposing side carries
     * an equal-peak internal wall reflection hairline (`pow(max(±facing, 0), 4.5)`).
     */
    fun directionalSpecular(
        nx: Float,
        ny: Float,
        signedDist: Float,
        bevelWidth: Float,
        coverage: Float,
        lightX: Float = -0.58f,
        lightY: Float = -0.81f,
        rimBandMax: Float = 10f,
    ): SpecularSample {
        if (signedDist > 1.2f || coverage <= 0.002f) {
            return SpecularSample(0f, 0f, 0f, 0f)
        }
        val facing = nx * -lightX + ny * -lightY
        val lobeF = max(facing, 0f).pow(4.5f)
        val lobeB = max(-facing, 0f).pow(4.5f)

        val bandW = (bevelWidth * 0.34f).coerceIn(2.5f, rimBandMax)
        val glowIn = ((-signedDist - 1.0f) / 2.0f).coerceIn(0f, 1f)
        val glow = glowIn * (1f - (-signedDist - 3.0f) / bandW).coerceIn(0f, 1f).pow(1.5f) * coverage
        val hair = (1f - abs(signedDist + 1.1f) / 2.1f).coerceIn(0f, 1f) * coverage
        return SpecularSample(hair, glow, lobeF, lobeB)
    }

    /**
     * Subtle iridescent prismatic spectral fringe (cyan / ice-blue / violet / soft
     * warm rose-amber) sweeping around the curved glass bevel corners, giving the
     * iconic liquid-glass refraction border.
     */
    fun prismaticRimRgb(px: Float, py: Float, nx: Float, ny: Float, phase: Float = 0f): Triple<Float, Float, Float> {
        // Combine normal angle and subtle spatial sweep so corners catch smooth spectral arcs.
        val angle = (nx * 1.9f - ny * 2.2f) + (px * 0.008f + py * 0.011f) + phase
        val r = 0.55f + 0.45f * cos(angle + 0.15f)
        val g = 0.62f + 0.38f * cos(angle + 2.25f)
        val b = 0.72f + 0.28f * cos(angle + 4.05f)
        return Triple(r.coerceIn(0f, 1f), g.coerceIn(0f, 1f), b.coerceIn(0f, 1f))
    }

    /**
     * Physical tinted-glass medium (absorption + scattering) from QWEA0/Liquid-Glass-Android.
     * Applied before specular lighting so surface reflections stay crisp and un-tinted.
     */
    fun tintedGlassMedium(
        baseR: Float,
        baseG: Float,
        baseB: Float,
        tintR: Float,
        tintG: Float,
        tintB: Float,
        amount: Float,
    ): Triple<Float, Float, Float> {
        val a = amount.coerceIn(0f, 1f)
        if (a <= 0.002f) return Triple(baseR, baseG, baseB)
        val lum = 0.2126f * baseR + 0.7152f * baseG + 0.0722f * baseB
        val absR = baseR * (0.15f + tintR * 0.85f)
        val absG = baseG * (0.15f + tintG * 0.85f)
        val absB = baseB * (0.15f + tintB * 0.85f)
        val scatter = 0.44f * (1f - lum)
        val outR = (absR + tintR * scatter).coerceIn(0f, 1f)
        val outG = (absG + tintG * scatter).coerceIn(0f, 1f)
        val outB = (absB + tintB * scatter).coerceIn(0f, 1f)
        return Triple(
            baseR + (outR - baseR) * a,
            baseG + (outG - baseG) * a,
            baseB + (outB - baseB) * a,
        )
    }

    /**
     * Non-linear vibrancy curve from QWEA0/GlassRuntimeEffects:
     * lifts muted colors more while protecting vivid tones and bright highlights.
     */
    fun applyVibrancy(r: Float, g: Float, b: Float, satFactor: Float): Triple<Float, Float, Float> {
        val lum = 0.2126f * r + 0.7152f * g + 0.0722f * b
        if (satFactor <= 1f) {
            return Triple(
                (lum + (r - lum) * satFactor).coerceIn(0f, 1f),
                (lum + (g - lum) * satFactor).coerceIn(0f, 1f),
                (lum + (b - lum) * satFactor).coerceIn(0f, 1f),
            )
        }
        val satNow = max(r, max(g, b)) - min(r, min(g, b))
        val room = 1f - smoothstep(0.20f, 0.85f, satNow)
        val hl = 1f - smoothstep(0.75f, 0.98f, lum)
        val amount = 1f + (satFactor - 1f) * (0.3f + 0.7f * room * hl)
        return Triple(
            (lum + (r - lum) * amount).coerceIn(0f, 1f),
            (lum + (g - lum) * amount).coerceIn(0f, 1f),
            (lum + (b - lum) * amount).coerceIn(0f, 1f),
        )
    }

    /**
     * Subtle curved corner boost so the iridescent rim shines brightest along the
     * rounded corners and diagonal arcs, matching the liquid glass reference slab.
     */
    fun cornerRimBoost(nx: Float, ny: Float): Float {
        val cornerness = abs(nx * ny) * 2f // 0 on straight edges, 1 at 45° corners
        val diagBias = 0.5f + 0.5f * abs(nx - ny) * 0.707f
        return (0.48f + 0.52f * cornerness.pow(0.75f) + 0.22f * diagBias).coerceIn(0f, 1.35f)
    }

    /**
     * Perceptual luminance [0..1] for an RGB integer using Rec.709 weights.
     */
    fun luminance(rgb: Int): Float {
        val r = ((rgb shr 16) and 0xFF) / 255f
        val g = ((rgb shr 8) and 0xFF) / 255f
        val b = (rgb and 0xFF) / 255f
        return 0.2126f * r + 0.7152f * g + 0.0722f * b
    }

    /**
     * Extracts primary and secondary vibrant tint colors from album artwork pixels.
     * Falls back to translucent neutral grey when no vivid color is present.
     */
    fun extractAccents(argbPixels: IntArray): AccentPair {
        if (argbPixels.isEmpty()) return DEFAULT_ACCENTS
        val buckets = 12
        val weights = FloatArray(buckets)
        val sumR = FloatArray(buckets)
        val sumG = FloatArray(buckets)
        val sumB = FloatArray(buckets)

        for (p in argbPixels) {
            val a = (p ushr 24) and 0xFF
            if (a < 128) continue
            val r = ((p shr 16) and 0xFF) / 255f
            val g = ((p shr 8) and 0xFF) / 255f
            val b = (p and 0xFF) / 255f
            val mx = max(r, max(g, b))
            val mn = min(r, min(g, b))
            val delta = mx - mn
            if (delta < 0.07f || mx < 0.12f) continue

            val sat = delta / mx
            val hue = when {
                mx == r -> (((g - b) / delta) % 6f + 6f) % 6f
                mx == g -> ((b - r) / delta) + 2f
                else -> ((r - g) / delta) + 4f
            }
            val bucket = (hue * 2f).toInt().coerceIn(0, buckets - 1)
            val valueWeight = 1f - abs(mx - 0.65f) * 0.65f
            val w = sat * sat * max(valueWeight, 0.25f)
            weights[bucket] += w
            sumR[bucket] += r * w
            sumG[bucket] += g * w
            sumB[bucket] += b * w
        }

        var bestIdx = -1
        var bestWeight = 0f
        for (i in 0 until buckets) {
            if (weights[i] > bestWeight) {
                bestWeight = weights[i]
                bestIdx = i
            }
        }
        if (bestIdx < 0 || bestWeight < 0.45f) return DEFAULT_ACCENTS

        var secondIdx = -1
        var secondWeight = 0f
        for (i in 0 until buckets) {
            val cyclicDist = min(abs(i - bestIdx), buckets - abs(i - bestIdx))
            if (cyclicDist >= 2 && weights[i] > secondWeight) {
                secondWeight = weights[i]
                secondIdx = i
            }
        }

        fun bucketRgb(idx: Int): Int {
            val w = weights[idx].coerceAtLeast(1e-5f)
            val r = (sumR[idx] / w).coerceIn(0f, 1f)
            val g = (sumG[idx] / w).coerceIn(0f, 1f)
            val b = (sumB[idx] / w).coerceIn(0f, 1f)
            val (vr, vg, vb) = applyVibrancy(r, g, b, 1.32f)
            val ri = (vr * 255f).toInt().coerceIn(0, 255)
            val gi = (vg * 255f).toInt().coerceIn(0, 255)
            val bi = (vb * 255f).toInt().coerceIn(0, 255)
            return (ri shl 16) or (gi shl 8) or bi
        }

        val primary = bucketRgb(bestIdx)
        val secondary = if (secondIdx >= 0 && secondWeight > bestWeight * 0.16f) {
            bucketRgb(secondIdx)
        } else {
            val pr = (primary shr 16) and 0xFF
            val pg = (primary shr 8) and 0xFF
            val pb = primary and 0xFF
            val sr = (pr * 0.72f + 0x7A * 0.28f).toInt().coerceIn(0, 255)
            val sg = (pg * 0.72f + 0xA8 * 0.28f).toInt().coerceIn(0, 255)
            val sb = (pb * 0.72f + 0xFF * 0.28f).toInt().coerceIn(0, 255)
            (sr shl 16) or (sg shl 8) or sb
        }
        return AccentPair(primary, secondary)
    }

    /**
     * Lifts a track's dominant RGB accent into a luminous, legible lyric glow color
     * (mirrors `dynamicLyricsColor` in `LyricsView.kt`). Keeps monochrome covers crisp white.
     */
    fun luminousLyricColor(accentRgb: Int): Int {
        val r = ((accentRgb shr 16) and 0xFF) / 255f
        val g = ((accentRgb shr 8) and 0xFF) / 255f
        val b = (accentRgb and 0xFF) / 255f
        val mx = max(r, max(g, b))
        val mn = min(r, min(g, b))
        val d = mx - mn
        val l = (mx + mn) * 0.5f
        val s = if (d < 1e-4f) 0f else d / (1f - abs(2f * l - 1f)).coerceAtLeast(1e-4f)
        if (s < 0.12f) return 0xFFFFFF
        val h = when {
            mx == r -> (((g - b) / d) % 6f + 6f) % 6f
            mx == g -> ((b - r) / d) + 2f
            else -> ((r - g) / d) + 4f
        } / 6f
        val targetS = s.coerceIn(0.36f, 0.82f)
        val targetL = l.coerceIn(0.76f, 0.88f)
        return hslToRgb(h, targetS, targetL)
    }

    private fun hslToRgb(h: Float, s: Float, l: Float): Int {
        val c = (1f - abs(2f * l - 1f)) * s
        val x = c * (1f - abs((h * 6f) % 2f - 1f))
        val m = l - c * 0.5f
        val (r1, g1, b1) = when ((h * 6f).toInt().coerceIn(0, 5)) {
            0 -> Triple(c, x, 0f)
            1 -> Triple(x, c, 0f)
            2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c)
            4 -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val r = ((r1 + m) * 255f).toInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255f).toInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255f).toInt().coerceIn(0, 255)
        return (r shl 16) or (g shl 8) or b
    }

    /** Formats playback time in milliseconds as `m:ss` or `h:mm:ss`. */
    fun formatTimestamp(ms: Long): String {
        if (ms <= 0L) return "0:00"
        val totalSeconds = ms / 1_000L
        val seconds = totalSeconds % 60L
        val minutes = (totalSeconds / 60L) % 60L
        val hours = totalSeconds / 3_600L
        return if (hours > 0L) {
            "$hours:${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}"
        } else {
            "$minutes:${seconds.toString().padStart(2, '0')}"
        }
    }

    fun progressRatio(positionMs: Long, durationMs: Long): Float {
        if (durationMs <= 0L || positionMs <= 0L) return 0f
        return (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    }

    fun progressInt(positionMs: Long, durationMs: Long, max: Int = 1000): Int =
        (progressRatio(positionMs, durationMs) * max).toInt().coerceIn(0, max)

    /** Gentle sinusoidal wave used for subtle glass sheen modulation. */
    fun liquidSheenWave(nx: Float, ny: Float): Float =
        0.5f + 0.5f * sin(nx * 1.9f - ny * 1.6f + PI.toFloat() * 0.25f)
}
