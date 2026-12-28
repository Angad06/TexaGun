// SPDX-License-Identifier: GPL-3.0-or-later
package dev.antigravity.fluidengine.ui.fluid

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.ArrowLeft
import com.adamglin.phosphoricons.regular.CaretRight
import com.adamglin.phosphoricons.regular.Check
import dev.antigravity.fluidengine.ui.theme.FluidTone

// ---------------------------------------------------------------------------
// Shapes, Radii, Motion
// ---------------------------------------------------------------------------

val FluidCapsuleShape: Shape = CircleShape

fun ContinuousCornerShape(radius: Dp): Shape = RoundedCornerShape(radius)

object FluidRadius {
    val Control: Dp = 14.dp
    val Card: Dp = 20.dp
    val Group: Dp = 22.dp
    val Sheet: Dp = 28.dp
}

object FluidMotion {
    fun <T> snappy() = spring<T>(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium)
    fun <T> smooth() = spring<T>(dampingRatio = 0.92f, stiffness = Spring.StiffnessMediumLow)
    fun <T> express() = spring<T>(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow)
    fun <T> standard() = spring<T>(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)
    fun <T> fluid() = spring<T>(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)
    const val QuickMs: Int = 180
}

// ---------------------------------------------------------------------------
// Glass backdrop state & locals (mapped cleanly to HexaGun styling)
// ---------------------------------------------------------------------------

@Stable
class GlassBackdropState {
    val ready: Boolean = true
}

@Stable
class GlassTint(val color: Color = Color.Transparent, val alpha: Float = 0f)

val LocalGlassBackdrop = compositionLocalOf { GlassBackdropState() }

@Composable
fun currentGlassBackdrop(): GlassBackdropState = LocalGlassBackdrop.current

@Composable
fun rememberGlassBackdrop(): GlassBackdropState = remember { GlassBackdropState() }

@Composable
fun rememberCombinedGlassBackdrop(first: GlassBackdropState, second: GlassBackdropState): GlassBackdropState =
    remember(first, second) { first }

fun Modifier.glassBackdropSource(state: GlassBackdropState): Modifier = this

// ---------------------------------------------------------------------------
// Modal & Notification host states
// ---------------------------------------------------------------------------

@Stable
class FluidGlassModalHostState

val LocalFluidGlassModalHostState = compositionLocalOf<FluidGlassModalHostState?> { null }

@Composable
fun rememberFluidGlassModalHostState(): FluidGlassModalHostState = remember { FluidGlassModalHostState() }

@Composable
fun FluidGlassModalHost(state: FluidGlassModalHostState, backdrop: GlassBackdropState) {
    // Alerts and portals render inline via Compose AlertDialog / overlay Box.
}

enum class FluidNotificationTone { Info, Success, Warning, Error }

data class FluidNotification(
    val message: String,
    val tone: FluidNotificationTone = FluidNotificationTone.Info,
    val group: String = "",
)

@Stable
class FluidNotificationHostState {
    var message by mutableStateOf<String?>(null)
        private set
    var tone by mutableStateOf(FluidNotificationTone.Info)
        private set

    fun show(text: String, tone: FluidNotificationTone = FluidNotificationTone.Info) {
        this.message = text
        this.tone = tone
    }

    fun show(notification: FluidNotification) {
        show(notification.message, notification.tone)
    }

    fun dismiss() {
        message = null
    }
}

val LocalFluidNotificationHostState = compositionLocalOf<FluidNotificationHostState?> { null }

// ---------------------------------------------------------------------------
// Overscroll & Title collapse shims
// ---------------------------------------------------------------------------

@Stable
class FluidEdgeOverscrollState {
    val offsetPx: Float = 0f
}

@Composable
fun rememberFluidEdgeOverscroll(scrollState: Any? = null): FluidEdgeOverscrollState =
    remember { FluidEdgeOverscrollState() }

fun Modifier.fluidOverscrollEdge(state: FluidEdgeOverscrollState): Modifier = this
fun Modifier.fluidOverscrollContent(state: FluidEdgeOverscrollState): Modifier = this

interface FluidCollapseScroll {
    val firstVisibleItemIndex: Int
    val firstVisibleItemScrollOffset: Int
    val hasItems: Boolean
    suspend fun scrollToTop()
}

@Stable
class FluidTitleCollapseState(
    val title: String,
    val scroll: FluidCollapseScroll,
    val horizontalPadding: Dp,
    val topBarHeight: Dp,
)

@Composable
fun rememberFluidTitleCollapse(
    title: String,
    scroll: FluidCollapseScroll,
    horizontalPadding: Dp = 20.dp,
    topBarHeight: Dp = 56.dp,
): FluidTitleCollapseState = remember(title, scroll, horizontalPadding, topBarHeight) {
    FluidTitleCollapseState(title, scroll, horizontalPadding, topBarHeight)
}

@Composable
fun rememberFluidTitleSnapFling(collapse: FluidTitleCollapseState): FlingBehavior =
    ScrollableDefaults.flingBehavior()

fun Modifier.fluidTitleCollapseOrigin(collapse: FluidTitleCollapseState): Modifier = this

object FluidScreenDefaults {
    val ControlRowHeight: Dp = 56.dp
    val ContentMaxWidth: Dp = 640.dp
    fun topBarHeight(): Dp = 64.dp
}

fun fluidScreenPadding(maxWidth: Dp, margin: Dp, contentMaxWidth: Dp): Dp = margin

@Composable
fun FluidCollapsingTitle(title: String, collapse: FluidTitleCollapseState) {
    Text(
        text = title,
        style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 16.dp),
    )
}

@Composable
fun FluidCollapsingTopBar(
    title: String,
    collapse: FluidTitleCollapseState,
    backdrop: GlassBackdropState,
    barTint: GlassTint = GlassTint(),
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    contentTranslation: () -> Float = { 0f },
) {
    val showSmall = collapse.scroll.firstVisibleItemScrollOffset > 72
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = if (showSmall) MaterialTheme.colorScheme.surface.copy(alpha = 0.92f) else Color.Transparent,
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(FluidScreenDefaults.ControlRowHeight)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = PhosphorIcons.Regular.ArrowLeft,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            if (showSmall) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Pressable modifiers
// ---------------------------------------------------------------------------

enum class FluidPressGrip { Immediate, YieldsToScroll }

fun Modifier.fluidPressable(
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    role: Role? = null,
    grip: FluidPressGrip = FluidPressGrip.Immediate,
): Modifier = if (onClick != null) {
    this.clickable(enabled = enabled, role = role, onClick = onClick)
} else {
    this
}

fun Modifier.fluidRowPressable(
    onClick: (() -> Unit)?,
    shape: Shape? = null,
    role: Role? = Role.Button,
): Modifier {
    val clipped = if (shape != null) this.clip(shape) else this
    return if (onClick != null) {
        clipped.clickable(role = role, onClick = onClick)
    } else {
        clipped
    }
}

// ---------------------------------------------------------------------------
// Buttons, Badges, Spinners, Alerts, TextFields
// ---------------------------------------------------------------------------

enum class FluidButtonStyle { Filled, Tinted, Plain, Destructive }

@Composable
fun FluidButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: FluidButtonStyle = FluidButtonStyle.Filled,
    fillWidth: Boolean = false,
    grip: FluidPressGrip = FluidPressGrip.Immediate,
    leading: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = when (style) {
        FluidButtonStyle.Filled -> ButtonDefaults.buttonColors(
            containerColor = scheme.primary,
            contentColor = scheme.onPrimary,
        )
        FluidButtonStyle.Tinted -> ButtonDefaults.buttonColors(
            containerColor = scheme.onSurface.copy(alpha = 0.12f),
            contentColor = scheme.onSurface,
        )
        FluidButtonStyle.Plain -> ButtonDefaults.textButtonColors(
            contentColor = scheme.onSurface,
        )
        FluidButtonStyle.Destructive -> ButtonDefaults.buttonColors(
            containerColor = scheme.error.copy(alpha = 0.16f),
            contentColor = scheme.error,
        )
    }
    val m = if (fillWidth) modifier.fillMaxWidth() else modifier
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = FluidCapsuleShape,
        colors = colors,
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
        modifier = m.heightIn(min = 44.dp),
    ) {
        if (leading != null) {
            Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) { leading() }
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun FluidSpinner(
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
    color: Color = MaterialTheme.colorScheme.onSurface,
) {
    CircularProgressIndicator(
        modifier = modifier.size(size),
        color = color,
        strokeWidth = 2.dp,
    )
}

@Composable
fun FluidStatusBadge(
    text: String,
    modifier: Modifier = Modifier,
    tone: FluidTone = FluidTone.Neutral,
) {
    val scheme = MaterialTheme.colorScheme
    val (bg, fg) = when (tone) {
        FluidTone.Neutral -> scheme.onSurface.copy(alpha = 0.1f) to scheme.onSurfaceVariant
        FluidTone.Info -> Color(0xFF0A84FF).copy(alpha = 0.18f) to Color(0xFF0A84FF)
        FluidTone.Accent -> scheme.primary.copy(alpha = 0.18f) to scheme.primary
        FluidTone.Success -> Color(0xFF34C759).copy(alpha = 0.18f) to Color(0xFF34C759)
        FluidTone.Warning -> Color(0xFFFF9F0A).copy(alpha = 0.18f) to Color(0xFFFF9F0A)
        FluidTone.Danger -> scheme.error.copy(alpha = 0.18f) to scheme.error
    }
    Box(
        modifier = modifier
            .clip(FluidCapsuleShape)
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = fg, maxLines = 1)
    }
}

@Composable
fun FluidInlineMessage(
    message: String,
    modifier: Modifier = Modifier,
    title: String? = null,
    tone: FluidTone = FluidTone.Neutral,
    leading: (@Composable () -> Unit)? = null,
    glass: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val tint = when (tone) {
        FluidTone.Neutral -> scheme.onSurfaceVariant
        FluidTone.Info -> Color(0xFF0A84FF)
        FluidTone.Accent -> scheme.primary
        FluidTone.Success -> Color(0xFF34C759)
        FluidTone.Warning -> Color(0xFFFF9F0A)
        FluidTone.Danger -> scheme.error
    }
    val bg = if (glass) tint.copy(alpha = 0.12f) else scheme.surfaceVariant.copy(alpha = 0.6f)
    val shape = ContinuousCornerShape(FluidRadius.Control)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .border(0.75.dp, tint.copy(alpha = 0.25f), shape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (leading != null) {
            CompositionLocalProvider(LocalContentColor provides tint) {
                Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) { leading() }
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (!title.isNullOrBlank()) {
                Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = scheme.onSurface)
            }
            Text(message, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurface)
        }
    }
}

@Composable
fun FluidTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    singleLine: Boolean = true,
    enabled: Boolean = true,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        singleLine = singleLine,
        shape = ContinuousCornerShape(FluidRadius.Control),
        placeholder = { Text(placeholder) },
    )
}

class FluidAlertAction(
    val label: String,
    val onClick: () -> Unit,
    val emphasis: Emphasis = Emphasis.Default,
) {
    enum class Emphasis { Default, Preferred, Destructive }
}

@Composable
fun <T> FluidAlert(
    item: T?,
    onDismissRequest: () -> Unit,
    title: @Composable (T) -> Unit,
    message: @Composable (T) -> Unit,
    actions: @Composable (T) -> List<FluidAlertAction>,
) {
    if (item == null) return
    val list = actions(item)
    val confirm = list.lastOrNull()
    val dismiss = if (list.size > 1) list.first() else null
    val scheme = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { title(item) },
        text = { message(item) },
        containerColor = scheme.surfaceVariant,
        confirmButton = {
            if (confirm != null) {
                val color = when (confirm.emphasis) {
                    FluidAlertAction.Emphasis.Destructive -> scheme.error
                    else -> scheme.primary
                }
                TextButton(onClick = confirm.onClick) {
                    Text(confirm.label, color = color, fontWeight = FontWeight.SemiBold)
                }
            }
        },
        dismissButton = dismiss?.let { action ->
            {
                TextButton(onClick = action.onClick) {
                    Text(action.label, color = scheme.onSurfaceVariant)
                }
            }
        },
    )
}

// ---------------------------------------------------------------------------
// Floating Capsule & Modal Portal / Sheet Scaffold
// ---------------------------------------------------------------------------

@Composable
fun FluidFloatingCapsule(
    modifier: Modifier = Modifier,
    backdrop: GlassBackdropState = LocalGlassBackdrop.current,
    contentPadding: PaddingValues = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
    minHeight: Dp = 0.dp,
    content: @Composable RowScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.then(if (minHeight > 0.dp) Modifier.heightIn(min = minHeight) else Modifier),
        shape = FluidCapsuleShape,
        color = scheme.onSurface.copy(alpha = 0.14f),
        border = BorderStroke(0.75.dp, scheme.onSurface.copy(alpha = 0.18f)),
    ) {
        Row(
            modifier = Modifier.padding(contentPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            content = content,
        )
    }
}

@Composable
fun FluidGlassModalPortal(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    origin: () -> Rect? = { null },
    paneTitle: String = "",
    content: @Composable () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(FluidMotion.smooth()),
        exit = fadeOut(FluidMotion.smooth()),
    ) {
        BackHandler(onBack = onDismissRequest)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.56f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismissRequest,
                )
                .semantics { if (paneTitle.isNotEmpty()) this.paneTitle = paneTitle },
            contentAlignment = Alignment.BottomCenter,
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = slideInVertically(FluidMotion.express()) { it / 3 } + fadeIn(),
                exit = slideOutVertically(FluidMotion.snappy()) { it / 3 } + fadeOut(),
            ) {
                Box(
                    modifier = Modifier
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        ),
                ) {
                    content()
                }
            }
        }
    }
}

object FluidSheetScaffoldDefaults {
    val ContentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
}

@Composable
fun FluidSheetScaffold(
    title: String,
    modifier: Modifier = Modifier,
    maxWidth: Dp = 560.dp,
    contentPadding: PaddingValues = FluidSheetScaffoldDefaults.ContentPadding,
    insetBottom: Boolean = true,
    actions: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(topStart = FluidRadius.Sheet, topEnd = FluidRadius.Sheet)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = maxWidth),
        shape = shape,
        color = Color(0xFF15171C).copy(alpha = 0.96f),
        border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.14f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (insetBottom) Modifier.navigationBarsPadding() else Modifier)
                .padding(contentPadding)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 2.dp, bottom = 4.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(FluidCapsuleShape)
                    .background(Color.White.copy(alpha = 0.28f)),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            content()
            if (actions != null) {
                Box(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp)) {
                    actions()
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// List Groups, Rows, Choices, Toggles, Sliders
// ---------------------------------------------------------------------------

@Composable
fun FluidListGroup(
    modifier: Modifier = Modifier,
    glass: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = ContinuousCornerShape(FluidRadius.Group)
    val bg = if (glass) scheme.onSurface.copy(alpha = 0.07f) else scheme.surfaceVariant.copy(alpha = 0.5f)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = bg,
        border = if (glass) BorderStroke(0.5.dp, scheme.onSurface.copy(alpha = 0.10f)) else null,
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
fun FluidListDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier.padding(horizontal = 16.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f),
    )
}

@Composable
fun FluidListRow(
    title: String,
    subtitle: String = "",
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    leadingTile: Boolean = false,
    badge: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    disclosure: Boolean? = null,
    onClick: (() -> Unit)? = null,
) {
    FluidListRow(
        title = androidx.compose.ui.text.AnnotatedString(title),
        subtitle = subtitle,
        modifier = modifier,
        enabled = enabled,
        leading = leading,
        leadingTile = leadingTile,
        badge = badge,
        trailing = trailing,
        disclosure = disclosure,
        onClick = onClick,
    )
}

@Composable
fun FluidListRow(
    title: androidx.compose.ui.text.AnnotatedString,
    subtitle: String = "",
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    leadingTile: Boolean = false,
    badge: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    disclosure: Boolean? = null,
    onClick: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val showDisclosure = disclosure ?: (onClick != null)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick) else Modifier)
            .alpha(if (enabled) 1f else 0.5f)
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (leading != null) {
            Box(Modifier.size(if (leadingTile) 32.dp else 28.dp), contentAlignment = Alignment.Center) { leading() }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
            if (subtitle.isNotEmpty()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
        }
        if (badge != null) badge()
        if (trailing != null) {
            trailing()
        } else if (showDisclosure) {
            Icon(
                PhosphorIcons.Regular.CaretRight,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
fun FluidChoiceRow(
    title: String,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String = "",
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    FluidListRow(
        title = title,
        subtitle = subtitle,
        modifier = modifier,
        enabled = enabled,
        trailing = {
            if (selected) {
                Icon(
                    PhosphorIcons.Regular.Check,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
        },
        disclosure = false,
        onClick = onSelect,
    )
}

@Composable
fun FluidToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String = "",
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    leadingTile: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Switch) { onCheckedChange(!checked) }
            .alpha(if (enabled) 1f else 0.5f)
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (leading != null) {
            Box(Modifier.size(if (leadingTile) 32.dp else 28.dp), contentAlignment = Alignment.Center) { leading() }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
            if (subtitle.isNotEmpty()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = scheme.primary,
            ),
        )
    }
}

@Composable
fun FluidSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    Slider(
        value = value.coerceIn(valueRange.start, valueRange.endInclusive),
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        valueRange = valueRange,
        enabled = enabled,
        onValueChangeFinished = onValueChangeFinished,
        colors = SliderDefaults.colors(
            thumbColor = Color.White,
            activeTrackColor = MaterialTheme.colorScheme.primary,
            inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f),
        ),
    )
}

@Composable
fun FluidSliderRow(
    title: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    enabled: Boolean = true,
    valueLabel: String? = null,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
            if (valueLabel != null) {
                Text(valueLabel, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
        }
        FluidSlider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            enabled = enabled,
            onValueChangeFinished = onValueChangeFinished,
        )
    }
}

// ---------------------------------------------------------------------------
// Context menu
// ---------------------------------------------------------------------------

class FluidContextAction(
    val label: String,
    val selected: Boolean = false,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

@Stable
class FluidContextMenuState(private val actionsProvider: () -> List<FluidContextAction>) {
    var expanded by mutableStateOf(false)
        private set

    fun open() { expanded = true }
    fun dismiss() { expanded = false }
    fun actions(): List<FluidContextAction> = actionsProvider()
}

@Composable
fun rememberFluidContextMenu(actions: () -> List<FluidContextAction>): FluidContextMenuState =
    remember(actions) { FluidContextMenuState(actions) }

@Composable
fun Modifier.fluidContextMenuAnchor(menu: FluidContextMenuState): Modifier {
    val scheme = MaterialTheme.colorScheme
    DropdownMenu(
        expanded = menu.expanded,
        onDismissRequest = { menu.dismiss() },
        containerColor = scheme.surfaceVariant,
    ) {
        menu.actions().forEach { action ->
            DropdownMenuItem(
                text = { Text(action.label) },
                enabled = action.enabled,
                trailingIcon = if (action.selected) {
                    { Icon(PhosphorIcons.Regular.Check, contentDescription = null, tint = scheme.primary) }
                } else null,
                onClick = {
                    menu.dismiss()
                    action.onClick()
                },
            )
        }
    }
    return this
}
