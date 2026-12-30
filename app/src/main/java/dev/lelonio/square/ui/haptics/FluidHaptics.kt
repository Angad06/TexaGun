package dev.lelonio.square.ui.haptics

import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import java.util.concurrent.Executors

/**
 * Fluidify's haptic vocabulary, ported for TexaGun/HexaGun.
 *
 * Uses Android API 30+ `VibrationEffect.Composition` primitives when the device
 * supports them (for crisp iOS-like ticks, clicks, ramps, and detents) and falls
 * back gracefully to tuned platform haptic constants on older or simpler motors.
 *
 * Continuous ticks ([continuous] = true) are rate-limited and suppressed in
 * power-save mode so scrubbing and fast drags never buzz or drain battery.
 */
enum class FluidHapticEvent(val continuous: Boolean = false) {
    Tap,
    Confirm,
    Reject,
    ToggleOn,
    ToggleOff,
    Threshold,
    Tick(continuous = true),
    FrequentTick(continuous = true),
    GestureStart,
    GestureEnd,
    Open,
    Close,
    Success,
    Warning,
    Error,
    DragTick(continuous = true),
    PressDown,
    PressRelease,
    PressClick,
}

enum class FluidHapticEngine { Composition, Platform, Off }

interface FluidHaptics {
    val engine: FluidHapticEngine
    fun play(event: FluidHapticEvent)
}

object NoOpFluidHaptics : FluidHaptics {
    override val engine: FluidHapticEngine = FluidHapticEngine.Off
    override fun play(event: FluidHapticEvent) = Unit
}

val LocalFluidHaptics: ProvidableCompositionLocal<FluidHaptics> =
    staticCompositionLocalOf { NoOpFluidHaptics }

@Composable
fun rememberFluidHaptics(): FluidHaptics = LocalFluidHaptics.current

private object HapticPrimitive {
    const val CLICK = 1
    const val THUD = 2
    const val QUICK_RISE = 4
    const val QUICK_FALL = 6
    const val TICK = 7
    const val LOW_TICK = 8

    val all = intArrayOf(CLICK, THUD, QUICK_RISE, QUICK_FALL, TICK, LOW_TICK)
}

private data class HapticStep(val id: Int, val scale: Float, val delayMs: Int = 0)

private object FluidHapticPatterns {
    val platformOnly = setOf(
        FluidHapticEvent.PressDown,
        FluidHapticEvent.PressRelease,
        FluidHapticEvent.PressClick,
    )

    val coalescible = setOf(
        FluidHapticEvent.Tap,
        FluidHapticEvent.Confirm,
        FluidHapticEvent.Open,
        FluidHapticEvent.Close,
    )

    fun composition(event: FluidHapticEvent): List<HapticStep> = when (event) {
        FluidHapticEvent.Tap -> listOf(HapticStep(HapticPrimitive.LOW_TICK, 0.22f))
        FluidHapticEvent.Confirm -> listOf(HapticStep(HapticPrimitive.TICK, 0.32f))
        FluidHapticEvent.Reject -> listOf(
            HapticStep(HapticPrimitive.LOW_TICK, 0.45f),
            HapticStep(HapticPrimitive.LOW_TICK, 0.35f, 55),
        )
        FluidHapticEvent.ToggleOn -> listOf(
            HapticStep(HapticPrimitive.LOW_TICK, 0.24f),
            HapticStep(HapticPrimitive.TICK, 0.22f, 28),
        )
        FluidHapticEvent.ToggleOff -> listOf(HapticStep(HapticPrimitive.LOW_TICK, 0.20f))
        FluidHapticEvent.Threshold -> listOf(HapticStep(HapticPrimitive.TICK, 0.34f))
        FluidHapticEvent.Tick -> listOf(HapticStep(HapticPrimitive.LOW_TICK, 0.14f))
        FluidHapticEvent.FrequentTick -> listOf(HapticStep(HapticPrimitive.LOW_TICK, 0.10f))
        FluidHapticEvent.DragTick -> listOf(HapticStep(HapticPrimitive.LOW_TICK, 0.09f))
        FluidHapticEvent.GestureStart -> listOf(HapticStep(HapticPrimitive.QUICK_RISE, 0.18f))
        FluidHapticEvent.GestureEnd -> listOf(HapticStep(HapticPrimitive.QUICK_FALL, 0.18f))
        FluidHapticEvent.Open -> listOf(HapticStep(HapticPrimitive.TICK, 0.26f))
        FluidHapticEvent.Close -> listOf(HapticStep(HapticPrimitive.LOW_TICK, 0.18f))
        FluidHapticEvent.Success -> listOf(
            HapticStep(HapticPrimitive.LOW_TICK, 0.25f),
            HapticStep(HapticPrimitive.TICK, 0.38f, 60),
        )
        FluidHapticEvent.Warning -> listOf(
            HapticStep(HapticPrimitive.THUD, 0.32f),
            HapticStep(HapticPrimitive.LOW_TICK, 0.24f, 65),
        )
        FluidHapticEvent.Error -> listOf(
            HapticStep(HapticPrimitive.THUD, 0.42f),
            HapticStep(HapticPrimitive.THUD, 0.36f, 75),
        )
        FluidHapticEvent.PressDown,
        FluidHapticEvent.PressRelease,
        FluidHapticEvent.PressClick -> emptyList()
    }

    fun fallbackConstant(event: FluidHapticEvent): Int = when (event) {
        FluidHapticEvent.PressDown,
        FluidHapticEvent.PressRelease -> if (Build.VERSION.SDK_INT >= 34) {
            HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        FluidHapticEvent.PressClick -> HapticFeedbackConstants.CLOCK_TICK
        FluidHapticEvent.ToggleOn -> if (Build.VERSION.SDK_INT >= 34) {
            HapticFeedbackConstants.TOGGLE_ON
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        FluidHapticEvent.ToggleOff -> if (Build.VERSION.SDK_INT >= 34) {
            HapticFeedbackConstants.TOGGLE_OFF
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        FluidHapticEvent.Confirm,
        FluidHapticEvent.Success -> if (Build.VERSION.SDK_INT >= 30) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        FluidHapticEvent.Reject,
        FluidHapticEvent.Error,
        FluidHapticEvent.Warning -> if (Build.VERSION.SDK_INT >= 30) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        FluidHapticEvent.GestureStart -> if (Build.VERSION.SDK_INT >= 30) {
            HapticFeedbackConstants.GESTURE_START
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        FluidHapticEvent.GestureEnd,
        FluidHapticEvent.Threshold -> if (Build.VERSION.SDK_INT >= 30) {
            HapticFeedbackConstants.GESTURE_END
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        FluidHapticEvent.Tick,
        FluidHapticEvent.FrequentTick,
        FluidHapticEvent.DragTick -> if (Build.VERSION.SDK_INT >= 34) {
            HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        FluidHapticEvent.Tap,
        FluidHapticEvent.Open,
        FluidHapticEvent.Close -> HapticFeedbackConstants.CLOCK_TICK
    }
}

private class AndroidFluidHaptics(
    context: Context,
    private val view: View,
    private val fallback: HapticFeedback,
    private val enabled: () -> Boolean,
) : FluidHaptics {
    private val appContext = context.applicationContext
    private val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private val hasVibrator: Boolean = vibrator?.hasVibrator() == true
    private val supportedPrimitives: Set<Int> by lazy {
        val vib = vibrator
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || vib == null || !hasVibrator) {
            emptySet()
        } else {
            runCatching {
                val flags = vib.arePrimitivesSupported(*HapticPrimitive.all)
                buildSet {
                    HapticPrimitive.all.forEachIndexed { index, id ->
                        if (flags.getOrNull(index) == true) add(id)
                    }
                }
            }.getOrDefault(emptySet())
        }
    }

    private val composable = BooleanArray(FluidHapticEvent.entries.size) { index ->
        val event = FluidHapticEvent.entries[index]
        event !in FluidHapticPatterns.platformOnly &&
            FluidHapticPatterns.composition(event).all { it.id in supportedPrimitives }
    }

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "fluid-haptics").apply { isDaemon = true }
    }

    @Volatile
    private var lastContinuousAt = 0L

    @Volatile
    private var lastDiscreteAt = 0L

    override val engine: FluidHapticEngine
        get() = when {
            !hasVibrator -> FluidHapticEngine.Off
            supportedPrimitives.isNotEmpty() -> FluidHapticEngine.Composition
            else -> FluidHapticEngine.Platform
        }

    override fun play(event: FluidHapticEvent) {
        if (!enabled() || !hasVibrator) return
        if (event in FluidHapticPatterns.platformOnly) {
            performViewConstant(FluidHapticPatterns.fallbackConstant(event))
            return
        }
        val now = System.currentTimeMillis()
        if (event.continuous) {
            if (powerManager?.isPowerSaveMode == true) return
            if (now - lastContinuousAt < CONTINUOUS_MIN_GAP_MS) return
            lastContinuousAt = now
        } else if (event in FluidHapticPatterns.coalescible) {
            if (now - lastDiscreteAt < COALESCE_GAP_MS) return
            lastDiscreteAt = now
        }

        val vib = vibrator
        if (composable[event.ordinal] && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && vib != null) {
            val steps = FluidHapticPatterns.composition(event)
            executor.execute {
                runCatching {
                    val composition = VibrationEffect.startComposition()
                    steps.forEach { step ->
                        composition.addPrimitive(step.id, step.scale.coerceIn(0f, 1f), step.delayMs)
                    }
                    val effect = composition.compose()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        vib.vibrate(
                            effect,
                            VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH),
                        )
                    } else {
                        vib.vibrate(effect)
                    }
                }.onFailure {
                    view.post { performViewConstant(FluidHapticPatterns.fallbackConstant(event)) }
                }
            }
            return
        }
        performViewConstant(FluidHapticPatterns.fallbackConstant(event))
    }

    private fun performViewConstant(constant: Int) {
        val ok = runCatching {
            view.performHapticFeedback(constant)
        }.getOrDefault(false)
        if (!ok) {
            runCatching { fallback.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
        }
    }

    private companion object {
        const val CONTINUOUS_MIN_GAP_MS = 40L
        const val COALESCE_GAP_MS = 55L
    }
}

@Composable
fun rememberAndroidFluidHaptics(enabled: () -> Boolean = { true }): FluidHaptics {
    val context = LocalContext.current
    val view = LocalView.current
    val fallback = LocalHapticFeedback.current
    return remember(context, view, fallback) {
        AndroidFluidHaptics(context, view, fallback, enabled)
    }
}
