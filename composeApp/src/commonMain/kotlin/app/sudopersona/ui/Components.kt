package app.sudopersona.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sudopersona.persona.Persona
import app.sudopersona.persona.Profile
import app.sudopersona.persona.initialsOf
import kotlin.math.absoluteValue

/* ------------------------------------------------------------------ persona colours */

/** The colours you can pick for personas. */
internal val personaPalette: List<Long> = listOf(
    0xFF8B7CF6, // violet
    0xFF3FBF9F, // teal
    0xFFE8895A, // orange
    0xFFE05C7A, // pink
    0xFF5B9CF0, // blue
    0xFFD9B04A, // gold
    0xFF7FC75A, // green
    0xFF9AA3B5, // slate
)

private const val DEFAULT_PERSONA_COLOR = 0xFF7C6CF2

/** The persona's colour. Personas still on the old default get a colour picked from their id, so it never changes. */
internal fun personaColor(p: Persona): Color =
    if (p.color != DEFAULT_PERSONA_COLOR) Color(p.color)
    else Color(personaPalette[p.id.hashCode().absoluteValue % personaPalette.size])

/* ------------------------------------------------------------------ atoms */

@Composable
internal fun isDark(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

/** A round picture with a colour that's lighter at the top left. */
@Composable
internal fun PersonaAvatar(p: Persona, size: Dp, modifier: Modifier = Modifier) =
    IdentityAvatar(p.name, p.icon, personaColor(p), size, modifier)

/** A profile's picture: its own icon and colour, or else its initials on the persona's colour. */
@Composable
internal fun ProfileAvatar(persona: Persona, profile: Profile, size: Dp, modifier: Modifier = Modifier) =
    IdentityAvatar(profile.name, profile.icon, profileColor(persona, profile), size, modifier)

internal fun profileColor(persona: Persona, profile: Profile): Color = profile.color?.let { Color(it) } ?: personaColor(persona)

/** A shaded circle showing [icon] (one of the app's icons, an emoji or letters), or else the initials of [name]. */
@Composable
internal fun IdentityAvatar(name: String, icon: String, color: Color, size: Dp, modifier: Modifier = Modifier) {
    val c = color
    Box(
        modifier.size(size).clip(CircleShape).drawBehind {
            drawRect(
                Brush.radialGradient(
                    0f to lerp(c, Color.White, 0.3f),
                    0.6f to c,
                    1f to lerp(c, Color.Black, 0.4f),
                    center = Offset(this.size.width * 0.3f, this.size.height * 0.25f),
                    radius = this.size.maxDimension,
                ),
            )
        },
        contentAlignment = Alignment.Center,
    ) {
        val svg = PersonaIcon.of(icon)
        if (svg != null) {
            Image(svg.vector(Color.White), contentDescription = null, modifier = Modifier.size(size * 0.58f))
        } else {
            val label = icon.trim().ifBlank { initialsOf(name) }
            val scale = if (label.length >= 2 && label.all { it.isLetterOrDigit() }) 0.38f else 0.48f
            Text(label, fontSize = (size.value * scale).sp, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

/** A square with a letter for an account, coloured from its name (or the site's own icon). */
@Composable
internal fun SiteTile(name: String, size: Dp = 34.dp, site: String? = null) {
    val icon = LocalSiteIcons.current?.imageFor(site)
    if (icon != null) {
        // The site's own icon fills the square, with no background or border.
        Image(
            icon,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            filterQuality = FilterQuality.High,
            modifier = Modifier.size(size).clip(RoundedCornerShape(10.dp)),
        )
        return
    }
    val hue = (name.lowercase().hashCode().absoluteValue % 360).toFloat()
    val dark = isDark()
    val bg = if (dark) Color.hsl(hue, 0.45f, 0.30f) else Color.hsl(hue, 0.60f, 0.90f)
    val fg = if (dark) Color.hsl(hue, 0.80f, 0.88f) else Color.hsl(hue, 0.50f, 0.30f)
    Box(Modifier.size(size).clip(RoundedCornerShape(10.dp)).background(bg), contentAlignment = Alignment.Center) {
        Text(name.trim().take(1).uppercase().ifEmpty { "?" }, color = fg, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.44f).sp)
    }
}

/** A box with a border, used for panels and cards. */
@Composable
internal fun Panel(modifier: Modifier = Modifier, padding: Dp = 12.dp, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(padding), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
    }
}

/** A small heading in capital letters. */
@Composable
internal fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        modifier = modifier,
        style = MaterialTheme.typography.labelSmall,
        letterSpacing = 0.8.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** A row with an icon, a label and a value, in the persona panel. */
@Composable
internal fun InfoLine(icon: ImageVector, label: String, value: String, valueColor: Color = Color.Unspecified, action: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(vertical = 4.dp, horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, fontSize = 13.sp, color = valueColor, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        action?.invoke()
    }
}

/** A wide outlined button with an icon, text on the left (for upkeep actions). */
@Composable
internal fun WideButton(icon: ImageVector, text: String, danger: Boolean = false, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val tint = if (danger) scheme.error else scheme.onSurface
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, if (danger) lerp(scheme.error, scheme.outlineVariant, 0.6f) else scheme.outlineVariant),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = tint),
    ) {
        Icon(icon, null, Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
    }
}

/** A small hint that shows when you hover (computer) or press and hold (phone). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Tip(text: String, content: @Composable () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(text) } },
        state = rememberTooltipState(),
    ) { content() }
}

/** One 44dp button in the side bar. The selected one gets a raised background and a coloured bar. */
@Composable
internal fun RailButton(label: String, active: Boolean, accent: Color, onClick: () -> Unit, content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        if (active) {
            Box(
                Modifier.align(Alignment.CenterStart).width(4.dp).size(width = 4.dp, height = 24.dp)
                    .background(accent, RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)),
            )
        }
        Tip(label) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(14.dp))
                    .background(if (active) scheme.surfaceContainerHighest else Color.Transparent)
                    .clickable(onClick = onClick),
                contentAlignment = Alignment.Center,
            ) { content() }
        }
    }
}

/** A persona's picture for the side bar, with a ring in its colour when it's selected. */
@Composable
internal fun RailAvatar(p: Persona, active: Boolean) {
    val c = personaColor(p)
    val ring = if (active) Modifier.border(2.dp, c, CircleShape).padding(4.dp) else Modifier.padding(4.dp)
    Box(ring) { PersonaAvatar(p, if (active) 32.dp else 36.dp) }
}

/** The logo: a shaded rounded square with a shield. */
@Composable
internal fun BrandMark(size: Dp = 28.dp) {
    // The same in light and dark mode, and the same drawing as the app and installer icons.
    Image(BrandLogo, contentDescription = "SudoVault", modifier = Modifier.size(size))
}

/* ------------------------------------------------------------------ detail cards (label | value | actions) */

/** Holds the rows of a [DetailCard]. Rows are split by a thin line. */
class DetailCardScope {
    internal val rows = mutableListOf<@Composable () -> Unit>()
    fun row(content: @Composable () -> Unit) {
        rows += content
    }
}

/**
 * A card with a border and rows of details. With a [header] (like an item's name, labels and buttons),
 * the header sits inside the card on a tinted strip. Without one, a card with no rows shows nothing.
 */
@Composable
internal fun DetailCard(header: (@Composable RowScope.() -> Unit)? = null, build: DetailCardScope.() -> Unit) {
    val scope = DetailCardScope().apply(build)
    if (scope.rows.isEmpty() && header == null) return
    val scheme = MaterialTheme.colorScheme
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = scheme.surface,
        border = BorderStroke(1.dp, scheme.outlineVariant),
    ) {
        Column {
            if (header != null) {
                Row(
                    Modifier.fillMaxWidth().background(scheme.surfaceContainerHigh).padding(start = 4.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    content = header,
                )
                if (scope.rows.isNotEmpty()) HorizontalDivider(color = scheme.outlineVariant)
            }
            if (scope.rows.isNotEmpty()) Column(Modifier.padding(horizontal = 14.dp, vertical = 2.dp)) {
                scope.rows.forEachIndexed { i, r ->
                    if (i > 0) HorizontalDivider(color = scheme.outlineVariant)
                    r()
                }
            }
        }
    }
}

/** One detail: its label and value on one line, with icon buttons on the right. */
@Composable
internal fun FieldRow(label: String, value: @Composable () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(110.dp))
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f)) { value() }
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

/** A 32dp icon button with a hint. */
@Composable
internal fun SmallIcon(icon: ImageVector, tip: String, tint: Color = Color.Unspecified, onClick: () -> Unit) {
    Tip(tip) {
        IconButton(onClick = onClick, modifier = Modifier.size(32.dp)) {
            Icon(icon, tip, Modifier.size(18.dp), tint = if (tint == Color.Unspecified) MaterialTheme.colorScheme.onSurfaceVariant else tint)
        }
    }
}

/** A small outlined button with an icon (red for dangerous actions). */
@Composable
internal fun ActionButton(icon: ImageVector, text: String, danger: Boolean = false, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, if (danger) lerp(scheme.error, scheme.outlineVariant, 0.6f) else scheme.outlineVariant),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = if (danger) scheme.error else scheme.onSurface),
    ) {
        Icon(icon, null, Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, fontWeight = FontWeight.Medium)
    }
}

enum class BadgeTone { NEUTRAL, OK, WARN, DANGER }

/** A small rounded status label. Give it a [width] so a column of them lines up (text in the middle). */
@Composable
internal fun Badge(text: String, tone: BadgeTone, width: androidx.compose.ui.unit.Dp? = null) {
    val dark = isDark()
    val scheme = MaterialTheme.colorScheme
    val (bg, fg) = when (tone) {
        BadgeTone.OK -> if (dark) Color(0xFF16322A) to Color(0xFF5FD99A) else Color(0xFFE0F4EA) to Color(0xFF157A4A)
        BadgeTone.WARN -> if (dark) Color(0xFF3A3018) to Color(0xFFF0C060) else Color(0xFFFBF0D6) to Color(0xFF8F6400)
        BadgeTone.DANGER -> scheme.errorContainer to scheme.error
        BadgeTone.NEUTRAL -> scheme.surfaceContainerHighest to scheme.onSurfaceVariant
    }
    Text(
        text,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.SemiBold,
        color = fg,
        maxLines = 1,
        textAlign = if (width != null) androidx.compose.ui.text.style.TextAlign.Center else null,
        modifier = Modifier.then(if (width != null) Modifier.width(width) else Modifier)
            .clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 10.dp, vertical = 3.dp),
    )
}

/** A four-part strength bar with a label ("Strong · ~72 bits"). Nothing shows when [password] is empty. */
@Composable
internal fun StrengthBar(password: String, modifier: Modifier = Modifier, userInputs: List<String> = emptyList()) {
    if (password.isEmpty()) return
    val s = androidx.compose.runtime.remember(password, userInputs) { app.sudopersona.core.strength(password, userInputs) }
    val dark = isDark()
    val scheme = MaterialTheme.colorScheme
    val color = when (s.score) {
        0, 1 -> scheme.error
        2 -> if (dark) Color(0xFFF0C060) else Color(0xFF8F6400)
        else -> if (dark) Color(0xFF5FD99A) else Color(0xFF157A4A)
    }
    Row(modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(4) { i ->
                Box(
                    Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp))
                        .background(if (i < maxOf(s.score, 1)) color else scheme.surfaceContainerHighest),
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Text("${s.label} · ~${s.bits} bits", fontSize = 11.5.sp, color = color, fontWeight = FontWeight.Medium)
    }
    // What makes it weak (only shown for weak and fair passwords).
    if (s.warning.isNotEmpty()) Text(s.warning, fontSize = 11.5.sp, color = color, modifier = Modifier.padding(top = 2.dp))
}
