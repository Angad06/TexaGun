// Generato da tools/icons/gen_fluid_icons.py dall'elenco tools/icons/fluid-icons.txt: non modificare a mano.
// Sorgenti: Material Symbols Rounded, peso 500, google/material-design-icons@10ecc14790612ca8fd164e3f4ffe9c16fc50d5b7 (2026-10-23),
// licenza Apache-2.0 (LICENSES/MaterialSymbols.md dell'engine). Un'icona in piu': una riga
// nell'elenco e `python tools/icons/gen_fluid_icons.py`; con `--check` dice se questo file e' rimasto indietro.

package dev.antigravity.fluidengine.ui.fluid.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

// Il riquadro di ogni icona e' 24 x 24 come nelle icone Material, cosi' l'API `icon: ImageVector`
// dell'engine non cambia; il nero pieno e' il segnaposto che `Icon` sostituisce con la sua tinta.
private fun icon(name: String, autoMirror: Boolean, vararg paths: String): ImageVector {
  val builder = ImageVector.Builder(
    name = name,
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
    autoMirror = autoMirror,
  )
  for (path in paths) {
    builder.addPath(pathData = addPathNodes(path), fill = SolidColor(Color.Black))
  }
  return builder.build()
}

private var _favoriteFilled: ImageVector? = null
/** `favorite`, pieno. Nel set per: galleria, 1 app, 20 usi; accesa: Favorite/FavoriteBorder. */
val FluidIcons.Filled.Favorite: ImageVector
  get() = _favoriteFilled ?: icon("FluidIcons.Filled.Favorite", false, "M11.99 20.5Q11.59 20.5 11.18 20.36Q10.78 20.21 10.46 19.9L8.72 18.31Q6.08 15.91 3.94 13.5Q1.8 11.09 1.8 8.15Q1.8 5.71 3.43 4.08Q5.05 2.44 7.49 2.44Q8.81 2.44 9.98 2.98Q11.15 3.51 11.99 4.46Q12.84 3.51 14.01 2.98Q15.18 2.44 16.49 2.44Q18.93 2.44 20.57 4.08Q22.21 5.71 22.21 8.15Q22.21 11.09 20.07 13.51Q17.93 15.93 15.24 18.35L13.54 19.91Q13.22 20.22 12.81 20.36Q12.4 20.5 11.99 20.5Z").also { _favoriteFilled = it }

private var _graphicEqFilled: ImageVector? = null
/** `graphic_eq`, pieno. Nel set per: 3 app, 10 usi; tab bar. */
val FluidIcons.Filled.GraphicEq: ImageVector
  get() = _graphicEqFilled ?: icon("FluidIcons.Filled.GraphicEq", false, "M6.85 17.05V6.94Q6.85 6.48 7.17 6.16Q7.49 5.85 7.95 5.85Q8.41 5.85 8.72 6.16Q9.04 6.48 9.04 6.94V17.06Q9.04 17.52 8.72 17.84Q8.41 18.15 7.95 18.15Q7.49 18.15 7.17 17.83Q6.85 17.51 6.85 17.05ZM10.91 21.11V2.89Q10.91 2.42 11.22 2.11Q11.54 1.8 12 1.8Q12.46 1.8 12.78 2.11Q13.09 2.42 13.09 2.89V21.11Q13.09 21.58 12.78 21.89Q12.46 22.2 12 22.2Q11.54 22.2 11.22 21.89Q10.91 21.58 10.91 21.11ZM2.8 12.99V11Q2.8 10.54 3.11 10.22Q3.43 9.91 3.89 9.91Q4.35 9.91 4.67 10.23Q4.98 10.55 4.98 11.01V13Q4.98 13.46 4.67 13.78Q4.36 14.09 3.89 14.09Q3.43 14.09 3.11 13.77Q2.8 13.46 2.8 12.99ZM14.96 17.05V6.94Q14.96 6.48 15.28 6.16Q15.59 5.85 16.05 5.85Q16.51 5.85 16.83 6.16Q17.14 6.48 17.14 6.94V17.06Q17.14 17.52 16.83 17.84Q16.52 18.15 16.05 18.15Q15.59 18.15 15.28 17.83Q14.96 17.51 14.96 17.05ZM19.02 12.99V11Q19.02 10.54 19.34 10.22Q19.65 9.91 20.11 9.91Q20.57 9.91 20.89 10.23Q21.2 10.55 21.2 11.01V13Q21.2 13.46 20.89 13.78Q20.58 14.09 20.11 14.09Q19.65 14.09 19.34 13.77Q19.02 13.46 19.02 12.99Z").also { _graphicEqFilled = it }

private var _gridViewFilled: ImageVector? = null
/** `grid_view`, pieno. Nel set per: galleria, 5 app, 7 usi; tab bar. */
val FluidIcons.Filled.GridView: ImageVector
  get() = _gridViewFilled ?: icon("FluidIcons.Filled.GridView", false, "M5.07 11Q4.13 11 3.46 10.33Q2.8 9.66 2.8 8.72V5.07Q2.8 4.13 3.46 3.46Q4.13 2.8 5.07 2.8H8.72Q9.66 2.8 10.33 3.46Q11 4.13 11 5.07V8.72Q11 9.66 10.33 10.33Q9.66 11 8.72 11H5.07ZM5.07 21.2Q4.13 21.2 3.46 20.54Q2.8 19.87 2.8 18.93V15.28Q2.8 14.34 3.46 13.67Q4.13 13 5.07 13H8.72Q9.66 13 10.33 13.67Q11 14.34 11 15.28V18.93Q11 19.87 10.33 20.54Q9.66 21.2 8.72 21.2H5.07ZM15.28 11Q14.34 11 13.67 10.33Q13 9.66 13 8.72V5.07Q13 4.13 13.67 3.46Q14.34 2.8 15.28 2.8H18.93Q19.87 2.8 20.54 3.46Q21.2 4.13 21.2 5.07V8.72Q21.2 9.66 20.54 10.33Q19.87 11 18.93 11H15.28ZM15.28 21.2Q14.34 21.2 13.67 20.54Q13 19.87 13 18.93V15.28Q13 14.34 13.67 13.67Q14.34 13 15.28 13H18.93Q19.87 13 20.54 13.67Q21.2 14.34 21.2 15.28V18.93Q21.2 19.87 20.54 20.54Q19.87 21.2 18.93 21.2H15.28Z").also { _gridViewFilled = it }

private var _homeFilled: ImageVector? = null
/** `home`, pieno. Nel set per: galleria, 6 app, 15 usi; tab bar. */
val FluidIcons.Filled.Home: ImageVector
  get() = _homeFilled ?: icon("FluidIcons.Filled.Home", false, "M3.8 18.93V10.04Q3.8 9.5 4.04 9.01Q4.28 8.53 4.7 8.21L10.63 3.77Q11.24 3.31 12 3.31Q12.76 3.31 13.37 3.77L19.3 8.21Q19.72 8.53 19.96 9.01Q20.2 9.5 20.2 10.04V18.93Q20.2 19.87 19.54 20.54Q18.87 21.2 17.93 21.2H15.19Q14.71 21.2 14.38 20.87Q14.05 20.54 14.05 20.07V15.09Q14.05 14.61 13.72 14.28Q13.39 13.95 12.91 13.95H11.09Q10.61 13.95 10.28 14.28Q9.95 14.61 9.95 15.09V20.07Q9.95 20.54 9.62 20.87Q9.29 21.2 8.81 21.2H6.07Q5.13 21.2 4.46 20.54Q3.8 19.87 3.8 18.93Z").also { _homeFilled = it }

private var _pauseFilled: ImageVector? = null
/** `pause`, pieno. Nel set per: galleria, 4 app, 9 usi; riproduzione. */
val FluidIcons.Filled.Pause: ImageVector
  get() = _pauseFilled ?: icon("FluidIcons.Filled.Pause", false, "M16.18 19.36Q15.24 19.36 14.57 18.7Q13.9 18.03 13.9 17.09V6.91Q13.9 5.97 14.57 5.3Q15.24 4.64 16.18 4.64Q17.12 4.64 17.79 5.3Q18.45 5.97 18.45 6.91V17.09Q18.45 18.03 17.79 18.7Q17.12 19.36 16.18 19.36ZM7.82 19.36Q6.88 19.36 6.21 18.7Q5.55 18.03 5.55 17.09V6.91Q5.55 5.97 6.21 5.3Q6.88 4.64 7.82 4.64Q8.76 4.64 9.43 5.3Q10.1 5.97 10.1 6.91V17.09Q10.1 18.03 9.43 18.7Q8.76 19.36 7.82 19.36Z").also { _pauseFilled = it }

private var _playArrowFilled: ImageVector? = null
/** `play_arrow`, pieno. Nel set per: galleria, 4 app, 15 usi; riproduzione. */
val FluidIcons.Filled.PlayArrow: ImageVector
  get() = _playArrowFilled ?: icon("FluidIcons.Filled.PlayArrow", false, "M7.8 17.29V6.71Q7.8 6.22 8.14 5.9Q8.48 5.57 8.93 5.57Q9.08 5.57 9.24 5.61Q9.39 5.66 9.54 5.74L17.87 11.04Q18.12 11.2 18.25 11.46Q18.38 11.72 18.38 12Q18.38 12.28 18.25 12.54Q18.12 12.8 17.87 12.96L9.54 18.26Q9.39 18.34 9.24 18.39Q9.08 18.43 8.93 18.43Q8.48 18.43 8.14 18.1Q7.8 17.78 7.8 17.29Z").also { _playArrowFilled = it }

private var _skipNextFilled: ImageVector? = null
/** `skip_next`, pieno. Nel set per: galleria, 1 usi; riproduzione. */
val FluidIcons.Filled.SkipNext: ImageVector
  get() = _skipNextFilled ?: icon("FluidIcons.Filled.SkipNext", false, "M16.6 17.24V6.76Q16.6 6.28 16.93 5.95Q17.26 5.62 17.74 5.62Q18.22 5.62 18.55 5.95Q18.88 6.28 18.88 6.76V17.24Q18.88 17.72 18.55 18.05Q18.22 18.38 17.74 18.38Q17.26 18.38 16.93 18.05Q16.6 17.72 16.6 17.24ZM5.12 16.24V7.76Q5.12 7.25 5.47 6.93Q5.81 6.62 6.26 6.62Q6.41 6.62 6.58 6.65Q6.75 6.69 6.89 6.79L13.27 11.06Q13.52 11.23 13.65 11.47Q13.78 11.72 13.78 12Q13.78 12.28 13.65 12.53Q13.52 12.77 13.27 12.94L6.89 17.21Q6.75 17.31 6.58 17.35Q6.41 17.38 6.26 17.38Q5.81 17.38 5.47 17.07Q5.12 16.75 5.12 16.24Z").also { _skipNextFilled = it }
