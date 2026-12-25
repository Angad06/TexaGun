package dev.lelonio.square.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.core.graphics.drawable.toBitmap
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.google.common.util.concurrent.MoreExecutors
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.PreferencesStore
import dev.lelonio.square.playback.ACTION_OPEN_PLAYER
import dev.lelonio.square.playback.MediaBrowseTree
import dev.lelonio.square.playback.PlaybackService
import dev.lelonio.square.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Full transparent Liquid Glass home-screen widget suite for HexaGun.
 *
 * Includes 12 resizable widgets sharing one optical engine, LRU bitmap caches,
 * and live customization in **Settings → App → Widgets**:
 * - Core: [LiquidGlassWidget] (`4×2`, resizes seamlessly down to `5×1` strip & `2×2` tile),
 *   [Tile] (`2×2`), [Minimal] (`4×2` bare icons without circles).
 * - Lyrics-only: [Lyrics] (`5×1` full line, zero `"..."`), [LyricsCard] (`4×2` 3-line stack),
 *   [LyricsMini] (`2×2` compact glowing tile).
 * - Inspo gallery: [Frame] (`4×2`), [Waveform] (`4×2`), [RetroPod] (`4×2`),
 *   [Bento] (`4×2`), [Vinyl] (`4×2` spinning turntable + tonearm),
 *   [Disc] (`4×1` spinning pop-out album disc).
 */
open class LiquidGlassWidget : AppWidgetProvider() {

    class Tile : LiquidGlassWidget()
    class Minimal : LiquidGlassWidget()
    class Lyrics : LiquidGlassWidget()
    class LyricsCard : LiquidGlassWidget()
    class LyricsMini : LiquidGlassWidget()
    class Frame : LiquidGlassWidget()
    class Waveform : LiquidGlassWidget()
    class RetroPod : LiquidGlassWidget()
    class Bento : LiquidGlassWidget()
    class Vinyl : LiquidGlassWidget()
    class VinylSleeve : LiquidGlassWidget()
    class VinylSquare : LiquidGlassWidget()
    class VinylCard : LiquidGlassWidget()
    class VinylMini : LiquidGlassWidget()
    class Disc : LiquidGlassWidget()

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        refresh(context)

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_PREVIOUS,
            ACTION_TOGGLE,
            ACTION_NEXT,
            ACTION_SHUFFLE,
            ACTION_LIKE,
            -> press(context, intent.action!!)
            else -> super.onReceive(context, intent)
        }
    }

    private fun press(context: Context, action: String) {
        val pending = goAsync()
        val app = context.applicationContext
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()
        future.addListener({
            val controller = runCatching { future.get() }.getOrNull()
            try {
                when (action) {
                    ACTION_PREVIOUS -> controller?.seekToPrevious()
                    ACTION_NEXT -> controller?.seekToNext()
                    ACTION_TOGGLE -> controller?.let { if (SquareWidget.wantsPlay(it)) it.pause() else it.play() }
                    ACTION_SHUFFLE -> controller?.sendCustomCommand(
                        SessionCommand(MediaBrowseTree.CMD_SHUFFLE, Bundle.EMPTY),
                        Bundle.EMPTY,
                    )
                    ACTION_LIKE -> controller?.sendCustomCommand(
                        SessionCommand(MediaBrowseTree.CMD_LIKE, Bundle.EMPTY),
                        Bundle.EMPTY,
                    )
                }
            } finally {
                controller?.release()
                pending.finish()
            }
        }, MoreExecutors.directExecutor())
    }

    data class NowPlaying(
        val mediaId: String? = null,
        val title: String,
        val artist: String,
        val artworkUri: String?,
        val artworkData: ByteArray? = null,
        val playing: Boolean,
        val positionMs: Long = 0L,
        val durationMs: Long = 0L,
        val liked: Boolean = false,
        val canLike: Boolean = false,
        val shuffle: Boolean = false,
        val repeatMode: Int = Player.REPEAT_MODE_OFF,
    )

    companion object {
        const val ACTION_OPEN_LYRICS = "dev.lelonio.square.widget.OPEN_LYRICS"

        private const val ACTION_PREVIOUS = "dev.lelonio.square.widget.lg.PREVIOUS"
        private const val ACTION_TOGGLE = "dev.lelonio.square.widget.lg.TOGGLE"
        private const val ACTION_NEXT = "dev.lelonio.square.widget.lg.NEXT"
        private const val ACTION_SHUFFLE = "dev.lelonio.square.widget.lg.SHUFFLE"
        private const val ACTION_LIKE = "dev.lelonio.square.widget.lg.LIKE"

        private const val PREFS = "square_liquid_glass_widget"
        private const val MAX_PANEL_PX = 520f
        private const val WIDE_WIDTH_DP = 225
        private const val STRIP_MAX_HEIGHT_DP = 88
        private const val WAVEFORM_REFRESH_MS = 3_000L

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private var drawing: Job? = null
        private var lyricJob: Job? = null
        private var debouncedJob: Job? = null
        private var coverRetryJob: Job? = null

        @Volatile private var last: NowPlaying? = null
        @Volatile private var lastWaveformUpdateAtMs: Long = 0L
        @Volatile private var lastPrevLyric: String? = null
        @Volatile private var lastCurrLyric: String? = null
        @Volatile private var lastNextLyric: String? = null
        @Volatile private var lyricSlot: Int = 0
        @Volatile private var lastRetryUri: String? = null
        @Volatile private var lastRetryCount: Int = 0
        private val coverLru = object : LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean = size > 16
        }

        fun hasLyricsWidget(context: Context): Boolean {
            val app = context.applicationContext
            val m = AppWidgetManager.getInstance(app)
            return m.getAppWidgetIds(ComponentName(app, Lyrics::class.java)).isNotEmpty() ||
                m.getAppWidgetIds(ComponentName(app, LyricsCard::class.java)).isNotEmpty() ||
                m.getAppWidgetIds(ComponentName(app, LyricsMini::class.java)).isNotEmpty()
        }

        fun hasWaveformWidget(context: Context): Boolean {
            val app = context.applicationContext
            return AppWidgetManager.getInstance(app)
                .getAppWidgetIds(ComponentName(app, Waveform::class.java)).isNotEmpty()
        }

        /** Debounced refresh for Settings sliders so dragging never stalls the UI or launcher. */
        fun refreshDebounced(context: Context, delayMs: Long = 160L) {
            val app = context.applicationContext
            debouncedJob?.cancel()
            debouncedJob = scope.launch {
                delay(delayMs)
                refresh(app)
            }
        }

        fun publish(context: Context, now: NowPlaying) {
            val prev = last
            val coreChanged = prev == null ||
                prev.mediaId != now.mediaId ||
                prev.title != now.title ||
                prev.artist != now.artist ||
                prev.artworkUri != now.artworkUri ||
                (now.artworkUri == null && (prev.artworkData?.contentEquals(now.artworkData) != true)) ||
                prev.playing != now.playing ||
                prev.shuffle != now.shuffle ||
                prev.liked != now.liked ||
                prev.canLike != now.canLike ||
                prev.durationMs != now.durationMs

            val nowClock = SystemClock.elapsedRealtime()
            val waveProgressTick = prev != null &&
                hasWaveformWidget(context) &&
                (abs(now.positionMs - prev.positionMs) >= 2_500L ||
                    (nowClock - lastWaveformUpdateAtMs >= WAVEFORM_REFRESH_MS &&
                        LiquidGlassOptics.progressInt(prev.positionMs, prev.durationMs, 100) !=
                        LiquidGlassOptics.progressInt(now.positionMs, now.durationMs, 100)))

            if (!coreChanged && !waveProgressTick) return

            val mediaChanged = prev?.mediaId != now.mediaId
            if (mediaChanged) {
                lastPrevLyric = null
                lastCurrLyric = null
                lastNextLyric = null
                lastRetryUri = null
                lastRetryCount = 0
                coverRetryJob?.cancel()
            }

            last = now
            if (waveProgressTick || coreChanged) lastWaveformUpdateAtMs = nowClock
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("mediaId", now.mediaId)
                .putString("title", now.title)
                .putString("artist", now.artist)
                .putString("artwork", now.artworkUri)
                .putBoolean("playing", now.playing)
                .putLong("positionMs", now.positionMs)
                .putLong("durationMs", now.durationMs)
                .putBoolean("shuffle", now.shuffle)
                .putBoolean("liked", now.liked)
                .putBoolean("canLike", now.canLike)
                .apply {
                    if (mediaChanged) {
                        remove("lyric")
                        remove("lyricPrev")
                        remove("lyricNext")
                    }
                }
                .apply()

            if (!coreChanged && waveProgressTick) {
                refreshWaveformProgressOnly(context.applicationContext, now)
            } else {
                refresh(context)
            }
        }

        private fun refreshWaveformProgressOnly(app: Context, now: NowPlaying) {
            val manager = AppWidgetManager.getInstance(app)
            val ids = manager.getAppWidgetIds(ComponentName(app, Waveform::class.java))
            if (ids.isEmpty()) return
            scope.launch {
                val density = app.resources.displayMetrics.density
                val ratio = LiquidGlassOptics.progressRatio(now.positionMs, now.durationMs)
                val seed = (now.title.hashCode() and 0x7FFF) % 97
                ids.forEach { id ->
                    val options = manager.getAppWidgetOptions(id)
                    val widthDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 300).coerceAtLeast(160)
                    val barW = ((widthDp - 196).coerceAtLeast(60) * density).toInt()
                    val views = RemoteViews(app.packageName, R.layout.widget_liquid_glass_waveform)
                    views.setImageViewBitmap(
                        R.id.lg_waveform,
                        LiquidGlassRenderer.waveformBar(barW, (22 * density).toInt(), ratio, density, seed),
                    )
                    views.setTextViewText(R.id.lg_elapsed, LiquidGlassOptics.formatTimestamp(now.positionMs))
                    views.setTextViewText(R.id.lg_duration, LiquidGlassOptics.formatTimestamp(now.durationMs))
                    runCatching { manager.partiallyUpdateAppWidget(id, views) }
                }
            }
        }

        fun publishLyricTriplet(context: Context, prev: String?, current: String?, next: String?) {
            val cClean = current?.trim()?.takeIf { it.isNotEmpty() }
            if (prev == lastPrevLyric && cClean == lastCurrLyric && next == lastNextLyric) return
            lastPrevLyric = prev
            lastCurrLyric = cClean
            lastNextLyric = next
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("lyric", cClean)
                .putString("lyricPrev", prev)
                .putString("lyricNext", next)
                .apply()

            val app = context.applicationContext
            val manager = AppWidgetManager.getInstance(app)
            val barIds = manager.getAppWidgetIds(ComponentName(app, Lyrics::class.java))
            val cardIds = manager.getAppWidgetIds(ComponentName(app, LyricsCard::class.java))
            val miniIds = manager.getAppWidgetIds(ComponentName(app, LyricsMini::class.java))
            if (barIds.isEmpty() && cardIds.isEmpty() && miniIds.isEmpty()) return

            val prefs = (app as SquareApplication).preferences
            if (!prefs.widgetShowLyrics.value) return

            val animate = prefs.widgetLyricAnimate.value

            lyricJob?.cancel()
            lyricJob = scope.launch {
                val now = stored(app)
                val density = app.resources.displayMetrics.density
                val cover = now?.artworkUri?.let { loadCachedCover(app, it) }
                val lyricColor = resolveLyricColorRgb(prefs, cover, now?.artworkUri)
                val glow = prefs.widgetLyricGlow.value
                val textScale = prefs.widgetTextScale.value
                val text = cClean ?: now?.title ?: app.getString(R.string.widget_nothing_playing)

                val barUpdates = barIds.map { id ->
                    val (wDp, hDp) = widgetSizeDp(manager.getAppWidgetOptions(id), 340, 64, minW = 100, minH = 40)
                    Triple(id, R.layout.widget_liquid_glass_lyrics, renderFullLyric(text, wDp, hDp, density, lyricColor, glow, textScale))
                }
                val miniUpdates = miniIds.map { id ->
                    val (wDp, hDp) = widgetSizeDp(manager.getAppWidgetOptions(id), 140, 140, minW = 90, minH = 60)
                    Triple(id, R.layout.widget_liquid_glass_lyrics_mini, renderFullLyric(text, wDp, hDp, density, lyricColor, glow, textScale))
                }
                val cardUpdates = cardIds.map { id ->
                    val (wDp, hDp) = widgetSizeDp(manager.getAppWidgetOptions(id), 300, 140, minW = 120, minH = 72)
                    val bmp = LiquidGlassRenderer.stackedGlowingLyrics(
                        prevLine = prev,
                        currentLine = text,
                        nextLine = next,
                        widthPx = ((wDp - 32).coerceAtLeast(120) * density).toInt(),
                        heightPx = ((hDp - 20).coerceAtLeast(64) * density).toInt(),
                        density = density,
                        colorRgb = lyricColor,
                        glowIntensity = glow,
                        textScale = textScale,
                    )
                    Triple(id, R.layout.widget_liquid_glass_lyrics_card, bmp)
                }

                if (!isActive) return@launch
                val nextSlot = if (animate) 1 - lyricSlot else 0
                lyricSlot = nextSlot

                fun pushLyricsUpdate(id: Int, layout: Int, bitmap: Bitmap) {
                    val views = RemoteViews(app.packageName, layout)
                    if (animate) {
                        views.setViewVisibility(R.id.lg_lyrics_bar_flipper, View.VISIBLE)
                        views.setViewVisibility(R.id.lg_lyrics_bar_static, View.GONE)
                        views.setImageViewBitmap(if (nextSlot == 0) R.id.lg_lyrics_bar_a else R.id.lg_lyrics_bar_b, bitmap)
                        // Explicit setDisplayedChild (instead of relative showNext) guarantees the
                        // shown child always matches the newly written bitmap, preventing parity
                        // inversion that skips every other line after a re-inflate or dropped update.
                        views.setDisplayedChild(R.id.lg_lyrics_bar_flipper, nextSlot)
                    } else {
                        views.setViewVisibility(R.id.lg_lyrics_bar_flipper, View.GONE)
                        views.setViewVisibility(R.id.lg_lyrics_bar_static, View.VISIBLE)
                        views.setImageViewBitmap(R.id.lg_lyrics_bar_static, bitmap)
                    }
                    runCatching { manager.partiallyUpdateAppWidget(id, views) }
                }

                barUpdates.forEach { (id, layout, bmp) -> pushLyricsUpdate(id, layout, bmp) }
                miniUpdates.forEach { (id, layout, bmp) -> pushLyricsUpdate(id, layout, bmp) }
                cardUpdates.forEach { (id, layout, bmp) -> pushLyricsUpdate(id, layout, bmp) }
            }
        }

        fun refresh(context: Context) {
            val app = context.applicationContext
            val manager = AppWidgetManager.getInstance(app)

            val cardIds = manager.getAppWidgetIds(ComponentName(app, LiquidGlassWidget::class.java))
            val tileIds = manager.getAppWidgetIds(ComponentName(app, Tile::class.java))
            val minIds = manager.getAppWidgetIds(ComponentName(app, Minimal::class.java))
            val lyricsIds = manager.getAppWidgetIds(ComponentName(app, Lyrics::class.java))
            val lyricsCardIds = manager.getAppWidgetIds(ComponentName(app, LyricsCard::class.java))
            val lyricsMiniIds = manager.getAppWidgetIds(ComponentName(app, LyricsMini::class.java))
            val frameIds = manager.getAppWidgetIds(ComponentName(app, Frame::class.java))
            val waveIds = manager.getAppWidgetIds(ComponentName(app, Waveform::class.java))
            val podIds = manager.getAppWidgetIds(ComponentName(app, RetroPod::class.java))
            val bentoIds = manager.getAppWidgetIds(ComponentName(app, Bento::class.java))
            val vinylIds = manager.getAppWidgetIds(ComponentName(app, Vinyl::class.java))
            val vinylSleeveIds = manager.getAppWidgetIds(ComponentName(app, VinylSleeve::class.java))
            val vinylSquareIds = manager.getAppWidgetIds(ComponentName(app, VinylSquare::class.java))
            val vinylCardIds = manager.getAppWidgetIds(ComponentName(app, VinylCard::class.java))
            val vinylMiniIds = manager.getAppWidgetIds(ComponentName(app, VinylMini::class.java))
            val discIds = manager.getAppWidgetIds(ComponentName(app, Disc::class.java))

            val total = cardIds.size + tileIds.size + minIds.size + lyricsIds.size +
                lyricsCardIds.size + lyricsMiniIds.size + frameIds.size + waveIds.size +
                podIds.size + bentoIds.size + vinylIds.size + vinylSleeveIds.size +
                vinylSquareIds.size + vinylCardIds.size + vinylMiniIds.size + discIds.size
            if (total == 0) return

            lyricJob?.cancel()
            drawing?.cancel()
            drawing = scope.launch {
                val now = stored(app)
                val prefs = (app as SquareApplication).preferences
                val density = app.resources.displayMetrics.density
                val cover = resolveCover(app, now)
                if (cover == null && !now?.artworkUri.isNullOrBlank()) {
                    scheduleCoverRetry(app, now!!.artworkUri!!)
                }
                val sp = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                val currLyric = lastCurrLyric ?: sp.getString("lyric", null)
                val prevLyric = lastPrevLyric ?: sp.getString("lyricPrev", null)
                val nextLyric = lastNextLyric ?: sp.getString("lyricNext", null)

                cardIds.forEach { id ->
                    runCatching { manager.updateAppWidget(id, buildPlayer(app, manager.getAppWidgetOptions(id), now, cover, prefs, density, forceNoCircles = false)) }
                }
                tileIds.forEach { id ->
                    runCatching { manager.updateAppWidget(id, buildPlayer(app, manager.getAppWidgetOptions(id), now, cover, prefs, density, forceNoCircles = false)) }
                }
                minIds.forEach { id ->
                    runCatching { manager.updateAppWidget(id, buildPlayer(app, manager.getAppWidgetOptions(id), now, cover, prefs, density, forceNoCircles = true)) }
                }
                lyricsIds.forEach { id ->
                    runCatching { manager.updateAppWidget(id, buildLyricsWidget(app, manager.getAppWidgetOptions(id), R.layout.widget_liquid_glass_lyrics, now, prevLyric, currLyric, nextLyric, cover, prefs, density, stacked = false)) }
                }
                lyricsMiniIds.forEach { id ->
                    runCatching { manager.updateAppWidget(id, buildLyricsWidget(app, manager.getAppWidgetOptions(id), R.layout.widget_liquid_glass_lyrics_mini, now, prevLyric, currLyric, nextLyric, cover, prefs, density, stacked = false)) }
                }
                lyricsCardIds.forEach { id ->
                    runCatching { manager.updateAppWidget(id, buildLyricsWidget(app, manager.getAppWidgetOptions(id), R.layout.widget_liquid_glass_lyrics_card, now, prevLyric, currLyric, nextLyric, cover, prefs, density, stacked = true)) }
                }
                frameIds.forEach { id ->
                    runCatching { manager.updateAppWidget(id, buildFrame(app, manager.getAppWidgetOptions(id), now, cover, prefs, density)) }
                }
                waveIds.forEach { id ->
                    runCatching { manager.updateAppWidget(id, buildWaveform(app, manager.getAppWidgetOptions(id), now, cover, prefs, density)) }
                }
                podIds.forEach { id ->
                    runCatching { manager.updateAppWidget(id, buildRetroPod(app, manager.getAppWidgetOptions(id), now, cover, prefs, density)) }
                }
                bentoIds.forEach { id ->
                    runCatching { manager.updateAppWidget(id, buildBento(app, manager.getAppWidgetOptions(id), now, cover, prefs, density)) }
                }
                vinylIds.forEach { id ->
                    runCatching { manager.updateAppWidget(id, buildVinyl(app, manager.getAppWidgetOptions(id), now, cover, prefs, density)) }
                }
                vinylSleeveIds.forEach { id ->
                    runCatching { manager.updateAppWidget(id, buildVinylSleeve(app, manager.getAppWidgetOptions(id), now, cover, prefs, density)) }
                }
                vinylSquareIds.forEach { id ->
                    runCatching { manager.updateAppWidget(id, buildVinylSquare(app, manager.getAppWidgetOptions(id), now, cover, prefs, density)) }
                }
                vinylCardIds.forEach { id ->
                    runCatching { manager.updateAppWidget(id, buildVinylCard(app, manager.getAppWidgetOptions(id), now, cover, prefs, density)) }
                }
                vinylMiniIds.forEach { id ->
                    runCatching { manager.updateAppWidget(id, buildVinylMini(app, manager.getAppWidgetOptions(id), now, cover, prefs, density)) }
                }
                discIds.forEach { id ->
                    runCatching { manager.updateAppWidget(id, buildDisc(app, manager.getAppWidgetOptions(id), now, cover, prefs, density)) }
                }
            }
        }

        private fun stored(context: Context): NowPlaying? {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val title = prefs.getString("title", null)?.takeIf { it.isNotBlank() } ?: return null
            val current = last
            val mediaId = prefs.getString("mediaId", null)
            return NowPlaying(
                mediaId = mediaId,
                title = title,
                artist = prefs.getString("artist", "").orEmpty(),
                artworkUri = prefs.getString("artwork", null) ?: current?.takeIf { it.mediaId == mediaId }?.artworkUri,
                artworkData = current?.takeIf { it.mediaId == mediaId }?.artworkData,
                playing = current?.playing ?: prefs.getBoolean("playing", false),
                positionMs = prefs.getLong("positionMs", 0L),
                durationMs = prefs.getLong("durationMs", 0L),
                shuffle = prefs.getBoolean("shuffle", false),
                liked = prefs.getBoolean("liked", false),
                canLike = prefs.getBoolean("canLike", false),
            )
        }

        private suspend fun resolveCover(context: Context, now: NowPlaying?): Bitmap? {
            val uri = now?.artworkUri?.takeIf { it.isNotBlank() }
            if (uri != null) {
                loadCachedCover(context, uri)?.let { return it }
            }
            val bytes = now?.artworkData ?: return null
            val key = "__bytes_${now.mediaId.orEmpty()}_${bytes.size}"
            synchronized(coverLru) {
                coverLru[key]?.takeIf { !it.isRecycled }?.let { return it }
            }
            val decoded = runCatching {
                android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull()
            if (decoded != null) {
                synchronized(coverLru) { coverLru[key] = decoded }
            }
            return decoded
        }

        private fun scheduleCoverRetry(app: Context, uri: String) {
            val attempt = if (uri == lastRetryUri) lastRetryCount else 0
            if (attempt >= 2) return
            lastRetryUri = uri
            lastRetryCount = attempt + 1
            val waitMs = if (attempt == 0) 1_200L else 3_500L
            coverRetryJob?.cancel()
            coverRetryJob = scope.launch {
                delay(waitMs)
                if (stored(app)?.artworkUri == uri) {
                    refresh(app)
                }
            }
        }

        private suspend fun loadCachedCover(context: Context, uri: String): Bitmap? {
            synchronized(coverLru) {
                coverLru[uri]?.takeIf { !it.isRecycled }?.let { return it }
            }
            val loaded = runCatching {
                val result = context.imageLoader.execute(
                    ImageRequest.Builder(context)
                        .data(uri)
                        .size(512)
                        .bitmapConfig(Bitmap.Config.ARGB_8888)
                        .allowHardware(false)
                        .build(),
                )
                (result as? SuccessResult)?.drawable?.toBitmap(config = Bitmap.Config.ARGB_8888)
            }.getOrNull()
            if (loaded != null && loaded.width > 0 && loaded.height > 0) {
                synchronized(coverLru) { coverLru[uri] = loaded }
                if (uri == lastRetryUri) lastRetryCount = 0
                return loaded
            }
            return null
        }

        private fun resolveLyricColorRgb(prefs: PreferencesStore, cover: Bitmap?, artKey: String?): Int =
            when (prefs.widgetLyricColorMode.value) {
                PreferencesStore.WidgetLyricColorMode.WHITE -> 0xFFFFFF
                PreferencesStore.WidgetLyricColorMode.DYNAMIC -> {
                    if (cover == null) 0xFFFFFF
                    else LiquidGlassOptics.luminousLyricColor(LiquidGlassRenderer.accentsFor(cover, artKey).primaryRgb)
                }
                PreferencesStore.WidgetLyricColorMode.CUSTOM -> prefs.widgetLyricCustomColor.value and 0xFFFFFF
                PreferencesStore.WidgetLyricColorMode.APP -> when (prefs.lyricsColorMode.value) {
                    PreferencesStore.LyricsColorMode.WHITE -> 0xFFFFFF
                    PreferencesStore.LyricsColorMode.DYNAMIC -> {
                        if (cover == null) 0xFFFFFF
                        else LiquidGlassOptics.luminousLyricColor(LiquidGlassRenderer.accentsFor(cover, artKey).primaryRgb)
                    }
                    PreferencesStore.LyricsColorMode.CUSTOM -> prefs.lyricsCustomColor.value and 0xFFFFFF
                }
            }

        private fun styleFrom(prefs: PreferencesStore) = LiquidGlassRenderer.StyleConfig(
            tintOpacity = prefs.widgetTintOpacity.value,
            rimIntensity = prefs.widgetRimIntensity.value,
            dispersion = prefs.widgetDispersion.value,
            cornerRadiusDp = prefs.widgetCornerRadiusDp.value,
            lyricGlow = prefs.widgetLyricGlow.value,
        )

        private fun renderPanel(
            now: NowPlaying?,
            cover: Bitmap?,
            widthDp: Int,
            heightDp: Int,
            density: Float,
            style: LiquidGlassRenderer.StyleConfig,
            pillClamp: Boolean = false,
        ): Bitmap {
            val scale = min(density, MAX_PANEL_PX / maxOf(widthDp, heightDp).toFloat())
            val w = (widthDp * scale).toInt().coerceAtLeast(64)
            val h = (heightDp * scale).toInt().coerceAtLeast(36)
            val r = if (pillClamp) min(style.cornerRadiusDp * scale, h * 0.5f) else style.cornerRadiusDp * scale
            return LiquidGlassRenderer.panel(now?.artworkUri, cover, w, h, r, scale, style)
        }

        /**
         * Resolves the real allocated portrait cell dimensions (dp).
         * Prefers [AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT] when reported > 0
         * (with a conservative ceiling vs MAX_HEIGHT) so bottom controls never overflow
         * and get sheared flat at the panel padding edge.
         */
        private fun widgetSizeDp(
            options: Bundle,
            defaultW: Int,
            defaultH: Int,
            minW: Int = 80,
            minH: Int = 40,
        ): Pair<Int, Int> {
            val rawW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
            val rawMinH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
            val rawMaxH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)
            val w = (if (rawW > 0) rawW else defaultW).coerceAtLeast(minW)
            val h = when {
                rawMinH > 0 && rawMaxH > 0 -> min(rawMaxH, (rawMinH * 1.15f).toInt().coerceAtLeast(rawMinH))
                rawMinH > 0 -> rawMinH
                rawMaxH > 0 -> rawMaxH
                else -> defaultH
            }.coerceAtLeast(minH)
            return w to h
        }

        private fun setSquareDp(views: RemoteViews, id: Int, sizeDp: Float) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                views.setViewLayoutWidth(id, sizeDp, TypedValue.COMPLEX_UNIT_DIP)
                views.setViewLayoutHeight(id, sizeDp, TypedValue.COMPLEX_UNIT_DIP)
            }
        }

        private fun setHeightDp(views: RemoteViews, id: Int, hDp: Float) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                views.setViewLayoutHeight(id, hDp, TypedValue.COMPLEX_UNIT_DIP)
            }
        }

        private fun setUniformPaddingDp(views: RemoteViews, id: Int, padDp: Float, density: Float) {
            val px = (padDp * density).toInt().coerceAtLeast(0)
            views.setViewPadding(id, px, px, px, px)
        }

        private fun renderFullLyric(
            text: String,
            widthDp: Int,
            heightDp: Int,
            density: Float,
            colorRgb: Int,
            glow: Float,
            textScale: Float = 1.0f,
        ): Bitmap = LiquidGlassRenderer.fullGlowingLyric(
            text = text,
            widthPx = ((widthDp - 28).coerceAtLeast(100) * density).toInt(),
            heightPx = ((heightDp - 12).coerceAtLeast(32) * density).toInt(),
            maxTextSizePx = 17.5f * density,
            minTextSizePx = 8.5f * density,
            colorRgb = colorRgb,
            glowIntensity = glow,
            textScale = textScale,
        )

        private fun bindTitleArtist(
            context: Context,
            views: RemoteViews,
            now: NowPlaying?,
            titleSp: Float = 16f,
            artistSp: Float = 12.5f,
            textScale: Float = 1.0f,
        ) {
            val ts = textScale.coerceIn(0.65f, 1.45f)
            views.setTextViewText(R.id.lg_title, now?.title ?: context.getString(R.string.widget_nothing_playing))
            views.setTextViewTextSize(R.id.lg_title, TypedValue.COMPLEX_UNIT_SP, titleSp * ts)
            val artist = now?.artist.orEmpty()
            if (artist.isBlank()) {
                views.setTextViewText(R.id.lg_artist, context.getString(R.string.app_name))
                views.setViewVisibility(R.id.lg_artist, if (now == null) View.VISIBLE else View.GONE)
            } else {
                views.setTextViewText(R.id.lg_artist, artist)
                views.setViewVisibility(R.id.lg_artist, View.VISIBLE)
            }
            views.setTextViewTextSize(R.id.lg_artist, TypedValue.COMPLEX_UNIT_SP, artistSp * ts)
        }

        private fun bindCover(
            views: RemoteViews,
            now: NowPlaying?,
            cover: Bitmap?,
            sizeDp: Int,
            radiusDp: Float,
            density: Float,
            showCover: Boolean,
            resizeView: Boolean = false,
        ) {
            views.setViewVisibility(R.id.lg_cover, if (showCover) View.VISIBLE else View.GONE)
            if (!showCover) return
            if (resizeView) setSquareDp(views, R.id.lg_cover, sizeDp.toFloat())
            if (cover != null) {
                views.setImageViewBitmap(
                    R.id.lg_cover,
                    LiquidGlassRenderer.roundedCover(
                        now?.artworkUri,
                        cover,
                        (sizeDp * density).toInt().coerceAtLeast(36),
                        radiusDp * density,
                        density,
                    ),
                )
            } else {
                views.setImageViewResource(R.id.lg_cover, R.drawable.liquid_glass_cover_placeholder)
            }
        }

        /** Core resizable player widget (`4×2`, `2×2`, `5×1` strip, and `Minimal` without circles). */
        private fun buildPlayer(
            context: Context,
            options: Bundle,
            now: NowPlaying?,
            cover: Bitmap?,
            prefs: PreferencesStore,
            density: Float,
            forceNoCircles: Boolean,
        ): RemoteViews {
            val (width, height) = widgetSizeDp(options, 300, 140, minW = 100, minH = 40)
            val isStrip = height < STRIP_MAX_HEIGHT_DP || (height < 106 && width >= (height * 1.45f).toInt())
            val isCard = !isStrip && width >= WIDE_WIDTH_DP
            val layout = when {
                isStrip -> R.layout.widget_liquid_glass_strip
                isCard -> R.layout.widget_liquid_glass_card
                else -> R.layout.widget_liquid_glass_tile
            }
            val views = RemoteViews(context.packageName, layout)
            val style = styleFrom(prefs)
            val ts = prefs.widgetTextScale.value.coerceIn(0.65f, 1.45f)
            views.setImageViewBitmap(R.id.lg_glass, renderPanel(now, cover, width, height, density, style, pillClamp = isStrip))

            val showShuffle = prefs.widgetShowShuffle.value
            val showSkip = prefs.widgetShowSkip.value
            val showLyricsBtn = prefs.widgetShowOpenLyrics.value
            val showCover = prefs.widgetShowCover.value

            val coverDp: Int
            val smallDp: Float
            val navDp: Float
            val playDp: Float
            val titleSp: Float
            val artistSp: Float

            if (isStrip) {
                titleSp = (height * 0.22f).coerceIn(11f, 14.5f)
                artistSp = (titleSp * 0.79f).coerceIn(9f, 11.5f)
                coverDp = (height - 14).coerceIn(28, 52)
                val btnMaxH = (height - 12f).coerceAtLeast(24f)
                val btnBudgetW = width - (if (showCover) coverDp + 22f else 14f) - 70f
                val count = 1 + (if (showShuffle) 1 else 0) + (if (showSkip) 2 else 0) + (if (showLyricsBtn) 1 else 0)
                val slotW = (btnBudgetW / max(1, count)).coerceAtLeast(22f)
                playDp = min(btnMaxH, min(slotW * 1.05f, 40f)).coerceIn(22f, 40f)
                navDp = (playDp * 0.88f).coerceIn(20f, 35f)
                smallDp = (playDp * 0.82f).coerceIn(19f, 32f)
            } else if (isCard) {
                titleSp = if (height < 118 || width < 260) 14.5f else 17f
                artistSp = (titleSp * 0.76f).coerceIn(10f, 13.5f)
                coverDp = min(height - 26, (width * 0.34f).toInt()).coerceIn(52, 128)
                val rightW = (width - 28f - (if (showCover) coverDp + 14f else 0f)).coerceAtLeast(110f)
                val estLines = if ((now?.title?.length ?: 0) > 18) 2 else 1
                val textH = (titleSp * 1.22f * estLines + artistSp * 1.2f + 4f) * ts
                val availBtnH = (height - 34f - textH).coerceAtLeast(28f)
                val count = 1 + (if (showShuffle) 1 else 0) + (if (showSkip) 2 else 0) + (if (showLyricsBtn) 1 else 0)
                val slotW = rightW / max(1, count)
                playDp = min(availBtnH, min(slotW * 0.96f, 48f)).coerceIn(28f, 48f)
                navDp = (playDp * 0.84f).coerceIn(24f, 40f)
                smallDp = (playDp * 0.75f).coerceIn(22f, 35f)
            } else {
                // Tight 2x2 / narrow portrait tile: budget every vertical dp strictly so
                // neither the cover nor the bottom controls ever shear off at paddingBottom.
                titleSp = if (height < 155 || width < 150) 11.5f else 13f
                artistSp = (titleSp * 0.84f).coerceIn(9.2f, 11f)
                val estLines = if ((now?.title?.length ?: 0) > 12) 2 else 1
                val textH = (titleSp * 1.18f * estLines + artistSp * 1.15f + 2f) * ts
                val availV = (height - 20f - textH).coerceAtLeast(54f)
                playDp = min(width * 0.27f, availV * 0.40f).coerceIn(25f, 44f)
                navDp = (playDp * 0.84f).coerceIn(21f, 37f)
                val coverBudgetH = (availV - playDp - 5f).coerceAtLeast(30f)
                val sideStackCount = (if (showShuffle) 1 else 0) + (if (showLyricsBtn) 1 else 0)
                val sideCap = if (sideStackCount >= 2) (coverBudgetH - 4f) * 0.5f else coverBudgetH
                smallDp = min(playDp * 0.74f, sideCap).coerceIn(15f, 32f)
                val sideStackH = if (sideStackCount >= 2) smallDp * 2f + 4f else if (sideStackCount == 1) smallDp else 0f
                val maxCoverW = (width - 20f - (if (sideStackCount > 0) smallDp + 8f else 0f)).coerceAtLeast(30f)
                coverDp = min(coverBudgetH, maxCoverW).coerceAtLeast(min(coverBudgetH, sideStackH)).toInt().coerceIn(30, 108)
            }

            bindTitleArtist(context, views, now, titleSp = titleSp, artistSp = artistSp, textScale = ts)
            val coverRad = (style.cornerRadiusDp * if (isCard) 0.68f else 0.54f).coerceIn(8f, 22f)
            bindCover(views, now, cover, coverDp, coverRad, density, showCover, resizeView = true)
            views.setOnClickPendingIntent(R.id.lg_cover, openApp(context))
            views.setOnClickPendingIntent(R.id.lg_now, openApp(context))

            // Dynamically size button containers/discs/paddings for the resolved aspect ratio.
            // Never override 0dp weighted widths on Tile/Card bottom rows — only their heights!
            val padSmall = smallDp * 0.25f
            val padNav = navDp * 0.26f
            val padPlay = playDp * 0.27f
            if (isStrip) {
                setSquareDp(views, R.id.lg_wrap_shuffle, smallDp)
                setSquareDp(views, R.id.lg_wrap_lyrics, smallDp)
                setSquareDp(views, R.id.lg_wrap_prev, navDp)
                setSquareDp(views, R.id.lg_wrap_play, playDp)
                setSquareDp(views, R.id.lg_wrap_next, navDp)
            } else if (isCard) {
                setHeightDp(views, R.id.lg_wrap_shuffle, smallDp)
                setHeightDp(views, R.id.lg_wrap_lyrics, smallDp)
                setHeightDp(views, R.id.lg_wrap_prev, navDp)
                setHeightDp(views, R.id.lg_wrap_play, playDp)
                setHeightDp(views, R.id.lg_wrap_next, navDp)
                listOf(R.id.lg_btn_shuffle_bg, R.id.lg_shuffle, R.id.lg_btn_lyrics_bg, R.id.lg_open_lyrics).forEach { setSquareDp(views, it, smallDp) }
                listOf(R.id.lg_btn_prev_bg, R.id.lg_previous, R.id.lg_btn_next_bg, R.id.lg_next).forEach { setSquareDp(views, it, navDp) }
                listOf(R.id.lg_btn_play_bg, R.id.lg_toggle).forEach { setSquareDp(views, it, playDp) }
            } else {
                setSquareDp(views, R.id.lg_wrap_shuffle, smallDp)
                setSquareDp(views, R.id.lg_wrap_lyrics, smallDp)
                setHeightDp(views, R.id.lg_wrap_prev, navDp)
                setHeightDp(views, R.id.lg_wrap_play, playDp)
                setHeightDp(views, R.id.lg_wrap_next, navDp)
                listOf(R.id.lg_btn_prev_bg, R.id.lg_previous, R.id.lg_btn_next_bg, R.id.lg_next).forEach { setSquareDp(views, it, navDp) }
                listOf(R.id.lg_btn_play_bg, R.id.lg_toggle).forEach { setSquareDp(views, it, playDp) }
            }
            setUniformPaddingDp(views, R.id.lg_shuffle, padSmall, density)
            setUniformPaddingDp(views, R.id.lg_open_lyrics, padSmall, density)
            setUniformPaddingDp(views, R.id.lg_previous, padNav, density)
            setUniformPaddingDp(views, R.id.lg_next, padNav, density)
            setUniformPaddingDp(views, R.id.lg_toggle, padPlay, density)

            val showCircles = !forceNoCircles && prefs.widgetButtonCircles.value
            val shuffle = now?.shuffle == true
            val discSmallPx = (smallDp * density).toInt().coerceAtLeast(32)
            val discNavPx = (navDp * density).toInt().coerceAtLeast(36)
            val discPlayPx = (playDp * density).toInt().coerceAtLeast(40)

            if (showCircles) {
                val discNav = LiquidGlassRenderer.glassButtonDisc(discNavPx, style.rimIntensity, style.dispersion)
                val discPlay = LiquidGlassRenderer.glassButtonDisc(discPlayPx, style.rimIntensity, style.dispersion, primary = true)
                val discSmallIdle = LiquidGlassRenderer.glassButtonDisc(discSmallPx, style.rimIntensity, style.dispersion)
                val discSmallActive = LiquidGlassRenderer.glassButtonDisc(discSmallPx, style.rimIntensity, style.dispersion, active = true)
                views.setViewVisibility(R.id.lg_btn_prev_bg, View.VISIBLE)
                views.setViewVisibility(R.id.lg_btn_next_bg, View.VISIBLE)
                views.setViewVisibility(R.id.lg_btn_play_bg, View.VISIBLE)
                views.setViewVisibility(R.id.lg_btn_shuffle_bg, View.VISIBLE)
                views.setViewVisibility(R.id.lg_btn_lyrics_bg, View.VISIBLE)
                views.setImageViewBitmap(R.id.lg_btn_prev_bg, discNav)
                views.setImageViewBitmap(R.id.lg_btn_next_bg, discNav)
                views.setImageViewBitmap(R.id.lg_btn_play_bg, discPlay)
                views.setImageViewBitmap(R.id.lg_btn_shuffle_bg, if (shuffle) discSmallActive else discSmallIdle)
                views.setImageViewBitmap(R.id.lg_btn_lyrics_bg, discSmallIdle)
            } else {
                views.setViewVisibility(R.id.lg_btn_prev_bg, View.GONE)
                views.setViewVisibility(R.id.lg_btn_next_bg, View.GONE)
                views.setViewVisibility(R.id.lg_btn_play_bg, View.GONE)
                views.setViewVisibility(R.id.lg_btn_shuffle_bg, View.GONE)
                views.setViewVisibility(R.id.lg_btn_lyrics_bg, View.GONE)
            }

            // Button visibility & placement customization.
            views.setViewVisibility(R.id.lg_wrap_shuffle, if (showShuffle) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.lg_wrap_prev, if (showSkip) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.lg_wrap_next, if (showSkip) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.lg_wrap_lyrics, if (showLyricsBtn) View.VISIBLE else View.GONE)
            if (isCard) {
                val gravity = when (prefs.widgetButtonPlacement.value) {
                    PreferencesStore.WidgetButtonPlacement.RIGHT_CLUSTER -> android.view.Gravity.END or android.view.Gravity.CENTER_VERTICAL
                    else -> android.view.Gravity.CENTER_VERTICAL
                }
                views.setInt(R.id.lg_controls_row, "setGravity", gravity)
            }

            val playing = now?.playing == true
            views.setImageViewResource(R.id.lg_toggle, if (playing) R.drawable.ic_pip_pause else R.drawable.ic_pip_play)
            views.setContentDescription(R.id.lg_toggle, context.getString(if (playing) R.string.pause else R.string.play))
            views.setInt(R.id.lg_toggle, "setColorFilter", COLOR_ICON_ACTIVE)
            views.setInt(R.id.lg_previous, "setColorFilter", COLOR_ICON_ACTIVE)
            views.setInt(R.id.lg_next, "setColorFilter", COLOR_ICON_ACTIVE)
            views.setInt(R.id.lg_shuffle, "setColorFilter", if (shuffle) COLOR_ICON_ACTIVE else COLOR_ICON_DIM)
            views.setInt(R.id.lg_open_lyrics, "setColorFilter", COLOR_ICON_ACTIVE)

            views.setOnClickPendingIntent(R.id.lg_toggle, control(context, ACTION_TOGGLE))
            views.setOnClickPendingIntent(R.id.lg_previous, control(context, ACTION_PREVIOUS))
            views.setOnClickPendingIntent(R.id.lg_next, control(context, ACTION_NEXT))
            views.setOnClickPendingIntent(R.id.lg_shuffle, control(context, ACTION_SHUFFLE))
            views.setOnClickPendingIntent(R.id.lg_open_lyrics, openLyrics(context))
            return views
        }

        private fun buildLyricsWidget(
            context: Context,
            options: Bundle,
            layout: Int,
            now: NowPlaying?,
            prevLyric: String?,
            currLyric: String?,
            nextLyric: String?,
            cover: Bitmap?,
            prefs: PreferencesStore,
            density: Float,
            stacked: Boolean,
        ): RemoteViews {
            val (width, height) = widgetSizeDp(options, 320, if (stacked) 140 else 64, minW = 90, minH = 40)
            val views = RemoteViews(context.packageName, layout)
            val style = styleFrom(prefs)
            val textScale = prefs.widgetTextScale.value
            views.setImageViewBitmap(
                R.id.lg_glass,
                renderPanel(now, cover, width, height, density, style, pillClamp = layout == R.layout.widget_liquid_glass_lyrics),
            )

            val showLyrics = prefs.widgetShowLyrics.value
            val displayText = when {
                !showLyrics -> now?.title ?: context.getString(R.string.widget_nothing_playing)
                !currLyric.isNullOrBlank() -> currLyric
                now != null -> now.title
                else -> context.getString(R.string.widget_nothing_playing)
            }
            val colorRgb = resolveLyricColorRgb(prefs, cover, now?.artworkUri)
            val bitmap = if (stacked) {
                LiquidGlassRenderer.stackedGlowingLyrics(
                    prevLine = if (showLyrics) prevLyric else null,
                    currentLine = displayText,
                    nextLine = if (showLyrics) nextLyric else null,
                    widthPx = ((width - 32).coerceAtLeast(120) * density).toInt(),
                    heightPx = ((height - 20).coerceAtLeast(64) * density).toInt(),
                    density = density,
                    colorRgb = colorRgb,
                    glowIntensity = style.lyricGlow,
                    textScale = textScale,
                )
            } else {
                renderFullLyric(displayText, width, height, density, colorRgb, style.lyricGlow, textScale)
            }

            if (prefs.widgetLyricAnimate.value) {
                views.setViewVisibility(R.id.lg_lyrics_bar_flipper, View.VISIBLE)
                views.setViewVisibility(R.id.lg_lyrics_bar_static, View.GONE)
                views.setImageViewBitmap(if (lyricSlot == 0) R.id.lg_lyrics_bar_a else R.id.lg_lyrics_bar_b, bitmap)
                views.setDisplayedChild(R.id.lg_lyrics_bar_flipper, lyricSlot)
            } else {
                views.setViewVisibility(R.id.lg_lyrics_bar_flipper, View.GONE)
                views.setViewVisibility(R.id.lg_lyrics_bar_static, View.VISIBLE)
                views.setImageViewBitmap(R.id.lg_lyrics_bar_static, bitmap)
            }
            views.setOnClickPendingIntent(R.id.lg_lyrics_bar_tap, openLyrics(context))
            return views
        }

        private fun buildFrame(
            context: Context,
            options: Bundle,
            now: NowPlaying?,
            cover: Bitmap?,
            prefs: PreferencesStore,
            density: Float,
        ): RemoteViews {
            val (width, height) = widgetSizeDp(options, 300, 140, minW = 110, minH = 70)
            val views = RemoteViews(context.packageName, R.layout.widget_liquid_glass_frame)
            val style = styleFrom(prefs)
            val ts = prefs.widgetTextScale.value
            views.setImageViewBitmap(R.id.lg_glass, renderPanel(now, cover, width, height, density, style))
            if (cover != null) {
                val scale = min(density, 440f / maxOf(width, height).toFloat())
                views.setImageViewBitmap(
                    R.id.lg_frame_art,
                    LiquidGlassRenderer.wideCover(
                        cover,
                        ((width - 18).coerceAtLeast(60) * scale).toInt(),
                        ((height - 29).coerceAtLeast(48) * scale).toInt(),
                        (style.cornerRadiusDp * 0.72f).coerceIn(10f, 22f) * scale,
                    ),
                )
            } else {
                views.setImageViewResource(R.id.lg_frame_art, R.drawable.liquid_glass_cover_placeholder)
            }
            bindTitleArtist(context, views, now, titleSp = if (width < 200) 13.5f else 15.5f, artistSp = if (width < 200) 10.5f else 12f, textScale = ts)
            views.setOnClickPendingIntent(R.id.lg_frame_art, openApp(context))
            views.setOnClickPendingIntent(R.id.lg_now, openApp(context))

            val discNav = LiquidGlassRenderer.glassButtonDisc((36 * density).toInt(), style.rimIntensity, style.dispersion)
            val discPlay = LiquidGlassRenderer.glassButtonDisc((48 * density).toInt(), style.rimIntensity, style.dispersion, primary = true)
            val liked = now?.liked == true
            val discLike = LiquidGlassRenderer.glassButtonDisc((30 * density).toInt(), style.rimIntensity, style.dispersion, active = liked)
            views.setImageViewBitmap(R.id.lg_btn_prev_bg, discNav)
            views.setImageViewBitmap(R.id.lg_btn_play_bg, discPlay)
            views.setImageViewBitmap(R.id.lg_btn_next_bg, discNav)
            views.setImageViewBitmap(R.id.lg_btn_like_bg, discLike)

            val playing = now?.playing == true
            views.setImageViewResource(R.id.lg_toggle, if (playing) R.drawable.ic_pip_pause else R.drawable.ic_pip_play)
            views.setImageViewResource(R.id.lg_like, if (liked) R.drawable.ic_heart_filled else R.drawable.ic_heart_outline)
            views.setInt(R.id.lg_like, "setColorFilter", if (liked) Color.rgb(0xFF, 0x5E, 0x7D) else COLOR_ICON_ACTIVE)
            views.setOnClickPendingIntent(R.id.lg_previous, control(context, ACTION_PREVIOUS))
            views.setOnClickPendingIntent(R.id.lg_toggle, control(context, ACTION_TOGGLE))
            views.setOnClickPendingIntent(R.id.lg_next, control(context, ACTION_NEXT))
            views.setOnClickPendingIntent(R.id.lg_like, control(context, ACTION_LIKE))
            return views
        }

        private fun buildWaveform(
            context: Context,
            options: Bundle,
            now: NowPlaying?,
            cover: Bitmap?,
            prefs: PreferencesStore,
            density: Float,
        ): RemoteViews {
            val (width, height) = widgetSizeDp(options, 300, 140, minW = 160, minH = 70)
            val views = RemoteViews(context.packageName, R.layout.widget_liquid_glass_waveform)
            val style = styleFrom(prefs)
            val ts = prefs.widgetTextScale.value
            views.setImageViewBitmap(R.id.lg_glass, renderPanel(now, cover, width, height, density, style))
            val coverDp = min(height - 28, (width * 0.30f).toInt()).coerceIn(54, 108)
            bindTitleArtist(context, views, now, titleSp = if (height < 120) 13.5f else 15.5f, artistSp = if (height < 120) 10.5f else 12f, textScale = ts)
            bindCover(views, now, cover, coverDp, (style.cornerRadiusDp * 0.65f).coerceIn(10f, 22f), density, prefs.widgetShowCover.value, resizeView = true)
            views.setOnClickPendingIntent(R.id.lg_cover, openApp(context))
            views.setOnClickPendingIntent(R.id.lg_now, openApp(context))

            val discNav = LiquidGlassRenderer.glassButtonDisc((32 * density).toInt(), style.rimIntensity, style.dispersion)
            val discPlay = LiquidGlassRenderer.glassButtonDisc((40 * density).toInt(), style.rimIntensity, style.dispersion, primary = true)
            views.setImageViewBitmap(R.id.lg_btn_prev_bg, discNav)
            views.setImageViewBitmap(R.id.lg_btn_next_bg, discNav)
            views.setImageViewBitmap(R.id.lg_btn_play_bg, discPlay)

            val pos = now?.positionMs ?: 0L
            val dur = now?.durationMs ?: 0L
            val ratio = LiquidGlassOptics.progressRatio(pos, dur)
            val seed = ((now?.title.orEmpty()).hashCode() and 0x7FFF) % 97
            views.setImageViewBitmap(
                R.id.lg_waveform,
                LiquidGlassRenderer.waveformBar(((width - coverDp - 98).coerceAtLeast(60) * density).toInt(), (22 * density).toInt(), ratio, density, seed),
            )
            views.setTextViewText(R.id.lg_elapsed, LiquidGlassOptics.formatTimestamp(pos))
            views.setTextViewText(R.id.lg_duration, LiquidGlassOptics.formatTimestamp(dur))
            views.setTextViewTextSize(R.id.lg_elapsed, TypedValue.COMPLEX_UNIT_SP, 9.5f * ts.coerceIn(0.65f, 1.45f))
            views.setTextViewTextSize(R.id.lg_duration, TypedValue.COMPLEX_UNIT_SP, 9.5f * ts.coerceIn(0.65f, 1.45f))

            val playing = now?.playing == true
            val shuffle = now?.shuffle == true
            views.setImageViewResource(R.id.lg_toggle, if (playing) R.drawable.ic_pip_pause else R.drawable.ic_pip_play)
            views.setInt(R.id.lg_shuffle, "setColorFilter", if (shuffle) COLOR_ICON_ACTIVE else COLOR_ICON_DIM)
            views.setOnClickPendingIntent(R.id.lg_shuffle, control(context, ACTION_SHUFFLE))
            views.setOnClickPendingIntent(R.id.lg_previous, control(context, ACTION_PREVIOUS))
            views.setOnClickPendingIntent(R.id.lg_toggle, control(context, ACTION_TOGGLE))
            views.setOnClickPendingIntent(R.id.lg_next, control(context, ACTION_NEXT))
            views.setOnClickPendingIntent(R.id.lg_open_lyrics, openLyrics(context))
            return views
        }

        private fun buildRetroPod(
            context: Context,
            options: Bundle,
            now: NowPlaying?,
            cover: Bitmap?,
            prefs: PreferencesStore,
            density: Float,
        ): RemoteViews {
            val (width, height) = widgetSizeDp(options, 300, 130, minW = 160, minH = 70)
            val views = RemoteViews(context.packageName, R.layout.widget_liquid_glass_retro_pod)
            val style = styleFrom(prefs)
            val ts = prefs.widgetTextScale.value
            views.setImageViewBitmap(R.id.lg_glass, renderPanel(now, cover, width, height, density, style))
            views.setImageViewBitmap(
                R.id.lg_pod_screen_bg,
                LiquidGlassRenderer.glassPad((180 * density).toInt(), (104 * density).toInt(), 14f * density, style.rimIntensity, primary = false),
            )
            views.setImageViewBitmap(R.id.lg_wheel_bg, LiquidGlassRenderer.clickWheel((104 * density).toInt(), style.rimIntensity))
            val coverDp = (height - 54).coerceIn(48, 84)
            bindTitleArtist(context, views, now, titleSp = if (height < 118) 11.5f else 13.5f, artistSp = if (height < 118) 9.5f else 11f, textScale = ts)
            bindCover(views, now, cover, coverDp, 10f, density, prefs.widgetShowCover.value, resizeView = true)
            val playing = now?.playing == true
            val shuffle = now?.shuffle == true
            views.setImageViewResource(R.id.lg_toggle, if (playing) R.drawable.ic_pip_pause else R.drawable.ic_pip_play)
            views.setInt(R.id.lg_shuffle, "setColorFilter", if (shuffle) 0xFF1F2937.toInt() else 0xFF9CA3AF.toInt())
            views.setOnClickPendingIntent(R.id.lg_now, openApp(context))
            views.setOnClickPendingIntent(R.id.lg_open_lyrics, openLyrics(context))
            views.setOnClickPendingIntent(R.id.lg_previous, control(context, ACTION_PREVIOUS))
            views.setOnClickPendingIntent(R.id.lg_next, control(context, ACTION_NEXT))
            views.setOnClickPendingIntent(R.id.lg_toggle, control(context, ACTION_TOGGLE))
            views.setOnClickPendingIntent(R.id.lg_shuffle, control(context, ACTION_SHUFFLE))
            return views
        }

        private fun buildBento(
            context: Context,
            options: Bundle,
            now: NowPlaying?,
            cover: Bitmap?,
            prefs: PreferencesStore,
            density: Float,
        ): RemoteViews {
            val (width, height) = widgetSizeDp(options, 300, 130, minW = 160, minH = 70)
            val views = RemoteViews(context.packageName, R.layout.widget_liquid_glass_bento)
            val style = styleFrom(prefs)
            val ts = prefs.widgetTextScale.value
            views.setImageViewBitmap(R.id.lg_glass, renderPanel(now, cover, width, height, density, style))
            bindTitleArtist(context, views, now, titleSp = if (height < 118) 13f else 15f, artistSp = if (height < 118) 10f else 11.5f, textScale = ts)
            val coverDp = (height - 68).coerceIn(38, 72)
            bindCover(views, now, cover, coverDp, 12f, density, prefs.widgetShowCover.value, resizeView = true)
            val padIdle = LiquidGlassRenderer.glassPad((49 * density).toInt(), (49 * density).toInt(), 13f * density, style.rimIntensity, primary = false)
            val padPlay = LiquidGlassRenderer.glassPad((49 * density).toInt(), (49 * density).toInt(), 13f * density, style.rimIntensity, primary = true)
            views.setImageViewBitmap(R.id.lg_pad_lyrics_bg, padIdle)
            views.setImageViewBitmap(R.id.lg_pad_prev_bg, padIdle)
            views.setImageViewBitmap(R.id.lg_pad_next_bg, padIdle)
            views.setImageViewBitmap(R.id.lg_pad_play_bg, padPlay)

            val playing = now?.playing == true
            views.setImageViewResource(R.id.lg_toggle, if (playing) R.drawable.ic_pip_pause else R.drawable.ic_pip_play)
            views.setOnClickPendingIntent(R.id.lg_now, openApp(context))
            views.setOnClickPendingIntent(R.id.lg_open_lyrics, openLyrics(context))
            views.setOnClickPendingIntent(R.id.lg_previous, control(context, ACTION_PREVIOUS))
            views.setOnClickPendingIntent(R.id.lg_next, control(context, ACTION_NEXT))
            views.setOnClickPendingIntent(R.id.lg_toggle, control(context, ACTION_TOGGLE))
            return views
        }

        private fun bindSpinningDisc(views: RemoteViews, discBmp: Bitmap, playing: Boolean) {
            views.setImageViewBitmap(R.id.lg_vinyl_a, discBmp)
            views.setImageViewBitmap(R.id.lg_vinyl_b, discBmp)
            views.setImageViewBitmap(R.id.lg_vinyl_static, discBmp)
            views.setViewVisibility(R.id.lg_vinyl_spinner, if (playing) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.lg_vinyl_static, if (playing) View.GONE else View.VISIBLE)
            // Kick the infinite linear <rotate> immediately when playing instead of waiting for the first flipInterval.
            if (playing) {
                views.showNext(R.id.lg_vinyl_spinner)
            }
        }

        private fun buildVinyl(
            context: Context,
            options: Bundle,
            now: NowPlaying?,
            cover: Bitmap?,
            prefs: PreferencesStore,
            density: Float,
        ): RemoteViews {
            val (width, height) = widgetSizeDp(options, 300, 130, minW = 160, minH = 70)
            val views = RemoteViews(context.packageName, R.layout.widget_liquid_glass_vinyl)
            val style = styleFrom(prefs)
            views.setImageViewBitmap(R.id.lg_glass, renderPanel(now, cover, width, height, density, style))
            bindTitleArtist(context, views, now, titleSp = if (height < 118) 13.5f else 15.5f, artistSp = if (height < 118) 10.5f else 12f, textScale = prefs.widgetTextScale.value)

            val playing = now?.playing == true
            val artKey = now?.artworkUri ?: now?.mediaId
            val vinylDp = (height - 26).coerceIn(68, 126)
            val vinylBmp = LiquidGlassRenderer.vinylRecord(
                artworkKey = artKey,
                cover = cover,
                sizePx = (vinylDp * density).toInt().coerceIn(80, 240),
                style = LiquidGlassRenderer.VinylStyle.CLASSIC,
            )
            bindSpinningDisc(views, vinylBmp, playing)
            views.setImageViewBitmap(R.id.lg_tonearm, LiquidGlassRenderer.tonearm((34 * density).toInt(), (76 * density).toInt(), playing))

            val shuffle = now?.shuffle == true
            views.setImageViewResource(R.id.lg_toggle, if (playing) R.drawable.ic_pip_pause else R.drawable.ic_pip_play)
            views.setInt(R.id.lg_shuffle, "setColorFilter", if (shuffle) COLOR_ICON_ACTIVE else COLOR_ICON_DIM)
            views.setOnClickPendingIntent(R.id.lg_vinyl_tap, openApp(context))
            views.setOnClickPendingIntent(R.id.lg_now, openApp(context))
            views.setOnClickPendingIntent(R.id.lg_shuffle, control(context, ACTION_SHUFFLE))
            views.setOnClickPendingIntent(R.id.lg_previous, control(context, ACTION_PREVIOUS))
            views.setOnClickPendingIntent(R.id.lg_toggle, control(context, ACTION_TOGGLE))
            views.setOnClickPendingIntent(R.id.lg_next, control(context, ACTION_NEXT))
            views.setOnClickPendingIntent(R.id.lg_open_lyrics, openLyrics(context))
            return views
        }

        private fun buildVinylSleeve(
            context: Context,
            options: Bundle,
            now: NowPlaying?,
            cover: Bitmap?,
            prefs: PreferencesStore,
            density: Float,
        ): RemoteViews {
            val (width, height) = widgetSizeDp(options, 300, 140, minW = 180, minH = 80)
            val views = RemoteViews(context.packageName, R.layout.widget_liquid_glass_vinyl_sleeve)
            val style = styleFrom(prefs)
            views.setImageViewBitmap(R.id.lg_glass, renderPanel(now, cover, width, height, density, style))
            bindTitleArtist(context, views, now, titleSp = if (height < 120) 11.5f else 13f, artistSp = if (height < 120) 9.5f else 10.5f, textScale = prefs.widgetTextScale.value)
            val covDp = min(height - 20, (width * 0.42f).toInt()).coerceIn(66, 160)
            bindCover(views, now, cover, covDp, 14f, density, true, resizeView = true)

            val playing = now?.playing == true
            val artKey = now?.artworkUri ?: now?.mediaId
            val vinylBmp = LiquidGlassRenderer.vinylRecord(
                artworkKey = artKey,
                cover = cover,
                sizePx = ((height - 22).coerceIn(72, 160) * density).toInt().coerceIn(96, 260),
                style = LiquidGlassRenderer.VinylStyle.SLEEVE_LABEL,
                labelTitle = now?.title,
                labelArtist = now?.artist,
            )
            bindSpinningDisc(views, vinylBmp, playing)
            views.setImageViewBitmap(R.id.lg_tonearm, LiquidGlassRenderer.tonearm((36 * density).toInt(), (88 * density).toInt(), playing))

            views.setOnClickPendingIntent(R.id.lg_now, openApp(context))
            views.setOnClickPendingIntent(R.id.lg_vinyl_tap, control(context, ACTION_TOGGLE))
            return views
        }

        private fun buildVinylSquare(
            context: Context,
            options: Bundle,
            now: NowPlaying?,
            cover: Bitmap?,
            prefs: PreferencesStore,
            density: Float,
        ): RemoteViews {
            val (width, height) = widgetSizeDp(options, 160, 150, minW = 100, minH = 90)
            val views = RemoteViews(context.packageName, R.layout.widget_liquid_glass_vinyl_square)
            val style = styleFrom(prefs)
            views.setImageViewBitmap(R.id.lg_glass, renderPanel(now, cover, width, height, density, style))
            bindTitleArtist(context, views, now, titleSp = if (height < 140) 11.5f else 13f, artistSp = if (height < 140) 9.5f else 10.5f, textScale = prefs.widgetTextScale.value)

            val playing = now?.playing == true
            val artKey = now?.artworkUri ?: now?.mediaId
            val vinylDp = min(width - 36, height - 56).coerceIn(58, 128)
            val vinylBmp = LiquidGlassRenderer.vinylRecord(
                artworkKey = artKey,
                cover = cover,
                sizePx = (vinylDp * density).toInt().coerceIn(84, 240),
                style = LiquidGlassRenderer.VinylStyle.LARGE_ART,
            )
            bindSpinningDisc(views, vinylBmp, playing)
            views.setImageViewBitmap(R.id.lg_tonearm, LiquidGlassRenderer.tonearm((28 * density).toInt(), (68 * density).toInt(), playing))

            views.setOnClickPendingIntent(R.id.lg_now, openApp(context))
            views.setOnClickPendingIntent(R.id.lg_vinyl_tap, control(context, ACTION_TOGGLE))
            return views
        }

        private fun buildVinylCard(
            context: Context,
            options: Bundle,
            now: NowPlaying?,
            cover: Bitmap?,
            prefs: PreferencesStore,
            density: Float,
        ): RemoteViews {
            val (width, height) = widgetSizeDp(options, 300, 130, minW = 180, minH = 80)
            val views = RemoteViews(context.packageName, R.layout.widget_liquid_glass_vinyl_card)
            val style = styleFrom(prefs)
            views.setImageViewBitmap(R.id.lg_glass, renderPanel(now, cover, width, height, density, style))
            bindTitleArtist(context, views, now, titleSp = if (height < 120) 14f else 17f, artistSp = if (height < 120) 10.5f else 12.5f, textScale = prefs.widgetTextScale.value)

            val playing = now?.playing == true
            val artKey = now?.artworkUri ?: now?.mediaId
            val vinylDp = (height - 24).coerceIn(72, 132)
            val vinylBmp = LiquidGlassRenderer.vinylRecord(
                artworkKey = artKey,
                cover = cover,
                sizePx = (vinylDp * density).toInt().coerceIn(92, 240),
                style = LiquidGlassRenderer.VinylStyle.LARGE_ART,
            )
            bindSpinningDisc(views, vinylBmp, playing)
            views.setImageViewBitmap(R.id.lg_tonearm, LiquidGlassRenderer.tonearm((32 * density).toInt(), (76 * density).toInt(), playing))

            val liked = now?.liked == true
            views.setImageViewResource(R.id.lg_like, if (liked) R.drawable.ic_heart_filled else R.drawable.ic_heart_outline)
            views.setInt(R.id.lg_like, "setColorFilter", if (liked) 0xFFFF5C7A.toInt() else COLOR_ICON_ACTIVE)
            views.setImageViewResource(R.id.lg_toggle, if (playing) R.drawable.ic_pip_pause else R.drawable.ic_pip_play)
            views.setOnClickPendingIntent(R.id.lg_now, openApp(context))
            views.setOnClickPendingIntent(R.id.lg_vinyl_tap, openApp(context))
            views.setOnClickPendingIntent(R.id.lg_like, control(context, ACTION_LIKE))
            views.setOnClickPendingIntent(R.id.lg_toggle, control(context, ACTION_TOGGLE))
            views.setOnClickPendingIntent(R.id.lg_next, control(context, ACTION_NEXT))
            return views
        }

        private fun buildVinylMini(
            context: Context,
            options: Bundle,
            now: NowPlaying?,
            cover: Bitmap?,
            prefs: PreferencesStore,
            density: Float,
        ): RemoteViews {
            val (width, height) = widgetSizeDp(options, 140, 140, minW = 90, minH = 85)
            val views = RemoteViews(context.packageName, R.layout.widget_liquid_glass_vinyl_mini)
            val style = styleFrom(prefs)
            views.setImageViewBitmap(R.id.lg_glass, renderPanel(now, cover, width, height, density, style))
            bindTitleArtist(context, views, now, titleSp = if (height < 135) 11.5f else 13f, artistSp = if (height < 135) 9.5f else 10.5f, textScale = prefs.widgetTextScale.value)

            val playing = now?.playing == true
            val artKey = now?.artworkUri ?: now?.mediaId
            val vinylDp = min(width - 28, height - 44).coerceIn(60, 130)
            val vinylBmp = LiquidGlassRenderer.vinylRecord(
                artworkKey = artKey,
                cover = cover,
                sizePx = (vinylDp * density).toInt().coerceIn(84, 240),
                style = LiquidGlassRenderer.VinylStyle.LARGE_ART,
            )
            bindSpinningDisc(views, vinylBmp, playing)
            views.setImageViewBitmap(R.id.lg_tonearm, LiquidGlassRenderer.tonearm((28 * density).toInt(), (68 * density).toInt(), playing))

            views.setOnClickPendingIntent(R.id.lg_now, openApp(context))
            views.setOnClickPendingIntent(R.id.lg_vinyl_tap, control(context, ACTION_TOGGLE))
            return views
        }

        private fun buildDisc(
            context: Context,
            options: Bundle,
            now: NowPlaying?,
            cover: Bitmap?,
            prefs: PreferencesStore,
            density: Float,
        ): RemoteViews {
            val (width, height) = widgetSizeDp(options, 300, 64, minW = 140, minH = 40)
            val views = RemoteViews(context.packageName, R.layout.widget_liquid_glass_disc)
            val style = styleFrom(prefs)
            views.setImageViewBitmap(
                R.id.lg_glass,
                renderPanel(now, cover, (width - 24).coerceAtLeast(100), height, density, style, pillClamp = true),
            )
            bindTitleArtist(context, views, now, titleSp = (height * 0.22f).coerceIn(11.5f, 15f), artistSp = (height * 0.17f).coerceIn(9.5f, 12f), textScale = prefs.widgetTextScale.value)

            val playing = now?.playing == true
            val artKey = now?.artworkUri ?: now?.mediaId
            val discDp = min(height, (width * 0.34f).toInt()).coerceIn(48, 120)
            val discBmp = LiquidGlassRenderer.vinylRecord(
                artworkKey = artKey,
                cover = cover,
                sizePx = (discDp * density).toInt().coerceIn(72, 220),
                style = LiquidGlassRenderer.VinylStyle.FULL_COVER_DISC,
            )
            bindSpinningDisc(views, discBmp, playing)

            views.setImageViewResource(R.id.lg_toggle, if (playing) R.drawable.ic_pip_pause else R.drawable.ic_pip_play)
            views.setOnClickPendingIntent(R.id.lg_vinyl_tap, openApp(context))
            views.setOnClickPendingIntent(R.id.lg_now, openApp(context))
            views.setOnClickPendingIntent(R.id.lg_previous, control(context, ACTION_PREVIOUS))
            views.setOnClickPendingIntent(R.id.lg_toggle, control(context, ACTION_TOGGLE))
            views.setOnClickPendingIntent(R.id.lg_next, control(context, ACTION_NEXT))
            return views
        }

        private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
            context,
            201,
            Intent(context, MainActivity::class.java).setAction(ACTION_OPEN_PLAYER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        private fun openLyrics(context: Context): PendingIntent = PendingIntent.getActivity(
            context,
            202,
            Intent(context, MainActivity::class.java).setAction(ACTION_OPEN_LYRICS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        private fun control(context: Context, action: String): PendingIntent = PendingIntent.getBroadcast(
            context,
            action.hashCode(),
            Intent(context, LiquidGlassWidget::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        private val COLOR_ICON_ACTIVE = Color.WHITE
        private val COLOR_ICON_DIM = Color.argb(0x9A, 0xFF, 0xFF, 0xFF)
    }
}
