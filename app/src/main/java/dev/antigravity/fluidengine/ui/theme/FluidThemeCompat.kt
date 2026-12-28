// SPDX-License-Identifier: GPL-3.0-or-later
package dev.antigravity.fluidengine.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidInlineMessage as BaseInlineMessage
import dev.antigravity.fluidengine.ui.fluid.FluidListDivider as BaseListDivider
import dev.antigravity.fluidengine.ui.fluid.FluidListGroup as BaseListGroup
import dev.antigravity.fluidengine.ui.fluid.FluidListRow as BaseListRow
import dev.antigravity.fluidengine.ui.fluid.FluidStatusBadge as BaseStatusBadge

enum class FluidTone { Neutral, Info, Accent, Success, Warning, Danger }

val FluidToneTileSize: Dp = 32.dp

@Composable
fun FluidInlineMessage(
    message: String,
    modifier: Modifier = Modifier,
    title: String? = null,
    tone: FluidTone = FluidTone.Neutral,
    leading: (@Composable () -> Unit)? = null,
    glass: Boolean = true,
    onClick: (() -> Unit)? = null,
) = BaseInlineMessage(message, modifier, title, tone, leading, glass, onClick)

@Composable
fun FluidListDivider(modifier: Modifier = Modifier) = BaseListDivider(modifier)

@Composable
fun FluidListGroup(
    modifier: Modifier = Modifier,
    glass: Boolean = true,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) = BaseListGroup(modifier, glass, content)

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
) = BaseListRow(title, subtitle, modifier, enabled, leading, leadingTile, badge, trailing, disclosure, onClick)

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
) = BaseListRow(title, subtitle, modifier, enabled, leading, leadingTile, badge, trailing, disclosure, onClick)

@Composable
fun FluidStatusBadge(
    text: String,
    modifier: Modifier = Modifier,
    tone: FluidTone = FluidTone.Neutral,
) = BaseStatusBadge(text, modifier, tone)
