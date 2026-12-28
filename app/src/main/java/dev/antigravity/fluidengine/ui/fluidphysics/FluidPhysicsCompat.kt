// SPDX-License-Identifier: GPL-3.0-or-later
package dev.antigravity.fluidengine.ui.fluidphysics

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState

@Stable
class FluidMorphMenuState

val LocalFluidMorphMenuState = compositionLocalOf<FluidMorphMenuState?> { null }

@Composable
fun rememberFluidMorphMenuState(): FluidMorphMenuState = remember { FluidMorphMenuState() }

@Composable
fun FluidMorphMenuHost(state: FluidMorphMenuState, backdrop: GlassBackdropState) {
    // Context menus render via Compose DropdownMenu in fluidContextMenuAnchor.
}
