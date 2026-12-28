package dev.lelonio.square.ui.theme

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import dev.lelonio.square.R

/**
 * Text cut from Fluidify / Fluid Engine: static Inter weights for crisp body
 * copy and list rows (400, 500, 600, 700).
 */
val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

/**
 * Optical Display cut from Fluidify / Fluid Engine for titles and headlines
 * at 20sp and above — tighter apertures and spacing, matching Apple's SF Pro Display.
 */
val InterDisplay = FontFamily(
    Font(R.font.inter_display_semibold, FontWeight.SemiBold),
    Font(R.font.inter_display_bold, FontWeight.Bold),
)

/**
 * The face an artist's name is set in on their page, where the catalogue has
 * no lettering of their own for it.
 */
val InstrumentSerif = FontFamily(Font(R.font.instrument_serif, weight = FontWeight.Normal))

/**
 * [content] with the system font scale held at [max] at most.
 *
 * For chrome of a fixed height: the tab bar and the mini player keep their size
 * whatever the font setting, so text there that grew with it was cut off.
 */
@androidx.compose.runtime.Composable
fun CappedFontScale(max: Float = 1.15f, content: @androidx.compose.runtime.Composable () -> Unit) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    if (density.fontScale <= max) {
        content()
    } else {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.ui.platform.LocalDensity provides
                androidx.compose.ui.unit.Density(density.density, max),
            content = content,
        )
    }
}
