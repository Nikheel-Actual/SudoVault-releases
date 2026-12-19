package app.sudopersona.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.unit.dp

/**
 * The app's own persona icons: simple drawings on a 24×24 grid with thick, rounded lines.
 * A persona saves its icon as `svg:<id>` (see [Persona.icon][app.sudopersona.persona.Persona.icon]).
 * Any persona can use any of them.
 */
internal enum class PersonaIcon(val id: String, val label: String) {
    BANK("bank", "Bank"),
    BRIEFCASE("briefcase", "Briefcase"),
    CART("cart", "Shopping Cart"),
    CONTROLLER("controller", "Gaming Controller"),
    FIRE("fire", "Fire"),
    HEART("heart", "Heart"),
    MASK("mask", "Mask"),
    MEDICAL("medical", "Medical"),
    PLANE("plane", "Airplane");

    /** What gets saved in [app.sudopersona.persona.Persona.icon]. */
    val key: String get() = PREFIX + id

    companion object {
        const val PREFIX = "svg:"

        /** Emoji that older personas had, shown as the matching drawn icon. The vault itself isn't changed. */
        private val fromEmoji = mapOf(
            "🏦" to BANK, "💼" to BRIEFCASE, "🛒" to CART, "🎮" to CONTROLLER,
            "🔥" to FIRE, "💜" to HEART, "❤️" to HEART, "🩺" to MEDICAL, "✈️" to PLANE, "✈" to PLANE,
            // The old icon every persona got when none was picked.
            "🎭" to MASK,
        )

        /** The drawn icon that a persona's saved icon stands for. Nothing if it's an emoji, letters or empty. */
        fun of(stored: String): PersonaIcon? {
            val s = stored.trim()
            return if (s.startsWith(PREFIX)) entries.firstOrNull { it.id == s.removePrefix(PREFIX) } else fromEmoji[s]
        }
    }
}

private const val STROKE = 2.1f

private val cache = mutableMapOf<Pair<PersonaIcon, Color>, ImageVector>()

/** The icon, drawn in the colour [ink]. */
internal fun PersonaIcon.vector(ink: Color): ImageVector = cache.getOrPut(this to ink) { build(this, ink) }

private fun ImageVector.Builder.stroke(d: String, ink: Color) = addPath(
    pathData = addPathNodes(d),
    stroke = SolidColor(ink),
    strokeLineWidth = STROKE,
    strokeLineCap = StrokeCap.Round,
    strokeLineJoin = StrokeJoin.Round,
)

private fun ImageVector.Builder.fill(d: String, color: Color) = addPath(pathData = addPathNodes(d), fill = SolidColor(color))

private fun build(icon: PersonaIcon, ink: Color): ImageVector =
    ImageVector.Builder("persona-${icon.id}", 24.dp, 24.dp, 24f, 24f).apply {
        when (icon) {
            PersonaIcon.CART -> {
                stroke("M3 4h2.2l2.4 10.2a1.5 1.5 0 0 0 1.5 1.1h8.4a1.5 1.5 0 0 0 1.5-1.1L20.5 7.5H6.1", ink)
                stroke("M8.2 19.6a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0 -2.6 0", ink)
                stroke("M15.7 19.6a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0 -2.6 0", ink)
            }
            PersonaIcon.FIRE -> {
                stroke("M12 21c-3.9 0-6.5-2.7-6.5-6.3 0-3.4 2.3-5.4 3.6-7.8.5 1.6 1.3 2.7 2.4 3.3C11.7 7 12.6 4.6 14.6 3c.3 3 1.6 4.6 2.8 6.3 1 1.4 1.6 3 1.6 5.4C19 18.3 16 21 12 21z", ink)
                stroke("M12 21c-1.6 0-2.8-1.2-2.8-2.8 0-1.9 1.5-2.8 2.2-4.4.9 1.2 3.4 2.4 3.4 4.4 0 1.6-1.2 2.8-2.8 2.8z", ink)
            }
            PersonaIcon.MASK -> {
                // A mask: a face, two eye slits and a smile.
                stroke("M5 4h14v7a7 7 0 0 1-14 0z", ink)
                stroke("M8.3 9.2h2.2M13.5 9.2h2.2", ink)
                stroke("M9.2 13.6c1.6 1.5 4 1.5 5.6 0", ink)
            }
            PersonaIcon.HEART ->
                stroke("M12 20.3s-7.8-4.7-7.8-10.4A4.4 4.4 0 0 1 12 7.2a4.4 4.4 0 0 1 7.8 2.7c0 5.7-7.8 10.4-7.8 10.4z", ink)
            PersonaIcon.CONTROLLER -> {
                stroke("M7.5 7h9a4.5 4.5 0 0 1 4.4 3.6l.9 4.8a2.6 2.6 0 0 1-4.5 2.2L15.4 15.5H8.6l-1.9 2.1a2.6 2.6 0 0 1-4.5-2.2l.9-4.8A4.5 4.5 0 0 1 7.5 7z", ink)
                stroke("M8 9.7v3.2M6.4 11.3h3.2", ink)
                stroke("M15.6 10.3h.01M17.6 12.3h.01", ink)
            }
            PersonaIcon.BANK -> {
                // A bank: a pointed roof, four columns, a base and the ground.
                stroke("M3.6 9.3 12 4.6l8.4 4.7v1.2H3.6z", ink)
                stroke("M6.3 11v6.2M10.1 11v6.2M13.9 11v6.2M17.7 11v6.2", ink)
                stroke("M4.6 17.9h14.8M3 20.9h18", ink)
            }
            PersonaIcon.BRIEFCASE -> {
                stroke("M4.5 8h15a1.5 1.5 0 0 1 1.5 1.5v8.5a1.5 1.5 0 0 1-1.5 1.5h-15A1.5 1.5 0 0 1 3 18V9.5A1.5 1.5 0 0 1 4.5 8z", ink)
                stroke("M9 8V6.2A1.2 1.2 0 0 1 10.2 5h3.6A1.2 1.2 0 0 1 15 6.2V8", ink)
                stroke("M3 13h18M12 12v2", ink)
            }
            PersonaIcon.MEDICAL -> {
                // A page with a cross on it, and a pill shape across its corner.
                stroke("M6.2 10V5.5A1.5 1.5 0 0 1 7.7 4h10.1a1.5 1.5 0 0 1 1.5 1.5v13a1.5 1.5 0 0 1-1.5 1.5H13", ink)
                stroke("M13.6 8.3v4.4M11.4 10.5h4.4", ink)
                val capsule = "M6.5 12.19L11.31 17A2.7 2.7 0 0 1 7.5 20.81L2.69 16A2.7 2.7 0 0 1 6.5 12.19z"
                stroke(capsule, ink)
                stroke("M8.91 14.59L5.09 18.41", ink)
            }
            PersonaIcon.PLANE ->
                // A plane pointing up, tilted so it flies toward the top right.
                group(rotate = 45f, pivotX = 12f, pivotY = 12f) {
                    fill("M12 2.5c.9 0 1.5 1 1.5 2.2V9.6l7.2 4.3v2l-7.2-2.2v4.6l2 1.6V22L12 21l-3.5 1v-1.9l2-1.6v-4.6l-7.2 2.2v-2l7.2-4.3V4.7c0-1.2.6-2.2 1.5-2.2z", ink)
                }
        }
    }.build()
