// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.CaretRight
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidToggleRow

internal val SettingsMargin: Dp = 20.dp
internal val SettingsGroupGap: Dp = 20.dp
internal const val UnavailableAlpha: Float = 0.5f

@Composable
internal fun settingsColors(): ColorScheme = MaterialTheme.colorScheme

fun Modifier.settingsColumn(): Modifier = this.widthIn(max = 640.dp)

@Composable
internal fun SettingsNote(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
}

@Composable
internal fun SectionFrame(
    title: String? = null,
    footnote: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!title.isNullOrBlank()) {
            Text(
                text = title.uppercase(),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        content()
        if (!footnote.isNullOrBlank()) {
            Text(
                text = footnote,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }
}

@Composable
internal fun LeavesArrow() {
    Icon(
        PhosphorIcons.Regular.CaretRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
internal fun valueGoesUnder(value: String): Boolean =
    LocalDensity.current.fontScale >= 1.3f || value.length > 24

@Composable
internal fun AskFirst(
    asking: Boolean,
    onClose: () -> Unit,
    question: String,
    what: String,
    label: String,
    destructive: Boolean = false,
    onYes: () -> Unit,
) {
    FluidAlert(
        item = if (asking) Unit else null,
        onDismissRequest = onClose,
        title = { Text(question) },
        message = { Text(what) },
        actions = {
            listOf(
                FluidAlertAction("Cancel", onClose),
                FluidAlertAction(
                    label = label,
                    onClick = {
                        onClose()
                        onYes()
                    },
                    emphasis = if (destructive) FluidAlertAction.Emphasis.Destructive else FluidAlertAction.Emphasis.Preferred,
                ),
            )
        },
    )
}

@Composable
internal fun ToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    subtitle: String = "",
) {
    FluidToggleRow(
        title = title,
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        subtitle = subtitle,
        enabled = enabled,
    )
}
