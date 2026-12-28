// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.ui.fluid.GlassTint

val pageFloor: Color
    @Composable get() = MaterialTheme.colorScheme.background

@Composable
fun pageBarTint(): GlassTint = GlassTint(
    color = MaterialTheme.colorScheme.background,
    alpha = if (isSystemInDarkTheme()) 0.72f else 0.78f,
)

@Composable
internal fun ModalGround(content: @Composable () -> Unit) {
    content()
}
