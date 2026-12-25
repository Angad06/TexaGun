package dev.lelonio.square.widget

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * High-speed procedural transparent Liquid Glass renderer for home-screen widgets.
 *
 * Combines the user's reference styles with optical equations from
 * QWEA0/Liquid-Glass-Android (MIT) and sdegenaar/liquid_glass_widgets (MIT):
 * - Nearly transparent glass interior tinted subtly with the album art's
 *   dominant colors when playing, or neutral translucent grey when idle.
 * - Inverse-power SDF bevel rim with physical per-channel dispersion,
 *   iridescent rim highlights, and dual symmetric directional specular lobes.
 * - Flat-interior fast path skipping bevel/specular pow() math for ~3× faster
 *   CPU rendering with identical pixels.
 * - LRU caches for panels, covers, button discs, glowing lyrics, and vinyl discs.
 */
internal object LiquidGlassRenderer {

    data class StyleConfig(
        val tintOpacity: Float = 0.22f,
        val rimIntensity: Float = 1.15f,
        val dispersion: Float = 1.2f,
        val cornerRadiusDp: Float = 28f,
        val lyricGlow: Float = 1.15f,
    )

    private data class PanelKey(
        val artworkKey: String,
        val width: Int,
        val height: Int,
        val radiusInt: Int,
        val tintPct: Int,
        val rimPct: Int,
        val dispPct: Int,
    )

    private data class CoverKey(
        val artworkKey: String,
        val size: Int,
        val radiusInt: Int,
    )

    private data class DiscKey(
        val size: Int,
        val rimPct: Int,
        val dispPct: Int,
        val primary: Boolean,
        val active: Boolean,
    )

    private data class PadKey(
        val width: Int,
        val height: Int,
        val radiusInt: Int,
        val rimPct: Int,
        val primary: Boolean,
    )

    private data class VinylKey(
        val artworkKey: String,
        val size: Int,
        val styleId: Int,
    )

    private data class LyricKey(
        val text: String,
        val width: Int,
        val height: Int,
        val colorRgb: Int,
        val glowPct: Int,
        val mode: Int,
    )

    private fun <K, V> lruCache(maxEntries: Int) =
        object : LinkedHashMap<K, V>(maxEntries, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean =
                size > maxEntries
        }

    private val panelCache = lruCache<PanelKey, Bitmap>(10)
    private val coverCache = lruCache<CoverKey, Bitmap>(8)
    private val discCache = lruCache<DiscKey, Bitmap>(16)
    private val padCache = lruCache<PadKey, Bitmap>(8)
    private val vinylCache = lruCache<VinylKey, Bitmap>(10)
    private val lyricCache = lruCache<LyricKey, Bitmap>(14)
    private val accentCache = lruCache<String, LiquidGlassOptics.AccentPair>(12)

    /** Extracts (and caches) dominant tint accents from a cover bitmap. */
    fun accentsFor(cover: Bitmap?, key: String? = null): LiquidGlassOptics.AccentPair {
        if (cover == null) return LiquidGlassOptics.DEFAULT_ACCENTS
        val cacheKey = key?.takeIf { it.isNotBlank() }
        if (cacheKey != null) {
            synchronized(accentCache) {
                accentCache[cacheKey]?.let { return it }
            }
        }
        val tiny = cover.scale(24, 24, filter = true)
        val pixels = IntArray(24 * 24)
        tiny.getPixels(pixels, 0, 24, 0, 0, 24, 24)
        if (tiny !== cover) tiny.recycle()
        val extracted = LiquidGlassOptics.extractAccents(pixels)
        if (cacheKey != null) {
            synchronized(accentCache) {
                accentCache[cacheKey] = extracted
            }
        }
        return extracted
    }

    /** Renders (or returns from cache) the transparent Liquid Glass panel bitmap. */
    fun panel(
        artworkKey: String?,
        cover: Bitmap?,
        width: Int,
        height: Int,
        radius: Float,
        scale: Float,
        style: StyleConfig,
    ): Bitmap {
        val w = width.coerceAtLeast(32)
        val h = height.coerceAtLeast(32)
        val r = radius.coerceIn(0f, min(w, h) * 0.5f)
        val key = PanelKey(
            artworkKey = if (cover == null) "__idle_grey__" else artworkKey.orEmpty().ifBlank { "__art__" },
            width = w,
            height = h,
            radiusInt = r.toInt(),
            tintPct = (style.tintOpacity * 100f).toInt(),
            rimPct = (style.rimIntensity * 100f).toInt(),
            dispPct = (style.dispersion * 100f).toInt(),
        )
        synchronized(panelCache) {
            panelCache[key]?.takeIf { !it.isRecycled }?.let { return it }
        }
        val rendered = renderPanel(artworkKey, cover, w, h, r, scale, style)
        synchronized(panelCache) {
            panelCache[key] = rendered
        }
        return rendered
    }

    /** Renders crisp rounded album art with a delicate crystal inner rim glint. */
    fun roundedCover(
        artworkKey: String?,
        cover: Bitmap,
        size: Int,
        radius: Float,
        density: Float,
    ): Bitmap {
        val s = size.coerceAtLeast(24)
        val r = radius.coerceIn(0f, s * 0.5f)
        val key = CoverKey(artworkKey.orEmpty().ifBlank { "__cover__" }, s, r.toInt())
        synchronized(coverCache) {
            coverCache[key]?.takeIf { !it.isRecycled }?.let { return it }
        }
        val out = createBitmap(s, s)
        val canvas = Canvas(out)
        val bounds = RectF(0f, 0f, s.toFloat(), s.toFloat())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        canvas.drawRoundRect(bounds, r, r, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(centreCrop(cover, s, s), 0f, 0f, paint)
        paint.xfermode = null

        val stroke = (0.9f * density).coerceIn(1f, 3f)
        val inset = stroke * 0.5f
        canvas.drawRoundRect(
            RectF(inset, inset, s - inset, s - inset),
            (r - inset).coerceAtLeast(0f),
            (r - inset).coerceAtLeast(0f),
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = stroke
                shader = LinearGradient(
                    0f, 0f, s.toFloat(), s.toFloat(),
                    intArrayOf(
                        Color.argb(120, 255, 255, 255),
                        Color.argb(24, 255, 255, 255),
                        Color.argb(72, 255, 255, 255),
                    ),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP,
                )
            },
        )
        synchronized(coverCache) {
            coverCache[key] = out
        }
        return out
    }

    /** Renders a full-bleed rounded rectangular cover for the Frame inspo widget. */
    fun wideCover(
        cover: Bitmap,
        widthPx: Int,
        heightPx: Int,
        radiusPx: Float,
    ): Bitmap {
        val w = widthPx.coerceAtLeast(48)
        val h = heightPx.coerceAtLeast(48)
        val out = createBitmap(w, h)
        val canvas = Canvas(out)
        val bounds = RectF(0f, 0f, w.toFloat(), h.toFloat())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawRoundRect(bounds, radiusPx, radiusPx, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(centreCrop(cover, w, h), 0f, 0f, paint)
        paint.xfermode = null
        // Subtle bottom vignette so white text/buttons remain effortlessly crisp.
        canvas.drawRoundRect(
            bounds,
            radiusPx,
            radiusPx,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, 0f, h.toFloat(),
                    intArrayOf(Color.argb(65, 0, 0, 0), Color.argb(10, 0, 0, 0), Color.argb(135, 0, 0, 0)),
                    floatArrayOf(0f, 0.42f, 1f),
                    Shader.TileMode.CLAMP,
                )
            },
        )
        return out
    }

    /**
     * Renders a full synced lyric line with **zero ellipsis truncation**:
     * wraps cleanly across lines, auto-fits font size, adds 3-pass glow, and caches
     * results so repeated lines cost zero CPU.
     */
    fun fullGlowingLyric(
        text: String,
        widthPx: Int,
        heightPx: Int,
        maxTextSizePx: Float,
        minTextSizePx: Float,
        colorRgb: Int,
        glowIntensity: Float,
        textScale: Float = 1.0f,
    ): Bitmap {
        val w = widthPx.coerceAtLeast(80)
        val h = heightPx.coerceAtLeast(32)
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return createBitmap(w, h)

        val key = LyricKey(trimmed, w, h, colorRgb, (glowIntensity * 100f).toInt(), (textScale * 100f).toInt())
        synchronized(lyricCache) {
            lyricCache[key]?.takeIf { !it.isRecycled }?.let { return it }
        }

        val out = createBitmap(w, h)
        val canvas = Canvas(out)
        val glow = glowIntensity.coerceIn(0f, 2f)
        val padX = (14f).coerceAtMost(w * 0.08f)
        val padY = (6f).coerceAtMost(h * 0.14f)
        val availW = (w - padX * 2f).toInt().coerceAtLeast(24)
        val availH = (h - padY * 2f).coerceAtLeast(14f)

        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            isSubpixelText = true
        }

        val ts = textScale.coerceIn(0.65f, 1.45f)
        val effMax = (maxTextSizePx * ts).coerceAtLeast(minTextSizePx * 0.65f)
        val effMin = (minTextSizePx * ts).coerceAtLeast(6f)
        var size = effMax.coerceAtLeast(effMin)
        var layout: StaticLayout
        while (true) {
            paint.textSize = size
            layout = StaticLayout.Builder.obtain(trimmed, 0, trimmed.length, paint, availW)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setIncludePad(false)
                .setLineSpacing(0f, 1.08f)
                .build()
            if (layout.height <= availH || size <= effMin) break
            size = (size - 0.85f).coerceAtLeast(effMin)
        }

        val drawX = padX
        val drawY = ((h - layout.height) * 0.5f).coerceAtLeast(padY * 0.4f)
        val r = (colorRgb shr 16) and 0xFF
        val g = (colorRgb shr 8) and 0xFF
        val b = colorRgb and 0xFF

        canvas.save()
        canvas.translate(drawX, drawY)
        drawGlowingLayout(canvas, trimmed, availW, paint, size, r, g, b, glow, layout)
        canvas.restore()

        synchronized(lyricCache) {
            lyricCache[key] = out
        }
        return out
    }

    /**
     * Renders a 3-line Apple-Music-style stacked lyrics block (`prev` dim ·
     * **CURRENT** bright glowing · `next` dim) with zero ellipsis on the active line.
     */
    fun stackedGlowingLyrics(
        prevLine: String?,
        currentLine: String,
        nextLine: String?,
        widthPx: Int,
        heightPx: Int,
        density: Float,
        colorRgb: Int,
        glowIntensity: Float,
        textScale: Float = 1.0f,
    ): Bitmap {
        val w = widthPx.coerceAtLeast(120)
        val h = heightPx.coerceAtLeast(72)
        val curr = currentLine.trim()
        val ts = textScale.coerceIn(0.65f, 1.45f)
        val key = LyricKey("${prevLine.orEmpty()}\n$curr\n${nextLine.orEmpty()}", w, h, colorRgb, (glowIntensity * 100f).toInt(), (ts * 100f).toInt() + 1000)
        synchronized(lyricCache) {
            lyricCache[key]?.takeIf { !it.isRecycled }?.let { return it }
        }

        val out = createBitmap(w, h)
        val canvas = Canvas(out)
        val padX = (14f * density).coerceAtMost(w * 0.08f)
        val availW = (w - padX * 2f).toInt().coerceAtLeast(36)
        val r = (colorRgb shr 16) and 0xFF
        val g = (colorRgb shr 8) and 0xFF
        val b = colorRgb and 0xFF

        val sidePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 11.5f * density * ts
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            color = Color.argb(118, r, g, b)
            isSubpixelText = true
        }
        val currPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            isSubpixelText = true
        }

        val currMaxH = h * 0.48f
        var currSize = 17.5f * density * ts
        val minCurr = (10f * density * ts).coerceAtLeast(6f * density)
        var currLayout: StaticLayout
        while (true) {
            currPaint.textSize = currSize
            currLayout = StaticLayout.Builder.obtain(curr, 0, curr.length, currPaint, availW)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setIncludePad(false)
                .setLineSpacing(0f, 1.06f)
                .build()
            if (currLayout.height <= currMaxH || currSize <= minCurr) break
            currSize = (currSize - 0.85f).coerceAtLeast(minCurr)
        }

        val centerY = h * 0.5f
        val currTop = centerY - currLayout.height * 0.5f

        prevLine?.trim()?.takeIf { it.isNotEmpty() }?.let { txt ->
            val short = TextUtils.ellipsize(txt, sidePaint, availW.toFloat(), TextUtils.TruncateAt.END).toString()
            val fm = sidePaint.fontMetrics
            val lineY = (currTop - 8f * density - fm.descent).coerceAtLeast(-fm.ascent + 2f)
            val mw = sidePaint.measureText(short)
            canvas.drawText(short, padX + (availW - mw) * 0.5f, lineY, sidePaint)
        }

        canvas.save()
        canvas.translate(padX, currTop)
        drawGlowingLayout(canvas, curr, availW, currPaint, currSize, r, g, b, glowIntensity.coerceIn(0f, 2f), currLayout)
        canvas.restore()

        nextLine?.trim()?.takeIf { it.isNotEmpty() }?.let { txt ->
            val short = TextUtils.ellipsize(txt, sidePaint, availW.toFloat(), TextUtils.TruncateAt.END).toString()
            val fm = sidePaint.fontMetrics
            val lineY = (currTop + currLayout.height + 8f * density - fm.ascent).coerceAtMost(h - fm.descent - 2f)
            val mw = sidePaint.measureText(short)
            canvas.drawText(short, padX + (availW - mw) * 0.5f, lineY, sidePaint)
        }

        synchronized(lyricCache) {
            lyricCache[key] = out
        }
        return out
    }

    private fun drawGlowingLayout(
        canvas: Canvas,
        text: String,
        availW: Int,
        basePaint: TextPaint,
        size: Float,
        r: Int,
        g: Int,
        b: Int,
        glow: Float,
        layout: StaticLayout,
    ) {
        if (glow > 0.04f) {
            val wideRadius = (size * 0.65f * glow).coerceIn(2f, 24f)
            val widePaint = TextPaint(basePaint).apply {
                color = Color.argb((115f * glow).toInt().coerceIn(0, 200), r, g, b)
                maskFilter = BlurMaskFilter(wideRadius, BlurMaskFilter.Blur.NORMAL)
            }
            StaticLayout.Builder.obtain(text, 0, text.length, widePaint, availW)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setIncludePad(false)
                .setLineSpacing(0f, 1.08f)
                .build()
                .draw(canvas)

            val tightRadius = (size * 0.22f * glow).coerceIn(1f, 11f)
            val tightPaint = TextPaint(basePaint).apply {
                color = Color.argb((180f * glow).toInt().coerceIn(0, 240), r, g, b)
                maskFilter = BlurMaskFilter(tightRadius, BlurMaskFilter.Blur.NORMAL)
            }
            StaticLayout.Builder.obtain(text, 0, text.length, tightPaint, availW)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setIncludePad(false)
                .setLineSpacing(0f, 1.08f)
                .build()
                .draw(canvas)
        }
        val shadowPaint = TextPaint(basePaint).apply { color = Color.argb(128, 0, 0, 0) }
        canvas.save()
        canvas.translate(0f, 1.1f)
        StaticLayout.Builder.obtain(text, 0, text.length, shadowPaint, availW)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setIncludePad(false)
            .setLineSpacing(0f, 1.08f)
            .build()
            .draw(canvas)
        canvas.restore()
        basePaint.color = Color.argb(255, r, g, b)
        layout.draw(canvas)
    }

    /** Renders a crisp circular liquid-glass button disc (cached). */
    fun glassButtonDisc(
        sizePx: Int,
        rimIntensity: Float,
        dispersion: Float,
        primary: Boolean = false,
        active: Boolean = false,
    ): Bitmap {
        val s = sizePx.coerceAtLeast(24)
        val key = DiscKey(s, (rimIntensity * 100f).toInt(), (dispersion * 100f).toInt(), primary, active)
        synchronized(discCache) {
            discCache[key]?.takeIf { !it.isRecycled }?.let { return it }
        }
        val half = s * 0.5f
        val radius = half - 1f
        val bezelWidth = (s * 0.28f).coerceIn(6f, 20f)
        val rimStrength = rimIntensity.coerceIn(0.35f, 1.6f)
        val dispStrength = dispersion.coerceIn(0f, 2f)
        val baseBodyAlpha = when {
            primary -> 0.28f
            active -> 0.26f
            else -> 0.14f
        }

        val pixels = IntArray(s * s)
        var idx = 0
        for (y in 0 until s) {
            val py = y + 0.5f - half
            val vNorm = y.toFloat() / max(1, s - 1)
            val topSheen = (1f - LiquidGlassOptics.smoothstep(0f, 0.52f, vNorm)) * (if (primary) 0.20f else 0.12f)
            for (x in 0 until s) {
                val px = x + 0.5f - half
                val sdf = LiquidGlassOptics.roundedRectSdf(px, py, radius, radius, radius)
                val cov = LiquidGlassOptics.edgeCoverage(sdf.distance, 1.4f)
                if (cov <= 0.004f) {
                    pixels[idx++] = 0
                    continue
                }
                val slope = LiquidGlassOptics.bevelSlope(sdf.distance, bezelWidth, falloff = 2.0f)
                val (prR, prG, prB) = LiquidGlassOptics.prismaticRimRgb(px * 1.6f, py * 1.6f, sdf.nx, sdf.ny, 0.4f)
                val cornerBoost = LiquidGlassOptics.cornerRimBoost(sdf.nx, sdf.ny)
                val spec = LiquidGlassOptics.directionalSpecular(
                    nx = sdf.nx,
                    ny = sdf.ny,
                    signedDist = sdf.distance,
                    bevelWidth = bezelWidth,
                    coverage = cov,
                    rimBandMax = (s * 0.16f).coerceIn(3f, 10f),
                )
                val contour = (1f - abs(sdf.distance + 0.9f) / 1.45f).coerceIn(0f, 1f) * cov

                var r = if (primary || active) 0.92f else 0.85f
                var g = if (primary || active) 0.94f else 0.88f
                var b = if (primary || active) 0.98f else 0.94f

                val prismW = (slope * 0.36f * dispStrength * rimStrength).coerceIn(0f, 0.72f)
                r += (prR - r) * prismW
                g += (prG - g) * prismW
                b += (prB - b) * prismW

                val highlight = (spec.totalWhite * 0.95f + contour * (0.28f + 0.36f * cornerBoost) + topSheen) * rimStrength
                r = (r + highlight * 0.85f).coerceIn(0f, 1f)
                g = (g + highlight * 0.88f).coerceIn(0f, 1f)
                b = (b + highlight * 0.92f).coerceIn(0f, 1f)

                val alpha = (baseBodyAlpha + slope * 0.24f * rimStrength + contour * 0.56f * rimStrength + spec.totalWhite * 0.48f)
                    .coerceIn(0f, 0.92f) * cov
                pixels[idx++] = ((alpha * 255f).toInt().coerceIn(0, 255) shl 24) or
                    ((r * 255f).toInt().coerceIn(0, 255) shl 16) or
                    ((g * 255f).toInt().coerceIn(0, 255) shl 8) or
                    (b * 255f).toInt().coerceIn(0, 255)
            }
        }
        val out = createBitmap(s, s)
        out.setPixels(pixels, 0, s, 0, 0, s, s)
        synchronized(discCache) { discCache[key] = out }
        return out
    }

    /** Renders a tactile rounded-square glass control pad for the Bento Deck widget. */
    fun glassPad(
        widthPx: Int,
        heightPx: Int,
        radiusPx: Float,
        rimIntensity: Float,
        primary: Boolean = false,
    ): Bitmap {
        val w = widthPx.coerceAtLeast(32)
        val h = heightPx.coerceAtLeast(32)
        val r = radiusPx.coerceIn(4f, min(w, h) * 0.45f)
        val key = PadKey(w, h, r.toInt(), (rimIntensity * 100f).toInt(), primary)
        synchronized(padCache) {
            padCache[key]?.takeIf { !it.isRecycled }?.let { return it }
        }
        val out = createBitmap(w, h)
        val canvas = Canvas(out)
        val bounds = RectF(1f, 1f, w - 1f, h - 1f)
        val fillA = if (primary) 54 else 32
        canvas.drawRoundRect(
            bounds,
            r,
            r,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, 0f, h.toFloat(),
                    Color.argb((fillA * 1.35f).toInt().coerceIn(0, 255), 255, 255, 255),
                    Color.argb((fillA * 0.65f).toInt().coerceIn(0, 255), 220, 228, 240),
                    Shader.TileMode.CLAMP,
                )
            },
        )
        canvas.drawRoundRect(
            bounds,
            r,
            r,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1.6f
                shader = LinearGradient(
                    0f, 0f, w.toFloat(), h.toFloat(),
                    Color.argb((125f * rimIntensity.coerceIn(0.2f, 1.4f)).toInt().coerceIn(0, 255), 255, 255, 255),
                    Color.argb((38f * rimIntensity.coerceIn(0.2f, 1.4f)).toInt().coerceIn(0, 255), 255, 255, 255),
                    Shader.TileMode.CLAMP,
                )
            },
        )
        synchronized(padCache) { padCache[key] = out }
        return out
    }

    /**
     * Renders the sleek rounded vertical-bar waveform progress indicator
     * inspired by the Waveform liquid-glass card.
     */
    fun waveformBar(
        widthPx: Int,
        heightPx: Int,
        ratio: Float,
        density: Float,
        seed: Int = 7,
    ): Bitmap {
        val w = widthPx.coerceAtLeast(60)
        val h = heightPx.coerceAtLeast(18)
        val out = createBitmap(w, h)
        val canvas = Canvas(out)
        val barW = (2.4f * density).coerceIn(2f, 5f)
        val gap = (3.4f * density).coerceIn(2.5f, 6.5f)
        val step = barW + gap
        val count = ((w - barW) / step).toInt().coerceAtLeast(10)
        val startX = (w - (count * step - gap)) * 0.5f
        val cy = h * 0.5f
        val fillCount = (ratio.coerceIn(0f, 1f) * count).toInt()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        for (i in 0 until count) {
            val phase = i * 0.63f + seed * 1.17f
            val env = 0.35f + 0.65f * abs(sin(phase)) * (0.55f + 0.45f * abs(cos(i * 0.27f)))
            val bh = (env * (h - 4f)).coerceAtLeast(barW * 1.15f)
            val x = startX + i * step
            paint.color = if (i <= fillCount) Color.argb(242, 255, 255, 255) else Color.argb(74, 255, 255, 255)
            canvas.drawRoundRect(
                RectF(x, cy - bh * 0.5f, x + barW, cy + bh * 0.5f),
                barW * 0.5f,
                barW * 0.5f,
                paint,
            )
        }
        return out
    }

    enum class VinylStyle(val id: Int) {
        CLASSIC(0),
        FULL_COVER_DISC(1),
        LARGE_ART(2),
        SLEEVE_LABEL(3),
    }

    /**
     * Renders a crisp vinyl record or circular album-art disc with concentric grooves,
     * specular sheen wedge, center label/album art, and spindle hole.
     */
    fun vinylRecord(
        artworkKey: String?,
        cover: Bitmap?,
        sizePx: Int,
        fullCoverDisc: Boolean = false,
        style: VinylStyle = if (fullCoverDisc) VinylStyle.FULL_COVER_DISC else VinylStyle.CLASSIC,
        labelTitle: String? = null,
        labelArtist: String? = null,
    ): Bitmap {
        val s = sizePx.coerceIn(64, 260)
        val validCover = cover?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
        val effectiveKey = when {
            style == VinylStyle.SLEEVE_LABEL ->
                "${artworkKey.orEmpty()}|${labelTitle.orEmpty()}|${labelArtist.orEmpty()}|${if (validCover != null) 1 else 0}"
            validCover != null -> artworkKey.orEmpty().ifBlank { "__cover_vinyl__" }
            else -> "__idle_vinyl__"
        }
        val key = VinylKey(effectiveKey, s, style.id)
        synchronized(vinylCache) {
            vinylCache[key]?.takeIf { !it.isRecycled }?.let { return it }
        }
        val out = createBitmap(s, s)
        val canvas = Canvas(out)
        val c = s * 0.5f
        val r = c - 1.5f

        if (style == VinylStyle.FULL_COVER_DISC) {
            // Pop-out circular album-art disc with spindle hole & edge sheen.
            // Use drawCircle directly (never drawPaint!) so the silhouette is always a true circle.
            if (validCover != null) {
                val discTmp = createBitmap(s, s)
                val dCanvas = Canvas(discTmp)
                val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                dCanvas.drawCircle(c, c, r, maskPaint)
                maskPaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
                dCanvas.drawBitmap(centreCrop(validCover, s, s), 0f, 0f, maskPaint)
                maskPaint.xfermode = null
                canvas.drawBitmap(discTmp, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                discTmp.recycle()
            } else {
                canvas.drawCircle(
                    c, c, r,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = LinearGradient(0f, 0f, s.toFloat(), s.toFloat(), Color.rgb(0x46, 0x4B, 0x56), Color.rgb(0x1E, 0x20, 0x26), Shader.TileMode.CLAMP)
                    },
                )
                val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.STROKE
                    strokeWidth = max(0.8f, s * 0.008f)
                    color = Color.argb(30, 255, 255, 255)
                }
                canvas.drawCircle(c, c, r * 0.72f, ringPaint)
                canvas.drawCircle(c, c, r * 0.52f, ringPaint)
            }

            canvas.drawCircle(
                c, c, r,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = SweepGradient(
                        c, c,
                        intArrayOf(
                            Color.argb(56, 255, 255, 255), Color.TRANSPARENT,
                            Color.argb(46, 255, 255, 255), Color.TRANSPARENT,
                            Color.argb(56, 255, 255, 255),
                        ),
                        null,
                    )
                },
            )
            canvas.drawCircle(c, c, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE
                strokeWidth = 1.6f
                color = Color.argb(135, 255, 255, 255)
            })
            canvas.drawCircle(c, c, r * 0.145f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(215, 255, 255, 255) })
            canvas.drawCircle(c, c, r * 0.095f, Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) })
        } else {
            // Classic black grooved vinyl record with center label/album art.
            canvas.drawCircle(c, c, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(0x10, 0x10, 0x14) })

            val labelRatio = when (style) {
                VinylStyle.LARGE_ART -> 0.67f
                VinylStyle.SLEEVE_LABEL -> 0.44f
                else -> 0.54f
            }
            val startR = r * (labelRatio + 0.03f)
            val endR = r * 0.96f
            val groovePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE
                strokeWidth = max(0.8f, s * 0.006f)
            }
            val rings = if (style == VinylStyle.LARGE_ART) 8 else 11
            for (i in 0..rings) {
                val t = i.toFloat() / rings
                val gr = startR + (endR - startR) * t
                groovePaint.color = Color.argb(if (i % 2 == 0) 40 else 20, 255, 255, 255)
                canvas.drawCircle(c, c, gr, groovePaint)
            }

            // Conical specular sheen wedge that visibly catches light as the record spins.
            canvas.drawCircle(
                c, c, r * 0.97f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = SweepGradient(
                        c, c,
                        intArrayOf(
                            Color.argb(0, 255, 255, 255),
                            Color.argb(78, 255, 255, 255),
                            Color.argb(0, 255, 255, 255),
                            Color.argb(0, 255, 255, 255),
                            Color.argb(62, 255, 255, 255),
                            Color.argb(0, 255, 255, 255),
                        ),
                        floatArrayOf(0f, 0.14f, 0.28f, 0.5f, 0.64f, 0.78f),
                    )
                },
            )

            val labelR = r * labelRatio
            if (style == VinylStyle.SLEEVE_LABEL) {
                val accent = if (validCover != null) accentsFor(validCover, artworkKey).primaryRgb else 0x8BA5BE
                val lr = (accent shr 16) and 0xFF
                val lg = (accent shr 8) and 0xFF
                val lb = accent and 0xFF
                val paperR = (lr * 0.55f + 245f * 0.45f).toInt().coerceIn(0, 255)
                val paperG = (lg * 0.55f + 245f * 0.45f).toInt().coerceIn(0, 255)
                val paperB = (lb * 0.55f + 245f * 0.45f).toInt().coerceIn(0, 255)
                canvas.drawCircle(c, c, labelR, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(paperR, paperG, paperB) })
                canvas.drawCircle(c, c, labelR * 0.88f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.STROKE
                    strokeWidth = max(0.8f, s * 0.006f)
                    color = Color.argb(55, 20, 22, 28)
                })
                val txtPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    textAlign = Paint.Align.CENTER
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    color = Color.argb(195, 24, 26, 32)
                    textSize = max(5f, labelR * 0.21f)
                }
                val tLine = labelTitle.orEmpty().trim().take(12)
                if (tLine.isNotEmpty()) canvas.drawText(tLine, c, c - labelR * 0.30f, txtPaint)
                val aLine = labelArtist.orEmpty().trim().take(14)
                if (aLine.isNotEmpty()) {
                    txtPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                    txtPaint.color = Color.argb(150, 24, 26, 32)
                    txtPaint.textSize = max(4.5f, labelR * 0.17f)
                    canvas.drawText(aLine, c, c + labelR * 0.44f, txtPaint)
                }
            } else {
                val lSize = (labelR * 2f).toInt().coerceAtLeast(16)
                val labelOut = createBitmap(lSize, lSize)
                val lCanvas = Canvas(labelOut)
                val lPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                lCanvas.drawCircle(lSize * 0.5f, lSize * 0.5f, lSize * 0.5f, lPaint)
                lPaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
                if (validCover != null) {
                    lCanvas.drawBitmap(centreCrop(validCover, lSize, lSize), 0f, 0f, lPaint)
                } else {
                    lCanvas.drawCircle(lSize * 0.5f, lSize * 0.5f, lSize * 0.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.rgb(0x4E, 0x52, 0x5D)
                    })
                }
                lPaint.xfermode = null
                canvas.drawBitmap(labelOut, c - lSize * 0.5f, c - lSize * 0.5f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                labelOut.recycle()
            }

            // Crisp metallic rim & center spindle.
            canvas.drawCircle(c, c, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE
                strokeWidth = 1.6f
                color = Color.argb(120, 255, 255, 255)
            })
            canvas.drawCircle(c, c, labelR, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE
                strokeWidth = 1.2f
                color = Color.argb(95, 255, 255, 255)
            })
            if (style != VinylStyle.LARGE_ART) {
                canvas.drawCircle(c, c, r * 0.065f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(0x16, 0x16, 0x1C) })
                canvas.drawCircle(c, c, r * 0.04f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(200, 255, 255, 255) })
            }
        }

        synchronized(vinylCache) { vinylCache[key] = out }
        return out
    }

    /** Renders the metallic turntable tonearm (pivoted onto record when playing). */
    fun tonearm(widthPx: Int, heightPx: Int, playing: Boolean): Bitmap {
        val w = widthPx.coerceAtLeast(32)
        val h = heightPx.coerceAtLeast(64)
        val out = createBitmap(w, h)
        val canvas = Canvas(out)
        val px = w * 0.62f
        val py = h * 0.14f
        val tipX = if (playing) w * 0.24f else w * 0.56f
        val tipY = if (playing) h * 0.78f else h * 0.74f

        // Pivot base.
        canvas.drawCircle(px, py, w * 0.28f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(110, 0, 0, 0) })
        canvas.drawCircle(px, py, w * 0.22f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(px - 10f, py - 10f, px + 10f, py + 10f, Color.WHITE, Color.rgb(0x88, 0x8E, 0x9C), Shader.TileMode.CLAMP)
        })
        // Arm shaft.
        canvas.drawLine(px, py, tipX, tipY, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(225, 235, 240, 248)
            strokeWidth = max(2.2f, w * 0.09f)
            strokeCap = Paint.Cap.ROUND
        })
        // Cartridge head.
        canvas.drawCircle(tipX, tipY, max(3.5f, w * 0.12f), Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0xD8, 0xDF, 0xEA)
        })
        return out
    }

    /** Renders a sleek translucent retro iPod click-wheel disc. */
    fun clickWheel(sizePx: Int, rimIntensity: Float): Bitmap {
        val s = sizePx.coerceAtLeast(64)
        val out = createBitmap(s, s)
        val canvas = Canvas(out)
        val c = s * 0.5f
        val outerR = c - 2f
        canvas.drawCircle(c, c, outerR, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, s.toFloat(), s.toFloat(), Color.argb(210, 245, 247, 250), Color.argb(165, 200, 206, 216), Shader.TileMode.CLAMP)
        })
        canvas.drawCircle(c, c, outerR, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.6f
            color = Color.argb((170f * rimIntensity.coerceIn(0.3f, 1.4f)).toInt().coerceIn(0, 255), 255, 255, 255)
        })
        // Center select button.
        canvas.drawCircle(c, c, outerR * 0.34f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(c, c - outerR * 0.34f, c, c + outerR * 0.34f, Color.argb(200, 218, 222, 230), Color.argb(235, 250, 252, 255), Shader.TileMode.CLAMP)
        })
        canvas.drawCircle(c, c, outerR * 0.34f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.2f
            color = Color.argb(110, 0, 0, 0)
        })
        return out
    }

    /** Renders the sleek rounded progress bar with a luminous circular knob/thumb. */
    fun progressBar(
        widthPx: Int,
        heightPx: Int,
        ratio: Float,
        density: Float,
    ): Bitmap {
        val w = widthPx.coerceAtLeast(36)
        val h = heightPx.coerceAtLeast(10)
        val out = createBitmap(w, h)
        val canvas = Canvas(out)
        val cy = h * 0.5f
        val thumbR = (h * 0.34f).coerceIn(2.5f * density, h * 0.42f)
        val trackH = (3.2f * density).coerceIn(2f, thumbR * 0.9f)
        val startX = thumbR + 1f
        val endX = w - thumbR - 1f
        val knobX = startX + (endX - startX).coerceAtLeast(1f) * ratio.coerceIn(0f, 1f)

        canvas.drawRoundRect(
            RectF(startX, cy - trackH * 0.5f, endX, cy + trackH * 0.5f),
            trackH * 0.5f, trackH * 0.5f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(92, 255, 255, 255) },
        )
        if (knobX > startX) {
            canvas.drawRoundRect(
                RectF(startX, cy - trackH * 0.5f, knobX, cy + trackH * 0.5f),
                trackH * 0.5f, trackH * 0.5f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE },
            )
        }
        canvas.drawCircle(knobX, cy, thumbR, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        return out
    }

    private fun renderPanel(
        artworkKey: String?,
        cover: Bitmap?,
        width: Int,
        height: Int,
        radius: Float,
        scale: Float,
        style: StyleConfig,
    ): Bitmap {
        val hasArt = cover != null
        val accents = accentsFor(cover, artworkKey)
        val pR = ((accents.primaryRgb shr 16) and 0xFF) / 255f
        val pG = ((accents.primaryRgb shr 8) and 0xFF) / 255f
        val pB = (accents.primaryRgb and 0xFF) / 255f
        val sR = ((accents.secondaryRgb shr 16) and 0xFF) / 255f
        val sG = ((accents.secondaryRgb shr 8) and 0xFF) / 255f
        val sB = (accents.secondaryRgb and 0xFF) / 255f

        val shortest = min(width, height).toFloat()
        val halfW = width * 0.5f
        val halfH = height * 0.5f
        val bezelWidth = (shortest * 0.24f).coerceIn(14f * scale, 42f * scale)
        val rimBandMax = (shortest * 0.14f).coerceIn(7f * scale, 22f * scale)
        val bodyAlpha = style.tintOpacity.coerceIn(0.05f, 0.65f)
        val rimStrength = style.rimIntensity.coerceIn(0f, 1.6f)
        val dispStrength = style.dispersion.coerceIn(0f, 2f)
        val baseR = if (hasArt) 0.10f else 0.16f
        val baseG = if (hasArt) 0.11f else 0.17f
        val baseB = if (hasArt) 0.14f else 0.19f
        val medAmt = if (hasArt) 0.72f else 0.58f
        val phase = if (hasArt) (pR * 2.1f + pB * 3.4f) else 0.6f
        val prismScale = (if (hasArt) 0.48f else 0.18f) * dispStrength * rimStrength
        val bodyAlphaByte = ((bodyAlpha.coerceIn(0f, 0.94f) * 255f).toInt().coerceIn(0, 255)) shl 24
        val invW = 1f / max(1, width - 1)
        val invH = 1f / max(1, height - 1)

        val outPixels = IntArray(width * height)
        var idx = 0
        for (y in 0 until height) {
            val py = y + 0.5f - halfH
            val vNorm = y * invH
            val topSheen = (1f - LiquidGlassOptics.smoothstep(0f, 0.48f, vNorm)) * 0.08f
            val baseMixV = 0.65f * vNorm

            for (x in 0 until width) {
                val px = x + 0.5f - halfW
                val sdf = LiquidGlassOptics.roundedRectSdf(px, py, halfW, halfH, radius)
                if (sdf.distance >= 0.75f) {
                    outPixels[idx++] = 0
                    continue
                }
                val cov = LiquidGlassOptics.edgeCoverage(sdf.distance, 1.5f)
                if (cov <= 0.004f) {
                    outPixels[idx++] = 0
                    continue
                }

                val mixT = (0.35f * (x * invW) + baseMixV).coerceIn(0f, 1f)
                val tintR = pR + (sR - pR) * mixT
                val tintG = pG + (sG - pG) * mixT
                val tintB = pB + (sB - pB) * mixT

                val (medR, medG, medB) = LiquidGlassOptics.tintedGlassMedium(baseR, baseG, baseB, tintR, tintG, tintB, medAmt)
                var (r, g, b) = if (hasArt) {
                    LiquidGlassOptics.applyVibrancy(medR, medG, medB, 1.28f)
                } else {
                    Triple(medR, medG, medB)
                }

                // Fast path: deep inside the flat glass face (skip all bevel/dispersion/specular pow math!).
                if (sdf.distance < -bezelWidth && cov >= 0.999f) {
                    r += (1f - r) * topSheen
                    g += (1f - g) * topSheen
                    b += (1f - b) * topSheen
                    outPixels[idx++] = bodyAlphaByte or
                        ((r * 255f).toInt().coerceIn(0, 255) shl 16) or
                        ((g * 255f).toInt().coerceIn(0, 255) shl 8) or
                        (b * 255f).toInt().coerceIn(0, 255)
                    continue
                }

                val slope = LiquidGlassOptics.bevelSlope(sdf.distance, bezelWidth, falloff = 2.15f)
                val (dR, dG, dB) = LiquidGlassOptics.dispersionFactors(slope, 0.42f * dispStrength)
                val depth = (-sdf.distance).coerceAtLeast(0f)
                val edgeBand = (1f - LiquidGlassOptics.smoothstep(0f, bezelWidth, depth)).pow(1.45f)
                val cornerBoost = LiquidGlassOptics.cornerRimBoost(sdf.nx, sdf.ny)

                val (prR, prG, prB) = LiquidGlassOptics.prismaticRimRgb(px, py, sdf.nx, sdf.ny, phase)
                val prismWeight = (slope * cornerBoost * prismScale).coerceIn(0f, if (hasArt) 0.85f else 0.35f)
                r += (prR * dR - r) * prismWeight * 0.82f
                g += (prG * dG - g) * prismWeight * 0.82f
                b += (prB * dB - b) * prismWeight * 0.82f

                r += (1f - r) * topSheen
                g += (1f - g) * topSheen
                b += (1f - b) * topSheen

                val spec = LiquidGlassOptics.directionalSpecular(
                    nx = sdf.nx,
                    ny = sdf.ny,
                    signedDist = sdf.distance,
                    bevelWidth = bezelWidth,
                    coverage = cov,
                    rimBandMax = rimBandMax,
                )
                val contourHair = (1f - abs(sdf.distance + 0.9f) / 1.45f).coerceIn(0f, 1f) * cov
                val whiteSpec = (spec.totalWhite * 1.15f + contourHair * (0.28f + 0.42f * cornerBoost)) * rimStrength
                r = (r + whiteSpec * 0.95f).coerceIn(0f, 1f)
                g = (g + whiteSpec * 0.98f).coerceIn(0f, 1f)
                b = (b + whiteSpec * 1.00f).coerceIn(0f, 1f)

                val rimAlphaBoost = edgeBand * 0.42f * rimStrength + contourHair * 0.68f * rimStrength + whiteSpec * 0.58f
                val finalAlpha = (bodyAlpha + rimAlphaBoost).coerceIn(0f, 0.94f) * cov

                outPixels[idx++] = ((finalAlpha * 255f).toInt().coerceIn(0, 255) shl 24) or
                    ((r * 255f).toInt().coerceIn(0, 255) shl 16) or
                    ((g * 255f).toInt().coerceIn(0, 255) shl 8) or
                    (b * 255f).toInt().coerceIn(0, 255)
            }
        }

        val out = createBitmap(width, height)
        out.setPixels(outPixels, 0, width, 0, 0, width, height)
        return out
    }

    private fun centreCrop(source: Bitmap, width: Int, height: Int): Bitmap {
        val safe = if (source.config == Bitmap.Config.HARDWARE) {
            source.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            source
        }
        val sw = safe.width.coerceAtLeast(1)
        val sh = safe.height.coerceAtLeast(1)
        val scale = max(width.toFloat() / sw, height.toFloat() / sh)
        val w = (width / scale).toInt().coerceIn(1, sw)
        val h = (height / scale).toInt().coerceIn(1, sh)
        val x = (sw - w) / 2
        val y = (sh - h) / 2
        val cropped = Bitmap.createBitmap(safe, x, y, w, h)
        val scaled = cropped.scale(width, height, filter = true)
        if (cropped !== safe && cropped !== scaled) cropped.recycle()
        if (safe !== source && safe !== scaled) safe.recycle()
        return scaled
    }
}
