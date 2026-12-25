package dev.lelonio.square.ui.settings

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.ArrowCounterClockwise
import com.adamglin.phosphoricons.regular.Check
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.PreferencesStore
import dev.lelonio.square.data.PreferencesStore.WidgetButtonPlacement
import dev.lelonio.square.data.PreferencesStore.WidgetLyricColorMode
import dev.lelonio.square.ui.glass.LiquidSlider
import dev.lelonio.square.ui.glass.backdrop.Backdrop
import dev.lelonio.square.ui.glass.pressable
import dev.lelonio.square.ui.theme.Accent
import dev.lelonio.square.ui.theme.Ink
import dev.lelonio.square.ui.theme.InkDim
import dev.lelonio.square.widget.LiquidGlassOptics
import dev.lelonio.square.widget.LiquidGlassRenderer
import dev.lelonio.square.widget.LiquidGlassWidget
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val WIDGET_COLOR_PRESETS = listOf(
    0xFFFFFFFF.toInt(),
    0xFF7DD3FC.toInt(),
    0xFF6EE7B7.toInt(),
    0xFFC4B5FD.toInt(),
    0xFFFDA4AF.toInt(),
    0xFFFCD34D.toInt(),
    0xFF60A5FA.toInt(),
)

private data class PreviewBitmaps(
    val playerPanel: Bitmap,
    val lyricsBarPanel: Bitmap,
    val cover: Bitmap?,
    val discSmall: Bitmap,
    val discNav: Bitmap,
    val discPlay: Bitmap,
    val lyric: Bitmap,
)

/**
 * Lag-free in-app customization controls and async off-thread live previews
 * for the entire Liquid Glass home-screen widget suite.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WidgetSettingsSection(backdrop: Backdrop) {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as SquareApplication }
    val store = app.preferences

    val tintOpacity by store.widgetTintOpacity.collectAsStateWithLifecycle()
    val rimIntensity by store.widgetRimIntensity.collectAsStateWithLifecycle()
    val dispersion by store.widgetDispersion.collectAsStateWithLifecycle()
    val cornerDp by store.widgetCornerRadiusDp.collectAsStateWithLifecycle()
    val textScale by store.widgetTextScale.collectAsStateWithLifecycle()
    val showCover by store.widgetShowCover.collectAsStateWithLifecycle()
    val buttonCircles by store.widgetButtonCircles.collectAsStateWithLifecycle()
    val showShuffle by store.widgetShowShuffle.collectAsStateWithLifecycle()
    val showSkip by store.widgetShowSkip.collectAsStateWithLifecycle()
    val showOpenLyrics by store.widgetShowOpenLyrics.collectAsStateWithLifecycle()
    val buttonPlacement by store.widgetButtonPlacement.collectAsStateWithLifecycle()
    val showLyrics by store.widgetShowLyrics.collectAsStateWithLifecycle()
    val lyricGlow by store.widgetLyricGlow.collectAsStateWithLifecycle()
    val lyricAnimate by store.widgetLyricAnimate.collectAsStateWithLifecycle()
    val lyricColorMode by store.widgetLyricColorMode.collectAsStateWithLifecycle()
    val lyricCustomColor by store.widgetLyricCustomColor.collectAsStateWithLifecycle()
    val appLyricsColorMode by store.lyricsColorMode.collectAsStateWithLifecycle()
    val appLyricsCustomColor by store.lyricsCustomColor.collectAsStateWithLifecycle()

    var previewIdle by remember { mutableStateOf(false) }

    fun pushImmediate() = LiquidGlassWidget.refresh(app)
    fun pushDebounced() = LiquidGlassWidget.refreshDebounced(app)

    val style = LiquidGlassRenderer.StyleConfig(
        tintOpacity = tintOpacity,
        rimIntensity = rimIntensity,
        dispersion = dispersion,
        cornerRadiusDp = cornerDp,
        lyricGlow = lyricGlow,
    )

    val sampleCover = remember { buildSampleCover() }
    val activeCover = if (previewIdle) null else sampleCover
    val previewLyricRgb = remember(lyricColorMode, lyricCustomColor, appLyricsColorMode, appLyricsCustomColor, previewIdle) {
        when (lyricColorMode) {
            WidgetLyricColorMode.WHITE -> 0xFFFFFF
            WidgetLyricColorMode.DYNAMIC -> {
                if (activeCover == null) 0xFFFFFF
                else LiquidGlassOptics.luminousLyricColor(LiquidGlassRenderer.accentsFor(activeCover, "__sample__").primaryRgb)
            }
            WidgetLyricColorMode.CUSTOM -> lyricCustomColor and 0xFFFFFF
            WidgetLyricColorMode.APP -> when (appLyricsColorMode) {
                PreferencesStore.LyricsColorMode.WHITE -> 0xFFFFFF
                PreferencesStore.LyricsColorMode.DYNAMIC -> {
                    if (activeCover == null) 0xFFFFFF
                    else LiquidGlassOptics.luminousLyricColor(LiquidGlassRenderer.accentsFor(activeCover, "__sample__").primaryRgb)
                }
                PreferencesStore.LyricsColorMode.CUSTOM -> appLyricsCustomColor and 0xFFFFFF
            }
        }
    }

    // All procedural bitmap rendering runs off the UI thread with light coalescing
    // so dragging sliders stays silky smooth at 60–120 FPS.
    var previews by remember { mutableStateOf<PreviewBitmaps?>(null) }
    LaunchedEffect(style, previewIdle, previewLyricRgb, showLyrics, textScale) {
        delay(16L)
        val rendered = withContext(Dispatchers.Default) {
            val pScale = 1.0f // Compact crisp resolution: ~8× faster than 3× full density!
            val pw = 300
            val ph = 116
            val bw = 300
            val bh = 54
            val pBmp = LiquidGlassRenderer.panel(
                artworkKey = if (activeCover == null) "__prev_idle__" else "__prev_art__",
                cover = activeCover,
                width = pw,
                height = ph,
                radius = style.cornerRadiusDp * pScale,
                scale = pScale,
                style = style,
            )
            val bBmp = LiquidGlassRenderer.panel(
                artworkKey = if (activeCover == null) "__prev_bar_idle__" else "__prev_bar_art__",
                cover = activeCover,
                width = bw,
                height = bh,
                radius = min(style.cornerRadiusDp * pScale, bh * 0.5f),
                scale = pScale,
                style = style,
            )
            val covBmp = activeCover?.let {
                LiquidGlassRenderer.roundedCover(
                    artworkKey = "__prev_cov__",
                    cover = it,
                    size = 110,
                    radius = (style.cornerRadiusDp * 0.68f).coerceIn(10f, 22f),
                    density = 1.25f,
                )
            }
            val dSmall = LiquidGlassRenderer.glassButtonDisc(44, style.rimIntensity, style.dispersion)
            val dNav = LiquidGlassRenderer.glassButtonDisc(50, style.rimIntensity, style.dispersion)
            val dPlay = LiquidGlassRenderer.glassButtonDisc(58, style.rimIntensity, style.dispersion, primary = true)
            val txt = when {
                previewIdle -> "Nothing playing"
                !showLyrics -> "From The Start"
                else -> "Confess I loved you from the start"
            }
            val lBmp = LiquidGlassRenderer.fullGlowingLyric(
                text = txt,
                widthPx = 360,
                heightPx = 68,
                maxTextSizePx = 21f,
                minTextSizePx = 11f,
                colorRgb = previewLyricRgb,
                glowIntensity = style.lyricGlow,
                textScale = textScale,
            )
            PreviewBitmaps(pBmp, bBmp, covBmp, dSmall, dNav, dPlay, lBmp)
        }
        previews = rendered
    }

    Column(Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
        LiquidGlassPreviewCards(
            previews = previews,
            cornerDp = cornerDp,
            textScale = textScale,
            showCover = showCover,
            buttonCircles = buttonCircles,
            showShuffle = showShuffle,
            showSkip = showSkip,
            showOpenLyrics = showOpenLyrics,
            buttonPlacement = buttonPlacement,
            previewIdle = previewIdle,
            onToggleIdle = { previewIdle = !previewIdle },
        )

        Spacer(Modifier.height(14.dp))

        // Glass appearance sliders.
        WidgetCard {
            WidgetSliderRow(
                label = stringResource(R.string.widget_tint_opacity),
                value = tintOpacity,
                valueRange = 0.05f..0.65f,
                valueText = "${(tintOpacity * 100f).roundToInt()}%",
                backdrop = backdrop,
            ) {
                store.setWidgetTintOpacity(it)
                pushDebounced()
            }
            WidgetDivider()
            WidgetSliderRow(
                label = stringResource(R.string.widget_rim_intensity),
                value = rimIntensity,
                valueRange = 0f..1.6f,
                valueText = "${(rimIntensity * 100f).roundToInt()}%",
                backdrop = backdrop,
            ) {
                store.setWidgetRimIntensity(it)
                pushDebounced()
            }
            WidgetDivider()
            WidgetSliderRow(
                label = stringResource(R.string.widget_prism_dispersion),
                value = dispersion,
                valueRange = 0f..2f,
                valueText = "${(dispersion * 100f).roundToInt()}%",
                backdrop = backdrop,
            ) {
                store.setWidgetDispersion(it)
                pushDebounced()
            }
            WidgetDivider()
            WidgetSliderRow(
                label = stringResource(R.string.widget_corner_radius),
                value = cornerDp,
                valueRange = 14f..36f,
                valueText = "${cornerDp.roundToInt()} dp",
                backdrop = backdrop,
            ) {
                store.setWidgetCornerRadiusDp(it)
                pushDebounced()
            }
            WidgetDivider()
            WidgetSliderRow(
                label = stringResource(R.string.widget_text_size),
                value = textScale,
                valueRange = 0.65f..1.45f,
                valueText = "${(textScale * 100f).roundToInt()}%",
                backdrop = backdrop,
            ) {
                store.setWidgetTextScale(it)
                pushDebounced()
            }
        }

        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.widget_buttons_section).uppercase(),
            style = MaterialTheme.typography.labelLarge,
            color = InkDim,
            modifier = Modifier.padding(start = 6.dp, bottom = 8.dp),
        )
        WidgetCard {
            WidgetToggleRow(
                label = stringResource(R.string.widget_button_circles),
                summary = stringResource(R.string.widget_button_circles_note),
                checked = buttonCircles,
            ) {
                store.setWidgetButtonCircles(it)
                pushImmediate()
            }
            WidgetDivider()
            WidgetToggleRow(label = stringResource(R.string.widget_show_shuffle), checked = showShuffle) {
                store.setWidgetShowShuffle(it)
                pushImmediate()
            }
            WidgetDivider()
            WidgetToggleRow(label = stringResource(R.string.widget_show_skip), checked = showSkip) {
                store.setWidgetShowSkip(it)
                pushImmediate()
            }
            WidgetDivider()
            WidgetToggleRow(label = stringResource(R.string.widget_show_open_lyrics), checked = showOpenLyrics) {
                store.setWidgetShowOpenLyrics(it)
                pushImmediate()
            }
            WidgetDivider()
            Text(
                stringResource(R.string.widget_button_placement),
                style = MaterialTheme.typography.labelMedium,
                color = InkDim,
                modifier = Modifier.padding(start = 18.dp, top = 12.dp, bottom = 4.dp),
            )
            WidgetButtonPlacement.entries.forEachIndexed { idx, place ->
                if (idx > 0) WidgetDivider()
                val label = stringResource(
                    when (place) {
                        WidgetButtonPlacement.ROW -> R.string.widget_placement_row
                        WidgetButtonPlacement.SPLIT -> R.string.widget_placement_split
                        WidgetButtonPlacement.RIGHT_CLUSTER -> R.string.widget_placement_right
                    },
                )
                ChoiceLine(label = label, selected = place == buttonPlacement) {
                    store.setWidgetButtonPlacement(place)
                    pushImmediate()
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        WidgetCard {
            WidgetToggleRow(label = stringResource(R.string.widget_show_cover), checked = showCover) {
                store.setWidgetShowCover(it)
                pushImmediate()
            }
            WidgetDivider()
            WidgetToggleRow(
                label = stringResource(R.string.widget_show_lyrics),
                summary = stringResource(R.string.widget_show_lyrics_note),
                checked = showLyrics,
            ) {
                store.setWidgetShowLyrics(it)
                pushImmediate()
            }
            if (showLyrics) {
                WidgetDivider()
                WidgetToggleRow(
                    label = stringResource(R.string.widget_lyric_animate),
                    summary = stringResource(R.string.widget_lyric_animate_note),
                    checked = lyricAnimate,
                ) {
                    store.setWidgetLyricAnimate(it)
                    pushImmediate()
                }
                WidgetDivider()
                WidgetSliderRow(
                    label = stringResource(R.string.widget_lyric_glow),
                    value = lyricGlow,
                    valueRange = 0f..2f,
                    valueText = "${(lyricGlow * 100f).roundToInt()}%",
                    backdrop = backdrop,
                ) {
                    store.setWidgetLyricGlow(it)
                    pushDebounced()
                }
            }
        }

        if (showLyrics) {
            Spacer(Modifier.height(12.dp))
            Text(
                stringResource(R.string.widget_lyric_color).uppercase(),
                style = MaterialTheme.typography.labelLarge,
                color = InkDim,
                modifier = Modifier.padding(start = 6.dp, bottom = 8.dp),
            )
            WidgetCard {
                WidgetLyricColorMode.entries.forEachIndexed { idx, mode ->
                    if (idx > 0) WidgetDivider()
                    val label = stringResource(
                        when (mode) {
                            WidgetLyricColorMode.APP -> R.string.widget_lyric_color_app
                            WidgetLyricColorMode.WHITE -> R.string.widget_lyric_color_white
                            WidgetLyricColorMode.DYNAMIC -> R.string.widget_lyric_color_dynamic
                            WidgetLyricColorMode.CUSTOM -> R.string.widget_lyric_color_custom
                        },
                    )
                    ChoiceLine(label = label, selected = mode == lyricColorMode) {
                        store.setWidgetLyricColorMode(mode)
                        pushImmediate()
                    }
                }
                if (lyricColorMode == WidgetLyricColorMode.CUSTOM) {
                    WidgetDivider()
                    val hsl = remember(lyricCustomColor) {
                        FloatArray(3).also { ColorUtils.colorToHSL(lyricCustomColor, it) }
                    }
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        WIDGET_COLOR_PRESETS.forEach { preset ->
                            val selected = (preset and 0xFFFFFF) == (lyricCustomColor and 0xFFFFFF)
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(if (selected) Color.White else Color.Transparent)
                                    .padding(if (selected) 2.5.dp else 0.dp)
                                    .clip(CircleShape)
                                    .background(Color(preset))
                                    .pressable({
                                        store.setWidgetLyricCustomColor(preset)
                                        pushImmediate()
                                    }, shape = CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (selected) {
                                    Icon(PhosphorIcons.Regular.Check, null, tint = Color.Black, modifier = Modifier.size(13.dp))
                                }
                            }
                        }
                    }
                    WidgetSliderRow(
                        label = stringResource(R.string.lyrics_color_hue),
                        value = hsl[0].coerceIn(0f, 360f),
                        valueRange = 0f..360f,
                        valueText = String.format("#%06X", lyricCustomColor and 0xFFFFFF),
                        backdrop = backdrop,
                    ) { hue ->
                        val next = ColorUtils.HSLToColor(floatArrayOf(hue.coerceIn(0f, 360f), 0.80f, 0.78f))
                        store.setWidgetLyricCustomColor(next)
                        pushDebounced()
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        WidgetCard {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        store.resetWidgetSettings()
                        pushImmediate()
                    }
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(PhosphorIcons.Regular.ArrowCounterClockwise, null, tint = Ink, modifier = Modifier.size(20.dp))
                Text(stringResource(R.string.widget_reset_defaults), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun LiquidGlassPreviewCards(
    previews: PreviewBitmaps?,
    cornerDp: Float,
    textScale: Float,
    showCover: Boolean,
    buttonCircles: Boolean,
    showShuffle: Boolean,
    showSkip: Boolean,
    showOpenLyrics: Boolean,
    buttonPlacement: WidgetButtonPlacement,
    previewIdle: Boolean,
    onToggleIdle: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(
                    Brush.linearGradient(
                        if (previewIdle) listOf(Color(0xFF282C34), Color(0xFF171A21), Color(0xFF333945))
                        else listOf(Color(0xFF703B18), Color(0xFF4B240F), Color(0xFF1A1412)),
                    ),
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // 4×2 minimal player preview
            Box(Modifier.fillMaxWidth().height(120.dp)) {
                previews?.let {
                    Image(it.playerPanel.asImageBitmap(), null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
                }
                Row(
                    modifier = Modifier.fillMaxSize().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showCover) {
                        val cov = previews?.cover
                        if (cov != null) {
                            Image(cov.asImageBitmap(), null, modifier = Modifier.size(88.dp))
                        } else {
                            Box(
                                Modifier
                                    .size(88.dp)
                                    .clip(RoundedCornerShape((cornerDp * 0.65f).coerceIn(10f, 22f).dp))
                                    .background(Color.White.copy(alpha = 0.14f))
                                    .border(0.8.dp, Color.White.copy(alpha = 0.30f), RoundedCornerShape((cornerDp * 0.65f).coerceIn(10f, 22f).dp)),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                        Text(
                            if (previewIdle) stringResource(R.string.widget_nothing_playing) else "From The Start",
                            color = Color.White, fontSize = (15.5f * textScale).sp, fontWeight = FontWeight.Bold, maxLines = 1,
                        )
                        Text(
                            if (previewIdle) stringResource(R.string.app_name) else "Laufey",
                            color = Color.White.copy(alpha = 0.84f), fontSize = (12f * textScale).sp, maxLines = 1,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = when (buttonPlacement) {
                                WidgetButtonPlacement.RIGHT_CLUSTER -> Arrangement.spacedBy(6.dp, Alignment.End)
                                WidgetButtonPlacement.SPLIT -> Arrangement.SpaceBetween
                                WidgetButtonPlacement.ROW -> Arrangement.SpaceEvenly
                            },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (showShuffle) PreviewBtn(previews?.discSmall, buttonCircles, R.drawable.ic_widget_shuffle, 30, 14, 0.72f)
                            if (showSkip) PreviewBtn(previews?.discNav, buttonCircles, R.drawable.ic_widget_previous, 34, 15, 1f)
                            PreviewBtn(previews?.discPlay, buttonCircles, R.drawable.ic_pip_play, 40, 17, 1f)
                            if (showSkip) PreviewBtn(previews?.discNav, buttonCircles, R.drawable.ic_widget_next, 34, 15, 1f)
                            if (showOpenLyrics) PreviewBtn(previews?.discSmall, buttonCircles, R.drawable.ic_widget_lyrics, 30, 14, 1f)
                        }
                    }
                }
            }

            // 5×1 full glowing lyrics bar preview
            Box(Modifier.fillMaxWidth().height(54.dp), contentAlignment = Alignment.Center) {
                previews?.let {
                    Image(it.lyricsBarPanel.asImageBitmap(), null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
                    Image(it.lyric.asImageBitmap(), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 4.dp))
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Text(
                stringResource(if (previewIdle) R.string.widget_preview_playing else R.string.widget_preview_idle),
                style = MaterialTheme.typography.labelMedium,
                color = Accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(onClick = onToggleIdle)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun PreviewBtn(disc: Bitmap?, showCircle: Boolean, iconRes: Int, sizeDp: Int, iconDp: Int, alpha: Float) {
    Box(Modifier.size(sizeDp.dp), contentAlignment = Alignment.Center) {
        if (showCircle && disc != null) {
            Image(disc.asImageBitmap(), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        }
        Icon(painterResource(iconRes), null, tint = Color.White.copy(alpha = alpha), modifier = Modifier.size(iconDp.dp))
    }
}

@Composable
private fun ChoiceLine(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (selected) Icon(PhosphorIcons.Regular.Check, null, tint = Accent, modifier = Modifier.size(18.dp))
    }
}

private fun buildSampleCover(): Bitmap {
    val size = 120
    val bmp = createBitmap(size, size)
    val canvas = Canvas(bmp)
    canvas.drawPaint(
        Paint().apply {
            shader = LinearGradient(
                0f, 0f, size.toFloat(), size.toFloat(),
                intArrayOf(0xFFB45309.toInt(), 0xFF78350F.toInt(), 0xFF291407.toInt()),
                null,
                Shader.TileMode.CLAMP,
            )
        },
    )
    return bmp
}

@Composable
private fun WidgetCard(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Ink.copy(alpha = 0.07f))) { content() }
}

@Composable
private fun WidgetDivider() {
    HorizontalDivider(modifier = Modifier.padding(horizontal = 18.dp), color = Ink.copy(alpha = 0.08f))
}

@Composable
private fun WidgetSliderRow(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    valueText: String,
    backdrop: Backdrop,
    onChange: (Float) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(valueText, style = MaterialTheme.typography.labelLarge, color = InkDim)
        }
        LiquidSlider(
            value = { value.coerceIn(valueRange.start, valueRange.endInclusive) },
            onValueChange = onChange,
            valueRange = valueRange,
            visibilityThreshold = 0.001f,
            backdrop = backdrop,
            accentColor = Accent,
            trackColor = Ink.copy(alpha = 0.18f),
            modifier = Modifier.padding(top = 4.dp),
            label = label,
            reading = { valueText },
            inList = true,
        )
    }
}

@Composable
private fun WidgetToggleRow(label: String, summary: String? = null, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(start = 18.dp, end = 14.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (summary != null) Text(summary, style = MaterialTheme.typography.bodySmall, color = InkDim)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = Accent),
        )
    }
}
