package dev.lelonio.square.ui.theme

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

/**
 * Apple-calibrated motion tokens ported from Fluidify / Fluid Engine (`FluidMotion`).
 *
 * Converts SwiftUI-style `response` (seconds) into exact Compose spring stiffness:
 * `omega = 2 * PI / response`, `stiffness = omega * omega`.
 */
object FluidMotion {
    private const val TwoPi = 6.283185307179586

    /** Monotonic cubic interpolation over 30fps samples (WWDC25 tab/player contours). */
    private fun tabContour(vararg samples: Float): TweenSpec<Float> = tween(
        durationMillis = ((samples.size - 1) * 1001f / 30f + 0.5f).toInt(),
        easing = Easing { fraction ->
            val position = fraction.coerceIn(0f, 1f) * samples.lastIndex
            val i = position.toInt().coerceAtMost(samples.lastIndex - 1)
            val u = position - i
            val delta = samples[i + 1] - samples[i]
            fun tangent(index: Int): Float {
                if (index == 0 || index == samples.lastIndex) return 0f
                val a = samples[index] - samples[index - 1]
                val b = samples[index + 1] - samples[index]
                return if (a * b > 0f) 2f * a * b / (a + b) else 0f
            }
            samples[i] + u * ((1f - u) * ((1f - u) * tangent(i) - u * tangent(i + 1)) + u * (3f - 2f * u) * delta)
        },
    )

    val FloatingTabFold: TweenSpec<Float> = tabContour(0f, 0.05f, 0.52f, 0.70f, 0.86f, 0.94f, 0.98f, 1f)
    val TabBarPlayer: TweenSpec<Float> = tabContour(0f, 0.02f, 0.30f, 0.46f, 0.65f, 0.80f, 0.91f, 1f)
    val TabBarSearch: TweenSpec<Float> = tabContour(0f, 0.31f, 0.59f, 0.94f, 1f)
    val FloatingTabSearchPage: TweenSpec<Float> = tabContour(0f, 0f, 0.60f, 0.97f, 1f)

    fun stiffnessForResponse(response: Double): Float {
        val omega = TwoPi / response
        return (omega * omega).toFloat()
    }

    /** ~0.20s. Micro-feedback that lands before the finger lifts. */
    val ResponseInstant = stiffnessForResponse(0.20)

    /** ~0.26s. Large title handoff. */
    val ResponseTitle = stiffnessForResponse(0.26)

    /** ~0.30s. Press states, switches, chrome cross-fades. */
    val ResponseSnappy = stiffnessForResponse(0.30)

    /** ~0.38s. List changes, selection, most enter/exit. */
    val ResponseStandard = stiffnessForResponse(0.38)

    /** ~0.50s. Large surfaces: sheets, expanding cards, hero player. */
    val ResponseSmooth = stiffnessForResponse(0.50)

    /** ~0.62s. Full-screen or long-travel movement. */
    val ResponseGentle = stiffnessForResponse(0.62)

    /** Critically damped: no bounce on navigation bars, backgrounds, opacity. */
    const val DampingChrome = 1f

    /** Whisper of settle. */
    const val DampingStandard = 0.9f

    /** Visible settle for playful elements. */
    const val DampingFluid = 0.74f

    fun <T> instant(): SpringSpec<T> = spring(DampingChrome, ResponseInstant)
    fun <T> snappy(): SpringSpec<T> = spring(DampingChrome, ResponseSnappy)
    fun <T> standard(): SpringSpec<T> = spring(DampingStandard, ResponseStandard)
    fun <T> smooth(): SpringSpec<T> = spring(DampingStandard, ResponseSmooth)
    fun <T> gentle(): SpringSpec<T> = spring(DampingChrome, ResponseGentle)
    fun <T> fluid(): SpringSpec<T> = spring(DampingFluid, ResponseStandard)

    fun intSize(
        dampingRatio: Float = DampingChrome,
        stiffness: Float = ResponseStandard,
    ): SpringSpec<androidx.compose.ui.unit.IntSize> = spring(
        dampingRatio = dampingRatio,
        stiffness = stiffness,
        visibilityThreshold = androidx.compose.ui.unit.IntSize.VisibilityThreshold,
    )

    fun intOffset(
        dampingRatio: Float = DampingStandard,
        stiffness: Float = ResponseStandard,
    ): SpringSpec<androidx.compose.ui.unit.IntOffset> = spring(
        dampingRatio = dampingRatio,
        stiffness = stiffness,
        visibilityThreshold = androidx.compose.ui.unit.IntOffset.VisibilityThreshold,
    )

    private val EnterEasing = androidx.compose.animation.core.CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    private val ExitEasing = androidx.compose.animation.core.CubicBezierEasing(0.4f, 0f, 1f, 1f)

    fun fadeIn(durationMs: Int = 220): TweenSpec<Float> = tween(durationMs, easing = EnterEasing)
    fun fadeOut(durationMs: Int = 160): TweenSpec<Float> = tween(durationMs, easing = ExitEasing)
    fun crossFade(durationMs: Int = 280): TweenSpec<Float> = tween(durationMs, easing = EnterEasing)
    fun color(durationMs: Int = 600): androidx.compose.animation.core.FiniteAnimationSpec<androidx.compose.ui.graphics.Color> =
        tween(durationMs, easing = EnterEasing)

    fun loop(durationMs: Int): androidx.compose.animation.core.InfiniteRepeatableSpec<Float> =
        androidx.compose.animation.core.infiniteRepeatable(
            animation = tween(durationMs, easing = androidx.compose.animation.core.LinearEasing),
            repeatMode = androidx.compose.animation.core.RepeatMode.Restart,
        )
}
