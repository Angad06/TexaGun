package dev.lelonio.square.ui.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.text.format.DateFormat
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.DeviceRotate
import com.adamglin.phosphoricons.regular.Palette
import com.adamglin.phosphoricons.regular.Sparkle
import dev.lelonio.square.R
import dev.lelonio.square.data.Lyrics
import dev.lelonio.square.ui.haptics.FluidHapticEvent
import dev.lelonio.square.ui.haptics.rememberFluidHaptics
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Showcase styles ported from darshanseenivasakumar/theaestheticslyrics.
 */
enum class AestheticLyricsStyle(val label: String) {
    SHIP("Ship"),
    FISHEYE("Fisheye"),
    LINES("Lines"),
    CODE("Code"),
    MESSAGES("Messages"),
    CONSTELLATION("Constellation"),
    SLOT("Slot"),
}

private data class AestheticPalette(
    val lyric: Color,
    val highlight: Color,
    val secondary: Color,
    val highlightText: Color,
)

/** Default palette sampled from theaestheticslyrics (palette-defaults.ts). */
private val DEFAULT_AESTHETIC_PALETTE = AestheticPalette(
    lyric = Color(0xFFDC372A),
    highlight = Color(0xFFCA415E),
    secondary = Color(0xFFE7B9C2),
    highlightText = Color(0xFFFFF1F3),
)

private fun autoSyncPalette(auraColors: List<Color>, baseColor: Color): AestheticPalette {
    val candidates = (auraColors + baseColor).filter { color ->
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(color.toArgb(), hsv)
        hsv[1] > 0.14f && hsv[2] > 0.12f
    }
    if (candidates.isEmpty()) {
        return AestheticPalette(
            lyric = Color(0xFFEDEDED),
            highlight = Color(0xFF8E8E93),
            secondary = Color(0xFFC8C8CD),
            highlightText = Color(0xFFFFFFFF),
        )
    }

    fun lift(c: Color, minSat: Float, maxSat: Float, targetVal: Float): Color {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(c.toArgb(), hsv)
        hsv[1] = hsv[1].coerceIn(minSat, maxSat)
        hsv[2] = targetVal
        return Color(android.graphics.Color.HSVToColor(hsv))
    }

    val primary = candidates.first()
    val accent = candidates.getOrNull(1) ?: primary
    val lyric = lift(primary, minSat = 0.45f, maxSat = 0.85f, targetVal = 0.92f)
    val highlight = lift(accent, minSat = 0.50f, maxSat = 0.88f, targetVal = 0.82f)
    val secondary = lift(primary, minSat = 0.12f, maxSat = 0.30f, targetVal = 0.93f)
    val highlightText = Color(0xFFFFF6F8)
    return AestheticPalette(lyric, highlight, secondary, highlightText)
}

private data class AestheticWord(
    val text: String,
    val startMs: Long,
    val endMs: Long,
    val lineIndex: Int,
)

private data class AestheticLine(
    val text: String,
    val startMs: Long,
    val endMs: Long,
    val words: List<AestheticWord>,
)

private data class AestheticModel(
    val lines: List<AestheticLine>,
    val words: List<AestheticWord>,
    val songWords: List<String>,
)

private const val HOLD_EXIT_MS = 3_000L
private const val PREVIEW_MS = 3_000L
private const val CLOCK_FADE_TOP = 0.17f
private const val CLOCK_FADE_SPAN = 0.20f

private val SMALL_GLUE_WORDS = setOf(
    "a", "an", "the", "to", "of", "in", "on", "at", "by", "for", "and", "or", "but", "so",
    "as", "if", "is", "am", "are", "was", "be", "i", "i'm", "im", "i'll", "i've", "i'd",
    "me", "my", "we", "us", "our", "you", "your", "you're", "it", "its", "it's", "he",
    "she", "his", "her", "they", "them", "their", "this", "that", "with", "from", "up",
    "oh", "ooh", "ah", "yeah", "la", "na", "da", "do", "just", "then", "than", "there", "when",
)

private val MEDIUM_WORDS = setOf(
    "could", "would", "should", "will", "can", "have", "has", "had", "been", "were",
    "what", "where", "who", "how", "all", "not", "don't", "dont", "can't", "cant",
    "won't", "wont", "every", "some", "into", "onto", "over", "like", "know", "got",
    "get", "let", "make", "made", "said", "say", "too", "now", "here", "still", "only",
)

private fun shipScale(word: String): Float {
    val clean = word.lowercase(Locale.ROOT).replace('’', '\'')
        .trim { !it.isLetterOrDigit() && it != '\'' }
    if (clean in SMALL_GLUE_WORDS) return 0.50f
    if (clean in MEDIUM_WORDS) return 0.78f
    return if (clean.length <= 2) 0.70f else 1.0f
}

private fun clamp01(v: Float): Float = v.coerceIn(0f, 1f)

private fun easeOutCubic(t: Float): Float {
    val c = clamp01(t)
    val inv = 1f - c
    return 1f - inv * inv * inv
}

private fun easeOutBack(t: Float): Float {
    val c = clamp01(t)
    val c1 = 1.70158f
    val c3 = c1 + 1f
    val x = c - 1f
    return 1f + c3 * x * x * x + c1 * x * x
}

private fun lerpFloat(a: Float, b: Float, t: Float): Float = a + (b - a) * t

private fun hashSigned(seed: Int): Float {
    var x = seed * 0x45d9f3b
    x = ((x ushr 16) xor x) * 0x45d9f3b
    x = (x ushr 16) xor x
    val unit = ((x and 0x7FFFFFFF).toFloat() / 0x7FFFFFFF.toFloat())
    return unit * 2f - 1f
}

private fun seedOf(line: Int, word: Int = 0, salt: Int = 0): Int =
    line * 7919 + word * 104_729 + salt * 1_299_709

private fun clockFade(showClock: Boolean, y: Float, height: Float): Float {
    if (!showClock || height <= 0f) return 1f
    return clamp01((y - height * CLOCK_FADE_TOP) / (height * CLOCK_FADE_SPAN))
}

private fun gapDim(line: AestheticLine, next: AestheticLine?, songMs: Long): Float {
    val idle = (songMs - line.endMs).toFloat()
    val nextIn = if (next != null) (next.startMs - songMs).toFloat() else Float.POSITIVE_INFINITY
    return clamp01((idle - 2500f) / 1500f) * clamp01((nextIn - 400f) / 1200f)
}

private fun buildAestheticModel(lyrics: Lyrics): AestheticModel {
    val rawLines = lyrics.lines
    if (rawLines.isEmpty()) return AestheticModel(emptyList(), emptyList(), emptyList())

    val builtLines = ArrayList<AestheticLine>(rawLines.size)
    val allWords = ArrayList<AestheticWord>(rawLines.size * 6)

    rawLines.forEachIndexed { idx, line ->
        val fallbackStart = idx * 3_200L
        val startMs = if (lyrics.synced) (line.startTimeMs ?: fallbackStart) else fallbackStart
        val nextStart = if (lyrics.synced && idx + 1 < rawLines.size) {
            rawLines[idx + 1].startTimeMs ?: (startMs + 3_200L)
        } else {
            startMs + 3_200L
        }
        val explicitEnd = line.endTimeMs ?: line.words.maxOfOrNull { it.endMs }
        val endMs = max(
            startMs + 600L,
            min(
                if (explicitEnd != null && explicitEnd > startMs) explicitEnd else nextStart - 120L,
                max(startMs + 600L, nextStart - 40L),
            ),
        )
        val trimmed = line.text.trim()
        val isBreak = trimmed.isEmpty() || trimmed == "♪"

        val words = if (isBreak) {
            emptyList()
        } else if (line.words.isNotEmpty() && !line.isEstimatedWords) {
            // Merge split syllable fragments back into display words when separated by whitespace/non-empty tokens
            val merged = mutableListOf<AestheticWord>()
            val sourceWords = line.words
            var cursorText = StringBuilder()
            var cursorStart = sourceWords.first().startMs
            var cursorEnd = sourceWords.first().endMs
            for ((wi, w) in sourceWords.withIndex()) {
                val raw = w.text
                val hasTrailingSpace = raw.endsWith(' ')
                val piece = raw.trim()
                if (piece.isEmpty()) continue
                if (cursorText.isEmpty()) {
                    cursorStart = w.startMs
                    cursorEnd = max(w.startMs + 60L, w.endMs)
                    cursorText.append(piece)
                } else {
                    cursorText.append(piece)
                    cursorEnd = max(cursorEnd, w.endMs)
                }
                if (hasTrailingSpace || wi == sourceWords.lastIndex) {
                    merged.add(AestheticWord(cursorText.toString(), cursorStart, cursorEnd, idx))
                    cursorText = StringBuilder()
                }
            }
            if (cursorText.isNotEmpty()) {
                merged.add(AestheticWord(cursorText.toString(), cursorStart, cursorEnd, idx))
            }
            // If source did not encode trailing spaces, treat each entry as a standalone word
            val finalWords = if (merged.size == 1 && sourceWords.size > 1 && trimmed.contains(' ')) {
                sourceWords.mapNotNull { w ->
                    val t = w.text.trim()
                    if (t.isEmpty()) null else AestheticWord(t, w.startMs, max(w.startMs + 80L, w.endMs), idx)
                }
            } else {
                merged
            }
            finalWords
        } else {
            val tokens = trimmed.split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (tokens.isEmpty()) {
                emptyList()
            } else {
                val totalWeight = tokens.sumOf { max(1, it.length) }.toFloat()
                val duration = max(400L, endMs - startMs).toFloat()
                var elapsed = 0f
                tokens.map { token ->
                    val weight = max(1, token.length).toFloat()
                    val ws = startMs + ((elapsed / totalWeight) * duration).toLong()
                    elapsed += weight
                    val we = max(ws + 90L, startMs + ((elapsed / totalWeight) * duration).toLong())
                    AestheticWord(token, ws, we, idx)
                }
            }
        }

        val lineStart = words.firstOrNull()?.startMs ?: startMs
        val lineEnd = max(lineStart + 250L, words.lastOrNull()?.endMs ?: endMs)
        builtLines.add(AestheticLine(trimmed, lineStart, lineEnd, words))
        allWords.addAll(words)
    }

    val songWords = allWords.map { it.text }.distinct()
    return AestheticModel(builtLines, allWords, songWords)
}

private fun activeLineIndex(model: AestheticModel, songMs: Long): Int {
    val lines = model.lines
    if (lines.isEmpty()) return -1
    var found = -1
    for (i in lines.indices) {
        if (lines[i].startMs <= songMs) found = i else break
    }
    return found
}

private fun activeWordIndex(model: AestheticModel, songMs: Long): Int {
    val words = model.words
    if (words.isEmpty()) return -1
    var found = -1
    for (i in words.indices) {
        if (words[i].startMs <= songMs) found = i else break
    }
    return found
}

private data class LineState(
    val index: Int,
    val preview: Boolean,
    val previewFade: Float,
)

private fun resolveLineState(model: AestheticModel, songMs: Long): LineState? {
    if (model.lines.isEmpty()) return null
    val idx = activeLineIndex(model, songMs)
    if (idx >= 0) return LineState(idx, preview = false, previewFade = 1f)
    val first = model.lines.first()
    if (songMs < first.startMs - PREVIEW_MS) return null
    val fade = clamp01((songMs - (first.startMs - PREVIEW_MS)).toFloat() / 800f)
    return LineState(0, preview = true, previewFade = fade)
}

private fun wordInLine(line: AestheticLine, songMs: Long): Int {
    var found = -1
    for (i in line.words.indices) {
        if (line.words[i].startMs <= songMs) found = i else break
    }
    return found
}

private fun findActivity(context: Context): Activity? {
    var cur: Context? = context
    while (cur is ContextWrapper && cur !is Activity) cur = cur.baseContext
    return cur as? Activity
}

/**
 * Fullscreen showcase modeled after darshanseenivasakumar/theaestheticslyrics.
 * Supports switching between Portrait and Landscape orientations and enforces
 * a strict 3-second hold-anywhere-to-exit lock (Back button is intercepted).
 */
@Composable
fun AestheticLyricsDialog(
    lyrics: Lyrics,
    positionMs: State<Long>,
    isPlaying: Boolean,
    title: String?,
    artist: String?,
    auraColors: List<Color>,
    auraBaseColor: Color,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val activity = remember(context) { findActivity(context) }
    val haptics = rememberFluidHaptics()
    val model = remember(lyrics) { buildAestheticModel(lyrics) }

    var style by remember { mutableStateOf(AestheticLyricsStyle.SHIP) }
    var isLandscape by remember { mutableStateOf(false) }
    var useAutoColor by remember { mutableStateOf(false) }
    var showClock by remember { mutableStateOf(true) }
    var controlsVisible by remember { mutableStateOf(true) }
    var showExitHint by remember { mutableStateOf(true) }
    var controlsInteractionTick by remember { mutableIntStateOf(0) }

    val palette = remember(useAutoColor, auraColors, auraBaseColor) {
        if (useAutoColor) autoSyncPalette(auraColors, auraBaseColor) else DEFAULT_AESTHETIC_PALETTE
    }

    // Apply requested orientation and cleanly restore on exit.
    DisposableEffect(activity) {
        val originalOrientation = activity?.requestedOrientation
            ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        onDispose {
            activity?.requestedOrientation = originalOrientation
        }
    }
    LaunchedEffect(activity, isLandscape) {
        activity?.requestedOrientation = if (isLandscape) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    // Auto-fade hint & controls so the showcase looks clean like a lock screen.
    LaunchedEffect(showExitHint) {
        if (showExitHint) {
            delay(3_400L)
            showExitHint = false
        }
    }
    LaunchedEffect(controlsVisible, controlsInteractionTick) {
        if (controlsVisible) {
            delay(5_000L)
            controlsVisible = false
        }
    }

    // Live frame clock for smooth 3D breathing, cursors, bouncing dots & transitions.
    var wallMs by remember { mutableLongStateOf(0L) }
    var localElapsedMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        val startNanos = withFrameNanos { it }
        var lastNanos = startNanos
        while (true) {
            withFrameNanos { frameNanos ->
                wallMs = (frameNanos - startNanos) / 1_000_000L
                val dt = ((frameNanos - lastNanos) / 1_000_000L).coerceIn(0L, 100L)
                lastNanos = frameNanos
                if (isPlaying) localElapsedMs += dt
            }
        }
    }

    // For unsynced lyrics, glide smoothly using localElapsedMs.
    val songMs = if (lyrics.synced) positionMs.value else localElapsedMs

    Dialog(
        onDismissRequest = {
            // Exit strictly requires holding the screen for 3 seconds.
            showExitHint = true
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
    ) {
        // Swallow back press and remind the user how to unlock exit.
        BackHandler(enabled = true) {
            showExitHint = true
            haptics.play(FluidHapticEvent.Reject)
        }

        // Keep display awake and hide system bars on both Dialog window and Activity window.
        val view = LocalView.current
        DisposableEffect(view, activity) {
            val dialogWindow = (view.parent as? DialogWindowProvider)?.window
            val activityWindow = activity?.window
            dialogWindow?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activityWindow?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

            val dialogController = dialogWindow?.let { WindowCompat.getInsetsController(it, view) }
            dialogController?.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            dialogController?.hide(WindowInsetsCompat.Type.systemBars())

            val activityController = activityWindow?.let {
                WindowCompat.getInsetsController(it, it.decorView)
            }
            activityController?.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            activityController?.hide(WindowInsetsCompat.Type.systemBars())

            onDispose {
                dialogController?.show(WindowInsetsCompat.Type.systemBars())
                activityController?.show(WindowInsetsCompat.Type.systemBars())
                dialogWindow?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                activityWindow?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }

        val scope = rememberCoroutineScope()
        val holdProgress = remember { Animatable(0f) }
        var isHolding by remember { mutableStateOf(false) }
        var holdOrigin by remember { mutableStateOf(Offset.Zero) }
        var lastSecondTick by remember { mutableIntStateOf(0) }
        val currentOnDismiss by rememberUpdatedState(onDismiss)
        val density = LocalDensity.current
        val holdSlopPx = with(density) { 48.dp.toPx() }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .pointerInput(Unit) {
                    var holdJob: Job? = null
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startPos = down.position
                        holdOrigin = startPos
                        isHolding = true
                        lastSecondTick = 0
                        holdJob?.cancel()
                        val startTimeMs = System.currentTimeMillis()
                        holdJob = scope.launch {
                            holdProgress.snapTo(0f)
                            holdProgress.animateTo(
                                targetValue = 1f,
                                animationSpec = tween(
                                    durationMillis = HOLD_EXIT_MS.toInt(),
                                    easing = LinearEasing,
                                ),
                            )
                            haptics.play(FluidHapticEvent.Confirm)
                            currentOnDismiss()
                        }

                        var movedTooFar = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            val dx = change.position.x - startPos.x
                            val dy = change.position.y - startPos.y
                            if (sqrt(dx * dx + dy * dy) > holdSlopPx) {
                                movedTooFar = true
                                break
                            }
                            val elapsed = System.currentTimeMillis() - startTimeMs
                            val sec = (elapsed / 1000L).toInt()
                            if (sec in 1..2 && sec > lastSecondTick) {
                                lastSecondTick = sec
                                haptics.play(FluidHapticEvent.Tick)
                            }
                        }

                        val heldMs = System.currentTimeMillis() - startTimeMs
                        if (heldMs < HOLD_EXIT_MS) {
                            holdJob?.cancel()
                            isHolding = false
                            scope.launch {
                                holdProgress.animateTo(0f, tween(160))
                            }
                            // Quick tap toggles the floating control pills.
                            if (!movedTooFar && heldMs < 300L) {
                                controlsVisible = !controlsVisible
                                if (controlsVisible) controlsInteractionTick++
                            }
                        }
                    }
                },
        ) {
            val widthPx = with(density) { maxWidth.toPx() }
            val heightPx = with(density) { maxHeight.toPx() }

            // Subtle ambient tint behind the pure black lock-screen stage when auto color is on.
            if (useAutoColor) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    palette.highlight.copy(alpha = 0.14f),
                                    Color.Black,
                                ),
                                center = Offset(widthPx * 0.5f, heightPx * 0.58f),
                                radius = max(widthPx, heightPx) * 0.72f,
                            ),
                        ),
                )
            }

            // Active lyric showcase renderer
            when {
                model.lines.isEmpty() -> {
                    Text(
                        text = stringResource(R.string.no_lyrics),
                        color = palette.secondary.copy(alpha = 0.6f),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }

                style == AestheticLyricsStyle.SHIP -> ShipStage(
                    model = model,
                    songMs = songMs,
                    wallMs = wallMs,
                    palette = palette,
                    showClock = showClock,
                    widthPx = widthPx,
                    heightPx = heightPx,
                    modifier = Modifier.fillMaxSize(),
                )

                style == AestheticLyricsStyle.FISHEYE -> FisheyeStage(
                    model = model,
                    songMs = songMs,
                    palette = palette,
                    showClock = showClock,
                    widthPx = widthPx,
                    heightPx = heightPx,
                    modifier = Modifier.fillMaxSize(),
                )

                style == AestheticLyricsStyle.LINES -> LinesStage(
                    model = model,
                    songMs = songMs,
                    palette = palette,
                    showClock = showClock,
                    widthPx = widthPx,
                    heightPx = heightPx,
                    modifier = Modifier.fillMaxSize(),
                )

                style == AestheticLyricsStyle.CODE -> CodeStage(
                    model = model,
                    songMs = songMs,
                    wallMs = wallMs,
                    palette = palette,
                    showClock = showClock,
                    widthPx = widthPx,
                    heightPx = heightPx,
                    modifier = Modifier.fillMaxSize(),
                )

                style == AestheticLyricsStyle.MESSAGES -> MessagesStage(
                    model = model,
                    songMs = songMs,
                    wallMs = wallMs,
                    palette = palette,
                    showClock = showClock,
                    widthPx = widthPx,
                    heightPx = heightPx,
                    modifier = Modifier.fillMaxSize(),
                )

                style == AestheticLyricsStyle.CONSTELLATION -> ConstellationStage(
                    model = model,
                    songMs = songMs,
                    wallMs = wallMs,
                    palette = palette,
                    showClock = showClock,
                    widthPx = widthPx,
                    heightPx = heightPx,
                    modifier = Modifier.fillMaxSize(),
                )

                style == AestheticLyricsStyle.SLOT -> SlotStage(
                    model = model,
                    songMs = songMs,
                    palette = palette,
                    showClock = showClock,
                    widthPx = widthPx,
                    heightPx = heightPx,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // Lock-screen clock & track metadata (faithful to theaestheticslyrics lock mode)
            if (showClock) {
                LockScreenClockOverlay(
                    title = title,
                    artist = artist,
                    isLandscape = isLandscape,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = if (isLandscape) 18.dp else 44.dp),
                )
            }

            // Tap-to-reveal showcase controls (never exit the mode; exit strictly needs 3s hold)
            AnimatedVisibility(
                visible = controlsVisible,
                enter = fadeIn(tween(220)),
                exit = fadeOut(tween(280)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp, vertical = if (isLandscape) 14.dp else 26.dp),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Style selector row
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.08f))
                            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(50))
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 6.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AestheticLyricsStyle.entries.forEach { candidate ->
                            val selected = candidate == style
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(
                                        if (selected) palette.highlight else Color.Transparent,
                                    )
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                    ) {
                                        style = candidate
                                        controlsInteractionTick++
                                        haptics.play(FluidHapticEvent.Tap)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = candidate.label,
                                    color = if (selected) palette.highlightText else Color.White.copy(alpha = 0.78f),
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }

                    // Action pills row: Portrait/Landscape, Auto color, Clock
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ShowcasePillButton(
                            label = if (isLandscape) {
                                stringResource(R.string.aesthetic_lyrics_portrait)
                            } else {
                                stringResource(R.string.aesthetic_lyrics_landscape)
                            },
                            icon = {
                                Icon(
                                    PhosphorIcons.Regular.DeviceRotate,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            active = isLandscape,
                            activeColor = palette.highlight,
                            onClick = {
                                isLandscape = !isLandscape
                                controlsInteractionTick++
                                haptics.play(FluidHapticEvent.Confirm)
                            },
                        )

                        ShowcasePillButton(
                            label = if (useAutoColor) {
                                stringResource(R.string.aesthetic_lyrics_auto_color)
                            } else {
                                stringResource(R.string.aesthetic_lyrics_default_color)
                            },
                            icon = {
                                Icon(
                                    PhosphorIcons.Regular.Palette,
                                    contentDescription = null,
                                    tint = if (useAutoColor) palette.lyric else Color.White,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            active = useAutoColor,
                            activeColor = palette.highlight,
                            onClick = {
                                useAutoColor = !useAutoColor
                                controlsInteractionTick++
                                haptics.play(FluidHapticEvent.Tap)
                            },
                        )

                        ShowcasePillButton(
                            label = stringResource(R.string.aesthetic_lyrics_clock),
                            icon = {
                                Icon(
                                    PhosphorIcons.Regular.Sparkle,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            active = showClock,
                            activeColor = palette.highlight,
                            onClick = {
                                showClock = !showClock
                                controlsInteractionTick++
                                haptics.play(FluidHapticEvent.Tap)
                            },
                        )
                    }

                    Text(
                        text = stringResource(R.string.aesthetic_lyrics_hold_hint),
                        color = Color.White.copy(alpha = 0.52f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            // Brief floating hint when entering or pressing Back
            AnimatedVisibility(
                visible = showExitHint && !controlsVisible && !isHolding,
                enter = fadeIn(tween(240)),
                exit = fadeOut(tween(420)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (isLandscape) 18.dp else 36.dp),
            ) {
                Text(
                    text = stringResource(R.string.aesthetic_lyrics_hold_hint),
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.10f))
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }

            // 3-second hold-to-exit ring centered at finger location
            if (isHolding || holdProgress.value > 0.01f) {
                val p = holdProgress.value
                val remaining = ceil((1f - p) * 3f).toInt().coerceIn(1, 3)
                val ringDp = 96.dp
                val ringPx = with(density) { ringDp.toPx() }
                val clampedX = (holdOrigin.x - ringPx / 2f).coerceIn(0f, max(0f, widthPx - ringPx))
                val clampedY = (holdOrigin.y - ringPx / 2f).coerceIn(0f, max(0f, heightPx - ringPx))

                Box(
                    modifier = Modifier
                        .offset { IntOffset(clampedX.roundToInt(), clampedY.roundToInt()) }
                        .size(ringDp)
                        .alpha(clamp01(p * 6f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        drawCircle(
                            color = Color.Black.copy(alpha = 0.65f),
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = 0.22f),
                            style = Stroke(width = 5.dp.toPx()),
                        )
                        drawArc(
                            color = palette.highlight,
                            startAngle = -90f,
                            sweepAngle = 360f * p,
                            useCenter = false,
                            style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round),
                        )
                    }
                    Text(
                        text = remaining.toString(),
                        color = Color.White,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }

                // Clear status pill at top-center while holding
                Text(
                    text = stringResource(R.string.aesthetic_lyrics_keep_holding),
                    color = Color.White.copy(alpha = 0.90f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = if (isLandscape) 18.dp else 38.dp)
                        .clip(RoundedCornerShape(50))
                        .background(palette.highlight.copy(alpha = 0.85f))
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun ShowcasePillButton(
    label: String,
    icon: @Composable () -> Unit,
    active: Boolean,
    activeColor: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (active) activeColor.copy(alpha = 0.34f) else Color.White.copy(alpha = 0.10f))
            .border(
                width = 1.dp,
                color = if (active) activeColor.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.18f),
                shape = RoundedCornerShape(50),
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 13.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon()
        Text(
            text = label,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun LockScreenClockOverlay(
    title: String?,
    artist: String?,
    isLandscape: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000L)
        }
    }
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }
    val timeFormatter = remember(is24Hour) {
        SimpleDateFormat(if (is24Hour) "HH:mm" else "h:mm", Locale.getDefault())
    }
    val dateFormatter = remember {
        SimpleDateFormat("EEE, MMM d", Locale.getDefault())
    }
    val dateObj = remember(now / 1000L) { Date(now) }

    Column(
        modifier = modifier.padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = timeFormatter.format(dateObj),
            color = Color.White.copy(alpha = 0.92f),
            fontSize = if (isLandscape) 40.sp else 58.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-1.5).sp,
            lineHeight = if (isLandscape) 42.sp else 60.sp,
        )
        Text(
            text = dateFormatter.format(dateObj),
            color = Color.White.copy(alpha = 0.72f),
            fontSize = if (isLandscape) 13.sp else 16.sp,
            fontWeight = FontWeight.Medium,
        )
        if (!title.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = listOfNotNull(title, artist?.takeIf { it.isNotBlank() }).joinToString(" · "),
                color = Color.White.copy(alpha = 0.48f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/* =========================================================================
 * Style 1: SHIP — 3D drifting stacked word wall with wipe highlight box
 * ========================================================================= */
@Composable
private fun ShipStage(
    model: AestheticModel,
    songMs: Long,
    wallMs: Long,
    palette: AestheticPalette,
    showClock: Boolean,
    widthPx: Float,
    heightPx: Float,
    modifier: Modifier = Modifier,
) {
    val words = model.words
    if (words.isEmpty()) return

    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()

    var c = activeWordIndex(model, songMs)
    val preview = c < 0
    if (preview && songMs < words.first().startMs - PREVIEW_MS) return
    if (preview) c = 0

    val current = words[c]
    val enterMs = min(240f, max(90f, (current.endMs - current.startMs) * 0.8f))
    val p = if (preview) 0f else clamp01((songMs - current.startMs).toFloat() / enterMs)
    val e = easeOutCubic(p)

    val history = 6
    val lookahead = 2
    val from = max(0, c - history)
    val to = min(words.lastIndex, c + lookahead)

    val next = words.getOrNull(c + 1)
    val idle = if (preview) 0f else (songMs - current.endMs).toFloat()
    val nextIn = if (next != null) (next.startMs - songMs).toFloat() else Float.POSITIVE_INFINITY
    val dim = clamp01((idle - 2500f) / 1500f) * clamp01((nextIn - 400f) / 1200f)
    val previewFade = if (preview) {
        clamp01((songMs - (words.first().startMs - PREVIEW_MS)).toFloat() / 800f)
    } else 1f

    val focusY = heightPx * (if (showClock) 0.64f else 0.56f)
    val baseSizePx = min(heightPx * 0.16f, widthPx * 0.19f)

    fun fontSizeFor(idx: Int): Float {
        val w = words[idx].text
        val raw = baseSizePx * shipScale(w)
        val approxW = raw * max(1.8f, w.length * 0.64f + 0.24f)
        return if (approxW > widthPx * 0.84f) raw * (widthPx * 0.84f / approxW) else raw
    }

    fun layoutRelativeY(focus: Int, lo: Int, hi: Int): Map<Int, Float> {
        val ys = mutableMapOf(focus to 0f)
        fun rowH(i: Int) = fontSizeFor(i) * 0.96f
        fun gap(a: Int, b: Int) =
            if (words[a].lineIndex != words[b].lineIndex) 0.18f * min(fontSizeFor(a), fontSizeFor(b)) else 0f
        for (i in focus - 1 downTo lo) {
            ys[i] = ys[i + 1]!! - (rowH(i + 1) / 2f + rowH(i) / 2f + gap(i, i + 1))
        }
        for (i in focus + 1..hi) {
            val overlap = 0.16f * fontSizeFor(i)
            ys[i] = ys[i - 1]!! + (rowH(i - 1) / 2f + rowH(i) / 2f + gap(i - 1, i) - overlap)
        }
        return ys
    }

    val targetMap = layoutRelativeY(c, from, to)
    val beforeMap = if (!preview && c > 0) layoutRelativeY(c - 1, max(0, c - 1 - history), to) else null

    val tau = (PI * 2.0).toFloat()
    val rotY = 11f * sin(tau * wallMs / 17_000f) + 4f * sin(tau * wallMs / 7_300f)
    val rotX = 6f * sin(tau * wallMs / 13_000f + 1f)
    val driftX = 0.015f * widthPx * sin(tau * wallMs / 23_000f)

    Box(
        modifier = modifier.graphicsLayer {
            translationX = driftX
            rotationX = rotX
            rotationY = rotY
            cameraDistance = 16f * density.density
            transformOrigin = TransformOrigin(0.5f, focusY / max(1f, heightPx))
        },
    ) {
        for (i in from..to) {
            key(i) {
                val word = words[i]
                val fPx = fontSizeFor(i)
                val fSp = with(density) { fPx.toSp() }
                val yRel = lerpFloat(beforeMap?.get(i) ?: targetMap[i]!!, targetMap[i]!!, e)
                val centerY = focusY + yRel
                val xShift = hashSigned(i + 1) * widthPx * 0.035f

                val style = TextStyle(
                    fontSize = fSp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.03f * fSp.value).sp,
                    lineHeight = fSp,
                )
                val measured = remember(word.text, fPx) {
                    textMeasurer.measure(word.text, style = style, maxLines = 1, softWrap = false)
                }
                val padX = fPx * 0.12f
                val padTop = fPx * 0.06f
                val padBot = fPx * 0.10f
                val boxW = measured.size.width + padX * 2f
                val boxH = measured.size.height + padTop + padBot

                var scale = 1f
                var alpha = 1f
                var textColor = palette.lyric
                var boxAlpha = 0f
                var boxWipe = 1f
                var zLayer = 0f

                when {
                    preview -> {
                        val k = i - c
                        textColor = palette.secondary
                        alpha = (if (k == 0) 0.66f else if (k == 1) 0.30f else 0.12f) * previewFade
                        zLayer = 10f - k
                    }
                    i == c -> {
                        val wipe = clamp01((songMs - current.startMs).toFloat() / 150f)
                        scale = lerpFloat(0.82f, 1.0f, easeOutBack(p))
                        boxAlpha = 1f
                        boxWipe = easeOutCubic(wipe)
                        textColor = lerp(palette.secondary, palette.highlightText, boxWipe)
                        zLayer = 50f
                    }
                    i < c -> {
                        val age = (c - i - 1) + e
                        scale = max(0.66f, 1f - 0.07f * age)
                        if (i == c - 1) {
                            textColor = lerp(palette.highlightText, palette.lyric, e)
                            boxAlpha = 1f - clamp01(p * 1.8f)
                        }
                        alpha = (1f - min(0.55f, 0.11f * age)) * clamp01(history - age) * (1f - 0.65f * dim)
                        zLayer = 20f - age
                    }
                    else -> {
                        val k = i - c
                        textColor = palette.secondary
                        val entering = if (beforeMap?.containsKey(i) == true) 1f else e
                        alpha = (if (k == 1) 0.62f else 0.30f) * entering * (1f - 0.5f * dim)
                        scale = max(0.75f, 1f - 0.06f * k)
                        zLayer = 10f - k
                    }
                }

                alpha *= clockFade(showClock, centerY, heightPx)
                if (alpha > 0.01f) {
                    val leftPx = (widthPx - boxW) / 2f + xShift
                    val topPx = centerY - boxH / 2f

                    Box(
                        modifier = Modifier
                            .zIndex(zLayer)
                            .offset { IntOffset(leftPx.roundToInt(), topPx.roundToInt()) }
                            .size(
                                width = with(density) { boxW.toDp() },
                                height = with(density) { boxH.toDp() },
                            )
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                this.alpha = alpha
                                shadowElevation = if (i == c) 18f else 0f
                            }
                            .drawWithContent {
                                if (boxAlpha > 0.01f) {
                                    val drawW = if (i == c) size.width * boxWipe else size.width
                                    drawRoundRect(
                                        color = palette.highlight.copy(alpha = boxAlpha),
                                        size = Size(drawW, size.height),
                                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(fPx * 0.04f),
                                    )
                                }
                                drawContent()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = word.text,
                            color = textColor,
                            style = style,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

/* =========================================================================
 * Style 2: FISHEYE — Convex dome magnification stack with rim shading
 * ========================================================================= */
@Composable
private fun FisheyeStage(
    model: AestheticModel,
    songMs: Long,
    palette: AestheticPalette,
    showClock: Boolean,
    widthPx: Float,
    heightPx: Float,
    modifier: Modifier = Modifier,
) {
    val words = model.words
    if (words.isEmpty()) return
    val density = LocalDensity.current

    var c = activeWordIndex(model, songMs)
    val preview = c < 0
    if (preview && songMs < words.first().startMs - PREVIEW_MS) return
    if (preview) c = 0

    val current = words[c]
    val enterMs = min(260f, max(90f, (current.endMs - current.startMs) * 0.8f))
    val p = if (preview) 0f else clamp01((songMs - current.startMs).toFloat() / enterMs)
    val e = easeOutCubic(p)
    val wipe = if (preview) 0f else clamp01((songMs - current.startMs).toFloat() / 150f)

    val history = 6
    val lookahead = 5
    val from = max(0, c - history)
    val to = min(words.lastIndex, c + lookahead)
    val baseSizePx = min(heightPx * 0.082f, widthPx * 0.085f)
    val lensRadius = min(heightPx, widthPx) * 0.56f
    val centerY = heightPx * (if (showClock) 0.57f else 0.50f)

    fun layoutRel(focus: Int): Map<Int, Float> {
        val map = mutableMapOf(focus to 0f)
        fun step(a: Int, b: Int) =
            baseSizePx * 1.12f + if (words[a].lineIndex != words[b].lineIndex) baseSizePx * 0.24f else 0f
        for (i in focus - 1 downTo from) map[i] = map[i + 1]!! - step(i, i + 1)
        for (i in focus + 1..to) map[i] = map[i - 1]!! + step(i - 1, i)
        return map
    }

    val target = layoutRel(c)
    val before = if (!preview && c > 0) layoutRel(c - 1) else null

    Box(modifier = modifier) {
        // Subtle convex glass specular dome glint (inspired by lens.ts)
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.06f),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * 0.36f, centerY - lensRadius * 0.34f),
                    radius = lensRadius * 0.65f,
                ),
                center = Offset(size.width * 0.5f, centerY),
                radius = lensRadius,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.45f),
                    ),
                    center = Offset(size.width * 0.5f, centerY),
                    radius = lensRadius,
                ),
                center = Offset(size.width * 0.5f, centerY),
                radius = lensRadius,
            )
        }

        for (i in from..to) {
            val word = words[i]
            val rawRelY = lerpFloat(before?.get(i) ?: target[i]!!, target[i]!!, e)
            val normR = (abs(rawRelY) / max(1f, lensRadius)).coerceIn(0f, 1.35f)
            val dome = if (normR < 1f) sqrt(1f - normR * normR) else 0f
            // Convex magnification near center, gentle compression towards rim
            val lensScale = lerpFloat(0.72f, 1.56f, dome.pow(1.4f))
            val warpedY = centerY + rawRelY * lerpFloat(0.78f, 1.24f, dome)

            if (warpedY < -baseSizePx * 2f || warpedY > heightPx + baseSizePx * 2f) continue

            var alpha = 1f
            var textColor = palette.lyric
            var boxAlpha = 0f
            var boxWipe = 1f
            var pop = 1f

            when {
                preview -> {
                    val k = i - c
                    textColor = palette.secondary
                    alpha = if (k == 0) 0.60f else if (k == 1) 0.34f else 0.16f
                }
                i == c -> {
                    textColor = lerp(palette.secondary, palette.highlightText, wipe)
                    pop = lerpFloat(0.88f, 1.0f, easeOutBack(p))
                    boxAlpha = 1f
                    boxWipe = wipe
                }
                i < c -> {
                    val age = (c - i - 1) + e
                    if (i == c - 1) {
                        boxAlpha = 1f - clamp01(p * 1.8f)
                        textColor = if (boxAlpha > 0.5f) palette.highlightText else palette.lyric
                    }
                    alpha = (1f - min(0.55f, 0.11f * age)) * clamp01(history - age)
                }
                else -> {
                    val k = i - c
                    textColor = palette.secondary
                    alpha = (if (k == 1) 0.62f else if (k == 2) 0.36f else 0.20f)
                }
            }

            // Rim vignette dimming + clock fade
            val rimFade = lerpFloat(1f, 0.42f, clamp01((normR - 0.62f) / 0.45f))
            alpha *= rimFade * clockFade(showClock, warpedY, heightPx)
            if (alpha <= 0.02f) continue

            val fSp = with(density) { baseSizePx.toSp() }
            val padX = with(density) { (baseSizePx * 0.14f).toDp() }
            val padY = with(density) { (baseSizePx * 0.08f).toDp() }

            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset { IntOffset(0, (warpedY - baseSizePx * 0.72f).roundToInt()) }
                    .graphicsLayer {
                        scaleX = lensScale * pop
                        scaleY = lensScale * pop
                        this.alpha = alpha
                    }
                    .drawWithContent {
                        if (boxAlpha > 0.01f) {
                            drawRoundRect(
                                color = palette.highlight.copy(alpha = boxAlpha),
                                size = Size(if (i == c) size.width * boxWipe else size.width, size.height),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(baseSizePx * 0.06f),
                            )
                        }
                        drawContent()
                    }
                    .padding(horizontal = padX, vertical = padY),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = word.text,
                    color = textColor,
                    fontSize = fSp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.02f * fSp.value).sp,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/* =========================================================================
 * Style 3: LINES — Classic karaoke sheet with word fill, swell & blur
 * ========================================================================= */
@Composable
private fun LinesStage(
    model: AestheticModel,
    songMs: Long,
    palette: AestheticPalette,
    showClock: Boolean,
    widthPx: Float,
    heightPx: Float,
    modifier: Modifier = Modifier,
) {
    val state = resolveLineState(model, songMs) ?: return
    val density = LocalDensity.current
    val lines = model.lines
    val a = state.index
    val active = lines[a]
    val glide = if (state.preview || a == 0) 1f else easeOutCubic((songMs - active.startMs).toFloat() / 650f)
    val dim = if (state.preview) 0f else gapDim(active, lines.getOrNull(a + 1), songMs)

    val fontPx = min(heightPx * 0.056f, widthPx * 0.068f)
    val fontSp = with(density) { fontPx.toSp() }
    val rowStepPx = fontPx * 2.15f
    val focusY = heightPx * (if (showClock) 0.56f else 0.46f)
    val distOpacity = floatArrayOf(1f, 0.50f, 0.32f, 0.20f, 0.12f, 0.08f)

    Box(modifier = modifier.alpha(state.previewFade)) {
        val lo = max(0, a - 3)
        val hi = min(lines.lastIndex, a + 5)
        for (i in lo..hi) {
            val d = i - a
            val line = lines[i]
            val focus = when (d) {
                0 -> glide
                -1 -> 1f - glide
                else -> 0f
            }
            val smoothD = d + (1f - glide)
            val y = focusY + smoothD * rowStepPx
            val step = min(distOpacity.lastIndex, abs(d))
            val alpha = lerpFloat(distOpacity[step], 1f, focus) *
                (1f - 0.6f * dim * if (d == 0) 1f else 0.5f) *
                clockFade(showClock, y, heightPx)
            if (alpha <= 0.02f) continue

            val scale = lerpFloat(0.88f, 1.0f, focus)
            val blurPx = with(density) { (max(0, abs(d) - 1) * 1.4f).dp.toPx() }.coerceAtMost(24f)

            val annotated = buildAnnotatedString {
                if (line.words.isEmpty()) {
                    withStyle(SpanStyle(color = palette.secondary.copy(alpha = 0.5f))) {
                        append("• • •")
                    }
                } else {
                    val curWord = if (d == 0 && !state.preview) wordInLine(line, songMs) else -1
                    line.words.forEachIndexed { k, w ->
                        if (k > 0) append(' ')
                        val wordColor = when {
                            d < 0 || (d == 0 && k < curWord) -> palette.lyric
                            d == 0 && k == curWord -> {
                                val wp = clamp01((songMs - w.startMs).toFloat() / max(1L, w.endMs - w.startMs).toFloat())
                                lerp(palette.secondary.copy(alpha = 0.55f), palette.lyric, easeOutCubic(wp))
                            }
                            else -> palette.secondary.copy(alpha = 0.50f)
                        }
                        val longNote = d == 0 && k == curWord && (w.endMs - w.startMs) >= 600L
                        withStyle(
                            SpanStyle(
                                color = wordColor,
                                shadow = if (longNote) {
                                    Shadow(
                                        color = palette.highlight.copy(alpha = 0.8f),
                                        blurRadius = fontPx * 0.45f,
                                    )
                                } else null,
                            ),
                        ) {
                            append(w.text)
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = with(density) { (widthPx * 0.09f).toDp() })
                    .offset { IntOffset(0, (y - fontPx * 0.7f).roundToInt()) }
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        this.alpha = alpha
                        transformOrigin = TransformOrigin(0f, 0.5f)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurPx > 0.5f) {
                            renderEffect = RenderEffect
                                .createBlurEffect(blurPx, blurPx, Shader.TileMode.DECAL)
                                .asComposeRenderEffect()
                        }
                    },
            ) {
                Text(
                    text = annotated,
                    fontSize = fontSp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.02f * fontSp.value).sp,
                    lineHeight = fontSp * 1.22f,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/* =========================================================================
 * Style 4: CODE — Monospace editor typing lyrics letter by letter
 * ========================================================================= */
@Composable
private fun CodeStage(
    model: AestheticModel,
    songMs: Long,
    wallMs: Long,
    palette: AestheticPalette,
    showClock: Boolean,
    widthPx: Float,
    heightPx: Float,
    modifier: Modifier = Modifier,
) {
    val state = resolveLineState(model, songMs) ?: return
    val density = LocalDensity.current
    val lines = model.lines
    val a = state.index
    val maxRows = 9
    val fontPx = min(heightPx * 0.033f, widthPx * 0.039f)
    val fontSp = with(density) { fontPx.toSp() }
    val rowH = fontPx * 1.65f
    val bottomY = heightPx * (if (showClock) 0.80f else 0.76f)
    val cursorOn = ((wallMs / 530L) % 2L) == 0L

    val startIdx = max(0, a - maxRows + 1)
    val rows = mutableListOf<Triple<Int, androidx.compose.ui.text.AnnotatedString, Boolean>>()
    var typingActive = false

    for (i in startIdx..a) {
        val line = lines[i]
        val lineNum = i + 1
        if (line.words.isEmpty()) {
            val comment = buildAnnotatedString {
                withStyle(SpanStyle(color = palette.secondary.copy(alpha = 0.6f), fontStyle = FontStyle.Italic)) {
                    append("// ♪")
                }
            }
            rows.add(Triple(lineNum, comment, false))
            continue
        }

        val annotated = buildAnnotatedString {
            val activeLine = i == a
            for ((wi, w) in line.words.withIndex()) {
                if (activeLine && (state.preview || songMs < w.startMs)) break
                val shown = if (!activeLine) {
                    w.text
                } else {
                    val span = max(90f, (w.endMs - w.startMs) * 0.7f)
                    val frac = clamp01((songMs - w.startMs).toFloat() / span)
                    val count = ceil(w.text.length * frac).toInt().coerceIn(0, w.text.length)
                    if (count < w.text.length) typingActive = true
                    w.text.substring(0, count)
                }
                if (wi > 0) append(' ')
                val isNum = w.text.all { it.isDigit() }
                val isKw = shipScale(w.text) <= 0.50f
                val color = when {
                    isNum -> palette.secondary
                    isKw -> palette.highlight
                    else -> palette.lyric
                }
                withStyle(
                    SpanStyle(
                        color = color,
                        fontWeight = if (isKw) FontWeight.Bold else FontWeight.Medium,
                    ),
                ) {
                    append(shown)
                }
            }
        }
        rows.add(Triple(lineNum, annotated, i == a))
    }

    val activeLine = lines[a]
    val nextLine = lines.getOrNull(a + 1)
    if (!state.preview && activeLine.words.isNotEmpty() &&
        songMs - activeLine.endMs > 1_500L &&
        (nextLine == null || nextLine.startMs - songMs > 300L)
    ) {
        val dots = ".".repeat((((songMs - activeLine.endMs - 1_500L) / 450L) % 4L).toInt())
        val gapComment = buildAnnotatedString {
            withStyle(SpanStyle(color = palette.secondary.copy(alpha = 0.6f), fontStyle = FontStyle.Italic)) {
                append("// ♪$dots")
            }
        }
        rows.add(Triple(a + 2, gapComment, true))
    }

    val visible = rows.takeLast(maxRows)
    val scrollOffset = if (state.preview) 0f else {
        (1f - easeOutCubic((songMs - activeLine.startMs).toFloat() / 220f)) * rowH
    }

    Box(modifier = modifier.alpha(state.previewFade)) {
        visible.forEachIndexed { idx, (lineNumber, text, isNewest) ->
            val age = visible.lastIndex - idx
            val y = bottomY - (age + 1) * rowH + scrollOffset
            val alpha = max(0.22f, 1f - 0.1f * age) * clockFade(showClock, y, heightPx)
            if (alpha > 0.02f) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = with(density) { (widthPx * 0.08f).toDp() })
                        .offset { IntOffset(0, y.roundToInt()) }
                        .background(
                            if (isNewest) {
                                Brush.horizontalGradient(
                                    listOf(Color.White.copy(alpha = 0.07f), Color.Transparent),
                                )
                            } else {
                                Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
                            },
                        )
                        .padding(vertical = 2.dp)
                        .alpha(alpha),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = lineNumber.toString().padStart(2, ' '),
                        color = palette.secondary.copy(alpha = if (isNewest) 0.90f else 0.40f),
                        fontFamily = FontFamily.Monospace,
                        fontSize = fontSp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.widthIn(min = 28.dp),
                        textAlign = TextAlign.End,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = text,
                            fontFamily = FontFamily.Monospace,
                            fontSize = fontSp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (isNewest && (typingActive || cursorOn)) {
                            Spacer(Modifier.width(2.dp))
                            Box(
                                Modifier
                                    .width(with(density) { (fontPx * 0.52f).toDp() })
                                    .height(with(density) { (fontPx * 1.12f).toDp() })
                                    .background(palette.highlight),
                            )
                        }
                    }
                }
            }
        }
    }
}

/* =========================================================================
 * Style 5: MESSAGES — Chat bubbles popping in with bouncing typing indicator
 * ========================================================================= */
@Composable
private fun MessagesStage(
    model: AestheticModel,
    songMs: Long,
    wallMs: Long,
    palette: AestheticPalette,
    showClock: Boolean,
    widthPx: Float,
    heightPx: Float,
    modifier: Modifier = Modifier,
) {
    val state = resolveLineState(model, songMs) ?: return
    val lines = model.lines
    val shownUpTo = if (state.preview) -1 else state.index
    val density = LocalDensity.current

    // Side flips after each pause >= 2.5s
    val sides = remember(lines) {
        val result = ArrayList<Boolean>(lines.size) // true = outgoing (right), false = incoming (left)
        lines.forEachIndexed { i, line ->
            val pause = i > 0 && line.startMs - lines[i - 1].endMs > 2_500L
            result.add(if (i == 0) false else if (pause) !result[i - 1] else result[i - 1])
        }
        result
    }

    val nextIdx = shownUpTo + 1
    val hasTyping = nextIdx in lines.indices && run {
        val next = lines[nextIdx]
        val fromMs = max(
            next.startMs - 1_400L,
            if (nextIdx > 0) lines[nextIdx - 1].startMs + 380L else Long.MIN_VALUE,
        )
        songMs in fromMs until next.startMs && (next.startMs - fromMs) >= 500L
    }

    val fontPx = min(heightPx * 0.030f, widthPx * 0.044f)
    val fontSp = with(density) { fontPx.toSp() }
    val bottomPadding = with(density) { (heightPx * if (showClock) 0.14f else 0.16f).toDp() }
    val startIdx = max(0, shownUpTo - 6)

    Box(
        modifier = modifier
            .padding(
                start = with(density) { (widthPx * 0.07f).toDp() },
                end = with(density) { (widthPx * 0.07f).toDp() },
                bottom = bottomPadding,
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (shownUpTo >= 0) {
                for (i in startIdx..shownUpTo) {
                    val line = lines[i]
                    val out = sides[i]
                    val isLive = i == shownUpTo
                    val age = shownUpTo - i
                    val bubbleAlpha = max(0.28f, 1f - 0.11f * age)
                    val pop = if (isLive) easeOutBack((songMs - line.startMs).toFloat() / 380f) else 1f
                    val bgColor = when {
                        isLive -> palette.highlight
                        out -> palette.highlight.copy(alpha = 0.30f)
                        else -> palette.secondary.copy(alpha = 0.15f)
                    }
                    val shape = RoundedCornerShape(
                        topStart = 20.dp,
                        topEnd = 20.dp,
                        bottomStart = if (out) 20.dp else 6.dp,
                        bottomEnd = if (out) 6.dp else 20.dp,
                    )

                    val annotated = buildAnnotatedString {
                        if (line.words.isEmpty()) {
                            withStyle(SpanStyle(color = palette.highlightText)) { append("♪") }
                        } else {
                            val curWord = if (isLive) wordInLine(line, songMs) else Int.MAX_VALUE
                            line.words.forEachIndexed { k, w ->
                                if (k > 0) append(' ')
                                val baseText = if (isLive || out) palette.highlightText else palette.secondary
                                val wordAlpha = if (k <= curWord) 1f else 0.50f
                                withStyle(SpanStyle(color = baseText.copy(alpha = wordAlpha))) {
                                    append(w.text)
                                }
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth(),
                        contentAlignment = if (out) Alignment.CenterEnd else Alignment.CenterStart,
                    ) {
                        Box(
                            modifier = Modifier
                                .widthIn(max = with(density) { (widthPx * 0.72f).toDp() })
                                .graphicsLayer {
                                    scaleX = pop.coerceIn(0f, 1.18f)
                                    scaleY = pop.coerceIn(0f, 1.18f)
                                    alpha = bubbleAlpha
                                    transformOrigin = TransformOrigin(if (out) 1f else 0f, 1f)
                                }
                                .clip(shape)
                                .background(bgColor)
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = annotated,
                                fontSize = fontSp,
                                fontWeight = FontWeight.SemiBold,
                                lineHeight = fontSp * 1.28f,
                            )
                        }
                    }
                }
            }

            if (hasTyping) {
                val nextOut = sides[nextIdx]
                val shape = RoundedCornerShape(
                    topStart = 20.dp,
                    topEnd = 20.dp,
                    bottomStart = if (nextOut) 20.dp else 6.dp,
                    bottomEnd = if (nextOut) 6.dp else 20.dp,
                )
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = if (nextOut) Alignment.CenterEnd else Alignment.CenterStart,
                ) {
                    Row(
                        modifier = Modifier
                            .clip(shape)
                            .background(
                                if (nextOut) palette.highlight.copy(alpha = 0.34f)
                                else palette.secondary.copy(alpha = 0.16f),
                            )
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        repeat(3) { k ->
                            val phase = sin((wallMs / 1000f) * 2f * PI.toFloat() / 1.1f - k * 0.7f)
                            Box(
                                Modifier
                                    .size(7.dp)
                                    .offset { IntOffset(0, (-6f * max(0f, phase)).roundToInt()) }
                                    .clip(CircleShape)
                                    .background(palette.secondary.copy(alpha = 0.85f)),
                            )
                        }
                    }
                }
            }
        }
    }
}

/* =========================================================================
 * Style 6: CONSTELLATION — Night sky tracing each word as a lit star
 * ========================================================================= */
@Composable
private fun ConstellationStage(
    model: AestheticModel,
    songMs: Long,
    wallMs: Long,
    palette: AestheticPalette,
    showClock: Boolean,
    widthPx: Float,
    heightPx: Float,
    modifier: Modifier = Modifier,
) {
    val state = resolveLineState(model, songMs) ?: return
    val density = LocalDensity.current
    val lines = model.lines
    val a = state.index
    val line = lines[a]
    val words = line.words.take(9)
    val breathAlpha = 0.75f + 0.25f * sin(wallMs.toFloat() * (2f * PI.toFloat()) / 9_000f)

    // Precompute deterministic background stars once
    val skyStars = remember {
        List(140) { s ->
            Triple(
                (hashSigned(seedOf(s, 0, 11)) + 1f) / 2f,
                (hashSigned(seedOf(s, 0, 12)) + 1f) / 2f,
                0.12f + 0.42f * ((hashSigned(seedOf(s, 0, 14)) + 1f) / 2f),
            )
        }
    }

    val centerY = heightPx * (if (showClock) 0.60f else 0.52f)
    val marginX = widthPx * 0.11f
    val usableW = max(1f, widthPx - marginX * 2f)
    val amp = heightPx * 0.15f
    val phase = hashSigned(seedOf(a, 0, 1)) * PI.toFloat()

    val starPoints = remember(a, words.size, widthPx, heightPx, showClock) {
        words.indices.map { k ->
            val u = if (words.size > 1) k.toFloat() / (words.size - 1) else 0.5f
            val x = marginX + usableW * u
            val y = centerY + amp * (0.45f * sin(u * PI.toFloat() * 1.6f + phase) +
                0.55f * hashSigned(seedOf(a, k, 3)))
            Offset(x, y)
        }
    }

    val curWord = if (state.preview) -1 else wordInLine(line, songMs)
    val fadeInLine = if (state.preview) state.previewFade else {
        easeOutCubic((songMs - line.startMs).toFloat() / 420f)
    }

    Box(modifier = modifier) {
        Canvas(Modifier.fillMaxSize()) {
            // Twinkling sky background
            skyStars.forEachIndexed { s, (ux, uy, baseA) ->
                val radius = 1.2f + 1.8f * ((hashSigned(seedOf(s, 0, 13)) + 1f) / 2f)
                drawCircle(
                    color = palette.secondary.copy(alpha = baseA * breathAlpha),
                    radius = radius,
                    center = Offset(ux * size.width, uy * size.height),
                )
            }

            if (starPoints.isNotEmpty()) {
                // Connecting path drawn star-to-star as words are sung
                if (curWord >= 1) {
                    val path = Path().apply {
                        moveTo(starPoints[0].x, starPoints[0].y)
                        for (k in 1..min(curWord, starPoints.lastIndex)) {
                            val p = easeOutCubic((songMs - words[k].startMs).toFloat() / 260f)
                            lineTo(
                                lerpFloat(starPoints[k - 1].x, starPoints[k].x, p),
                                lerpFloat(starPoints[k - 1].y, starPoints[k].y, p),
                            )
                        }
                    }
                    drawPath(
                        path = path,
                        color = palette.lyric.copy(alpha = 0.55f * fadeInLine),
                        style = Stroke(width = max(2f, heightPx * 0.0022f), cap = StrokeCap.Round),
                    )
                }

                // Stars themselves
                starPoints.forEachIndexed { k, pt ->
                    val sung = k <= curWord
                    val isCurrent = k == curWord
                    val lit = if (isCurrent) {
                        easeOutCubic((songMs - words[k].startMs).toFloat() / 200f)
                    } else if (sung) 1f else 0f
                    val r = lerpFloat(5f, if (isCurrent) 11f else 6.5f, lit)
                    if (isCurrent) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    palette.highlight.copy(alpha = 0.65f * fadeInLine),
                                    Color.Transparent,
                                ),
                                center = pt,
                                radius = r * 5.2f,
                            ),
                            center = pt,
                            radius = r * 5.2f,
                        )
                    }
                    drawCircle(
                        color = when {
                            isCurrent -> palette.highlightText.copy(alpha = fadeInLine)
                            sung -> palette.lyric.copy(alpha = fadeInLine)
                            else -> palette.secondary.copy(alpha = 0.55f * fadeInLine)
                        },
                        radius = r,
                        center = pt,
                    )
                }
            }
        }

        // Word labels above peaks / below dips
        starPoints.forEachIndexed { k, pt ->
            val word = words[k]
            val sung = k <= curWord
            val isCurrent = k == curWord
            val above = if (starPoints.size == 1) true else {
                val leftY = starPoints.getOrNull(k - 1)?.y
                val rightY = starPoints.getOrNull(k + 1)?.y
                val avg = listOfNotNull(leftY, rightY).average().toFloat()
                pt.y <= avg
            }
            val labelSp = with(density) {
                val px = if (isCurrent) min(heightPx * 0.044f, widthPx * 0.056f)
                else min(heightPx * 0.026f, widthPx * 0.036f)
                px.toSp()
            }
            val labelAlpha = when {
                isCurrent -> 1f
                sung -> 0.85f
                else -> 0.42f
            } * fadeInLine
            val labelY = if (above) pt.y - 44f else pt.y + 18f

            Text(
                text = word.text,
                color = when {
                    isCurrent -> palette.highlightText
                    sung -> palette.lyric
                    else -> palette.secondary
                }.copy(alpha = labelAlpha),
                fontSize = labelSp,
                fontWeight = if (isCurrent) FontWeight.ExtraBold else FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .width(120.dp)
                    .offset {
                        IntOffset(
                            (pt.x - with(density) { 60.dp.toPx() }).roundToInt(),
                            labelY.roundToInt(),
                        )
                    },
            )
        }
    }
}

/* =========================================================================
 * Style 7: SLOT — Slot-machine reels spinning through song decoys and locking
 * ========================================================================= */
@Composable
private fun SlotStage(
    model: AestheticModel,
    songMs: Long,
    palette: AestheticPalette,
    showClock: Boolean,
    widthPx: Float,
    heightPx: Float,
    modifier: Modifier = Modifier,
) {
    val state = resolveLineState(model, songMs) ?: return
    val lines = model.lines
    val a = state.index
    val line = lines[a]
    if (line.words.isEmpty()) return

    val density = LocalDensity.current
    val decoysCount = 7
    val overshoot = 0.16f
    val change = if (state.preview) 1f else easeOutCubic((songMs - line.startMs).toFloat() / 360f)
    val dim = if (state.preview) 0f else gapDim(line, lines.getOrNull(a + 1), songMs)
    val groupAlpha = (if (state.preview) state.previewFade else change) * (1f - 0.6f * dim)
    val centerY = heightPx * (if (showClock) 0.60f else 0.50f)

    val fontPx = min(heightPx * 0.068f, widthPx * 0.072f)
    val fontSp = with(density) { fontPx.toSp() }
    val cellH = fontPx * 1.38f

    fun decoyWord(real: String, seed: Int): String {
        val pool = model.songWords.filter { it != real && it.length <= real.length + 1 }
            .ifEmpty { model.songWords }
        if (pool.isEmpty()) return real
        val idx = floor(((hashSigned(seed) + 1f) / 2f) * pool.size).toInt().coerceIn(0, pool.lastIndex)
        return pool[idx]
    }

    fun reelTravel(p: Float): Float {
        if (p <= 0f) return 0f
        if (p >= 1f) return decoysCount.toFloat()
        return if (p < 0.78f) {
            (decoysCount + overshoot) * easeOutCubic(p / 0.78f)
        } else {
            decoysCount + overshoot * (1f - easeOutCubic((p - 0.78f) / 0.22f))
        }
    }

    Box(
        modifier = modifier
            .alpha(groupAlpha)
            .padding(horizontal = with(density) { (widthPx * 0.07f).toDp() }),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .offset {
                    val shift = (1f - change) * heightPx * 0.05f
                    IntOffset(0, (centerY - cellH * 1.1f + shift).roundToInt())
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Simple balanced wrapping into rows of ~3-4 reels for portrait & landscape
            val maxPerRow = if (widthPx > heightPx) 5 else 3
            val rows = line.words.chunked(maxPerRow)
            var wordCursor = 0
            rows.forEach { rowWords ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    rowWords.forEach { w ->
                        val k = wordCursor++
                        key(a, k) {
                            val spinMs = min(560f, max(260f, (w.endMs - w.startMs) * 0.9f))
                            val started = !state.preview && songMs >= w.startMs
                            val p = if (state.preview) 0f else clamp01((songMs - w.startMs).toFloat() / spinMs)
                            val travel = reelTravel(p)
                            val flash = if (started) {
                                1f - clamp01((songMs - w.startMs - spinMs * 0.6f) / 450f)
                            } else 0f
                            val isCurrent = started &&
                                (k == line.words.lastIndex || songMs < line.words[k + 1].startMs)

                            val slotFaces = remember(a, k, w.text, model.songWords) {
                                List(decoysCount) { d -> decoyWord(w.text, seedOf(a, k, d)) } + w.text
                            }

                            val bg = if (isCurrent) {
                                palette.highlight.copy(alpha = 0.28f + 0.52f * flash)
                            } else {
                                palette.secondary.copy(alpha = if (started) 0.07f else 0.11f)
                            }
                            val borderColor = (if (isCurrent) palette.highlight else palette.secondary)
                                .copy(alpha = if (started) 0.40f else 0.28f)

                            Box(
                                modifier = Modifier
                                    .height(with(density) { cellH.toDp() })
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(bg)
                                    .border(1.dp, borderColor, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                // Keep cell width sized to the real word while rolling faces inside
                                val displayIdx = travel.roundToInt().coerceIn(0, slotFaces.lastIndex)
                                val frac = travel - floor(travel)
                                Text(
                                    text = w.text,
                                    fontSize = fontSp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.Transparent,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                                if (started) {
                                    Text(
                                        text = slotFaces[displayIdx],
                                        fontSize = fontSp,
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = (-0.02f * fontSp.value).sp,
                                        maxLines = 1,
                                        softWrap = false,
                                        color = when {
                                            displayIdx < slotFaces.lastIndex -> palette.secondary.copy(alpha = 0.65f)
                                            isCurrent -> palette.highlightText
                                            else -> palette.lyric
                                        },
                                        modifier = Modifier.graphicsLayer {
                                            translationY = (frac - 0.5f) * cellH * 0.22f *
                                                if (p < 1f) 1f else 0f
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
