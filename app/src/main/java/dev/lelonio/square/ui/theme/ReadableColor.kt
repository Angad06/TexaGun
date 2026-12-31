package dev.lelonio.square.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.math.max
import kotlin.math.min

/**
 * Fluidify-inspired artwork color readability utilities.
 *
 * Ensures album-art-derived tints and accents stay vibrant yet meet contrast
 * floors against both light and dark glass surfaces.
 */
internal object FluidColorMath {
    const val ReadableContrast = 4.6f
    const val ShapeContrast = 3.2f

    fun contrastRatio(a: Color, b: Color): Float {
        val la = a.luminance()
        val lb = b.luminance()
        val hi = max(la, lb)
        val lo = min(la, lb)
        return (hi + 0.05f) / (lo + 0.05f)
    }

    /**
     * Adjusts [preferred] lightness toward white or black until it achieves at
     * least [minContrast] against [background] while preserving hue.
     */
    fun readableOn(
        preferred: Color,
        background: Color,
        minContrast: Float = ShapeContrast,
    ): Color {
        val base = preferred.copy(alpha = 1f)
        val bg = background.copy(alpha = 1f)
        if (contrastRatio(base, bg) >= minContrast) return base
        val target = if (contrastRatio(Color.White, bg) >= contrastRatio(Color.Black, bg)) {
            Color.White
        } else {
            Color.Black
        }
        var lo = 0f
        var hi = 1f
        repeat(12) {
            val mid = (lo + hi) * 0.5f
            val candidate = androidx.compose.ui.graphics.lerp(base, target, mid)
            if (contrastRatio(candidate, bg) >= minContrast) hi = mid else lo = mid
        }
        return androidx.compose.ui.graphics.lerp(base, target, hi)
    }

    /** Softly enriches an album-art hue for dark glass surfaces without washing out. */
    fun richAuraColor(color: Color): Color {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(
            android.graphics.Color.rgb(
                (color.red * 255).toInt(),
                (color.green * 255).toInt(),
                (color.blue * 255).toInt(),
            ),
            hsv,
        )
        hsv[1] = (hsv[1] * 1.18f).coerceIn(0.24f, 0.88f)
        hsv[2] = hsv[2].coerceIn(0.28f, 0.78f)
        return Color(android.graphics.Color.HSVToColor(hsv))
    }
}
