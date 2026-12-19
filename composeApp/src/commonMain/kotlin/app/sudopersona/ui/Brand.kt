package app.sudopersona.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.unit.dp

/**
 * The app's logo: a lavender-to-teal square with an outlined shield. The logo inside the app and
 * the window and installer icons (composeApp/packaging/icon.png/.ico, desktopMain/resources/icon.png)
 * all come from here. The phone icon (androidMain/res/drawable/ic_launcher_*.xml) copies these
 * values, and BrandTest checks they still match.
 */
internal object Brand {
    const val LAVENDER = 0xFFB9A7FF
    const val TEAL = 0xFF6FD6C0
    const val INK = 0xFF1B1430

    /** The outlined shield, drawn on a 24×24 grid (icon licensed Apache-2.0). */
    const val SHIELD_PATH =
        "M12,2L4,5v6.09c0,5.05 3.41,9.76 8,10.91c4.59,-1.15 8,-5.86 8,-10.91V5L12,2zM18,11.09c0,4 -2.55,7.7 -6,8.83c-3.45,-1.13 -6,-4.82 -6,-8.83v-4.7l6,-2.25l6,2.25V11.09z"

    /** How big the shield is compared to the square. */
    const val SHIELD_SCALE = 0.58f

    /** How round the corners are compared to the square. */
    const val CORNER = 0.28f
}

/** The whole logo (square and shield) as one drawing, 24×24. */
internal val BrandLogo: ImageVector by lazy {
    val r = 24f * Brand.CORNER
    ImageVector.Builder("SudoVault", 24.dp, 24.dp, 24f, 24f).apply {
        addPath(
            pathData = addPathNodes("M$r,0H${24 - r}A$r,$r 0 0 1 24,${r}V${24 - r}A$r,$r 0 0 1 ${24 - r},24H${r}A$r,$r 0 0 1 0,${24 - r}V${r}A$r,$r 0 0 1 $r,0z"),
            fill = Brush.linearGradient(listOf(Color(Brand.LAVENDER), Color(Brand.TEAL)), start = Offset(0f, 0f), end = Offset(24f, 24f)),
        )
        group(scaleX = Brand.SHIELD_SCALE, scaleY = Brand.SHIELD_SCALE, pivotX = 12f, pivotY = 12f) {
            addPath(pathData = addPathNodes(Brand.SHIELD_PATH), fill = SolidColor(Color(Brand.INK)))
        }
    }.build()
}
