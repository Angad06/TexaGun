package dev.lelonio.square.ui.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.text.format.DateFormat
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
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
import androidx.compose.ui.text.drawText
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
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.fill.Pause
import com.adamglin.phosphoricons.fill.Play
import com.adamglin.phosphoricons.fill.SkipBack
import com.adamglin.phosphoricons.fill.SkipForward
import com.adamglin.phosphoricons.regular.Check
import com.adamglin.phosphoricons.regular.DeviceRotate
import com.adamglin.phosphoricons.regular.Gear
import com.adamglin.phosphoricons.regular.Palette
import com.adamglin.phosphoricons.regular.Sparkle
import com.adamglin.phosphoricons.regular.X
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
import kotlin.math.exp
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
enum class AestheticLyricsStyle(val label: String, val subtitle: String) {
    SHIP("Ship", "3D drifting word wall"),
    FISHEYE("Fisheye", "Curved convex glass lens"),
    LINES("Lines", "Classic glowing karaoke"),
    CODE("Code", "Editor typing lyrics live"),
    MESSAGES("Messages", "Chat bubbles & typing dots"),
    CONSTELLATION("Constellation", "Starry path across words"),
    SLOT("Slot", "Spinning slot-machine reels"),
}

enum class AestheticClockStyle(val label: String) {
    CLASSIC("Classic"),
    STACKED("Stacked"),
    MINIMAL("Minimal"),
    CORNER("Corner"),
}

enum class AestheticBgMode(val label: String) {
    BLACK("Pure Black"),
    AURA("Ambient Aura"),
    STARS("Starfield"),
}

enum class AestheticColorPreset(
    val label: String,
    val lyric: Color,
    val highlight: Color,
    val secondary: Color,
    val highlightText: Color,
) {
    DEFAULT("Classic", Color(0xFFDC372A), Color(0xFFCA415E), Color(0xFFE7B9C2), Color(0xFFFFF1F3)),
    OCEAN("Ocean", Color(0xFF38BDF8), Color(0xFF0EA5E9), Color(0xFFBAE6FD), Color(0xFFF0F9FF)),
    EMERALD("Emerald", Color(0xFF34D399), Color(0xFF10B981), Color(0xFFA7F3D0), Color(0xFFECFDF5)),
    LAVENDER("Lavender", Color(0xFFC084FC), Color(0xFF9333EA), Color(0xFFE9D5FF), Color(0xFFFAF5FF)),
    AMBER("Amber", Color(0xFFFBBF24), Color(0xFFF59E0B), Color(0xFFFDE68A), Color(0xFFFFFBEB)),
    SUNSET("Sunset", Color(0xFFFB7185), Color(0xFFF97316), Color(0xFFFECDD3), Color(0xFFFFF1F2)),
    ICE("Ice", Color(0xFF93C5FD), Color(0xFF6366F1), Color(0xFFE0E7FF), Color(0xFFFFFFFF)),
    MONO("Mono", Color(0xFFFFFFFF), Color(0xFF52525B), Color(0xFFD4D4D8), Color(0xFFFFFFFF)),
}

private data class AestheticPalette(
    val lyric: Color,
    val highlight: Color,
    val secondary: Color,
    val highlightText: Color,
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
    return AestheticPalette(
        lyric = lift(primary, 0.45f, 0.88f, 0.94f),
        highlight = lift(accent, 0.50f, 0.90f, 0.84f),
        secondary = lift(primary, 0.14f, 0.34f, 0.93f),
        highlightText = Color(0xFFFFF8FA),
    )
}

private data class AestheticConfig(
    val style: AestheticLyricsStyle = AestheticLyricsStyle.SHIP,
    val isLandscape: Boolean = false,
    val useAutoColor: Boolean = false,
    val colorPreset: AestheticColorPreset = AestheticColorPreset.DEFAULT,
    val bgMode: AestheticBgMode = AestheticBgMode.AURA,
    val glowIntensity: Float = 1.25f,
    val textScale: Float = 1.0f,
    val showClock: Boolean = true,
    val clockStyle: AestheticClockStyle = AestheticClockStyle.CLASSIC,
    val clockSize: Float = 1.0f,
    val clockOpacity: Float = 0.90f,
    val showDate: Boolean = true,
    val showTrackInfo: Boolean = true,
    val showMediaControls: Boolean = true,
    val keepScreenOn: Boolean = true,
    val showWhenLocked: Boolean = true,
    val aodDim: Boolean = false,
)

private const val PREFS_NAME = "aesthetic_lyrics_prefs"

private fun loadAestheticConfig(context: Context): AestheticConfig {
    val sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return AestheticConfig(
        style = AestheticLyricsStyle.entries.firstOrNull { it.name == sp.getString("style", null) }
            ?: AestheticLyricsStyle.SHIP,
        isLandscape = sp.getBoolean("landscape", false),
        useAutoColor = sp.getBoolean("auto_color", false),
        colorPreset = AestheticColorPreset.entries.firstOrNull { it.name == sp.getString("preset", null) }
            ?: AestheticColorPreset.DEFAULT,
        bgMode = AestheticBgMode.entries.firstOrNull { it.name == sp.getString("bg_mode", null) }
            ?: AestheticBgMode.AURA,
        glowIntensity = sp.getFloat("glow", 1.25f).coerceIn(0f, 2f),
        textScale = sp.getFloat("text_scale", 1f).coerceIn(0.75f, 1.35f),
        showClock = sp.getBoolean("show_clock", true),
        clockStyle = AestheticClockStyle.entries.firstOrNull { it.name == sp.getString("clock_style", null) }
            ?: AestheticClockStyle.CLASSIC,
        clockSize = sp.getFloat("clock_size", 1f).coerceIn(0.6f, 1.4f),
        clockOpacity = sp.getFloat("clock_opacity", 0.90f).coerceIn(0.3f, 1f),
        showDate = sp.getBoolean("show_date", true),
        showTrackInfo = sp.getBoolean("show_track", true),
        showMediaControls = sp.getBoolean("show_media", true),
        keepScreenOn = sp.getBoolean("keep_awake", true),
        showWhenLocked = sp.getBoolean("show_when_locked", true),
        aodDim = sp.getBoolean("aod_dim", false),
    )
}

private fun saveAestheticConfig(context: Context, c: AestheticConfig) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        .putString("style", c.style.name)
        .putBoolean("landscape", c.isLandscape)
        .putBoolean("auto_color", c.useAutoColor)
        .putString("preset", c.colorPreset.name)
        .putString("bg_mode", c.bgMode.name)
        .putFloat("glow", c.glowIntensity)
        .putFloat("text_scale", c.textScale)
        .putBoolean("show_clock", c.showClock)
        .putString("clock_style", c.clockStyle.name)
        .putFloat("clock_size", c.clockSize)
        .putFloat("clock_opacity", c.clockOpacity)
        .putBoolean("show_date", c.showDate)
        .putBoolean("show_track", c.showTrackInfo)
        .putBoolean("show_media", c.showMediaControls)
        .putBoolean("keep_awake", c.keepScreenOn)
        .putBoolean("show_when_locked", c.showWhenLocked)
        .putBoolean("aod_dim", c.aodDim)
        .apply()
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

private const val HOLD_EXIT_MS = 1_000L
private const val DOUBLE_BACK_MS = 2_000L
private const val PREVIEW_MS = 3_000L
private const val CLOCK_FADE_TOP = 0.16f
private const val CLOCK_FADE_SPAN = 0.18f

/**
 * Exact convex dome optical lens AGSL shader ported from theaestheticslyrics/lens.ts.
 * Android 13+ (API 33+) runs this directly on the GPU for authentic spherical bending,
 * subtle RGB chromatic fringe aberration toward the rim, dome glint, and vignette.
 */
private const val FISHEYE_AGSL = """
uniform shader content;
uniform float2 res;
uniform float2 center;
uniform float strength;
uniform float radius;
uniform float aberration;

float2 lensSample(float2 uv, float str) {
    float2 p = uv - center;
    float r = length(p) / radius;
    if (r >= 1.0) return uv;
    float dome = sqrt(max(0.0, 1.0 - r * r));
    float m = mix(1.0, 1.0 - str, pow(dome, 1.35));
    return center + p * m;
}

half4 main(float2 fragCoord) {
    float2 p = fragCoord - center;
    float r = length(p) / radius;
    float fringe = aberration * min(r, 1.0);
    half4 cr = content.eval(lensSample(fragCoord, strength + fringe));
    half4 cg = content.eval(lensSample(fragCoord, strength));
    half4 cb = content.eval(lensSample(fragCoord, strength - fringe));
    half alpha = max(cg.a, max(cr.a, cb.a));
    half3 col = half3(cr.r, cg.g, cb.b);
    col *= half(mix(1.0, 0.45, smoothstep(0.68, 1.02, r)));
    float2 g = (p / radius - float2(-0.32, -0.36)) * float2(1.0, 2.0);
    float glint = exp(-dot(g, g) * 26.0) * 0.055 * step(r, 1.0);
    col += half3(half(glint));
    return half4(col, max(alpha, half(glint)));
}
"""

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
    if (clean in SMALL_GLUE_WORDS) return 0.52f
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

private fun formatClockMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val m = totalSec / 60L
    val s = totalSec % 60L
    return String.format(Locale.ROOT, "%d:%02d", m, s)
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
            if (merged.size == 1 && sourceWords.size > 1 && trimmed.contains(' ')) {
                sourceWords.mapNotNull { w ->
                    val t = w.text.trim()
                    if (t.isEmpty()) null else AestheticWord(t, w.startMs, max(w.startMs + 80L, w.endMs), idx)
                }
            } else {
                merged
            }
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

    return AestheticModel(builtLines, allWords, allWords.map { it.text }.distinct())
}

/** Splits long lines into balanced chunks (never skipping words!) for Constellation. */
private fun splitConstellationChunks(lines: List<AestheticLine>, maxPerChunk: Int): List<AestheticLine> {
    val out = ArrayList<AestheticLine>(lines.size)
    lines.forEach { line ->
        val count = ceil(line.words.size.toFloat() / maxPerChunk.toFloat()).toInt()
        if (count <= 1) {
            out.add(line)
        } else {
            val size = line.words.size.toFloat() / count.toFloat()
            for (g in 0 until count) {
                val lo = ceil(g * size).toInt().coerceIn(0, line.words.size)
                val hi = ceil((g + 1) * size).toInt().coerceIn(lo, line.words.size)
                val chunk = line.words.subList(lo, hi)
                if (chunk.isNotEmpty()) {
                    out.add(
                        AestheticLine(
                            text = chunk.joinToString(" ") { it.text },
                            startMs = chunk.first().startMs,
                            endMs = chunk.last().endMs,
                            words = chunk,
                        ),
                    )
                }
            }
        }
    }
    return out
}

private fun activeLineIndex(lines: List<AestheticLine>, songMs: Long): Int {
    if (lines.isEmpty()) return -1
    var lo = 0
    var hi = lines.lastIndex
    var found = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (lines[mid].startMs <= songMs) {
            found = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    return found
}

private fun activeWordIndex(model: AestheticModel, songMs: Long): Int {
    val words = model.words
    if (words.isEmpty()) return -1
    var lo = 0
    var hi = words.lastIndex
    var found = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (words[mid].startMs <= songMs) {
            found = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    return found
}

private data class LineState(
    val index: Int,
    val preview: Boolean,
    val previewFade: Float,
)

private fun resolveLineState(lines: List<AestheticLine>, songMs: Long): LineState? {
    if (lines.isEmpty()) return null
    val idx = activeLineIndex(lines, songMs)
    if (idx >= 0) return LineState(idx, preview = false, previewFade = 1f)
    val first = lines.first()
    if (songMs < first.startMs - PREVIEW_MS) return null
    return LineState(0, preview = true, previewFade = clamp01((songMs - (first.startMs - PREVIEW_MS)).toFloat() / 800f))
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
 * Fullscreen Aesthetic Lyrics showcase modeled faithfully after
 * darshanseenivasakumar/theaestheticslyrics, hoisted above PlayerScreen's
 * portrait/landscape split so rotating to landscape never exits or resets state.
 */
@Composable
fun AestheticLyricsDialog(
    lyrics: Lyrics,
    positionMs: State<Long>,
    durationMs: Long,
    isPlaying: Boolean,
    title: String?,
    artist: String?,
    artworkUrl: String?,
    auraColors: List<Color>,
    auraBaseColor: Color,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val activity = remember(context) { findActivity(context) }
    val haptics = rememberFluidHaptics()
    val model = remember(lyrics) { buildAestheticModel(lyrics) }

    var config by remember { mutableStateOf(loadAestheticConfig(context)) }
    fun updateConfig(transform: (AestheticConfig) -> AestheticConfig) {
        val next = transform(config)
        config = next
        saveAestheticConfig(context, next)
    }

    var settingsOpen by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var controlsTick by remember { mutableIntStateOf(0) }
    var hintMessage by remember { mutableStateOf<String?>(null) }
    var lastBackPressMs by remember { mutableLongStateOf(0L) }

    val smoothSyncedMs = rememberSmoothPosition(
        source = positionMs,
        isPlaying = isPlaying,
        lyrics = lyrics,
    )
    val localElapsedState = remember(lyrics) { mutableLongStateOf(0L) }
    val wallMsState = remember { mutableLongStateOf(0L) }
    val currentIsPlaying by rememberUpdatedState(isPlaying)
    LaunchedEffect(lyrics) {
        val startNanos = withFrameNanos { it }
        var lastNanos = startNanos
        while (true) {
            withFrameNanos { frameNanos ->
                wallMsState.longValue = (frameNanos - startNanos) / 1_000_000L
                val dt = ((frameNanos - lastNanos) / 1_000_000L).coerceIn(0L, 100L)
                lastNanos = frameNanos
                if (currentIsPlaying && !lyrics.synced) {
                    localElapsedState.longValue += dt
                }
            }
        }
    }
    val songMsState: State<Long> = if (lyrics.synced) smoothSyncedMs else localElapsedState

    val palette = remember(config.useAutoColor, config.colorPreset, auraColors, auraBaseColor) {
        if (config.useAutoColor) {
            autoSyncPalette(auraColors, auraBaseColor)
        } else {
            AestheticPalette(
                lyric = config.colorPreset.lyric,
                highlight = config.colorPreset.highlight,
                secondary = config.colorPreset.secondary,
                highlightText = config.colorPreset.highlightText,
            )
        }
    }

    // Apply orientation cleanly — safe because this Dialog is hoisted above if (sideways).
    DisposableEffect(activity) {
        val original = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        onDispose { activity?.requestedOrientation = original }
    }
    LaunchedEffect(activity, config.isLandscape) {
        activity?.requestedOrientation = if (config.isLandscape) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    LaunchedEffect(Unit) {
        hintMessage = "Hold 1s or press back twice to exit"
    }
    LaunchedEffect(hintMessage) {
        if (hintMessage != null) {
            delay(2_600L)
            hintMessage = null
        }
    }
    LaunchedEffect(controlsVisible, controlsTick, settingsOpen) {
        if (controlsVisible && !settingsOpen) {
            delay(5_000L)
            controlsVisible = false
        }
    }

    val handleBack: () -> Unit = {
        if (settingsOpen) {
            settingsOpen = false
            haptics.play(FluidHapticEvent.Tap)
        } else {
            val now = System.currentTimeMillis()
            if (now - lastBackPressMs <= DOUBLE_BACK_MS) {
                haptics.play(FluidHapticEvent.Confirm)
                onDismiss()
            } else {
                lastBackPressMs = now
                hintMessage = "Press back again to exit"
                haptics.play(FluidHapticEvent.Tick)
            }
        }
    }

    Dialog(
        onDismissRequest = handleBack,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
    ) {
        BackHandler(enabled = true, onBack = handleBack)

        val view = LocalView.current
        DisposableEffect(view, activity, config.keepScreenOn, config.showWhenLocked, config.aodDim) {
            val dialogWindow = (view.parent as? DialogWindowProvider)?.window
            val activityWindow = activity?.window
            if (config.keepScreenOn) {
                dialogWindow?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                activityWindow?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                dialogWindow?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                activityWindow?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }

            // Show over the lock screen like an Always-On Display (AOD).
            if (config.showWhenLocked) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    activity?.setShowWhenLocked(true)
                } else {
                    @Suppress("DEPRECATION")
                    activityWindow?.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
                }
                @Suppress("DEPRECATION")
                dialogWindow?.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
            } else {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    activity?.setShowWhenLocked(false)
                } else {
                    @Suppress("DEPRECATION")
                    activityWindow?.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
                }
                @Suppress("DEPRECATION")
                dialogWindow?.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
            }

            val prevActivityBrightness = activityWindow?.attributes?.screenBrightness
                ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            val prevDialogBrightness = dialogWindow?.attributes?.screenBrightness
                ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            if (config.aodDim) {
                activityWindow?.attributes = activityWindow?.attributes?.apply { screenBrightness = 0.22f }
                dialogWindow?.attributes = dialogWindow?.attributes?.apply { screenBrightness = 0.22f }
            }

            val dc = dialogWindow?.let { WindowCompat.getInsetsController(it, view) }
            dc?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            dc?.hide(WindowInsetsCompat.Type.systemBars())

            val ac = activityWindow?.let { WindowCompat.getInsetsController(it, it.decorView) }
            ac?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            ac?.hide(WindowInsetsCompat.Type.systemBars())

            onDispose {
                dc?.show(WindowInsetsCompat.Type.systemBars())
                ac?.show(WindowInsetsCompat.Type.systemBars())
                dialogWindow?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                activityWindow?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    activity?.setShowWhenLocked(false)
                } else {
                    @Suppress("DEPRECATION")
                    activityWindow?.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
                }
                @Suppress("DEPRECATION")
                dialogWindow?.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
                if (config.aodDim) {
                    activityWindow?.attributes = activityWindow?.attributes?.apply {
                        screenBrightness = prevActivityBrightness
                    }
                    dialogWindow?.attributes = dialogWindow?.attributes?.apply {
                        screenBrightness = prevDialogBrightness
                    }
                }
            }
        }

        val scope = rememberCoroutineScope()
        val holdProgress = remember { Animatable(0f) }
        var isHolding by remember { mutableStateOf(false) }
        var holdOrigin by remember { mutableStateOf(Offset.Zero) }
        val currentOnDismiss by rememberUpdatedState(onDismiss)
        val density = LocalDensity.current
        val holdSlopPx = with(density) { 48.dp.toPx() }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .pointerInput(settingsOpen) {
                    if (settingsOpen) return@pointerInput
                    var holdJob: Job? = null
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startPos = down.position
                        holdOrigin = startPos
                        isHolding = false
                        holdJob?.cancel()
                        val startTimeMs = System.currentTimeMillis()
                        holdJob = scope.launch {
                            // Brief delay before showing ring so quick taps stay crisp.
                            delay(140L)
                            isHolding = true
                            haptics.play(FluidHapticEvent.PressDown)
                            holdProgress.snapTo(0.14f)
                            holdProgress.animateTo(
                                targetValue = 1f,
                                animationSpec = tween(
                                    durationMillis = (HOLD_EXIT_MS - 140L).toInt(),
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
                        }

                        val heldMs = System.currentTimeMillis() - startTimeMs
                        if (heldMs < HOLD_EXIT_MS) {
                            holdJob?.cancel()
                            isHolding = false
                            scope.launch { holdProgress.animateTo(0f, tween(140)) }
                            if (!movedTooFar && heldMs < 280L) {
                                controlsVisible = !controlsVisible
                                if (controlsVisible) controlsTick++
                            }
                        }
                    }
                },
        ) {
            val widthPx = with(density) { maxWidth.toPx() }
            val heightPx = with(density) { maxHeight.toPx() }

            // Background layer (Pure Black / Ambient Aura / Starfield)
            when (config.bgMode) {
                AestheticBgMode.BLACK -> Unit
                AestheticBgMode.AURA -> {
                    Canvas(Modifier.fillMaxSize()) {
                        val t = wallMsState.value.toFloat() / 1000f
                        val cx = size.width * (0.5f + 0.14f * sin(t * 0.18f))
                        val cy = size.height * (0.56f + 0.08f * sin(t * 0.13f + 1.2f))
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    palette.highlight.copy(alpha = 0.22f),
                                    palette.lyric.copy(alpha = 0.08f),
                                    Color.Black,
                                ),
                                center = Offset(cx, cy),
                                radius = max(size.width, size.height) * 0.78f,
                            ),
                        )
                    }
                }
                AestheticBgMode.STARS -> {
                    val ambientStars = remember {
                        List(90) { s ->
                            Triple(
                                (hashSigned(seedOf(s, 1, 21)) + 1f) / 2f,
                                (hashSigned(seedOf(s, 2, 22)) + 1f) / 2f,
                                0.15f + 0.45f * ((hashSigned(seedOf(s, 3, 23)) + 1f) / 2f),
                            )
                        }
                    }
                    Canvas(Modifier.fillMaxSize()) {
                        val t = wallMsState.value.toFloat() / 1000f
                        ambientStars.forEachIndexed { idx, (ux, uy, baseA) ->
                            val twinkle = 0.55f + 0.45f * sin(t * 0.9f + idx * 0.7f)
                            drawCircle(
                                color = palette.secondary.copy(alpha = baseA * twinkle),
                                radius = 1.4f + (idx % 3) * 0.7f,
                                center = Offset(ux * size.width, uy * size.height),
                            )
                        }
                    }
                }
            }

            // Active lyric showcase renderer
            if (model.lines.isEmpty()) {
                Text(
                    text = stringResource(R.string.no_lyrics),
                    color = palette.secondary.copy(alpha = 0.6f),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.Center),
                )
            } else {
                when (config.style) {
                    AestheticLyricsStyle.SHIP -> ShipStage(
                        model = model,
                        songMsState = songMsState,
                        wallMsState = wallMsState,
                        palette = palette,
                        showClock = config.showClock && config.clockStyle != AestheticClockStyle.CORNER,
                        glow = config.glowIntensity,
                        textScale = config.textScale,
                        widthPx = widthPx,
                        heightPx = heightPx,
                        modifier = Modifier.fillMaxSize(),
                    )
                    AestheticLyricsStyle.FISHEYE -> FisheyeStage(
                        model = model,
                        songMsState = songMsState,
                        palette = palette,
                        showClock = config.showClock && config.clockStyle != AestheticClockStyle.CORNER,
                        glow = config.glowIntensity,
                        textScale = config.textScale,
                        widthPx = widthPx,
                        heightPx = heightPx,
                        modifier = Modifier.fillMaxSize(),
                    )
                    AestheticLyricsStyle.LINES -> LinesStage(
                        model = model,
                        songMsState = songMsState,
                        palette = palette,
                        showClock = config.showClock && config.clockStyle != AestheticClockStyle.CORNER,
                        glow = config.glowIntensity,
                        textScale = config.textScale,
                        widthPx = widthPx,
                        heightPx = heightPx,
                        modifier = Modifier.fillMaxSize(),
                    )
                    AestheticLyricsStyle.CODE -> CodeStage(
                        model = model,
                        songMsState = songMsState,
                        wallMsState = wallMsState,
                        palette = palette,
                        showClock = config.showClock && config.clockStyle != AestheticClockStyle.CORNER,
                        glow = config.glowIntensity,
                        textScale = config.textScale,
                        widthPx = widthPx,
                        heightPx = heightPx,
                        modifier = Modifier.fillMaxSize(),
                    )
                    AestheticLyricsStyle.MESSAGES -> MessagesStage(
                        model = model,
                        songMsState = songMsState,
                        wallMsState = wallMsState,
                        palette = palette,
                        showClock = config.showClock && config.clockStyle != AestheticClockStyle.CORNER,
                        glow = config.glowIntensity,
                        textScale = config.textScale,
                        widthPx = widthPx,
                        heightPx = heightPx,
                        modifier = Modifier.fillMaxSize(),
                    )
                    AestheticLyricsStyle.CONSTELLATION -> ConstellationStage(
                        model = model,
                        songMsState = songMsState,
                        wallMsState = wallMsState,
                        palette = palette,
                        showClock = config.showClock && config.clockStyle != AestheticClockStyle.CORNER,
                        glow = config.glowIntensity,
                        textScale = config.textScale,
                        widthPx = widthPx,
                        heightPx = heightPx,
                        modifier = Modifier.fillMaxSize(),
                    )
                    AestheticLyricsStyle.SLOT -> SlotStage(
                        model = model,
                        songMsState = songMsState,
                        palette = palette,
                        showClock = config.showClock && config.clockStyle != AestheticClockStyle.CORNER,
                        glow = config.glowIntensity,
                        textScale = config.textScale,
                        widthPx = widthPx,
                        heightPx = heightPx,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            // Customizable Lock-Screen Clock
            if (config.showClock) {
                val clockAlign = if (config.clockStyle == AestheticClockStyle.CORNER) {
                    Alignment.TopStart
                } else {
                    Alignment.TopCenter
                }
                LockScreenClockOverlay(
                    title = title,
                    artist = artist,
                    isLandscape = config.isLandscape,
                    style = config.clockStyle,
                    scale = config.clockSize,
                    opacity = config.clockOpacity,
                    showDate = config.showDate,
                    showTrackInfo = config.showTrackInfo,
                    accent = palette.highlight,
                    modifier = Modifier
                        .align(clockAlign)
                        .padding(
                            top = if (config.isLandscape) 16.dp else 40.dp,
                            start = if (config.clockStyle == AestheticClockStyle.CORNER) 22.dp else 0.dp,
                        )
                        .graphicsLayer {
                            if (config.showWhenLocked) {
                                val t = wallMsState.value.toFloat() / 1000f
                                val amp = 4f * density.density
                                translationX = amp * sin(t * 0.105f)
                                translationY = amp * 0.7f * sin(t * 0.073f + 1.1f)
                            }
                        },
                )
            }

            // Floating Top-Right Quick Icons: Rotate + Settings
            AnimatedVisibility(
                visible = controlsVisible && !settingsOpen,
                enter = fadeIn(tween(200)),
                exit = fadeOut(tween(240)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = if (config.isLandscape) 16.dp else 36.dp, end = 16.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    QuickIconCircle(
                        icon = PhosphorIcons.Regular.DeviceRotate,
                        description = if (config.isLandscape) "Portrait" else "Landscape",
                        active = config.isLandscape,
                        activeColor = palette.highlight,
                        onClick = {
                            updateConfig { it.copy(isLandscape = !it.isLandscape) }
                            controlsTick++
                            haptics.play(FluidHapticEvent.Confirm)
                        },
                    )
                    QuickIconCircle(
                        icon = PhosphorIcons.Regular.Gear,
                        description = "Customize",
                        active = false,
                        activeColor = palette.highlight,
                        onClick = {
                            settingsOpen = true
                            haptics.play(FluidHapticEvent.Open)
                        },
                    )
                }
            }

            // Floating Bottom Style Bar + Media Controls
            AnimatedVisibility(
                visible = controlsVisible && !settingsOpen,
                enter = fadeIn(tween(220)) + slideInVertically(tween(240)) { it / 3 },
                exit = fadeOut(tween(240)) + slideOutVertically(tween(220)) { it / 3 },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp, vertical = if (config.isLandscape) 12.dp else 22.dp),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (config.showMediaControls) {
                        AestheticMediaBar(
                            songMsState = songMsState,
                            durationMs = durationMs,
                            isPlaying = isPlaying,
                            title = title,
                            artist = artist,
                            accent = palette.highlight,
                            onTogglePlay = {
                                controlsTick++
                                haptics.play(FluidHapticEvent.Tap)
                                onTogglePlay()
                            },
                            onPrevious = {
                                controlsTick++
                                haptics.play(FluidHapticEvent.Tap)
                                onPrevious()
                            },
                            onNext = {
                                controlsTick++
                                haptics.play(FluidHapticEvent.Tap)
                                onNext()
                            },
                            onSeek = { target ->
                                controlsTick++
                                onSeek(target)
                            },
                            compact = config.isLandscape,
                        )
                    }

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.Black.copy(alpha = 0.55f))
                            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(50))
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 5.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AestheticLyricsStyle.entries.forEach { candidate ->
                            val selected = candidate == config.style
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(if (selected) palette.highlight else Color.Transparent)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                    ) {
                                        updateConfig { it.copy(style = candidate) }
                                        controlsTick++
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
                }
            }

            // Hint toast (initial entry / first back press)
            AnimatedVisibility(
                visible = hintMessage != null && !settingsOpen && !isHolding,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(340)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (controlsVisible) (if (config.isLandscape) 128.dp else 156.dp) else 28.dp),
            ) {
                Text(
                    text = hintMessage.orEmpty(),
                    color = Color.White.copy(alpha = 0.88f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(50))
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                )
            }

            // Dedicated Customization Settings Sheet
            AnimatedVisibility(
                visible = settingsOpen,
                enter = fadeIn(tween(200)) + slideInVertically(tween(240)) { it / 5 },
                exit = fadeOut(tween(180)) + slideOutVertically(tween(200)) { it / 5 },
                modifier = Modifier.fillMaxSize(),
            ) {
                AestheticSettingsSheet(
                    config = config,
                    palette = palette,
                    onUpdate = { updateConfig(it) },
                    onReset = {
                        val reset = AestheticConfig(isLandscape = config.isLandscape)
                        config = reset
                        saveAestheticConfig(context, reset)
                        haptics.play(FluidHapticEvent.Confirm)
                    },
                    onClose = {
                        settingsOpen = false
                        haptics.play(FluidHapticEvent.Close)
                    },
                    onExitMode = {
                        settingsOpen = false
                        haptics.play(FluidHapticEvent.Confirm)
                        onDismiss()
                    },
                )
            }

            // 1-second hold-to-exit ring centered on finger
            if (isHolding || holdProgress.value > 0.02f) {
                val p = holdProgress.value
                val ringDp = 76.dp
                val ringPx = with(density) { ringDp.toPx() }
                val clampedX = (holdOrigin.x - ringPx / 2f).coerceIn(0f, max(0f, widthPx - ringPx))
                val clampedY = (holdOrigin.y - ringPx / 2f).coerceIn(0f, max(0f, heightPx - ringPx))

                Box(
                    modifier = Modifier
                        .offset { IntOffset(clampedX.roundToInt(), clampedY.roundToInt()) }
                        .size(ringDp)
                        .alpha(clamp01(p * 4f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        drawCircle(color = Color.Black.copy(alpha = 0.72f))
                        drawCircle(
                            color = Color.White.copy(alpha = 0.22f),
                            style = Stroke(width = 4.dp.toPx()),
                        )
                        drawArc(
                            color = palette.highlight,
                            startAngle = -90f,
                            sweepAngle = 360f * p,
                            useCenter = false,
                            style = Stroke(width = 4.5.dp.toPx(), cap = StrokeCap.Round),
                        )
                    }
                    Icon(
                        PhosphorIcons.Regular.X,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickIconCircle(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    active: Boolean,
    activeColor: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(if (active) activeColor.copy(alpha = 0.85f) else Color.Black.copy(alpha = 0.52f))
            .border(
                width = 1.dp,
                color = if (active) Color.White.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.18f),
                shape = CircleShape,
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = Color.White, modifier = Modifier.size(19.dp))
    }
}

@Composable
private fun AestheticMediaBar(
    songMsState: State<Long>,
    durationMs: Long,
    isPlaying: Boolean,
    title: String?,
    artist: String?,
    accent: Color,
    onTogglePlay: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    compact: Boolean,
) {
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    val shownMs by remember(durationMs) {
        derivedStateOf {
            if (dragging && durationMs > 0L) (dragFraction * durationMs).toLong() else songMsState.value
        }
    }
    val progress = if (durationMs > 0L) (shownMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    Column(
        modifier = Modifier
            .widthIn(max = if (compact) 460.dp else 400.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Color.Black.copy(alpha = 0.62f))
            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(22.dp))
            .padding(horizontal = 16.dp, vertical = if (compact) 8.dp else 12.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp),
    ) {
        // Slim interactive scrubber
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(18.dp)
                    .pointerInput(durationMs) {
                        detectTapGestures { offset ->
                            if (durationMs > 0L) {
                                onSeek(((offset.x / size.width.toFloat()).coerceIn(0f, 1f) * durationMs).toLong())
                            }
                        }
                    }
                    .pointerInput(durationMs) {
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                dragging = true
                                dragFraction = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                            },
                            onHorizontalDrag = { change, _ ->
                                change.consume()
                                dragFraction = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                            },
                            onDragEnd = {
                                if (durationMs > 0L) onSeek((dragFraction * durationMs).toLong())
                                dragging = false
                            },
                            onDragCancel = { dragging = false },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.fillMaxWidth().height(4.dp)) {
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.22f),
                        cornerRadius = CornerRadius(4f, 4f),
                    )
                    val w = size.width * progress
                    drawRoundRect(
                        color = accent,
                        size = Size(w, size.height),
                        cornerRadius = CornerRadius(4f, 4f),
                    )
                    drawCircle(
                        color = Color.White,
                        radius = if (dragging) 7.dp.toPx() else 5.dp.toPx(),
                        center = Offset(w, size.height / 2f),
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatClockMs(shownMs), color = Color.White.copy(alpha = 0.65f), fontSize = 10.sp)
                Text(formatClockMs(durationMs), color = Color.White.copy(alpha = 0.65f), fontSize = 10.sp)
            }
        }

        // Transport buttons + track name
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    text = title.orEmpty().ifBlank { "Now Playing" },
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!artist.isNullOrBlank()) {
                    Text(
                        text = artist,
                        color = Color.White.copy(alpha = 0.62f),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onPrevious),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(PhosphorIcons.Fill.SkipBack, "Previous", tint = Color.White, modifier = Modifier.size(18.dp))
                }
                Box(
                    Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(accent)
                        .clickable(onClick = onTogglePlay),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (isPlaying) PhosphorIcons.Fill.Pause else PhosphorIcons.Fill.Play,
                        if (isPlaying) "Pause" else "Play",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onNext),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(PhosphorIcons.Fill.SkipForward, "Next", tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun LockScreenClockOverlay(
    title: String?,
    artist: String?,
    isLandscape: Boolean,
    style: AestheticClockStyle,
    scale: Float,
    opacity: Float,
    showDate: Boolean,
    showTrackInfo: Boolean,
    accent: Color,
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
    val timeFmt = remember(is24Hour) { SimpleDateFormat(if (is24Hour) "HH:mm" else "h:mm", Locale.getDefault()) }
    val hourFmt = remember(is24Hour) { SimpleDateFormat(if (is24Hour) "HH" else "hh", Locale.getDefault()) }
    val minFmt = remember { SimpleDateFormat("mm", Locale.getDefault()) }
    val dateFmt = remember { SimpleDateFormat("EEE, MMM d", Locale.getDefault()) }
    val dateObj = remember(now / 1000L) { Date(now) }
    val baseSp = (if (isLandscape) 38f else 54f) * scale
    val align = if (style == AestheticClockStyle.CORNER) Alignment.Start else Alignment.CenterHorizontally

    Column(
        modifier = modifier
            .padding(horizontal = 24.dp)
            .alpha(opacity),
        horizontalAlignment = align,
    ) {
        when (style) {
            AestheticClockStyle.STACKED -> {
                Text(
                    text = hourFmt.format(dateObj),
                    color = Color.White,
                    fontSize = (baseSp * 0.96f).sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-2).sp,
                    lineHeight = (baseSp * 0.88f).sp,
                )
                Text(
                    text = minFmt.format(dateObj),
                    color = accent,
                    fontSize = (baseSp * 0.96f).sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-2).sp,
                    lineHeight = (baseSp * 0.88f).sp,
                )
            }
            AestheticClockStyle.MINIMAL -> {
                Text(
                    text = timeFmt.format(dateObj),
                    color = Color.White,
                    fontSize = (baseSp * 0.68f).sp,
                    fontWeight = FontWeight.Light,
                    letterSpacing = 2.sp,
                )
            }
            AestheticClockStyle.CORNER -> {
                Text(
                    text = timeFmt.format(dateObj),
                    color = Color.White,
                    fontSize = (baseSp * 0.56f).sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.5).sp,
                )
            }
            AestheticClockStyle.CLASSIC -> {
                Text(
                    text = timeFmt.format(dateObj),
                    color = Color.White,
                    fontSize = baseSp.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-1.5).sp,
                    lineHeight = (baseSp * 1.04f).sp,
                )
            }
        }
        if (showDate) {
            Text(
                text = dateFmt.format(dateObj),
                color = Color.White.copy(alpha = 0.74f),
                fontSize = ((if (isLandscape) 12f else 15f) * scale).sp,
                fontWeight = FontWeight.Medium,
            )
        }
        if (showTrackInfo && !title.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = listOfNotNull(title, artist?.takeIf { it.isNotBlank() }).joinToString(" · "),
                color = Color.White.copy(alpha = 0.52f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/* =========================================================================
 * Customizer Settings Sheet (Style, Colors, Clock, Display & Motion)
 * ========================================================================= */
@Composable
private fun AestheticSettingsSheet(
    config: AestheticConfig,
    palette: AestheticPalette,
    onUpdate: ((AestheticConfig) -> AestheticConfig) -> Unit,
    onReset: () -> Unit,
    onClose: () -> Unit,
    onExitMode: () -> Unit,
) {
    var tab by remember { mutableIntStateOf(0) } // 0=Style, 1=Clock, 2=Colors, 3=Display
    val tabs = listOf("Style", "Clock", "Colors", "Display")

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose,
            ),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(Color(0xF0111114))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {}
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(PhosphorIcons.Regular.Sparkle, null, tint = palette.highlight, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    "Aesthetic Lyrics Studio",
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.10f))
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(PhosphorIcons.Regular.X, "Close", tint = Color.White, modifier = Modifier.size(16.dp))
                }
            }

            // Tab chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.08f))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                tabs.forEachIndexed { i, label ->
                    val selected = tab == i
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) palette.highlight else Color.Transparent)
                            .clickable { tab = i }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            label,
                            color = if (selected) palette.highlightText else Color.White.copy(alpha = 0.72f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            // Tab body
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (tab) {
                    0 -> {
                        AestheticLyricsStyle.entries.forEach { s ->
                            val selected = config.style == s
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (selected) palette.highlight.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.05f))
                                    .border(
                                        1.dp,
                                        if (selected) palette.highlight.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.08f),
                                        RoundedCornerShape(14.dp),
                                    )
                                    .clickable { onUpdate { it.copy(style = s) } }
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(s.label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    Text(s.subtitle, color = Color.White.copy(alpha = 0.58f), fontSize = 11.sp)
                                }
                                if (selected) {
                                    Icon(PhosphorIcons.Regular.Check, null, tint = palette.highlight, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }

                    1 -> {
                        SettingToggleRow("Show Clock", config.showClock, palette.highlight) { v ->
                            onUpdate { it.copy(showClock = v) }
                        }
                        if (config.showClock) {
                            Text("Clock Style", color = Color.White.copy(alpha = 0.72f), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AestheticClockStyle.entries.forEach { cs ->
                                    val selected = config.clockStyle == cs
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (selected) palette.highlight else Color.White.copy(alpha = 0.08f))
                                            .clickable { onUpdate { it.copy(clockStyle = cs) } }
                                            .padding(vertical = 9.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(cs.label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                            SettingSliderRow("Clock Size", String.format(Locale.US, "%.0f%%", config.clockSize * 100f), config.clockSize, 0.6f..1.4f, palette.highlight) { v ->
                                onUpdate { it.copy(clockSize = v) }
                            }
                            SettingSliderRow("Clock Opacity", String.format(Locale.US, "%.0f%%", config.clockOpacity * 100f), config.clockOpacity, 0.3f..1.0f, palette.highlight) { v ->
                                onUpdate { it.copy(clockOpacity = v) }
                            }
                            SettingToggleRow("Show Date", config.showDate, palette.highlight) { v ->
                                onUpdate { it.copy(showDate = v) }
                            }
                            SettingToggleRow("Show Track Info", config.showTrackInfo, palette.highlight) { v ->
                                onUpdate { it.copy(showTrackInfo = v) }
                            }
                        }
                    }

                    2 -> {
                        SettingToggleRow("Auto Sync with Album Art", config.useAutoColor, palette.highlight) { v ->
                            onUpdate { it.copy(useAutoColor = v) }
                        }
                        Text("Color Presets", color = Color.White.copy(alpha = 0.72f), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            AestheticColorPreset.entries.forEach { p ->
                                val selected = !config.useAutoColor && config.colorPreset == p
                                Column(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (selected) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.05f))
                                        .border(1.dp, if (selected) p.highlight else Color.White.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
                                        .clickable { onUpdate { it.copy(useAutoColor = false, colorPreset = p) } }
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Box(Modifier.size(12.dp).clip(CircleShape).background(p.lyric))
                                        Box(Modifier.size(12.dp).clip(CircleShape).background(p.highlight))
                                    }
                                    Text(p.label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }

                    3 -> {
                        SettingToggleRow("Landscape Mode", config.isLandscape, palette.highlight) { v ->
                            onUpdate { it.copy(isLandscape = v) }
                        }
                        SettingSliderRow("Lyrics Glow", String.format(Locale.US, "%.0f%%", config.glowIntensity * 100f), config.glowIntensity, 0f..2f, palette.highlight) { v ->
                            onUpdate { it.copy(glowIntensity = v) }
                        }
                        SettingSliderRow("Text Size", String.format(Locale.US, "%.0f%%", config.textScale * 100f), config.textScale, 0.75f..1.35f, palette.highlight) { v ->
                            onUpdate { it.copy(textScale = v) }
                        }
                        Text("Background", color = Color.White.copy(alpha = 0.72f), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AestheticBgMode.entries.forEach { bg ->
                                val selected = config.bgMode == bg
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (selected) palette.highlight else Color.White.copy(alpha = 0.08f))
                                        .clickable { onUpdate { it.copy(bgMode = bg) } }
                                        .padding(vertical = 9.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(bg.label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                }
                            }
                        }
                        SettingToggleRow("Media Controls", config.showMediaControls, palette.highlight) { v ->
                            onUpdate { it.copy(showMediaControls = v) }
                        }
                        SettingToggleRow("Keep Screen Awake", config.keepScreenOn, palette.highlight) { v ->
                            onUpdate { it.copy(keepScreenOn = v) }
                        }
                        SettingToggleRow("Always-On Display (Lock Screen)", config.showWhenLocked, palette.highlight) { v ->
                            onUpdate { it.copy(showWhenLocked = v) }
                        }
                        SettingToggleRow("Dim Brightness for AOD", config.aodDim, palette.highlight) { v ->
                            onUpdate { it.copy(aodDim = v) }
                        }
                    }
                }
            }

            // Bottom row: Reset + Exit
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.09f))
                        .clickable(onClick = onReset)
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Reset Defaults", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(50))
                        .background(palette.highlight.copy(alpha = 0.90f))
                        .clickable(onClick = onExitMode)
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Exit Showcase", color = palette.highlightText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
    label: String,
    checked: Boolean,
    accent: Color,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = accent,
                uncheckedThumbColor = Color.White.copy(alpha = 0.8f),
                uncheckedTrackColor = Color.White.copy(alpha = 0.16f),
            ),
        )
    }
}

@Composable
private fun SettingSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    onValueChange: (Float) -> Unit,
) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(valueText, color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = accent,
                inactiveTrackColor = Color.White.copy(alpha = 0.18f),
            ),
        )
    }
}

/* =========================================================================
 * Style 1: SHIP — Strong 3D pop-out active word with damped inertia & glow
 * ========================================================================= */
private data class ShipWordMetric(
    val fontPx: Float,
    val boxW: Float,
    val boxH: Float,
    val style: TextStyle,
)

@Composable
private fun ShipStage(
    model: AestheticModel,
    songMsState: State<Long>,
    wallMsState: State<Long>,
    palette: AestheticPalette,
    showClock: Boolean,
    glow: Float,
    textScale: Float,
    widthPx: Float,
    heightPx: Float,
    modifier: Modifier = Modifier,
) {
    val words = model.words
    if (words.isEmpty()) return

    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val focusY = heightPx * (if (showClock) 0.64f else 0.56f)
    val baseSizePx = min(heightPx * 0.17f, widthPx * 0.21f) * textScale

    val metrics = remember(model, widthPx, heightPx, textScale, density) {
        Array(words.size) { idx ->
            val w = words[idx].text
            var fPx = baseSizePx * shipScale(w)
            val approxW = fPx * max(1.8f, w.length * 0.64f + 0.28f)
            if (approxW > widthPx * 0.84f) fPx *= (widthPx * 0.84f / approxW)
            val fSp = with(density) { fPx.toSp() }
            val style = TextStyle(
                fontSize = fSp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.03f * fSp.value).sp,
                lineHeight = fSp,
            )
            val measured = textMeasurer.measure(w, style = style, maxLines = 1, softWrap = false)
            ShipWordMetric(
                fontPx = fPx,
                boxW = measured.size.width + fPx * 0.28f,
                boxH = measured.size.height + fPx * 0.18f,
                style = style,
            )
        }
    }

    val history = 6
    val lookahead = 3
    val activeIdx by remember(model) {
        derivedStateOf {
            val t = songMsState.value
            val idx = activeWordIndex(model, t)
            if (idx >= 0) idx else if (t >= words.first().startMs - PREVIEW_MS) 0 else -1
        }
    }
    if (activeIdx < 0) return
    val c = activeIdx
    val from = max(0, c - history)
    val to = min(words.lastIndex, c + lookahead)

    // Precompute continuous vertical stack positions once per song/size so the camera glides smoothly!
    val stackY = remember(metrics) {
        val arr = FloatArray(words.size)
        for (i in 1 until words.size) {
            val prevH = metrics[i - 1].fontPx * 0.94f
            val curH = metrics[i].fontPx * 0.94f
            val lineGap = if (words[i].lineIndex != words[i - 1].lineIndex) {
                0.20f * min(metrics[i - 1].fontPx, metrics[i].fontPx)
            } else 0f
            arr[i] = arr[i - 1] + prevH / 2f + curH / 2f + lineGap - 0.12f * metrics[i].fontPx
        }
        arr
    }

    // Damped continuous camera scroll (eliminates any snapping on rapid choruses/rap!)
    val cameraYState = remember(model) { mutableFloatStateOf(stackY[c]) }
    LaunchedEffect(c, stackY) {
        val target = stackY[c]
        var lastNanos = withFrameNanos { it }
        while (abs(target - cameraYState.floatValue) > 0.3f) {
            withFrameNanos { now ->
                val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNanos = now
                val factor = 1f - exp(-11.5f * dt)
                cameraYState.floatValue += (target - cameraYState.floatValue) * factor
            }
        }
        cameraYState.floatValue = target
    }

    val tau = (PI * 2.0).toFloat()
    Box(
        modifier = modifier.graphicsLayer {
            val wMs = wallMsState.value.toFloat()
            translationX = 0.018f * widthPx * sin(tau * wMs / 21_000f)
            rotationX = 6.5f * sin(tau * wMs / 13_000f + 1f)
            rotationY = 12f * sin(tau * wMs / 17_000f) + 4f * sin(tau * wMs / 7_300f)
            cameraDistance = 14f * density.density
            transformOrigin = TransformOrigin(0.5f, focusY / max(1f, heightPx))
        },
    ) {
        for (i in from..to) {
            key(i) {
                val word = words[i]
                val m = metrics[i]
                val cur = words[c]
                val xShift = hashSigned(i + 1) * widthPx * 0.036f
                val enterMs = min(230f, max(85f, (cur.endMs - cur.startMs) * 0.78f))
                val zLayer = when {
                    i == c -> 60f
                    i < c -> 25f - (c - i)
                    else -> 10f - (i - c)
                }

                // Spring pop scale for true theaestheticslyrics active-word jump
                val targetScale = when {
                    i == c -> 1.13f
                    i < c -> max(0.62f, 0.90f - 0.065f * (c - i))
                    else -> max(0.70f, 0.88f - 0.06f * (i - c))
                }
                val animScale by animateFloatAsState(
                    targetValue = targetScale,
                    animationSpec = spring(dampingRatio = 0.62f, stiffness = 340f),
                    label = "shipPop",
                )

                val textColor by remember(i, c, palette) {
                    derivedStateOf {
                        val t = songMsState.value
                        val preview = t < words.first().startMs
                        val wipe = easeOutCubic(clamp01((t - cur.startMs).toFloat() / 140f))
                        when {
                            preview -> palette.secondary
                            i == c -> lerp(palette.secondary, palette.highlightText, wipe)
                            i == c - 1 -> lerp(palette.highlightText, palette.lyric, easeOutCubic(clamp01((t - cur.startMs).toFloat() / enterMs)))
                            i < c -> palette.lyric
                            else -> palette.secondary
                        }
                    }
                }

                val isFocused = i == c
                Box(
                    modifier = Modifier
                        .zIndex(zLayer)
                        .size(width = with(density) { m.boxW.toDp() }, height = with(density) { m.boxH.toDp() })
                        .graphicsLayer {
                            val t = songMsState.value
                            val preview = t < words.first().startMs
                            val next = words.getOrNull(c + 1)
                            val idle = if (preview) 0f else (t - cur.endMs).toFloat()
                            val nextIn = if (next != null) (next.startMs - t).toFloat() else Float.POSITIVE_INFINITY
                            val dim = clamp01((idle - 2500f) / 1500f) * clamp01((nextIn - 400f) / 1200f)
                            val previewFade = if (preview) clamp01((t - (words.first().startMs - PREVIEW_MS)).toFloat() / 800f) else 1f

                            val y = focusY + (stackY[i] - cameraYState.floatValue)
                            translationX = (widthPx - m.boxW) / 2f + xShift
                            translationY = y - m.boxH / 2f
                            scaleX = animScale
                            scaleY = animScale

                            val baseAlpha = when {
                                preview -> (if (i == c) 0.72f else if (i == c + 1) 0.34f else 0.14f) * previewFade
                                i == c -> 1f
                                i < c -> (1f - min(0.62f, 0.14f * (c - i))) * clamp01(history - (c - i - 1f)) * (1f - 0.6f * dim)
                                else -> (if (i == c + 1) 0.56f else if (i == c + 2) 0.28f else 0.14f) * (1f - 0.45f * dim)
                            }
                            alpha = baseAlpha * clockFade(showClock, y, heightPx)
                        }
                        .drawWithContent {
                            val t = songMsState.value
                            val preview = t < words.first().startMs
                            val p = if (preview) 0f else clamp01((t - cur.startMs).toFloat() / enterMs)
                            val boxAlpha = when {
                                preview -> 0f
                                i == c -> 1f
                                i == c - 1 -> 1f - clamp01(p * 1.9f)
                                else -> 0f
                            }
                            if (boxAlpha > 0.01f) {
                                val wipe = if (i == c) easeOutCubic(clamp01((t - cur.startMs).toFloat() / 140f)) else 1f
                                val drawW = size.width * wipe
                                // Ambient highlight halo glow behind active word box
                                if (isFocused && glow > 0.05f) {
                                    drawRoundRect(
                                        brush = Brush.radialGradient(
                                            colors = listOf(
                                                palette.highlight.copy(alpha = (0.48f * glow).coerceAtMost(0.85f) * boxAlpha),
                                                Color.Transparent,
                                            ),
                                            center = Offset(drawW / 2f, size.height / 2f),
                                            radius = max(size.width, size.height) * (0.72f + 0.22f * glow),
                                        ),
                                        topLeft = Offset(-28f, -24f),
                                        size = Size(size.width + 56f, size.height + 48f),
                                    )
                                }
                                drawRoundRect(
                                    color = palette.highlight.copy(alpha = boxAlpha),
                                    size = Size(drawW, size.height),
                                    cornerRadius = CornerRadius(m.fontPx * 0.05f),
                                )
                            }
                            drawContent()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = word.text,
                        color = textColor,
                        style = if (isFocused && glow > 0.05f) {
                            m.style.copy(
                                shadow = Shadow(
                                    color = palette.highlight.copy(alpha = (0.65f * glow).coerceAtMost(0.95f)),
                                    blurRadius = 18f * glow,
                                ),
                            )
                        } else {
                            m.style
                        },
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

/* =========================================================================
 * Style 2: FISHEYE — REAL convex dome optical lens (AGSL shader + curved fallback)
 * ========================================================================= */
@Composable
private fun FisheyeStage(
    model: AestheticModel,
    songMsState: State<Long>,
    palette: AestheticPalette,
    showClock: Boolean,
    glow: Float,
    textScale: Float,
    widthPx: Float,
    heightPx: Float,
    modifier: Modifier = Modifier,
) {
    val words = model.words
    if (words.isEmpty()) return
    val density = LocalDensity.current

    val history = 6
    val lookahead = 6
    val activeIdx by remember(model) {
        derivedStateOf {
            val t = songMsState.value
            val idx = activeWordIndex(model, t)
            if (idx >= 0) idx else if (t >= words.first().startMs - PREVIEW_MS) 0 else -1
        }
    }
    if (activeIdx < 0) return

    val c = activeIdx
    val from = max(0, c - history)
    val to = min(words.lastIndex, c + lookahead)
    val baseSizePx = min(heightPx * 0.088f, widthPx * 0.092f) * textScale
    val fSp = with(density) { baseSizePx.toSp() }
    val lensRadius = min(heightPx, widthPx) * 0.62f
    val centerY = heightPx * (if (showClock) 0.56f else 0.50f)

    // Precompute continuous vertical stack positions for smooth damped scroll
    val stackY = remember(model, baseSizePx) {
        val arr = FloatArray(words.size)
        for (i in 1 until words.size) {
            val lineGap = if (words[i].lineIndex != words[i - 1].lineIndex) baseSizePx * 0.28f else 0f
            arr[i] = arr[i - 1] + baseSizePx * 1.18f + lineGap
        }
        arr
    }
    val cameraYState = remember(model) { mutableFloatStateOf(stackY[c]) }
    LaunchedEffect(c, stackY) {
        val target = stackY[c]
        var lastNanos = withFrameNanos { it }
        while (abs(target - cameraYState.floatValue) > 0.3f) {
            withFrameNanos { now ->
                val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNanos = now
                cameraYState.floatValue += (target - cameraYState.floatValue) * (1f - exp(-11.0f * dt))
            }
        }
        cameraYState.floatValue = target
    }

    // Android 13+ REAL AGSL convex glass dome refraction shader from lens.ts!
    val lensEffect = remember(widthPx, heightPx, centerY, lensRadius) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && widthPx > 1f && heightPx > 1f) {
            runCatching {
                val shader = RuntimeShader(FISHEYE_AGSL)
                shader.setFloatUniform("res", widthPx, heightPx)
                shader.setFloatUniform("center", widthPx * 0.5f, centerY)
                shader.setFloatUniform("strength", 0.44f)
                shader.setFloatUniform("radius", lensRadius)
                shader.setFloatUniform("aberration", 0.028f)
                RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
            }.getOrNull()
        } else null
    }

    val current = words[c]
    val enterMs = min(240f, max(90f, (current.endMs - current.startMs) * 0.8f))

    Box(
        modifier = modifier.graphicsLayer {
            // Apply real GPU convex dome refraction shader when available (API 33+)
            if (lensEffect != null) {
                renderEffect = lensEffect
            }
        },
    ) {
        // Subtle lens glass rim for visual authenticity
        if (lensEffect == null) {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = 0.06f), Color.Transparent),
                        center = Offset(size.width * 0.36f, centerY - lensRadius * 0.34f),
                        radius = lensRadius * 0.65f,
                    ),
                    center = Offset(size.width * 0.5f, centerY),
                    radius = lensRadius,
                )
            }
        }

        for (i in from..to) {
            key(i) {
                val word = words[i]
                val isCurrent = i == c
                val textColor by remember(i, c, palette) {
                    derivedStateOf {
                        val t = songMsState.value
                        val preview = t < words.first().startMs
                        val wipe = if (preview) 0f else easeOutCubic(clamp01((t - current.startMs).toFloat() / 150f))
                        when {
                            preview -> palette.secondary
                            i == c -> lerp(palette.secondary, palette.highlightText, wipe)
                            i < c -> palette.lyric
                            else -> palette.secondary
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .graphicsLayer {
                            val t = songMsState.value
                            val preview = t < words.first().startMs
                            val rawRelY = stackY[i] - cameraYState.floatValue
                            val normR = (abs(rawRelY) / max(1f, lensRadius)).coerceIn(0f, 1.35f)
                            val dome = if (normR < 1f) sqrt(1f - normR * normR) else 0f
                            val useFallbackCurve = lensEffect == null

                            // On API 33+, the real RuntimeShader bends the pixels spherically!
                            // On API 32-, bend geometrically with bowing scale + rotationX curve.
                            val warpedY = if (useFallbackCurve) {
                                centerY + rawRelY * lerpFloat(0.68f, 1.24f, dome)
                            } else {
                                centerY + rawRelY
                            }
                            translationY = warpedY - baseSizePx * 0.65f
                            if (useFallbackCurve) {
                                val mag = lerpFloat(0.66f, 1.48f, dome.pow(1.35f))
                                scaleX = mag * lerpFloat(0.84f, 1.08f, dome)
                                scaleY = mag * lerpFloat(0.68f, 1.04f, dome)
                                rotationX = (-rawRelY / max(1f, lensRadius)).coerceIn(-1f, 1f) * 42f
                                cameraDistance = 10f * density.density
                            } else {
                                val pop = if (isCurrent) {
                                    lerpFloat(0.92f, 1.06f, easeOutBack(clamp01((t - current.startMs).toFloat() / enterMs)))
                                } else 1f
                                scaleX = pop
                                scaleY = pop
                            }

                            val baseAlpha = when {
                                preview -> if (i == c) 0.68f else if (i == c + 1) 0.36f else 0.18f
                                i == c -> 1f
                                i < c -> (1f - min(0.55f, 0.10f * (c - i))) * clamp01(history - (c - i - 1f))
                                else -> if (i == c + 1) 0.62f else if (i == c + 2) 0.36f else 0.18f
                            }
                            val rimFade = lerpFloat(1f, 0.42f, clamp01((normR - 0.62f) / 0.48f))
                            alpha = baseAlpha * rimFade * clockFade(showClock, warpedY, heightPx)
                        }
                        .drawWithContent {
                            val t = songMsState.value
                            val preview = t < words.first().startMs
                            val boxAlpha = when {
                                preview -> 0f
                                i == c -> 1f
                                i == c - 1 -> 1f - clamp01((t - current.startMs).toFloat() / 220f)
                                else -> 0f
                            }
                            if (boxAlpha > 0.01f) {
                                val wipe = if (i == c) easeOutCubic(clamp01((t - current.startMs).toFloat() / 150f)) else 1f
                                drawRoundRect(
                                    color = palette.highlight.copy(alpha = boxAlpha),
                                    size = Size(size.width * wipe, size.height),
                                    cornerRadius = CornerRadius(baseSizePx * 0.06f),
                                )
                            }
                            drawContent()
                        }
                        .padding(
                            horizontal = with(density) { (baseSizePx * 0.16f).toDp() },
                            vertical = with(density) { (baseSizePx * 0.08f).toDp() },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = word.text,
                        color = textColor,
                        fontSize = fSp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.02f * fSp.value).sp,
                        style = if (isCurrent && glow > 0.05f) {
                            TextStyle(shadow = Shadow(palette.highlight.copy(alpha = (0.7f * glow).coerceAtMost(0.95f)), blurRadius = 16f * glow))
                        } else TextStyle.Default,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

/* =========================================================================
 * Style 3: LINES — Smooth damped karaoke sheet with lush active glow & blur
 * ========================================================================= */
@Composable
private fun LinesStage(
    model: AestheticModel,
    songMsState: State<Long>,
    palette: AestheticPalette,
    showClock: Boolean,
    glow: Float,
    textScale: Float,
    widthPx: Float,
    heightPx: Float,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val lines = model.lines
    val activeIdx by remember(model) {
        derivedStateOf { resolveLineState(lines, songMsState.value)?.index ?: -1 }
    }
    if (activeIdx < 0) return

    val a = activeIdx
    val activeLine = lines[a]
    val fontPx = min(heightPx * 0.054f, widthPx * 0.066f) * textScale
    val fontSp = with(density) { fontPx.toSp() }
    val rowStepPx = fontPx * 2.25f
    val focusY = heightPx * (if (showClock) 0.56f else 0.46f)
    val distOpacity = remember { floatArrayOf(1f, 0.50f, 0.30f, 0.18f, 0.11f, 0.07f) }

    val smoothLineIdx = remember(model) { mutableFloatStateOf(a.toFloat()) }
    LaunchedEffect(a) {
        val target = a.toFloat()
        var lastNanos = withFrameNanos { it }
        while (abs(target - smoothLineIdx.floatValue) > 0.004f) {
            withFrameNanos { now ->
                val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNanos = now
                smoothLineIdx.floatValue += (target - smoothLineIdx.floatValue) * (1f - exp(-8.5f * dt))
            }
        }
        smoothLineIdx.floatValue = target
    }

    val blurCache = remember(density) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Array(5) { tier ->
                val px = with(density) { (tier * 1.4f).dp.toPx() }.coerceAtMost(18f)
                if (px > 0.5f) RenderEffect.createBlurEffect(px, px, Shader.TileMode.DECAL).asComposeRenderEffect() else null
            }
        } else null
    }

    Box(modifier = modifier) {
        val lo = max(0, a - 3)
        val hi = min(lines.lastIndex, a + 5)
        for (i in lo..hi) {
            key(i) {
                val d = i - a
                val line = lines[i]
                val blurTier = max(0, abs(d) - 1).coerceAtMost(4)
                val wordStep by remember(i, a, line) {
                    derivedStateOf {
                        if (d != 0) -1 else {
                            val t = songMsState.value
                            if (t < lines.first().startMs) -1 else wordInLine(line, t)
                        }
                    }
                }
                val wordFillBucket by remember(i, a, wordStep) {
                    derivedStateOf {
                        if (d != 0 || wordStep !in line.words.indices) 0 else {
                            val w = line.words[wordStep]
                            val wp = clamp01((songMsState.value - w.startMs).toFloat() / max(1L, w.endMs - w.startMs).toFloat())
                            (wp * 10f).roundToInt()
                        }
                    }
                }

                val annotated = remember(line, d, wordStep, wordFillBucket, palette, glow) {
                    buildAnnotatedString {
                        if (line.words.isEmpty()) {
                            withStyle(SpanStyle(color = palette.secondary.copy(alpha = 0.5f))) { append("• • •") }
                        } else {
                            line.words.forEachIndexed { k, w ->
                                if (k > 0) append(' ')
                                val color = when {
                                    d < 0 || (d == 0 && k < wordStep) -> palette.lyric
                                    d == 0 && k == wordStep -> lerp(
                                        palette.secondary.copy(alpha = 0.55f),
                                        palette.highlightText,
                                        easeOutCubic(wordFillBucket / 10f),
                                    )
                                    else -> palette.secondary.copy(alpha = 0.48f)
                                }
                                val isGlowWord = d == 0 && k == wordStep && glow > 0.05f
                                withStyle(
                                    SpanStyle(
                                        color = color,
                                        shadow = if (isGlowWord) {
                                            Shadow(
                                                palette.highlight.copy(alpha = (0.72f * glow).coerceAtMost(0.95f)),
                                                blurRadius = fontPx * 0.48f * glow,
                                            )
                                        } else null,
                                    ),
                                ) { append(w.text) }
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = with(density) { (widthPx * 0.09f).toDp() })
                        .graphicsLayer {
                            val st = resolveLineState(lines, songMsState.value)
                            val preview = st?.preview == true
                            val previewFade = st?.previewFade ?: 1f
                            val dim = if (preview) 0f else gapDim(activeLine, lines.getOrNull(a + 1), songMsState.value)
                            val delta = i - smoothLineIdx.floatValue
                            val focus = clamp01(1f - abs(delta))
                            val y = focusY + delta * rowStepPx
                            translationY = y - fontPx * 0.7f
                            val s = lerpFloat(0.88f, 1.03f, focus)
                            scaleX = s
                            scaleY = s
                            val step = min(distOpacity.lastIndex, abs(d))
                            alpha = lerpFloat(distOpacity[step], 1f, focus) *
                                (1f - 0.55f * dim * if (d == 0) 1f else 0.5f) *
                                clockFade(showClock, y, heightPx) * previewFade
                            transformOrigin = TransformOrigin(0f, 0.5f)
                            renderEffect = blurCache?.get(blurTier)
                        },
                ) {
                    Text(
                        text = annotated,
                        fontSize = fontSp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.02f * fontSp.value).sp,
                        lineHeight = fontSp * 1.24f,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/* =========================================================================
 * Style 4: CODE — Wraps cleanly with ZERO cut-off lyrics + glowing cursor
 * ========================================================================= */
@Composable
private fun CodeStage(
    model: AestheticModel,
    songMsState: State<Long>,
    wallMsState: State<Long>,
    palette: AestheticPalette,
    showClock: Boolean,
    glow: Float,
    textScale: Float,
    widthPx: Float,
    heightPx: Float,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val lines = model.lines
    val state by remember(model) { derivedStateOf { resolveLineState(lines, songMsState.value) } }
    val st = state ?: return

    val a = st.index
    val activeLine = lines[a]
    val maxRows = 7
    val fontPx = min(heightPx * 0.028f, widthPx * 0.036f) * textScale
    val fontSp = with(density) { fontPx.toSp() }
    val cursorOn by remember { derivedStateOf { ((wallMsState.value / 530L) % 2L) == 0L } }

    val typedTick by remember(model, a) {
        derivedStateOf {
            val t = songMsState.value
            if (t < lines.first().startMs) 0 else {
                var chars = 0
                for (w in activeLine.words) {
                    if (t < w.startMs) break
                    val span = max(90f, (w.endMs - w.startMs) * 0.7f)
                    chars += ceil(w.text.length * clamp01((t - w.startMs).toFloat() / span)).toInt()
                }
                val gapDots = if (activeLine.words.isNotEmpty() && t - activeLine.endMs > 1_500L) {
                    (((t - activeLine.endMs - 1_500L) / 450L) % 4L).toInt() + 100
                } else 0
                chars + gapDots * 1000
            }
        }
    }

    val rows = remember(a, typedTick, palette, glow) {
        val t = songMsState.value
        val startIdx = max(0, a - maxRows + 1)
        val out = mutableListOf<Triple<Int, androidx.compose.ui.text.AnnotatedString, Boolean>>()
        var typing = false
        for (i in startIdx..a) {
            val line = lines[i]
            if (line.words.isEmpty()) {
                out.add(Triple(i + 1, buildAnnotatedString {
                    withStyle(SpanStyle(color = palette.secondary.copy(alpha = 0.6f), fontStyle = FontStyle.Italic)) {
                        append("// ♪")
                    }
                }, false))
                continue
            }
            val text = buildAnnotatedString {
                val isCur = i == a
                for ((wi, w) in line.words.withIndex()) {
                    if (isCur && (st.preview || t < w.startMs)) break
                    val shown = if (!isCur) w.text else {
                        val span = max(90f, (w.endMs - w.startMs) * 0.7f)
                        val count = ceil(w.text.length * clamp01((t - w.startMs).toFloat() / span))
                            .toInt().coerceIn(0, w.text.length)
                        if (count < w.text.length) typing = true
                        w.text.substring(0, count)
                    }
                    if (wi > 0) append(' ')
                    val isNum = w.text.all { it.isDigit() }
                    val isKw = shipScale(w.text) <= 0.52f
                    withStyle(
                        SpanStyle(
                            color = when {
                                isNum -> palette.secondary
                                isKw -> palette.highlight
                                else -> palette.lyric
                            },
                            fontWeight = if (isKw) FontWeight.Bold else FontWeight.Medium,
                            shadow = if (isCur && glow > 0.05f) {
                                Shadow(palette.highlight.copy(alpha = (0.45f * glow).coerceAtMost(0.8f)), blurRadius = 10f * glow)
                            } else null,
                        ),
                    ) { append(shown) }
                }
            }
            out.add(Triple(i + 1, text, i == a))
        }
        val nextLine = lines.getOrNull(a + 1)
        if (!st.preview && activeLine.words.isNotEmpty() &&
            t - activeLine.endMs > 1_500L && (nextLine == null || nextLine.startMs - t > 300L)
        ) {
            val dots = ".".repeat((((t - activeLine.endMs - 1_500L) / 450L) % 4L).toInt())
            out.add(Triple(a + 2, buildAnnotatedString {
                withStyle(SpanStyle(color = palette.secondary.copy(alpha = 0.6f), fontStyle = FontStyle.Italic)) {
                    append("// ♪$dots")
                }
            }, true))
        }
        out.takeLast(maxRows) to typing
    }

    val (visible, typingActive) = rows
    // Use a bottom-aligned Column so wrapped multi-line lyrics NEVER overlap or cut off!
    Box(
        modifier = modifier
            .alpha(st.previewFade)
            .padding(
                start = with(density) { (widthPx * 0.07f).toDp() },
                end = with(density) { (widthPx * 0.07f).toDp() },
                bottom = with(density) { (heightPx * if (showClock) 0.16f else 0.18f).toDp() },
                top = with(density) { (heightPx * if (showClock) 0.24f else 0.10f).toDp() },
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomStart),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            visible.forEachIndexed { idx, (lineNumber, text, isNewest) ->
                val age = visible.lastIndex - idx
                val rowAlpha = max(0.24f, 1f - 0.12f * age)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(rowAlpha)
                        .background(
                            if (isNewest) {
                                Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.08f), Color.Transparent))
                            } else {
                                Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
                            },
                            shape = RoundedCornerShape(6.dp),
                        )
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = lineNumber.toString().padStart(2, ' '),
                        color = palette.secondary.copy(alpha = if (isNewest) 0.92f else 0.42f),
                        fontFamily = FontFamily.Monospace,
                        fontSize = fontSp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.widthIn(min = 26.dp),
                        textAlign = TextAlign.End,
                    )
                    Text(
                        text = buildAnnotatedString {
                            append(text)
                            if (isNewest && (typingActive || cursorOn)) {
                                withStyle(SpanStyle(color = palette.highlight, fontWeight = FontWeight.Bold)) {
                                    append("▌")
                                }
                            }
                        },
                        fontFamily = FontFamily.Monospace,
                        fontSize = fontSp,
                        lineHeight = fontSp * 1.38f,
                        softWrap = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/* =========================================================================
 * Style 5: MESSAGES — Smooth spring lift + glowing active bubble + typing dots
 * ========================================================================= */
@Composable
private fun MessagesStage(
    model: AestheticModel,
    songMsState: State<Long>,
    wallMsState: State<Long>,
    palette: AestheticPalette,
    showClock: Boolean,
    glow: Float,
    textScale: Float,
    widthPx: Float,
    heightPx: Float,
    modifier: Modifier = Modifier,
) {
    val lines = model.lines
    val state by remember(model) { derivedStateOf { resolveLineState(lines, songMsState.value) } }
    val st = state ?: return
    val shownUpTo = if (st.preview) -1 else st.index
    val density = LocalDensity.current

    val sides = remember(lines) {
        val result = ArrayList<Boolean>(lines.size)
        lines.forEachIndexed { i, line ->
            val pause = i > 0 && line.startMs - lines[i - 1].endMs > 2_500L
            result.add(if (i == 0) false else if (pause) !result[i - 1] else result[i - 1])
        }
        result
    }

    val nextIdx = shownUpTo + 1
    val hasTyping by remember(nextIdx, lines) {
        derivedStateOf {
            if (nextIdx !in lines.indices) false else {
                val next = lines[nextIdx]
                val fromMs = max(
                    next.startMs - 1_400L,
                    if (nextIdx > 0) lines[nextIdx - 1].startMs + 380L else Long.MIN_VALUE,
                )
                songMsState.value in fromMs until next.startMs && (next.startMs - fromMs) >= 500L
            }
        }
    }

    // Smooth Animatable lift whenever a new bubble or typing indicator appears
    val liftAnim = remember { Animatable(0f) }
    LaunchedEffect(shownUpTo, hasTyping) {
        liftAnim.snapTo(with(density) { 42.dp.toPx() })
        liftAnim.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = 260f))
    }

    val fontPx = min(heightPx * 0.030f, widthPx * 0.044f) * textScale
    val fontSp = with(density) { fontPx.toSp() }
    val startIdx = max(0, shownUpTo - 6)

    Box(
        modifier = modifier.padding(
            start = with(density) { (widthPx * 0.07f).toDp() },
            end = with(density) { (widthPx * 0.07f).toDp() },
            bottom = with(density) { (heightPx * if (showClock) 0.14f else 0.16f).toDp() },
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .graphicsLayer { translationY = liftAnim.value },
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (shownUpTo >= 0) {
                for (i in startIdx..shownUpTo) {
                    key(i) {
                        val line = lines[i]
                        val out = sides[i]
                        val isLive = i == shownUpTo
                        val age = shownUpTo - i
                        val bubbleAlpha = max(0.28f, 1f - 0.11f * age)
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
                        val curWord by remember(i, isLive, line) {
                            derivedStateOf { if (isLive) wordInLine(line, songMsState.value) else Int.MAX_VALUE }
                        }
                        val annotated = remember(line, isLive, out, curWord, palette) {
                            buildAnnotatedString {
                                if (line.words.isEmpty()) {
                                    withStyle(SpanStyle(color = palette.highlightText)) { append("♪") }
                                } else {
                                    val baseText = if (isLive || out) palette.highlightText else palette.secondary
                                    line.words.forEachIndexed { k, w ->
                                        if (k > 0) append(' ')
                                        withStyle(SpanStyle(color = baseText.copy(alpha = if (k <= curWord) 1f else 0.50f))) {
                                            append(w.text)
                                        }
                                    }
                                }
                            }
                        }

                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = if (out) Alignment.CenterEnd else Alignment.CenterStart,
                        ) {
                            Box(
                                modifier = Modifier
                                    .widthIn(max = with(density) { (widthPx * 0.74f).toDp() })
                                    .graphicsLayer {
                                        val pop = if (isLive) {
                                            easeOutBack((songMsState.value - line.startMs).toFloat() / 360f).coerceIn(0f, 1.16f)
                                        } else 1f
                                        scaleX = pop
                                        scaleY = pop
                                        alpha = bubbleAlpha
                                        transformOrigin = TransformOrigin(if (out) 1f else 0f, 1f)
                                    }
                                    .drawWithContent {
                                        if (isLive && glow > 0.05f) {
                                            drawRoundRect(
                                                color = palette.highlight.copy(alpha = (0.30f * glow).coerceAtMost(0.55f)),
                                                topLeft = Offset(-6f, -6f),
                                                size = Size(size.width + 12f, size.height + 12f),
                                                cornerRadius = CornerRadius(26.dp.toPx()),
                                            )
                                        }
                                        drawContent()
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
                            .background(if (nextOut) palette.highlight.copy(alpha = 0.34f) else palette.secondary.copy(alpha = 0.16f))
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        repeat(3) { k ->
                            Box(
                                Modifier
                                    .size(7.dp)
                                    .graphicsLayer {
                                        val phase = sin((wallMsState.value / 1000f) * 2f * PI.toFloat() / 1.1f - k * 0.7f)
                                        translationY = -6f * density.density * max(0f, phase)
                                    }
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
 * Style 6: CONSTELLATION — Splits long lines into chunks (ZERO skipped lyrics!)
 * ========================================================================= */
@Composable
private fun ConstellationStage(
    model: AestheticModel,
    songMsState: State<Long>,
    wallMsState: State<Long>,
    palette: AestheticPalette,
    showClock: Boolean,
    glow: Float,
    textScale: Float,
    widthPx: Float,
    heightPx: Float,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val maxPerChunk = if (widthPx > heightPx) 9 else 7
    val chunks = remember(model, maxPerChunk) { splitConstellationChunks(model.lines, maxPerChunk) }
    val state by remember(chunks) { derivedStateOf { resolveLineState(chunks, songMsState.value) } }
    val st = state ?: return

    val a = st.index
    val line = chunks[a]
    val words = line.words

    val skyStars = remember {
        List(140) { s ->
            Triple(
                (hashSigned(seedOf(s, 0, 11)) + 1f) / 2f,
                (hashSigned(seedOf(s, 0, 12)) + 1f) / 2f,
                0.14f + 0.44f * ((hashSigned(seedOf(s, 0, 14)) + 1f) / 2f),
            )
        }
    }

    val centerY = heightPx * (if (showClock) 0.60f else 0.52f)
    val marginX = widthPx * 0.12f
    val usableW = max(1f, widthPx - marginX * 2f)
    val amp = heightPx * 0.14f

    val starPoints = remember(a, words.size, widthPx, heightPx, showClock) {
        val phase = hashSigned(seedOf(a, 0, 1)) * PI.toFloat()
        words.indices.map { k ->
            val u = if (words.size > 1) k.toFloat() / (words.size - 1) else 0.5f
            val x = marginX + usableW * u
            val y = centerY + amp * (0.45f * sin(u * PI.toFloat() * 1.6f + phase) +
                0.55f * hashSigned(seedOf(a, k, 3)))
            Offset(x, y)
        }
    }

    val path = remember { Path() }
    val curWord by remember(a, line) {
        derivedStateOf {
            val t = songMsState.value
            if (t < chunks.first().startMs) -1 else wordInLine(line, t)
        }
    }

    val labelHalfW = with(density) { 58.dp.toPx() }
    val labelOffsetAbove = with(density) { 32.dp.toPx() }
    val labelOffsetBelow = with(density) { 14.dp.toPx() }

    Box(modifier = modifier) {
        Canvas(Modifier.fillMaxSize()) {
            val t = songMsState.value
            val breathAlpha = 0.72f + 0.28f * sin(wallMsState.value.toFloat() * (2f * PI.toFloat()) / 9_000f)
            val fadeInLine = if (st.preview) st.previewFade else {
                easeOutCubic((t - line.startMs).toFloat() / 360f)
            }

            skyStars.forEachIndexed { s, (ux, uy, baseA) ->
                val radius = 1.2f + 1.8f * ((hashSigned(seedOf(s, 0, 13)) + 1f) / 2f)
                drawCircle(
                    color = palette.secondary.copy(alpha = baseA * breathAlpha),
                    radius = radius,
                    center = Offset(ux * size.width, uy * size.height),
                )
            }

            if (starPoints.isNotEmpty()) {
                if (curWord >= 1) {
                    path.reset()
                    path.moveTo(starPoints[0].x, starPoints[0].y)
                    for (k in 1..min(curWord, starPoints.lastIndex)) {
                        val p = easeOutCubic((t - words[k].startMs).toFloat() / 240f)
                        path.lineTo(
                            lerpFloat(starPoints[k - 1].x, starPoints[k].x, p),
                            lerpFloat(starPoints[k - 1].y, starPoints[k].y, p),
                        )
                    }
                    if (glow > 0.05f) {
                        drawPath(
                            path = path,
                            color = palette.highlight.copy(alpha = (0.28f * glow).coerceAtMost(0.6f) * fadeInLine),
                            style = Stroke(width = max(8f, heightPx * 0.008f), cap = StrokeCap.Round),
                        )
                    }
                    drawPath(
                        path = path,
                        color = palette.lyric.copy(alpha = 0.75f * fadeInLine),
                        style = Stroke(width = max(2.2f, heightPx * 0.0024f), cap = StrokeCap.Round),
                    )
                }

                starPoints.forEachIndexed { k, pt ->
                    val sung = k <= curWord
                    val isCurrent = k == curWord
                    val lit = if (isCurrent) easeOutCubic((t - words[k].startMs).toFloat() / 180f) else if (sung) 1f else 0f
                    val r = lerpFloat(5f, if (isCurrent) 12f else 6.8f, lit)
                    if (isCurrent || (sung && glow > 0.3f)) {
                        val haloR = if (isCurrent) r * (5.2f + 1.4f * glow) else r * 2.8f
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    palette.highlight.copy(alpha = (if (isCurrent) 0.75f else 0.25f) * fadeInLine),
                                    Color.Transparent,
                                ),
                                center = pt,
                                radius = haloR,
                            ),
                            center = pt,
                            radius = haloR,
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

        starPoints.forEachIndexed { k, pt ->
            val word = words[k]
            val sung = k <= curWord
            val isCurrent = k == curWord
            val above = if (starPoints.size == 1) true else {
                val leftY = starPoints.getOrNull(k - 1)?.y ?: pt.y
                val rightY = starPoints.getOrNull(k + 1)?.y ?: pt.y
                pt.y <= (leftY + rightY) / 2f
            }
            val labelSp = with(density) {
                (if (isCurrent) min(heightPx * 0.044f, widthPx * 0.056f)
                else min(heightPx * 0.025f, widthPx * 0.034f)).toSp() * textScale
            }
            val labelY = if (above) pt.y - labelOffsetAbove else pt.y + labelOffsetBelow

            Text(
                text = word.text,
                color = when {
                    isCurrent -> palette.highlightText
                    sung -> palette.lyric
                    else -> palette.secondary
                },
                style = if (isCurrent && glow > 0.05f) {
                    TextStyle(shadow = Shadow(palette.highlight.copy(alpha = (0.75f * glow).coerceAtMost(0.95f)), blurRadius = 16f * glow))
                } else TextStyle.Default,
                fontSize = labelSp,
                fontWeight = if (isCurrent) FontWeight.ExtraBold else FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .width(116.dp)
                    .graphicsLayer {
                        val fadeInLine = if (st.preview) st.previewFade else {
                            easeOutCubic((songMsState.value - line.startMs).toFloat() / 360f)
                        }
                        translationX = pt.x - labelHalfW
                        translationY = labelY
                        alpha = (when {
                            isCurrent -> 1f
                            sung -> 0.88f
                            else -> 0.44f
                        }) * fadeInLine
                    },
            )
        }
    }
}

/* =========================================================================
 * Style 7: SLOT — Rock-solid Canvas-drawn continuous spinning mechanical reels
 * ========================================================================= */
@Composable
private fun SlotStage(
    model: AestheticModel,
    songMsState: State<Long>,
    palette: AestheticPalette,
    showClock: Boolean,
    glow: Float,
    textScale: Float,
    widthPx: Float,
    heightPx: Float,
    modifier: Modifier = Modifier,
) {
    val lines = model.lines
    val state by remember(model) { derivedStateOf { resolveLineState(lines, songMsState.value) } }
    val st = state ?: return
    val a = st.index
    val line = lines[a]
    if (line.words.isEmpty()) return

    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val decoysCount = 7
    val overshoot = 0.16f
    val centerY = heightPx * (if (showClock) 0.58f else 0.50f)
    val fontPx = min(heightPx * 0.062f, widthPx * 0.068f) * textScale
    val fontSp = with(density) { fontPx.toSp() }
    val cellH = fontPx * 1.44f
    val padXPx = fontPx * 0.34f
    val gapX = with(density) { 10.dp.toPx() }
    val gapY = with(density) { 10.dp.toPx() }
    val maxRowW = widthPx * 0.86f

    val textStyle = remember(fontSp) {
        TextStyle(
            fontSize = fontSp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.02f * fontSp.value).sp,
        )
    }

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

    // Measure every word cell & build deterministic decoy strips ONCE per line!
    data class SlotCellData(
        val word: AestheticWord,
        val index: Int,
        val faces: List<String>,
        val measuredFaces: List<androidx.compose.ui.text.TextLayoutResult>,
        val cellW: Float,
        val x: Float,
        val y: Float,
    )

    val layoutCells = remember(a, line, widthPx, heightPx, textScale) {
        val widths = line.words.map { w ->
            val m = textMeasurer.measure(w.text, style = textStyle, maxLines = 1, softWrap = false)
            m.size.width + padXPx * 2f
        }
        val rows = mutableListOf<MutableList<Int>>(mutableListOf())
        var used = 0f
        widths.forEachIndexed { idx, w ->
            val cur = rows.last()
            if (cur.isNotEmpty() && used + gapX + w > maxRowW) {
                rows.add(mutableListOf(idx))
                used = w
            } else {
                used += (if (cur.isNotEmpty()) gapX else 0f) + w
                cur.add(idx)
            }
        }
        val totalH = rows.size * cellH + (rows.size - 1) * gapY
        val topStart = centerY - totalH / 2f
        val built = ArrayList<SlotCellData>(line.words.size)
        rows.forEachIndexed { r, rowIndices ->
            val rowW = rowIndices.sumOf { widths[it].toDouble() }.toFloat() + (rowIndices.size - 1) * gapX
            var x = (widthPx - rowW) / 2f
            val y = topStart + r * (cellH + gapY)
            rowIndices.forEach { k ->
                val w = line.words[k]
                val faces = List(decoysCount) { d -> decoyWord(w.text, seedOf(a, k, d)) } + w.text
                val measured = faces.map { textMeasurer.measure(it, style = textStyle, maxLines = 1, softWrap = false) }
                built.add(SlotCellData(w, k, faces, measured, widths[k], x, y))
                x += widths[k] + gapX
            }
        }
        built
    }

    // Pure Canvas rendering — zero layout bugs, exact clipping, buttery 120fps spinning!
    val clipPath = remember { Path() }
    Canvas(modifier = modifier) {
        val t = songMsState.value
        val change = if (st.preview) 1f else easeOutCubic((t - line.startMs).toFloat() / 340f)
        val dim = if (st.preview) 0f else gapDim(line, lines.getOrNull(a + 1), t)
        val groupAlpha = (if (st.preview) st.previewFade else change) * (1f - 0.55f * dim)
        val slideY = (1f - change) * heightPx * 0.045f

        layoutCells.forEach { cell ->
            val w = cell.word
            val spinMs = min(560f, max(240f, (w.endMs - w.startMs) * 0.9f))
            val started = !st.preview && t >= w.startMs
            val p = if (st.preview) 0f else clamp01((t - w.startMs).toFloat() / spinMs)
            val travel = reelTravel(p)
            val flash = if (started) 1f - clamp01((t - w.startMs - spinMs * 0.6f) / 450f) else 0f
            val isCurrent = started && (cell.index == line.words.lastIndex || t < line.words[cell.index + 1].startMs)

            val left = cell.x
            val top = cell.y + slideY
            val radius = CornerRadius(fontPx * 0.22f)

            if (isCurrent && glow > 0.05f) {
                drawRoundRect(
                    color = palette.highlight.copy(alpha = (0.26f + 0.24f * flash) * glow.coerceAtMost(1.2f) * groupAlpha),
                    topLeft = Offset(left - 6f, top - 6f),
                    size = Size(cell.cellW + 12f, cellH + 12f),
                    cornerRadius = CornerRadius(fontPx * 0.30f),
                )
            }
            drawRoundRect(
                color = if (isCurrent) {
                    palette.highlight.copy(alpha = (0.30f + 0.54f * flash) * groupAlpha)
                } else {
                    palette.secondary.copy(alpha = (if (started) 0.07f else 0.12f) * groupAlpha)
                },
                topLeft = Offset(left, top),
                size = Size(cell.cellW, cellH),
                cornerRadius = radius,
            )
            drawRoundRect(
                color = (if (isCurrent) palette.highlight else palette.secondary)
                    .copy(alpha = (if (started) 0.45f else 0.30f) * groupAlpha),
                topLeft = Offset(left, top),
                size = Size(cell.cellW, cellH),
                cornerRadius = radius,
                style = Stroke(width = 1.6f),
            )

            if (started) {
                clipPath.reset()
                clipPath.addRoundRect(androidx.compose.ui.geometry.RoundRect(left, top, left + cell.cellW, top + cellH, radius))
                drawContext.canvas.save()
                drawContext.canvas.clipPath(clipPath)

                val floorIdx = floor(travel).toInt().coerceIn(0, cell.faces.lastIndex)
                val maxIdx = min(cell.faces.lastIndex, floorIdx + 1)
                val minIdx = max(0, floorIdx - 1)
                for (fi in minIdx..maxIdx) {
                    val m = cell.measuredFaces[fi]
                    val offsetY = (fi - travel) * cellH
                    val tx = left + (cell.cellW - m.size.width) / 2f
                    val ty = top + (cellH - m.size.height) / 2f + offsetY
                    val isReal = fi == cell.faces.lastIndex
                    val distFade = clamp01(1f - abs(fi - travel) * 0.55f)
                    val color = when {
                        !isReal -> palette.secondary.copy(alpha = 0.65f * distFade * groupAlpha)
                        isCurrent -> palette.highlightText.copy(alpha = distFade * groupAlpha)
                        else -> palette.lyric.copy(alpha = distFade * groupAlpha)
                    }
                    drawText(
                        textLayoutResult = m,
                        color = color,
                        topLeft = Offset(tx, ty),
                    )
                }

                drawContext.canvas.restore()
            }
        }
    }
}
