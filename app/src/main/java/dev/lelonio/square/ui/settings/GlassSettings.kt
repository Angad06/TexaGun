package dev.lelonio.square.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.adamglin.phosphoricons.fill.SquaresFour
import com.adamglin.phosphoricons.fill.MusicNotes
import com.adamglin.phosphoricons.fill.Broadcast
import com.adamglin.phosphoricons.bold.MagnifyingGlass
import com.adamglin.phosphoricons.Bold
import androidx.compose.ui.unit.sp
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import android.os.Build
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.toArgb
import dev.lelonio.square.ui.theme.softShadow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.regular.Gauge
import com.adamglin.phosphoricons.regular.Drop
import com.adamglin.phosphoricons.regular.Aperture
import com.adamglin.phosphoricons.regular.Swatches
import com.adamglin.phosphoricons.regular.Highlighter
import com.adamglin.phosphoricons.regular.Sparkle
import com.adamglin.phosphoricons.regular.Gauge
import com.adamglin.phosphoricons.regular.Snowflake
import com.adamglin.phosphoricons.regular.Waves
import com.adamglin.phosphoricons.regular.MagicWand
import com.adamglin.phosphoricons.regular.Sun
import com.adamglin.phosphoricons.regular.Stack
import com.adamglin.phosphoricons.regular.Rows
import com.adamglin.phosphoricons.regular.DeviceMobile
import com.adamglin.phosphoricons.regular.ArrowsInLineHorizontal
import com.adamglin.phosphoricons.regular.Palette
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.fill.House
import com.adamglin.phosphoricons.fill.Play
import com.adamglin.phosphoricons.regular.MagnifyingGlass
import com.adamglin.phosphoricons.regular.MusicNotes
import com.adamglin.phosphoricons.regular.CaretDown
import com.adamglin.phosphoricons.regular.CaretUp
import com.adamglin.phosphoricons.regular.Lightning
import com.adamglin.phosphoricons.regular.Check
import dev.lelonio.square.R
import dev.lelonio.square.SquareApplication
import dev.lelonio.square.data.GlassProfile
import dev.lelonio.square.ui.glass.GlassEffectConfig
import dev.lelonio.square.ui.glass.GlassStyle
import dev.lelonio.square.ui.glass.LiquidSlider
import dev.lelonio.square.ui.glass.LiquidToggle
import dev.lelonio.square.ui.glass.backdrop.Backdrop
import dev.lelonio.square.ui.glass.backdrop.backdrops.layerBackdrop
import dev.lelonio.square.ui.glass.backdrop.backdrops.rememberLayerBackdrop
import dev.lelonio.square.ui.glass.liquidGlass
import dev.lelonio.square.ui.glass.shapes.ContinuousCapsule
import dev.lelonio.square.ui.glass.LENS_MAX_DP
import dev.lelonio.square.ui.glass.isGlassSupported
import dev.lelonio.square.ui.glass.sliderSemantics
import dev.lelonio.square.ui.theme.Ink
import dev.lelonio.square.ui.theme.InkDim
import kotlin.math.roundToInt

/**
 * The glass, and what it costs.
 *
 * A profile at the top and the numbers behind it folded away underneath, which
 * is the shape of the decision: almost nobody wants to choose a refraction
 * amount, and the person who does is not looking for a wizard. Everything here
 * is live — the settings screen is made of the same glass, so a slider moved
 * shows its own answer on the way past.
 */
/**
 * The glass page: the preview above, pinned, and its settings under it.
 *
 * The preview used to scroll away with everything else, which left the numbers
 * being moved with nothing on screen to show what they did — the one thing the
 * preview is for. It is its own page now, and the settings are in the
 * material's own groups rather than one long list behind a "more" row: the
 * list had grown past what a person will read, and what they came for is
 * usually one group of it.
 */
@Composable
fun GlassPage(backdrop: Backdrop, contentPadding: PaddingValues, header: @Composable () -> Unit) {
    val context = LocalContext.current
    val store = remember(context) { (context.applicationContext as SquareApplication).glass }
    val profile by store.profile.collectAsStateWithLifecycle()
    val config by store.config.collectAsStateWithLifecycle()
    val liquid = config.style != GlassStyle.TRANSPARENT

    Column(
        Modifier
            .fillMaxSize()
            .padding(top = contentPadding.calculateTopPadding()),
    ) {
        header()

        if (!isGlassSupported()) {
            Text(
                stringResource(R.string.glass_unsupported),
                style = MaterialTheme.typography.bodySmall,
                color = InkDim,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
            )
            return@Column
        }

        // Pinned live studio preview — updates instantly on every engine/slider change.
        GlassPreview(config = config)

        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 28.dp),
        ) {
            // 1. Engine Switcher + Quick Presets
            if (liquid) {
                item("studio_engine") {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                        Text(
                            stringResource(R.string.glass_engine_label).uppercase(),
                            style = MaterialTheme.typography.labelLarge,
                            color = InkDim,
                            modifier = Modifier.padding(start = 6.dp, bottom = 8.dp),
                        )
                        EngineSegmentedPicker(
                            selected = config.engine,
                            onSelect = store::setEngine,
                        )
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            StudioPresetChip(stringResource(R.string.glass_preset_clear), Modifier.weight(1f)) {
                                store.applyStudioPreset("clear")
                            }
                            StudioPresetChip(stringResource(R.string.glass_preset_frost), Modifier.weight(1f)) {
                                store.applyStudioPreset("frost")
                            }
                            StudioPresetChip(stringResource(R.string.glass_preset_crystal), Modifier.weight(1f)) {
                                store.applyStudioPreset("crystal")
                            }
                            StudioPresetChip(stringResource(R.string.glass_preset_smoked), Modifier.weight(1f)) {
                                store.applyStudioPreset("smoked")
                            }
                        }
                    }
                }
            }

            // 2. Profile & Quality
            item("material") {
                SettingsSection(stringResource(R.string.glass_group_material)) {
                    GlassProfile.entries.forEachIndexed { index, entry ->
                        if (index > 0) SettingsDivider()
                        SettingsChoiceRow(
                            label = stringResource(entry.label),
                            selected = entry == profile,
                        ) { store.setProfile(entry) }
                    }
                    if (liquid) {
                        SettingsDivider()
                        GlassSwitch(
                            label = stringResource(R.string.glass_clear_player),
                            icon = PhosphorIcons.Regular.Lightning,
                            checked = config.clearPlayer,
                            backdrop = backdrop,
                            onChange = store::setClearPlayer,
                        )
                        if (config.engine == dev.lelonio.square.ui.glass.GlassEngine.IOS27) {
                            SettingsDivider()
                            GlassSwitch(
                                label = stringResource(R.string.glass_frost),
                                icon = PhosphorIcons.Regular.Snowflake,
                                checked = config.frost,
                                backdrop = backdrop,
                                onChange = store::setFrost,
                            )
                        }
                    }
                }
            }

            // 3. Optics & Material (LiquidSliders)
            item("optics") {
                SettingsSection(stringResource(R.string.glass_group_optics)) {
                    GlassSlider(
                        label = stringResource(R.string.glass_vibrancy),
                        icon = PhosphorIcons.Regular.Drop,
                        value = config.vibrancy,
                        range = 0f..2f,
                        readout = { "${(it * 50).roundToInt()}%" },
                        backdrop = backdrop,
                        onChange = store::setVibrancy,
                    )
                    if (liquid) {
                        SettingsDivider()
                        GlassSlider(
                            label = stringResource(R.string.glass_blur),
                            icon = PhosphorIcons.Regular.Aperture,
                            value = config.blurRadius,
                            range = 0f..24f,
                            readout = { "${it.roundToInt()} dp" },
                            backdrop = backdrop,
                            onChange = store::setBlur,
                        )
                        if (config.engine == dev.lelonio.square.ui.glass.GlassEngine.IOS27 && config.frost) {
                            SettingsDivider()
                            GlassSlider(
                                label = stringResource(R.string.glass_frost_density),
                                icon = PhosphorIcons.Regular.Snowflake,
                                value = config.frostOpacityScale,
                                range = 0f..1.5f,
                                readout = { "${(it * 100).roundToInt()}%" },
                                backdrop = backdrop,
                                onChange = store::setFrostOpacityScale,
                            )
                        }
                        SettingsDivider()
                        GlassSlider(
                            label = stringResource(R.string.glass_body_shade),
                            icon = PhosphorIcons.Regular.Swatches,
                            value = config.bodyShadeScale,
                            range = 0f..2.5f,
                            readout = { "${(it * 100).roundToInt()}%" },
                            backdrop = backdrop,
                            onChange = store::setBodyShadeScale,
                        )
                        SettingsDivider()
                        GlassSlider(
                            label = stringResource(R.string.glass_film),
                            icon = PhosphorIcons.Regular.Swatches,
                            value = config.surfaceOpacity,
                            range = 0f..1f,
                            readout = { "${(it * 100).roundToInt()}%" },
                            backdrop = backdrop,
                            onChange = store::setSurfaceOpacity,
                        )
                        SettingsDivider()
                        GlassSlider(
                            label = stringResource(R.string.glass_indicator),
                            icon = PhosphorIcons.Regular.Highlighter,
                            value = config.puckOpacity,
                            range = 0f..1f,
                            readout = { "${(it * 100).roundToInt()}%" },
                            backdrop = backdrop,
                            onChange = store::setPuckOpacity,
                        )
                    }
                }
            }

            // 4. Tint & Accent
            item("colour") {
                SettingsSection(stringResource(R.string.glass_group_colour)) {
                    TintRow(
                        hue = config.tintHue,
                        strength = config.tintStrength,
                        fromSystem = store.tintFromSystem,
                        backdrop = backdrop,
                        onHue = store::setTintHue,
                        onSystem = store::setTintFromSystem,
                        onStrength = store::setTintStrength,
                    )
                }
            }

            // 5. Refraction & Lighting
            if (liquid) {
                item("edges") {
                    SettingsSection(stringResource(R.string.glass_group_lighting)) {
                        GlassSlider(
                            label = stringResource(R.string.glass_rim),
                            icon = PhosphorIcons.Regular.Sparkle,
                            value = config.highlightOpacity,
                            range = 0f..1f,
                            readout = { "${(it * 100).roundToInt()}%" },
                            backdrop = backdrop,
                            onChange = store::setHighlightOpacity,
                        )
                        SettingsDivider()
                        GlassSlider(
                            label = stringResource(R.string.glass_edge_shade),
                            icon = PhosphorIcons.Regular.Stack,
                            value = config.edgeAbsorptionScale,
                            range = 0f..3f,
                            readout = { "${(it * 100).roundToInt()}%" },
                            backdrop = backdrop,
                            onChange = store::setEdgeAbsorptionScale,
                        )
                        SettingsDivider()
                        val autoLabel = stringResource(R.string.glass_light_angle_auto)
                        GlassSlider(
                            label = stringResource(R.string.glass_light_angle),
                            icon = PhosphorIcons.Regular.Sun,
                            value = if (config.lightAngleDeg >= 0f) config.lightAngleDeg else 270f,
                            range = 0f..360f,
                            readout = {
                                if (config.lightAngleDeg < 0f) autoLabel
                                else "${it.roundToInt()}°"
                            },
                            backdrop = backdrop,
                            onChange = store::setLightAngleDeg,
                            actionLabel = if (config.lightAngleDeg >= 0f) autoLabel else null,
                            onAction = { store.setLightAngleDeg(-1f) },
                        )
                        SettingsDivider()
                        GlassSlider(
                            label = stringResource(R.string.glass_refraction_depth),
                            icon = PhosphorIcons.Regular.Waves,
                            value = config.lensHeight,
                            range = 0f..1f,
                            readout = { "${(it * LENS_MAX_DP).roundToInt()} dp" },
                            backdrop = backdrop,
                            onChange = store::setLensHeight,
                        )
                        SettingsDivider()
                        GlassSlider(
                            label = stringResource(R.string.glass_refraction_amount),
                            icon = PhosphorIcons.Regular.MagicWand,
                            value = config.lensAmount,
                            range = 0f..1f,
                            readout = { "${(it * LENS_MAX_DP).roundToInt()} dp" },
                            backdrop = backdrop,
                            onChange = store::setLensAmount,
                        )
                        SettingsDivider()
                        GlassSwitch(
                            label = stringResource(R.string.glass_dispersion),
                            icon = PhosphorIcons.Regular.Sun,
                            checked = config.chromaticAberration,
                            backdrop = backdrop,
                            onChange = store::setChromaticAberration,
                        )
                        if (config.chromaticAberration) {
                            SettingsDivider()
                            GlassSlider(
                                label = stringResource(R.string.glass_dispersion_strength),
                                icon = PhosphorIcons.Regular.MagicWand,
                                value = config.dispersionStrength,
                                range = 0f..3f,
                                readout = { "${(it * 100).roundToInt()}%" },
                                backdrop = backdrop,
                                onChange = store::setDispersionStrength,
                            )
                        }
                        SettingsDivider()
                        GlassSwitch(
                            label = stringResource(R.string.glass_depth),
                            icon = PhosphorIcons.Regular.Stack,
                            checked = config.depthEffect,
                            backdrop = backdrop,
                            onChange = store::setDepthEffect,
                        )
                    }
                }
            }

            // 6. Where glass is applied
            item("where") {
                SettingsSection(stringResource(R.string.glass_group_where)) {
                    GlassSwitch(
                        label = stringResource(R.string.glass_where_bar),
                        icon = PhosphorIcons.Regular.Rows,
                        checked = config.navBarEnabled,
                        backdrop = backdrop,
                        onChange = store::setNavBarEnabled,
                    )
                    SettingsDivider()
                    GlassSwitch(
                        label = stringResource(R.string.glass_where_mini_player),
                        icon = PhosphorIcons.Regular.MusicNotes,
                        checked = config.miniPlayerEnabled,
                        backdrop = backdrop,
                        onChange = store::setMiniPlayerEnabled,
                    )
                    SettingsDivider()
                    GlassSwitch(
                        label = stringResource(R.string.glass_where_player),
                        icon = PhosphorIcons.Regular.DeviceMobile,
                        checked = config.playerEnabled,
                        backdrop = backdrop,
                        onChange = store::setPlayerEnabled,
                    )
                    SettingsDivider()
                    GlassSwitch(
                        label = stringResource(R.string.glass_bar_blur),
                        icon = PhosphorIcons.Regular.MagicWand,
                        checked = config.barBlur,
                        backdrop = backdrop,
                        onChange = store::setBarBlur,
                    )
                }
            }

            // 8. Reset
            item("reset") {
                SettingsSection(null) {
                    Text(
                        stringResource(R.string.glass_reset),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = Ink,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { store.reset() }
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun EngineSegmentedPicker(
    selected: dev.lelonio.square.ui.glass.GlassEngine,
    onSelect: (dev.lelonio.square.ui.glass.GlassEngine) -> Unit,
) {
    val accent = settingsAccent()
    val engines = listOf(
        dev.lelonio.square.ui.glass.GlassEngine.STOCK to R.string.glass_engine_stock,
        dev.lelonio.square.ui.glass.GlassEngine.IOS27 to R.string.glass_engine_ios27,
    )
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Ink.copy(alpha = 0.08f))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        engines.forEach { (engine, labelRes) ->
            val isSelected = engine == selected
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (isSelected) accent.copy(alpha = 0.24f) else Color.Transparent)
                    .clickable { onSelect(engine) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(labelRes),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = if (isSelected) accent else InkDim,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun StudioPresetChip(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .clip(ContinuousCapsule())
            .background(Ink.copy(alpha = 0.09f))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = Ink,
            maxLines = 1,
        )
    }
}

/**
 * Rebuilt live Glass Studio preview: vivid diagonal color orbs + sharp optical
 * grid lines so every engine (Stock, iOS 27) and every slider (Frost, Body shade,
 * Edge shade, Rim light, Light angle, Lens, Dispersion, Tint, Puck) responds
 * unmistakably in real time.
 */
@Composable
private fun GlassPreview(config: GlassEffectConfig) {
    var previewLight by remember { mutableStateOf(false) }
    val previewConfig = config.copy(darkGlass = !previewLight)
    val barConfig = if (previewConfig.navBarEnabled) previewConfig else previewConfig.copy(style = GlassStyle.TRANSPARENT)
    val miniConfig = if (previewConfig.miniPlayerEnabled) previewConfig else previewConfig.copy(style = GlassStyle.TRANSPARENT)
    val accent = settingsAccent()

    val engineLabel = when (config.engine) {
        dev.lelonio.square.ui.glass.GlassEngine.STOCK -> stringResource(R.string.glass_engine_stock)
        dev.lelonio.square.ui.glass.GlassEngine.IOS27 -> stringResource(R.string.glass_engine_ios27)
    }

    // Key the entire preview stage (including LayerBackdrop + Canvas + pills) so switching
    // engines, frost, style, light/dark, or surface toggles always creates a clean pipeline
    // with zero stale SharedCapture buffers.
    androidx.compose.runtime.key(
        config.engine,
        config.frost,
        config.style,
        previewLight,
        previewConfig.miniPlayerEnabled,
        previewConfig.navBarEnabled,
    ) {
        val stage = rememberLayerBackdrop()
        androidx.compose.runtime.CompositionLocalProvider(
            dev.lelonio.square.ui.glass.LocalGlassEffectConfig provides previewConfig,
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp)
                    .clip(RoundedCornerShape(24.dp)),
                contentAlignment = Alignment.Center,
            ) {
                // Vivid studio test stage recorded into its own layerBackdrop.
                androidx.compose.foundation.Canvas(
                    Modifier
                        .matchParentSize()
                        .layerBackdrop(stage),
                ) {
                    val w = size.width
                    val h = size.height
                    drawRect(
                        brush = Brush.linearGradient(
                            if (previewLight) {
                                listOf(Color(0xFFEAF4FF), Color(0xFFFFEDE2), Color(0xFFE2FFF7), Color(0xFFF3E8FF))
                            } else {
                                listOf(Color(0xFF0E1B2A), Color(0xFF2B132D), Color(0xFF0E2C2D), Color(0xFF121218))
                            },
                        ),
                    )
                    // Vibrant color orbs for tint, saturation & frost visibility
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(Color(0xFFFF6B4A).copy(alpha = 0.85f), Color.Transparent),
                            center = androidx.compose.ui.geometry.Offset(w * 0.18f, h * 0.35f),
                            radius = w * 0.40f,
                        ),
                        center = androidx.compose.ui.geometry.Offset(w * 0.18f, h * 0.35f),
                        radius = w * 0.40f,
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(Color(0xFF22D3EE).copy(alpha = 0.85f), Color.Transparent),
                            center = androidx.compose.ui.geometry.Offset(w * 0.78f, h * 0.30f),
                            radius = w * 0.38f,
                        ),
                        center = androidx.compose.ui.geometry.Offset(w * 0.78f, h * 0.30f),
                        radius = w * 0.38f,
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(accent.copy(alpha = 0.75f), Color.Transparent),
                            center = androidx.compose.ui.geometry.Offset(w * 0.50f, h * 0.85f),
                            radius = w * 0.42f,
                        ),
                        center = androidx.compose.ui.geometry.Offset(w * 0.50f, h * 0.85f),
                        radius = w * 0.42f,
                    )
                    // Crisp horizontal & diagonal optical lines so refraction & lens bend jump out
                    val stripeColor = if (previewLight) Color.Black.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.42f)
                    val stepY = h / 7f
                    for (i in 1 until 7) {
                        val y = i * stepY
                        drawRect(
                            color = if (i % 2 == 0) stripeColor else stripeColor.copy(alpha = 0.18f),
                            topLeft = androidx.compose.ui.geometry.Offset(0f, y),
                            size = androidx.compose.ui.geometry.Size(w, if (i % 2 == 0) 4.dp.toPx() else 2.dp.toPx()),
                        )
                    }
                    val stepX = w / 10f
                    for (i in 1 until 10) {
                        val x = i * stepX
                        drawLine(
                            color = stripeColor.copy(alpha = 0.25f),
                            start = androidx.compose.ui.geometry.Offset(x, 0f),
                            end = androidx.compose.ui.geometry.Offset(x, h),
                            strokeWidth = 1.dp.toPx(),
                        )
                    }
                }

                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Top chips: live engine badge + dark/light backdrop toggle
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Box(
                            Modifier
                                .clip(ContinuousCapsule())
                                .background(if (previewLight) Color.Black.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.45f))
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text(
                                engineLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (previewLight) Color(0xFF141418) else Color.White,
                            )
                        }
                        Box(
                            Modifier
                                .clip(ContinuousCapsule())
                                .background(if (previewLight) Color.Black.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.45f))
                                .clickable { previewLight = !previewLight }
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text(
                                stringResource(if (previewLight) R.string.glass_preview_light else R.string.glass_preview_dark),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (previewLight) Color(0xFF141418) else Color.White,
                            )
                        }
                    }

                    val inkColor = if (previewLight) Color(0xFF16161C) else Color.White
                    // Mini player pill (own layer so mode switches render synchronously with zero stale buffer)
                    Row(
                        Modifier
                            .fillMaxWidth(0.92f)
                            .height(48.dp)
                            .liquidGlass(
                                config = miniConfig,
                                shape = ContinuousCapsule(),
                                highlightAlpha = 0.35f,
                                ownBackdrop = stage,
                                useOwnLayer = true,
                            )
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    Brush.linearGradient(listOf(accent, Color(0xFFFF7A45))),
                                ),
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Box(
                                Modifier
                                    .fillMaxWidth(0.55f)
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(inkColor.copy(alpha = 0.72f)),
                            )
                            Box(
                                Modifier
                                    .fillMaxWidth(0.34f)
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(inkColor.copy(alpha = 0.38f)),
                            )
                        }
                        Icon(
                            PhosphorIcons.Fill.Play,
                            contentDescription = null,
                            tint = inkColor,
                            modifier = Modifier.size(18.dp),
                        )
                    }

                    // Bottom nav bar preview (own layer for instant synchronous mode switching)
                    Row(
                        Modifier
                            .padding(top = 10.dp)
                            .fillMaxWidth()
                            .liquidGlass(
                                config = barConfig,
                                shape = ContinuousCapsule(),
                                highlightAlpha = 0.35f,
                                ownBackdrop = stage,
                                useOwnLayer = true,
                            )
                            .padding(vertical = 5.dp, horizontal = 3.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PreviewTab(PhosphorIcons.Fill.House, R.string.home, selected = true, config = barConfig, light = previewLight)
                        PreviewTab(PhosphorIcons.Fill.SquaresFour, R.string.tab_new, selected = false, config = barConfig, light = previewLight)
                        PreviewTab(PhosphorIcons.Fill.Broadcast, R.string.tab_radio, selected = false, config = barConfig, light = previewLight)
                        PreviewTab(PhosphorIcons.Fill.MusicNotes, R.string.library, selected = false, config = barConfig, light = previewLight)
                        PreviewTab(PhosphorIcons.Bold.MagnifyingGlass, R.string.search, selected = false, config = barConfig, light = previewLight)
                    }
                }
            }
        }
    }
}

/** One tab of the studio preview bar, reflecting puck opacity & preview light/dark mode. */
@Composable
private fun androidx.compose.foundation.layout.RowScope.PreviewTab(
    icon: ImageVector,
    @StringRes label: Int,
    selected: Boolean,
    config: GlassEffectConfig,
    light: Boolean = false,
) {
    val activeInk = if (light) Color(0xFF121218) else Color.White
    val dimInk = activeInk.copy(alpha = 0.62f)
    val wash = if (config.puckColor.isSpecified) config.puckColor else activeInk
    Box(
        Modifier
            .weight(1f, fill = true)
            .height(44.dp)
            .then(
                if (selected) {
                    Modifier
                        .clip(ContinuousCapsule())
                        .background(wash.copy(alpha = config.puckOpacity.coerceIn(0f, 1f)))
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (selected) activeInk else dimInk,
                modifier = Modifier.size(19.dp),
            )
            Text(
                stringResource(label),
                style = MaterialTheme.typography.labelSmall,
                fontSize = 7.sp,
                lineHeight = 8.sp,
                fontWeight = FontWeight.Bold,
                color = if (selected) activeInk else dimInk,
                maxLines = 1,
            )
        }
    }
}

/**
 * The glass's own colour, picked off a strip of every hue there is.
 *
 * A strip rather than a row of swatches: the request was any colour, and a
 * gradient the width of the page holds all of them in the height of one row,
 * where a palette of presets would hold eight and still answer "not that one".
 * The circle on the left is the way back to no colour at all, and the strength
 * below it only appears once there is a colour to weaken; see #29.
 */
@Composable
private fun TintRow(
    hue: Float,
    strength: Float,
    fromSystem: Boolean,
    backdrop: Backdrop,
    onHue: (Float?) -> Unit,
    onSystem: () -> Unit,
    onStrength: (Float) -> Unit,
) {
    val on = hue >= 0f
    Column(Modifier.padding(horizontal = 18.dp, vertical = 10.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            RowIcon(PhosphorIcons.Regular.Palette)
            Text(
                stringResource(R.string.glass_tint),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Text(
                stringResource(if (on) R.string.glass_tint_clear else R.string.glass_tint_none),
                style = MaterialTheme.typography.bodyMedium,
                color = if (on) dev.lelonio.square.ui.theme.Accent else InkDim,
                modifier = Modifier
                    .clip(ContinuousCapsule())
                    .clickable(enabled = on) { onHue(null) }
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
        // What the strip shows while a finger is on it.
        //
        // Every write rebuilds the material and redraws every pane of glass on
        // the page, and a drag reports a position per frame: writing each one
        // held the main thread long enough for Android to call the app
        // unresponsive. The thumb follows the finger from here, and the
        // setting is written at most every [TINT_WRITE_MS] and again when the
        // finger lifts.
        var dragHue by remember { mutableStateOf<Float?>(null) }
        var lastWrite by remember { mutableLongStateOf(0L) }
        val shown = dragHue ?: hue
        val hues = remember {
            List(HUE_STOPS) { Color(android.graphics.Color.HSVToColor(floatArrayOf(it * 360f / (HUE_STOPS - 1), 0.8f, 1f))) }
        }
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 2.dp)
                .height(30.dp),
        ) {
            val width = constraints.maxWidth.toFloat()
            val pick = { x: Float, settled: Boolean ->
                val picked = (x / width).coerceIn(0f, 1f) * 360f
                dragHue = picked
                val now = android.os.SystemClock.uptimeMillis()
                if (settled || now - lastWrite >= TINT_WRITE_MS) {
                    lastWrite = now
                    onHue(picked)
                }
                if (settled) dragHue = null
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .align(Alignment.CenterStart)
                    .clip(ContinuousCapsule())
                    .background(Brush.horizontalGradient(hues))
                    .pointerInput(width) {
                        detectTapGestures { pick(it.x, true) }
                    }
                    .pointerInput(width) {
                        detectHorizontalDragGestures(
                            onDragEnd = { dragHue?.let { pick(width * (it / 360f), true) } },
                            onDragCancel = { dragHue = null },
                        ) { change, _ -> pick(change.position.x, false) }
                    },
            )
            if (on || dragHue != null) {
                val x = with(LocalDensity.current) { (width * (shown / 360f)).toDp() }
                Box(
                    Modifier
                        .offset(x = x - 11.dp)
                        .size(22.dp)
                        .clip(ContinuousCapsule())
                        .background(Color.White)
                        .padding(3.dp)
                        .clip(ContinuousCapsule())
                        .background(Color(android.graphics.Color.HSVToColor(floatArrayOf(shown, 0.8f, 1f))))
                        .align(Alignment.CenterStart),
                )
            }
        }
        // The handful worth a tap, and the phone's own accent beside them: the
        // strip has every colour, but nobody drags to find plain red.
        Row(
            Modifier.padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val accent = Color(LocalContext.current.getColor(android.R.color.system_accent1_400))
                Swatch(colour = accent, selected = fromSystem, onClick = onSystem)
            }
            PRESET_HUES.forEach { preset ->
                Swatch(
                    colour = Color(android.graphics.Color.HSVToColor(floatArrayOf(preset, 0.8f, 1f))),
                    selected = !fromSystem && on && kotlin.math.abs(hue - preset) < 1f,
                    onClick = { onHue(preset) },
                )
            }
        }
        if (on) {
            GlassSlider(
                label = stringResource(R.string.glass_tint_strength),
                value = strength,
                range = 0f..1f,
                readout = { "${(it * 100).roundToInt()}%" },
                backdrop = backdrop,
                onChange = onStrength,
                padded = false,
            )
        }
    }
}

/** One colour to tap, lit while it is the one in use. */
@Composable
private fun Swatch(colour: Color, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(26.dp)
            .clip(ContinuousCapsule())
            .background(if (selected) Ink else Color.Transparent)
            .padding(if (selected) 3.dp else 0.dp)
            .clip(ContinuousCapsule())
            .background(colour)
            .clickable(onClick = onClick),
    )
}

/**
 * How often a drag along the strip is allowed to write the setting.
 *
 * Every write rebuilds the material, and this page is made of it: a dozen
 * panes, each re-applying a chain of shaders. At sixteen writes a second the
 * main thread never caught up and Android called the app unresponsive, twice.
 * The strip's own thumb follows the finger at full speed from state that costs
 * nothing; this is only how often the rest of the app is told.
 */
private const val TINT_WRITE_MS = 250L

/** Stops in the hue strip: enough that the gradient has no visible banding. */
private const val HUE_STOPS = 13

/** Red, orange, yellow, green, cyan, blue, violet, magenta. */
private val PRESET_HUES = listOf(0f, 32f, 52f, 130f, 186f, 220f, 268f, 310f)

/**
 * One number, with what it currently is.
 *
 * The readout is in the unit the number means rather than the 0..1 it is stored
 * as: "19 dp" is something you can see on the screen in front of you, and "0.4"
 * is a number about a number.
 */
@Composable
private fun GlassSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    readout: (Float) -> String,
    backdrop: Backdrop,
    icon: ImageVector? = null,
    onChange: (Float) -> Unit,
    /** False where the caller has already indented it; see TintRow. */
    padded: Boolean = true,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        if (padded) Modifier.padding(horizontal = 18.dp, vertical = 8.dp) else Modifier.padding(top = 10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            icon?.let { RowIcon(it) }
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            if (actionLabel != null && onAction != null) {
                Text(
                    actionLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = settingsAccent(),
                    modifier = Modifier
                        .clip(ContinuousCapsule())
                        .background(settingsAccent().copy(alpha = 0.14f))
                        .clickable(onClick = onAction)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            Text(
                readout(value),
                style = MaterialTheme.typography.bodyMedium,
                color = InkDim,
            )
        }
        // Drawn rather than made of glass, which every row of this page used
        // to be. Each liquid slider and toggle records a backdrop layer of its
        // own, and a page with a dozen of them on screen rebuilds a dozen
        // layers per frame: scrolling it held the main thread long enough for
        // Android to call the app unresponsive. The real material is above, in
        // the preview, where one surface shows what all these numbers do.
        dev.lelonio.square.ui.glass.LiquidSlider(
            value = { value.coerceIn(range.start, range.endInclusive) },
            onValueChange = onChange,
            valueRange = range,
            visibilityThreshold = ((range.endInclusive - range.start) * 0.001f).coerceAtLeast(0.0005f),
            backdrop = backdrop,
            accentColor = settingsAccent(),
            trackColor = Ink.copy(alpha = 0.20f),
            modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
            label = label,
            reading = { readout(value) },
            inList = true,
        )
    }
}

@Composable
private fun GlassSwitch(
    label: String,
    checked: Boolean,
    backdrop: Backdrop,
    icon: ImageVector? = null,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .switchRow(checked, onChange)
            .padding(start = 18.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        icon?.let { RowIcon(it) }
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
        }
        PlainToggle(checked = checked)
    }
}

/**
 * The settings page's own row shapes, shared with this file.
 *
 * Copies rather than the originals only because those are private to
 * [SettingsScreen]; if a third file ever needs them they should move.
 */
@Composable
internal fun SettingsSection(title: String?, content: @Composable () -> Unit) {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
        if (title != null) Text(
            title.uppercase(),
            style = MaterialTheme.typography.labelLarge,
            color = InkDim,
            modifier = Modifier.padding(start = 6.dp, bottom = 8.dp),
        )
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Ink.copy(alpha = 0.07f))
                .border(0.75.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(22.dp)),
            content = { content() },
        )
    }
}

@Composable
internal fun SettingsDivider() {
    androidx.compose.material3.HorizontalDivider(
        color = Ink.copy(alpha = 0.06f),
        // Indented to where the words start, not to the card's edge: a line
        // that runs under the icons cuts the column of them in half.
        modifier = Modifier.padding(start = ROW_TEXT_START, end = 18.dp),
    )
}

/**
 * The mark at the head of a row.
 *
 * Every row used to be the same: a word on the left and a number on the right,
 * a dozen of them stacked, and finding the one you came for meant reading all
 * of them. A glyph in a tinted tile gives each row something to recognise it
 * by before the word is read, and gives the column a rhythm.
 */
@Composable
internal fun RowIcon(icon: ImageVector) {
    val accent = settingsAccent()
    Box(
        Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(accent.copy(alpha = 0.18f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(17.dp))
    }
}

/** Where a row's words begin, icon and its gap included. */
internal val ROW_TEXT_START = 60.dp

/**
 * What the settings are marked in: the glass's colour where it has been given
 * one, and the app's own accent otherwise.
 *
 * Somebody who has just made every pane of the app cyan does not want the page
 * that did it marked in green; the tiles and the ticks follow the choice.
 */
@Composable
internal fun settingsAccent(): Color = LocalSettingsAccent.current ?: dev.lelonio.square.ui.theme.Accent

/**
 * The accent for one whole page, worked out once.
 *
 * Every mark and every control used to read the glass settings for itself, and
 * each read is a collector on a flow, made and thrown away as the list
 * recycles its rows. A page has one answer; it is provided here.
 */
internal val LocalSettingsAccent = androidx.compose.runtime.compositionLocalOf<Color?> { null }

/** The colour that local carries, worked out from the glass and the theme. */
@Composable
internal fun rememberSettingsAccent(): Color {
    val context = LocalContext.current
    val store = remember(context) { (context.applicationContext as SquareApplication).glass }
    val config by store.config.collectAsStateWithLifecycle()
    val accent = dev.lelonio.square.ui.theme.Accent
    if (config.tintHue < 0f) return accent
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(accent.toArgb(), hsv)
    val strength = config.tintStrength.coerceIn(0f, 1f)
    val saturation = (hsv[1] + (ACCENT_SATURATION - hsv[1]) * strength).coerceIn(0f, 1f)
    return Color(
        android.graphics.Color.HSVToColor(
            floatArrayOf(config.tintHue, saturation, hsv[2].coerceAtLeast(ACCENT_MIN_VALUE)),
        ),
    )
}

/** How coloured a tinted mark goes, and how dark it is allowed to be. */
private const val ACCENT_SATURATION = 0.7f
private const val ACCENT_MIN_VALUE = 0.75f

@Composable
internal fun SettingsChoiceRow(
    label: String,
    selected: Boolean,
    icon: ImageVector? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        icon?.let { RowIcon(it) }
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (selected) Ink else InkDim,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                PhosphorIcons.Regular.Check,
                contentDescription = null,
                tint = dev.lelonio.square.ui.theme.Accent,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/**
 * A slider that costs nothing to draw: a track, a fill and a knob.
 *
 * See the note where this replaced the liquid one — a settings list is a dozen
 * controls at once, and the glass ones each record a layer of the screen.
 */
@Composable
internal fun PlainSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    /** What it sets and what it stands at, for a screen reader. */
    label: String? = null,
    reading: String? = null,
) {
    val accent = settingsAccent()
    val span = (range.endInclusive - range.start).takeIf { it > 0f } ?: 1f
    BoxWithConstraints(modifier.fillMaxWidth().height(28.dp)) {
        val width = constraints.maxWidth.toFloat()
        val fraction = ((value - range.start) / span).coerceIn(0f, 1f)
        // Read through this: the gestures below are kept for as long as the
        // slider is, and went on setting what the first one of them had set,
        // which in the equalizer is the output chosen before.
        val latest by androidx.compose.runtime.rememberUpdatedState(onChange)
        val pick = { x: Float -> latest(range.start + (x / width).coerceIn(0f, 1f) * span) }
        Box(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .align(Alignment.CenterStart)
                .clip(ContinuousCapsule())
                .background(Ink.copy(alpha = 0.22f)),
        )
        Box(
            Modifier
                .fillMaxWidth(fraction)
                .height(6.dp)
                .align(Alignment.CenterStart)
                .clip(ContinuousCapsule())
                .background(accent),
        )
        Box(
            Modifier
                .offset(x = with(LocalDensity.current) { (width * fraction).toDp() } - 11.dp)
                .size(22.dp)
                .align(Alignment.CenterStart)
                .softShadow(ContinuousCapsule(), elevation = 6.dp)
                .clip(ContinuousCapsule())
                .background(Color.White),
        )
        Box(
            Modifier
                .matchParentSize()
                .sliderSemantics({ value }, range, label, reading?.let { { it } }, onChange)
                .pointerInput(width, range) { detectTapGestures { pick(it.x) } }
                .pointerInput(width, range) {
                    detectHorizontalDragGestures { change, _ -> pick(change.position.x) }
                },
        )
    }
}

/** A row that is a switch: tapped anywhere on it, and read out as one, with its label and state. */
internal fun Modifier.switchRow(checked: Boolean, onChange: (Boolean) -> Unit): Modifier =
    toggleable(value = checked, role = Role.Switch, onValueChange = onChange)

/**
 * iOS 26/27 Liquid Glass capsule toggle.
 *
 * Pure Compose GPU drawing (zero per-row RenderEffect backdrop layers) so long
 * settings lists stay locked at 120fps while keeping the iconic wide capsule
 * thumb, clear refractive swell on toggle/press, thick glossy side meniscus,
 * and theme-accent internal edge bounce.
 */
@Composable
internal fun PlainToggle(
    checked: Boolean,
    label: String? = null,
    accent: Color = Color.Unspecified,
    onChange: ((Boolean) -> Unit)? = null,
) {
    val resolvedAccent = if (accent.isSpecified) accent else settingsAccent()
    var firstRender by remember { mutableStateOf(true) }
    var pulsing by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(checked) {
        if (firstRender) {
            firstRender = false
        } else {
            pulsing = true
            kotlinx.coroutines.delay(220L)
            pulsing = false
        }
    }
    var pressing by remember { mutableStateOf(false) }
    val lensActive = pressing || pulsing
    val lens by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (lensActive) 1f else 0f,
        animationSpec = if (lensActive) {
            androidx.compose.animation.core.spring(
                dampingRatio = 0.72f,
                stiffness = 720f,
            )
        } else {
            androidx.compose.animation.core.spring(
                dampingRatio = 0.86f,
                stiffness = 380f,
            )
        },
        label = "toggleLens",
    )
    val trackColor by androidx.compose.animation.animateColorAsState(
        targetValue = if (checked) resolvedAccent else Ink.copy(alpha = 0.16f),
        animationSpec = androidx.compose.animation.core.tween(durationMillis = 180),
        label = "toggleTrack",
    )
    val knobX by androidx.compose.animation.core.animateDpAsState(
        targetValue = if (checked) 20.dp else 2.dp,
        animationSpec = androidx.compose.animation.core.spring(
            stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow,
            dampingRatio = 0.72f,
        ),
        label = "toggleKnob",
    )
    Box(
        Modifier
            .size(width = 56.dp, height = 28.dp)
            .then(
                if (onChange == null) Modifier
                else Modifier
                    .semantics { label?.let { contentDescription = it } }
                    .switchRow(checked, onChange)
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                pressing = event.changes.any { it.pressed }
                            }
                        }
                    },
            ),
        contentAlignment = Alignment.CenterStart,
    ) {
        // Capsule track (clipped separately so the lens thumb can overhang cleanly)
        Box(
            Modifier
                .matchParentSize()
                .clip(ContinuousCapsule())
                .background(
                    Brush.verticalGradient(
                        listOf(
                            trackColor.copy(alpha = if (checked) 0.96f else trackColor.alpha * 1.15f),
                            trackColor.copy(alpha = if (checked) 0.84f else trackColor.alpha * 0.85f),
                        ),
                    ),
                )
                .border(
                    width = 0.75.dp,
                    brush = Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = if (checked) 0.34f else 0.24f),
                            Color.White.copy(alpha = 0.06f),
                        ),
                    ),
                    shape = ContinuousCapsule(),
                ),
        )
        // iOS 26/27 wide pill capsule thumb with refractive clear-lens swell
        val thumbScaleX = 1f + 0.24f * lens
        val thumbScaleY = 1f + 0.34f * lens
        val centerAlpha = 1f - 0.88f * lens
        Box(
            Modifier
                .offset(x = knobX)
                .align(Alignment.CenterStart)
                .size(width = 34.dp, height = 24.dp)
                .graphicsLayer {
                    scaleX = thumbScaleX
                    scaleY = thumbScaleY
                }
                .softShadow(ContinuousCapsule(), elevation = (4f + 6f * lens).dp)
                .drawBehind {
                    val cr = androidx.compose.ui.geometry.CornerRadius(size.height / 2f, size.height / 2f)
                    // Pearl frosted fill at rest -> crystal clear window when swelled
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = centerAlpha),
                                Color(0xFFEBEBF3).copy(alpha = centerAlpha),
                            ),
                        ),
                        cornerRadius = cr,
                    )
                    // Thick glossy white refractive side meniscus (visible at rest, pronounced when swelled)
                    val sideAlpha = 0.20f + 0.62f * lens
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            0f to Color.White.copy(alpha = sideAlpha),
                            0.20f to Color.White.copy(alpha = sideAlpha * 0.20f),
                            0.5f to Color.Transparent,
                            0.80f to Color.White.copy(alpha = sideAlpha * 0.20f),
                            1f to Color.White.copy(alpha = sideAlpha),
                        ),
                        cornerRadius = cr,
                    )
                    // Top & bottom curved specular glass sheen
                    val rimAlpha = 0.48f + 0.38f * lens
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            0f to Color.White.copy(alpha = rimAlpha),
                            0.28f to Color.Transparent,
                            0.72f to Color.Transparent,
                            1f to Color.White.copy(alpha = rimAlpha * 0.65f),
                        ),
                        cornerRadius = cr,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = (0.75f + 0.85f * lens).dp.toPx()),
                    )
                    // Accent-colored internal reflection rim wrapping the glass capsule
                    if (lens > 0.03f || checked) {
                        val bounceColor = if (checked) resolvedAccent else Color.White
                        val bounceAlpha = if (checked) (0.28f + 0.56f * lens) else (0.18f * lens)
                        drawRoundRect(
                            color = bounceColor.copy(alpha = bounceAlpha),
                            cornerRadius = cr,
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = (0.65f + 0.45f * lens).dp.toPx()),
                        )
                    }
                },
        )
    }
}
