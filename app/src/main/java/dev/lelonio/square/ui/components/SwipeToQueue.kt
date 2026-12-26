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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
import dev.lelonio.square.ui.theme.Accent
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Spotify-style horizontal swipe wrapper with Liquid Glass action pills.
 *
 * - Swipe **right** (`offset > 0`): Add to Queue ([onQueue]), or remove ([onRemove]) if [onQueue] is null.
 * - Swipe **left** (`offset < 0`): Add to Playlist ([onAddToPlaylist]).
 *
 * The Liquid Glass pill is only composed while a swipe is active (`offset != 0`)
 * and clips dynamically to the exposed gap so the row remains transparent over
 * artwork backgrounds with zero idle scroll overhead.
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
            val baseTint = when {
                isRemoveOnly -> MaterialTheme.colorScheme.error
                isRight -> QueueSwipeTint
                else -> PlaylistSwipeTint
            }
            val accentBlend = if (isRemoveOnly) baseTint else androidx.compose.ui.graphics.lerp(baseTint, Accent, 0.25f)
            val fillAlpha = 0.42f + 0.30f * progress
            val borderAlpha = if (armed) 0.62f else 0.32f
            val revealWidthDp = with(density) { abs(offset.value).toDp() }
            val shape = RoundedCornerShape(16.dp)

            val pillContent: @Composable () -> Unit = {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .fillMaxHeight()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.White.copy(alpha = if (armed) 0.22f else 0.12f),
                                    accentBlend.copy(alpha = fillAlpha),
                                    accentBlend.copy(alpha = (fillAlpha + 0.14f).coerceAtMost(0.92f)),
                                ),
                            ),
                        )
                        .border(
                            width = if (armed) 1.dp else 0.75.dp,
                            brush = Brush.verticalGradient(
                                listOf(
                                    Color.White.copy(alpha = borderAlpha),
                                    accentBlend.copy(alpha = borderAlpha * 0.65f),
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
                                alpha = (0.35f + 0.65f * progress).coerceIn(0f, 1f)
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
                        blurScale = 1.2f,
                        minBlurDp = 12f,
                        surfaceColor = accentBlend.copy(alpha = fillAlpha),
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
private val QueueSwipeTint = Color(0xFF7C6CF6)
private val PlaylistSwipeTint = Color(0xFF8B6DF8)
