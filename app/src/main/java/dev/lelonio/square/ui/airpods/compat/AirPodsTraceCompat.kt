// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.ui.fluid.FluidNotification
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone

/** No-op trace hooks referenced by Fluidify AirPods UI/host binding. */
object FluidifyTrace {
    fun menuOpening(name: String) {}
}

@Composable
internal fun RecompositionMark(name: String) {}

@Composable
internal fun MenuFirstFrame(name: String, visible: Boolean) {}

@Composable
internal fun actionAccent(word: Boolean = false): Color =
    if (word) MaterialTheme.colorScheme.primary else Color(0xFF34C759)

object AppNotices {
    fun notification(
        text: String,
        tone: FluidNotificationTone = FluidNotificationTone.Info,
        group: String = "",
    ): FluidNotification = FluidNotification(text, tone, group)
}
