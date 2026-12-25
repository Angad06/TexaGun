package dev.lelonio.square.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

class LiquidGlassOpticsTest {

    @Test
    fun roundedRectSdfCenterEdgesAndCorners() {
        val center = LiquidGlassOptics.roundedRectSdf(0f, 0f, 100f, 50f, 20f)
        assertTrue("Center should be strictly inside", center.distance < -49f)

        val rightEdge = LiquidGlassOptics.roundedRectSdf(100f, 0f, 100f, 50f, 20f)
        assertEquals(0f, rightEdge.distance, 1e-3f)
        assertEquals(1f, rightEdge.nx, 1e-3f)
        assertEquals(0f, rightEdge.ny, 1e-3f)

        val corner = LiquidGlassOptics.roundedRectSdf(-95f, -45f, 100f, 50f, 25f)
        assertEquals(hypot(20f, 20f) - 25f, corner.distance, 1e-3f)
        assertEquals(1f, hypot(corner.nx, corner.ny), 1e-3f)
        assertTrue(corner.nx < 0f && corner.ny < 0f)
    }

    @Test
    fun inversePowerBevelSlopeMatchesQwea0Profile() {
        val bezel = 24f
        assertEquals(0f, LiquidGlassOptics.bevelSlope(-30f, bezel, 2.15f), 1e-4f)
        assertEquals(0f, LiquidGlassOptics.bevelSlope(1f, bezel, 2.15f), 1e-4f)
        val atRim = LiquidGlassOptics.bevelSlope(-0.01f, bezel, 2.15f)
        val mid = LiquidGlassOptics.bevelSlope(-6f, bezel, 2.15f)
        val deep = LiquidGlassOptics.bevelSlope(-18f, bezel, 2.15f)
        assertTrue("Bevel slope compresses steeply near edge", atRim > 0.98f && atRim > mid && mid > deep && deep > 0f)

        val quadMid = LiquidGlassOptics.bevelSlope(-12f, bezel, 0f)
        assertEquals(0.25f, quadMid, 1e-3f)
    }

    @Test
    fun dispersionFactorsOrderRgbCorrectly() {
        val (r, g, b) = LiquidGlassOptics.dispersionFactors(0.8f, 0.4f)
        assertTrue("Red bends least, green nominal, blue bends most", r < g && g < b)
        val (fr, fg, fb) = LiquidGlassOptics.dispersionFactors(0f, 0.4f)
        assertEquals(1f, fr, 1e-4f)
        assertEquals(1f, fg, 1e-4f)
        assertEquals(1f, fb, 1e-4f)
    }

    @Test
    fun dualDirectionalSpecularLobes() {
        val front = LiquidGlassOptics.directionalSpecular(-0.58f, -0.81f, -1.1f, 28f, 1f)
        val back = LiquidGlassOptics.directionalSpecular(0.58f, 0.81f, -1.1f, 28f, 1f)
        val side = LiquidGlassOptics.directionalSpecular(0.81f, -0.58f, -1.1f, 28f, 1f)
        val outside = LiquidGlassOptics.directionalSpecular(-0.58f, -0.81f, 4f, 28f, 0f)

        assertTrue("Front and back symmetric lobes both shine brightly", front.frontLobe > 0.9f && back.backLobe > 0.9f)
        assertTrue("Perpendicular side lobes drop near zero", side.totalWhite < 0.02f)
        assertEquals(0f, outside.totalWhite, 1e-4f)
    }

    @Test
    fun tintedGlassMediumAndVibrancyStayBounded() {
        val (mr, mg, mb) = LiquidGlassOptics.tintedGlassMedium(0.10f, 0.11f, 0.14f, 0.1f, 0.6f, 1.0f, 0.72f)
        assertTrue(mr in 0f..1f && mg in 0f..1f && mb in 0f..1f)
        assertTrue("Blue tint dominates tinted medium", mb > mg && mg > mr)

        val (vr, vg, vb) = LiquidGlassOptics.applyVibrancy(0.2f, 0.4f, 0.8f, 1.3f)
        assertTrue(vr in 0f..1f && vg in 0f..1f && vb in 0f..1f)
        assertTrue("Vibrancy preserves hue dominance", vb > vg && vg > vr)
    }

    @Test
    fun extractAccentsFallsBackToIdleGrey() {
        assertEquals(LiquidGlassOptics.DEFAULT_ACCENTS, LiquidGlassOptics.extractAccents(intArrayOf()))
        assertEquals(LiquidGlassOptics.IDLE_GREY_RGB, LiquidGlassOptics.DEFAULT_ACCENTS.primaryRgb)
        val greys = IntArray(64) { 0xFF808080.toInt() }
        assertEquals(LiquidGlassOptics.DEFAULT_ACCENTS, LiquidGlassOptics.extractAccents(greys))
    }

    @Test
    fun extractAccentsAndLuminousLyricColor() {
        val pixels = IntArray(100) { i ->
            if (i < 60) 0xFF0EA5E9.toInt() else 0xFFA855F7.toInt()
        }
        val accents = LiquidGlassOptics.extractAccents(pixels)
        val pb = accents.primaryRgb and 0xFF
        val pr = (accents.primaryRgb shr 16) and 0xFF
        assertTrue("Primary tint matches blue cover", pb > pr)

        val lyricRgb = LiquidGlassOptics.luminousLyricColor(0x0B2545)
        assertTrue("Luminous lyric color is bright and readable", LiquidGlassOptics.luminance(lyricRgb) > 0.65f)
        assertEquals("Grey cover stays crisp white", 0xFFFFFF, LiquidGlassOptics.luminousLyricColor(0x777777))
    }

    @Test
    fun timestampAndProgressHelpers() {
        assertEquals("0:00", LiquidGlassOptics.formatTimestamp(-100L))
        assertEquals("0:00", LiquidGlassOptics.formatTimestamp(0L))
        assertEquals("1:55", LiquidGlassOptics.formatTimestamp(115_000L))
        assertEquals("4:23", LiquidGlassOptics.formatTimestamp(263_000L))
        assertEquals("1:02:05", LiquidGlassOptics.formatTimestamp(3_725_000L))

        assertEquals(0f, LiquidGlassOptics.progressRatio(1000L, 0L), 1e-4f)
        assertEquals(0.5f, LiquidGlassOptics.progressRatio(5_000L, 10_000L), 1e-4f)
        assertEquals(1f, LiquidGlassOptics.progressRatio(15_000L, 10_000L), 1e-4f)
        assertTrue(abs(LiquidGlassOptics.progressInt(5_000L, 10_000L, 200) - 100) == 0)
    }
}
