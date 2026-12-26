package dev.lelonio.square.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.bold.Plus
import com.adamglin.phosphoricons.regular.Queue
import com.adamglin.phosphoricons.regular.Trash
import dev.lelonio.square.R
import dev.lelonio.square.ui.glass.backdrop.Backdrop
import dev.lelonio.square.ui.player.GlassSurface
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Holds the currently playing song's artwork color (or `null` when nothing is playing),
 * read only while actively swiping so song changes never recompose idle list rows.
 */
val LocalPlayingArtTint = staticCompositionLocalOf<State<Color?>> {
    mutableStateOf(null)
}

/**
 * Spotify-style horizontal swipe wrapper with art-tinted Liquid Glass action pills.
 *
 * - Swipe **right** (`offset > 0`): Add to Queue ([onQueue]), or remove ([onRemove]) if [onQueue] is null.
 * - Swipe **left** (`offset < 0`): Add to Playlist ([onAddToPlaylist]).
 *
 * Pills dynamically tint to match the currently playing artwork (or neutral grey when
 * nothing is playing) and render only while dragging (`offset != 0`) for zero idle cost.
 */
@Composable
fun SwipeToQueue(
    onQueue: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onAddToPlaylist: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
    backdrop: Backdrop? = null,
    content: @Composable () -> Unit,
) {
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val playingArtTintState = LocalPlayingArtTint.current

    val queueNow by rememberUpdatedState(onQueue)
    val playlistNow by rememberUpdatedState(onAddToPlaylist)
    val removeNow by rememberUpdatedState(onRemove)

    val canSwipeRight = onQueue != null || onRemove != null
    val canSwipeLeft = onAddToPlaylist != null

    val threshold = with(density) { THRESHOLD.toPx() }
    val maximum = with(density) { MAX_DRAG.toPx() }

    val dragging by remember {
        derivedStateOf { abs(offset.value) > 0.5f }
    }
    val swipingRight by remember {
        derivedStateOf { offset.value > 0f }
    }
    val progress by remember {
        derivedStateOf { (abs(offset.value) / threshold).coerceIn(0f, 1f) }
    }
    val armed by remember {
        derivedStateOf { abs(offset.value) >= threshold }
    }

    var wasArmed by remember { mutableStateOf(false) }
    LaunchedEffect(armed) {
        if (armed && !wasArmed) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        wasArmed = armed
    }

    val iconScale by animateFloatAsState(
        targetValue = if (armed) 1.18f else 0.88f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "swipeIconScale",
    )

    val snapSpring = remember {
        spring<Float>(
            dampingRatio = 0.74f,
            stiffness = Spring.StiffnessMedium,
        )
    }

    Box(modifier.fillMaxWidth()) {
        // Liquid Glass pill mounted only while actively swiping — zero idle cost.
        if (dragging) {
            val isRight = swipingRight
            val isRemoveOnly = isRight && onQueue == null && onRemove != null
            val rawArt = playingArtTintState.value
            val artTint = remember(rawArt) {
                if (rawArt != null && rawArt.isSpecified) {
                    val lum = rawArt.luminance()
                    when {
                        // Keep dark artwork tints vibrant enough to show through frosted glass.
                        lum < 0.08f -> lerp(rawArt, Color.White, 0.28f)
                        // Slightly temper very bright tints so white icons/text stay crisp.
                        lum > 0.65f -> lerp(rawArt, Color(0xFF1F1F26), 0.35f)
                        else -> rawArt
                    }
                } else {
                    NeutralGlassGrey
                }
            }
            val pillTint = if (isRemoveOnly) MaterialTheme.colorScheme.error else artTint
            val baseAlpha = (0.18f + 0.24f * progress).coerceIn(0f, 0.46f)
            val rimTopAlpha = if (armed) 0.78f else 0.48f
            val rimBottomAlpha = if (armed) 0.34f else 0.18f
            val revealWidthDp = with(density) { abs(offset.value).toDp() }
            val shape = RoundedCornerShape(18.dp)

            val pillContent: @Composable () -> Unit = {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .fillMaxHeight()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.White.copy(alpha = if (armed) 0.28f else 0.16f),
                                    pillTint.copy(alpha = baseAlpha),
                                    pillTint.copy(alpha = (baseAlpha + 0.18f).coerceAtMost(0.62f)),
                                ),
                            ),
                        )
                        .border(
                            width = if (armed) 1.dp else 0.8.dp,
                            brush = Brush.verticalGradient(
                                listOf(
                                    Color.White.copy(alpha = rimTopAlpha),
                                    pillTint.copy(alpha = rimTopAlpha * 0.45f),
                                    Color.White.copy(alpha = rimBottomAlpha),
                                ),
                            ),
                            shape = shape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .padding(horizontal = 10.dp)
                            .graphicsLayer {
                                alpha = (0.40f + 0.60f * progress).coerceIn(0f, 1f)
                                scaleX = iconScale
                                scaleY = iconScale
                            },
                    ) {
                        val icon = when {
                            isRemoveOnly -> PhosphorIcons.Regular.Trash
                            isRight -> PhosphorIcons.Regular.Queue
                            else -> PhosphorIcons.Bold.Plus
                        }
                        Icon(
                            icon,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(22.dp),
                        )
                        if (revealWidthDp >= 98.dp) {
                            Text(
                                text = stringResource(
                                    when {
                                        isRemoveOnly -> R.string.delete
                                        isRight -> R.string.swipe_queue
                                        else -> R.string.swipe_playlist
                                    },
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            Box(
                Modifier
                    .matchParentSize()
                    .padding(horizontal = 6.dp, vertical = 3.dp),
                contentAlignment = if (isRight) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                val pillModifier = Modifier
                    .width((revealWidthDp - 8.dp).coerceAtLeast(0.dp))
                    .fillMaxHeight()
                    .clip(shape)

                if (backdrop != null) {
                    GlassSurface(
                        backdrop = backdrop,
                        shape = shape,
                        blurScale = 1.6f,
                        minBlurDp = 16f,
                        surfaceColor = pillTint.copy(alpha = baseAlpha),
                        modifier = pillModifier,
                    ) {
                        pillContent()
                    }
                } else {
                    Box(pillModifier) {
                        pillContent()
                    }
                }
            }
        }

        Box(
            Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = offset.value }
                .pointerInput(canSwipeRight, canSwipeLeft) {
                    if (!canSwipeRight && !canSwipeLeft) return@pointerInput
                    var rawDrag = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { rawDrag = offset.value },
                        onDragEnd = {
                            val currentOffset = offset.value
                            val q = queueNow
                            val p = playlistNow
                            val r = removeNow
                            when {
                                q != null && currentOffset >= threshold -> {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    q()
                                    scope.launch { offset.animateTo(0f, snapSpring) }
                                }
                                r != null && q == null && currentOffset >= threshold -> {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    scope.launch {
                                        offset.animateTo(size.width.toFloat(), tween(180))
                                        r()
                                    }
                                }
                                p != null && -currentOffset >= threshold -> {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    p()
                                    scope.launch { offset.animateTo(0f, snapSpring) }
                                }
                                else -> scope.launch { offset.animateTo(0f, snapSpring) }
                            }
                            rawDrag = 0f
                        },
                        onDragCancel = {
                            rawDrag = 0f
                            scope.launch { offset.animateTo(0f, snapSpring) }
                        },
                    ) { change, dragAmount ->
                        val minRaw = if (canSwipeLeft) -(threshold + (maximum - threshold) / 0.35f) else 0f
                        val maxRaw = if (canSwipeRight) (threshold + (maximum - threshold) / 0.35f) else 0f
                        val nextRaw = (rawDrag + dragAmount).coerceIn(minRaw, maxRaw)
                        if (nextRaw != rawDrag) {
                            change.consume()
                            rawDrag = nextRaw
                            // Elastic rubber-band damping past the commit threshold.
                            val damped = when {
                                abs(rawDrag) <= threshold -> rawDrag
                                rawDrag > 0f -> (threshold + (rawDrag - threshold) * 0.35f).coerceAtMost(maximum)
                                else -> -(threshold + (-rawDrag - threshold) * 0.35f).coerceAtMost(maximum)
                            }
                            scope.launch { offset.snapTo(damped) }
                        }
                    }
                },
        ) {
            content()
        }
    }
}

private val THRESHOLD = 76.dp
private val MAX_DRAG = 136.dp
private val NeutralGlassGrey = Color(0xFF8E8E98)
