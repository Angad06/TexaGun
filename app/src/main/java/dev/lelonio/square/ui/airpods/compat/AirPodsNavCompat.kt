// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Lightweight animated stack container matching Fluidify's AirPods sub-page navigation. */
@Composable
fun <T> FluidifyPageHost(
    stack: List<T>,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    val current = stack.lastOrNull() ?: return
    if (stack.size > 1) {
        BackHandler(onBack = onBack)
    }
    AnimatedContent(
        targetState = current,
        modifier = modifier,
        transitionSpec = {
            if (stack.size > 1) {
                (slideInHorizontally { it / 5 } + fadeIn()) togetherWith
                    (slideOutHorizontally { -it / 6 } + fadeOut())
            } else {
                fadeIn() togetherWith fadeOut()
            }
        },
        label = "airpods-page-host",
    ) { page ->
        Box { content(page) }
    }
}
