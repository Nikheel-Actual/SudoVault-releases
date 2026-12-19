package app.sudopersona.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.ui.graphics.lerp
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.KeyboardDoubleArrowLeft
import androidx.compose.material.icons.outlined.KeyboardDoubleArrowRight
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PersonRemove
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import app.sudopersona.persona.AliasStatus
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.VerticalDivider
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.sudopersona.bitwarden.CardData
import app.sudopersona.bitwarden.IdentityData
import app.sudopersona.bitwarden.ItemType
import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.browser.BrowserChoice
import app.sudopersona.browser.BrowserPlatform
import app.sudopersona.persona.DeviceSettings
import app.sudopersona.persona.Fields
import app.sudopersona.persona.KillMode
import app.sudopersona.persona.Persona
import app.sudopersona.persona.BuiltInType
import app.sudopersona.persona.BuiltInTypes
import app.sudopersona.persona.Kind
import app.sudopersona.persona.initialsOf
import androidx.compose.foundation.Image
import app.sudopersona.persona.Account
import app.sudopersona.persona.Profile
import app.sudopersona.persona.VaultNotes
import app.sudopersona.persona.loginEmail
import app.sudopersona.persona.loginUsername
import app.sudopersona.persona.aliasMismatch
import app.sudopersona.persona.isManualAlias
import app.sudopersona.persona.recordedAliasEmail
import app.sudopersona.persona.aliasTrackingOff
import app.sudopersona.persona.DeletionStatus
import app.sudopersona.persona.deletionStatus
import app.sudopersona.persona.RecoveryCodes
import app.sudopersona.persona.LayoutPrefs
import app.sudopersona.persona.checkedPasswordHint
import app.sudopersona.persona.isRecoveryCodes
import app.sudopersona.persona.recoveryCodes
import app.sudopersona.persona.usedRecoveryCodes
import app.sudopersona.persona.TwoFactor
import app.sudopersona.persona.twoFactor
import androidx.compose.ui.text.input.KeyboardType
import app.sudopersona.platform.Platform
import app.sudopersona.relay.RelayKind
import kotlinx.coroutines.delay

/* ------------------------------------------------------------------ personas: home grid and persona view */

@Composable
fun PersonasTab(model: AppModel) {
    var editing by remember { mutableStateOf<Persona?>(null) }
    val persona = model.personas.personas.firstOrNull { it.id == model.personaId }
    if (persona == null) PersonasHome(model) else PersonaView(model, persona, onEdit = { editing = persona })
    editing?.let { PersonaDialog(model, it) { editing = null } }
}

internal fun browserLabel(c: BrowserChoice): String {
    val preset = BrowserPlatform.presets.firstOrNull { it.id == c.preset }?.label ?: c.preset
    val supportsProfiles = BrowserPlatform.presets.firstOrNull { it.id == c.preset }?.supportsProfiles == true
    return when {
        c.isolated && supportsProfiles -> "$preset · Separate Profile"
        c.profile.isNotBlank() -> "$preset · ${c.profile}"
        else -> preset
    }
}

/**
 * "Separate profile" (the app makes and keeps a browser profile just for this persona) or, when
 * unticked, an optional browser profile you made yourself.
 */
@Composable
private fun SeparateProfileFields(isolated: Boolean, onIsolated: (Boolean) -> Unit, profile: String, onProfile: (String) -> Unit, placeholder: String) {
    Column {
        VaultCheck(isolated, "Open in its own separate browser profile (own cookies, logins and history)") { onIsolated(it) }
    }
    if (isolated) {
        Text(
            "SudoVault creates the profile the first time it opens and keeps it on this computer, so sites can't use cookies to link this persona to your others. " +
                "The first launch looks like a fresh browser: sign in to the persona's accounts there.",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        VaultInput("Browser Profile", profile, onProfile, placeholder = "Optional: a profile you made in the browser, e.g. $placeholder")
    }
}

private data class PersonaStats(val logins: Int, val live: Int, val killed: Int)

private fun statsOf(items: List<VaultItem>): PersonaStats {
    val aliased = items.filter { it.field(Fields.ALIAS_ID) != null }
    val live = aliased.count { (it.field(Fields.ALIAS_STATUS) ?: "active") == "active" }
    return PersonaStats(items.count { it.type == ItemType.LOGIN }, live, aliased.size - live)
}

/** The starred items (the vault's favourite mark) in this risk profile. Tap one to open where it lives. */
@Composable
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
private fun FavoritesStrip(model: AppModel) {
    val favorites = remember(model.revision) {
        val svc = model.personas
        svc.personas.flatMap { p ->
            svc.personaLevelItems(p).filter { it.favorite }.map { app.sudopersona.persona.SearchHit(p, null, null, it) } +
                p.profiles.flatMap { pr ->
                    pr.accounts.flatMap { a ->
                        svc.itemsFor(p, a).filter { it.favorite }.map { app.sudopersona.persona.SearchHit(p, pr, a, it) }
                    }
                }
        }.take(24)
    }
    if (favorites.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    Text("Favorites", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = scheme.onSurfaceVariant)
    Spacer(Modifier.height(8.dp))
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        favorites.forEach { hit ->
            val item = hit.item ?: return@forEach
            Panel(Modifier.widthIn(max = 260.dp).clip(RoundedCornerShape(12.dp)).clickable { model.openHit(hit) }, padding = 10.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SiteTile(item.name, 28.dp, site = item.uris.firstOrNull()?.let { app.sudopersona.core.hostOf(it) })
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(item.name.ifBlank { item.type.label }, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(hit.persona.name, hit.account?.name).joinToString(" › "),
                            fontSize = 11.5.sp,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(20.dp))
}

/** Home: one card for each persona, in a grid. */
@Composable
private fun PersonasHome(model: AppModel) {
    val personas = model.personas.personas
    val importable = remember(model.revision) { model.personas.importSources().sumOf { it.items.size } }
    var importing by remember { mutableStateOf(false) }
    if (importing) ImportDialog(model) { importing = false }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 28.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Personas", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    "Each persona has its own vault folder, browser, email relay and set of aliases.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (importable > 0) {
                OutlinedButton(onClick = { importing = true }, shape = RoundedCornerShape(50)) {
                    Icon(Icons.Outlined.Download, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Import from Bitwarden")
                }
                Spacer(Modifier.width(8.dp))
            }
            if (personas.isNotEmpty()) {
                OutlinedButton(onClick = { model.openMint(null) }, shape = RoundedCornerShape(50)) {
                    Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("New Identity")
                }
                Spacer(Modifier.width(8.dp))
            }
            Button(onClick = { model.creatingPersona = true }, shape = RoundedCornerShape(50)) {
                Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("New Persona")
            }
        }
        Spacer(Modifier.height(20.dp))
        FavoritesStrip(model)
        if (personas.isEmpty() && importable > 0) {
            Hint("Your vault has $importable item${if (importable == 1) "" else "s"} SudoVault doesn't manage yet. Import from Bitwarden turns each folder into a profile and each website into an account, so you don't start from zero.")
        }
        if (personas.isEmpty()) {
            Hint("A persona is who you present as: an alter ego like John Doe, or a whole area like Gaming. Each persona holds profiles (e.g. Gaming, Financial); each profile holds accounts (e.g. Xbox, Discord), and each account holds logins, cards, identities and notes.")
            if (model.personas.relays.isEmpty()) Hint("Tip: add an email relay under Relays first, so new logins get their own alias.")
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val gap = 16.dp
            val cols = ((maxWidth + gap) / (230.dp + gap)).toInt().coerceAtLeast(1)
            // Drag a card to change the order (press and hold first on phones). It's the same synced order as the side bar.
            ReorderableGrid(
                items = personas,
                key = { it.id },
                columns = cols,
                onReorder = { list -> model.run { model.personas.reorderPersonas(list.map { it.id }); model.changed() } },
                spacing = gap,
            ) { p -> PersonaCard(model, p, Modifier.fillMaxWidth()) }
        }
    }
}

@Composable
private fun PersonaCard(model: AppModel, p: Persona, modifier: Modifier) {
    val c = personaColor(p)
    val s = statsOf(model.personas.allItems(p))
    val relay = model.personas.relays.firstOrNull { it.id == p.relayId }
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = { model.openPersona(p.id) },
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = scheme.surface,
        border = BorderStroke(1.dp, scheme.outlineVariant),
    ) {
        // A fixed layout (a one-line name, always four info lines) so every card is the same height and the numbers line up.
        Column(
            Modifier
                .drawBehind {
                    drawRect(Brush.radialGradient(listOf(c.copy(alpha = 0.16f), Color.Transparent), center = Offset(size.width / 2, 0f), radius = size.width * 0.9f))
                }
                .padding(start = 18.dp, end = 18.dp, top = 26.dp, bottom = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PersonaAvatar(p, 84.dp)
            Text(p.name, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                MetaLine(Icons.Outlined.Language, browserLabel(DeviceSettings.browserFor(p.id)))
                MetaLine(Icons.Outlined.MailOutline, relay?.name ?: "Manual aliases")
                MetaLine(Icons.Outlined.Folder, p.folder)
                // Without the password re-prompt, the line is still there (but invisible) so the card keeps its height.
                MetaLine(Icons.Outlined.Lock, "Master password re-prompt", Modifier.alpha(if (p.reprompt) 1f else 0f))
            }
            Spacer(Modifier.height(6.dp))
            HorizontalDivider(color = scheme.outlineVariant)
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Stat(p.profiles.size, "Profiles")
                Stat(p.accounts.size, "Accounts")
                Stat(s.live, "Live Aliases")
            }
        }
    }
}

@Composable
private fun MetaLine(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(5.dp))
        Text(text, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Stat(n: Int, label: String) {
    // One number per row: the label on the left, the count on the right.
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text("$n", fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

/** The fields you can change on the creator card, used by both personas and profiles. */
private class IdentityState(kind: Kind, name: String, icon: String, color: Long?, reprompt: Boolean, private val defaultColor: Long?) {
    var kind by mutableStateOf(kind)
    var name by mutableStateOf(name)
    var icon by mutableStateOf(icon)
    /** Empty (profiles only) means use the persona's colour. */
    var color by mutableStateOf(color)
    var reprompt by mutableStateOf(reprompt)
    /** "" means Custom; otherwise it's the name of the built-in one it started from. */
    var startFrom by mutableStateOf("")

    fun pickStart(choice: String, builtIns: List<BuiltInType>) {
        startFrom = choice
        val b = builtIns.firstOrNull { it.name == choice }
        name = b?.name.orEmpty()
        icon = b?.icon.orEmpty()
        color = b?.color ?: defaultColor
        reprompt = b?.reprompt ?: false
    }

    fun pickKind(k: Kind) {
        if (k == kind) return
        kind = k
        // Built-in ones and their icons are for categories; a person or profile starts with initials.
        if (startFrom.isNotEmpty()) pickStart("", emptyList())
        if (k != Kind.CATEGORY && icon.startsWith(PersonaIcon.PREFIX)) icon = ""
    }
}

private fun Kind.label() = when (this) {
    Kind.PERSON -> "Persona"
    Kind.CATEGORY -> "Category"
    Kind.PROFILE -> "Profile"
}

private fun Kind.example() = when (this) {
    Kind.PERSON -> "John Smith"
    Kind.CATEGORY -> "Gaming"
    Kind.PROFILE -> "XboxShooter69"
}

/** Two big choices at the top of the creator card, like "Persona (John Smith)" or "Category (Gaming)". */
@Composable
private fun KindToggle(kinds: List<Kind>, selected: Kind, onPick: (Kind) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        kinds.forEach { k ->
            val on = k == selected
            val shape = RoundedCornerShape(12.dp)
            Column(
                Modifier.weight(1f).clip(shape)
                    .background(if (on) scheme.surfaceContainerHighest else scheme.surfaceContainerLowest)
                    .border(if (on) 2.dp else 1.dp, if (on) scheme.primary else scheme.outlineVariant, shape)
                    .clickable { onPick(k) }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Text(k.label(), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text("e.g. ${k.example()}", fontSize = 12.sp, color = scheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * The creator card used by New Persona and New Profile: what it is ([kinds]), then the name and look.
 * Categories also get Start From (built-in ones) and the app's icons; a person or profile shows initials,
 * an emoji or letters. [fallbackColor] (profiles) adds a colour choice that follows the persona's colour.
 */
@Composable
private fun IdentityCard(
    s: IdentityState,
    kinds: List<Kind>,
    builtIns: List<BuiltInType>,
    customLabel: String,
    repromptLabel: String,
    onSubmit: () -> Unit,
    intro: (Kind) -> String = { "" },
    fallbackColor: Color? = null,
    fallbackLabel: String = "",
) {
    val scheme = MaterialTheme.colorScheme
    val custom = ""
    val category = s.kind == Kind.CATEGORY
    KindToggle(kinds, s.kind) { s.pickKind(it) }
    intro(s.kind).takeIf { it.isNotEmpty() }?.let { Text(it, fontSize = 12.sp, color = scheme.onSurfaceVariant) }

    if (category && builtIns.isNotEmpty()) {
        VaultSelect(
            "Start From",
            listOf(custom) + builtIns.map { it.name },
            s.startFrom,
            { if (it == custom) customLabel else "$it (Built-in)" },
        ) { s.pickStart(it, builtIns) }
        builtIns.firstOrNull { it.name == s.startFrom }?.let { b ->
            Text(b.description + if (b.reprompt) " Master-password re-prompt is on." else "", fontSize = 12.sp, color = scheme.onSurfaceVariant)
        }
    }

    VaultInput("Name", s.name, { s.name = it }, placeholder = "e.g. ${s.kind.example()}", onSubmit = onSubmit)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (category) {
            Text("Icon", fontSize = 13.sp, fontWeight = FontWeight.Medium)
            val picked = PersonaIcon.of(s.icon)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                PersonaIcon.entries.forEach { ic ->
                    val on = ic == picked
                    Tip(ic.label) {
                        Box(
                            Modifier.size(36.dp).clip(RoundedCornerShape(8.dp))
                                .background(if (on) scheme.surfaceContainerHighest else Color.Transparent)
                                .border(1.dp, if (on) scheme.outline else Color.Transparent, RoundedCornerShape(8.dp))
                                .clickable { s.icon = if (on) "" else ic.key },
                            contentAlignment = Alignment.Center,
                        ) { Image(ic.vector(scheme.onSurface), contentDescription = ic.label, modifier = Modifier.size(22.dp)) }
                    }
                }
            }
        }
        VaultInput(
            if (category) "Or Type an Emoji or Letters" else "Avatar: Emoji or Letters",
            if (s.icon.startsWith(PersonaIcon.PREFIX)) "" else s.icon,
            { s.icon = it },
            placeholder = "Optional. Defaults to the initials (${initialsOf(s.name.ifBlank { s.kind.example() })}).",
            onSubmit = onSubmit,
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Colour", fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            @Composable
            fun swatch(c: Color, picked: Boolean, onClick: () -> Unit) = Box(
                Modifier.size(30.dp)
                    .border(2.dp, if (picked) c else Color.Transparent, CircleShape)
                    .padding(4.dp)
                    .clip(CircleShape)
                    .background(c)
                    .clickable(onClick = onClick),
            )
            if (fallbackColor != null) {
                Tip(fallbackLabel) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        swatch(fallbackColor, s.color == null) { s.color = null }
                        Text("Persona", fontSize = 11.sp, color = scheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.width(4.dp))
            }
            personaPalette.forEach { c -> swatch(Color(c), c == s.color) { s.color = c } }
            Spacer(Modifier.width(8.dp))
            // shows the picture as it changes
            IdentityAvatar(s.name.ifBlank { s.kind.example() }, s.icon.trim(), s.color?.let { Color(it) } ?: fallbackColor ?: scheme.primary, 30.dp)
        }
    }

    Column { VaultCheck(s.reprompt, repromptLabel) { s.reprompt = it } }
}

/* ------------------------------------------------------------------ own relay and browser (profiles, accounts) */

/** "Same as <parent>" or one of the relays. "" means use the parent's. */
@Composable
private fun RelayOverrideSelect(model: AppModel, value: String, inheritLabel: String, note: String, onChange: (String) -> Unit) {
    VaultSelect(
        "Email Relay",
        listOf("") + model.personas.relays.map { it.id },
        value,
        { id -> if (id.isEmpty()) inheritLabel else model.personas.relays.firstOrNull { it.id == id }?.name ?: id },
    ) { onChange(it) }
    Text(note, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** This device's browser for a profile or account. A preset of "" means use the parent's. */
private class BrowserOverrideState(own: BrowserChoice?) {
    var preset by mutableStateOf(own?.preset ?: "")
    var profile by mutableStateOf(own?.profile.orEmpty())
    var path by mutableStateOf(own?.path.orEmpty())
    var args by mutableStateOf(own?.args ?: "{url}")
    var isolated by mutableStateOf(own?.isolated ?: false)

    fun choice(): BrowserChoice? = if (preset.isEmpty()) null else BrowserChoice(preset, profile.trim(), path.trim(), args.ifBlank { "{url}" }, isolated = isolated)
}

@Composable
private fun BrowserOverrideFields(st: BrowserOverrideState, inheritLabel: String, profilePlaceholder: String) {
    val scheme = MaterialTheme.colorScheme
    val primary = DeviceSettings.primaryBrowser()
    fun presetLabel(id: String) = BrowserPlatform.presets.firstOrNull { it.id == id }?.label ?: id
    VaultSelect(
        "Browser on This Device",
        listOf("", DeviceSettings.USE_PRIMARY) + BrowserPlatform.presets.map { it.id },
        st.preset,
        { id ->
            when (id) {
                "" -> inheritLabel
                DeviceSettings.USE_PRIMARY -> "Primary Browser (${presetLabel(primary.preset)})"
                else -> presetLabel(id)
            }
        },
    ) { st.preset = it }
    if (st.preset.isNotEmpty()) {
        val effective = if (st.preset == DeviceSettings.USE_PRIMARY) primary.preset else st.preset
        val p = BrowserPlatform.presets.firstOrNull { it.id == effective }
        if (st.preset != DeviceSettings.USE_PRIMARY && p?.hint?.isNotBlank() == true) Text(p.hint, fontSize = 12.sp, color = scheme.onSurfaceVariant)
        if (p?.supportsProfiles == true) SeparateProfileFields(st.isolated, { st.isolated = it }, st.profile, { st.profile = it }, profilePlaceholder)
        if (st.preset != DeviceSettings.USE_PRIMARY && (st.preset == "custom" || (st.preset != "system" && Platform.deviceKind.clientId == "desktop"))) {
            VaultInput(if (st.preset == "custom") "Program Path" else "Program Path (optional)", st.path, { st.path = it }, placeholder = "Leave empty to find it automatically")
        }
        if (st.preset == "custom") VaultInput("Arguments", st.args, { st.args = it }, placeholder = "--profile {profile} {url}")
    }
}

@Composable
internal fun PersonaDialog(model: AppModel, existing: Persona?, onClose: () -> Unit) {
    val noRelay = "" // the "None" choice; empty (null) means nothing is picked yet
    val defaultColor = remember { existing?.let { personaColor(it).toArgb().toLong() and 0xFFFFFFFFL } ?: personaPalette[model.personas.personas.size % personaPalette.size] }
    val card = remember { IdentityState(existing?.kind ?: Kind.PERSON, existing?.name.orEmpty(), existing?.icon.orEmpty(), defaultColor, existing?.reprompt ?: false, defaultColor) }
    var relay by remember { mutableStateOf<String?>(existing?.let { it.relayId ?: noRelay }) }
    val start = existing?.let { DeviceSettings.ownBrowserFor(it.id) }
    var preset by remember { mutableStateOf(start?.preset ?: DeviceSettings.USE_PRIMARY) }
    var profile by remember { mutableStateOf(start?.profile.orEmpty()) }
    var path by remember { mutableStateOf(start?.path.orEmpty()) }
    var args by remember { mutableStateOf(start?.args ?: "{url}") }
    // New personas get a separate browser profile at first; existing ones keep what they had.
    var isolated by remember { mutableStateOf(start?.isolated ?: (existing == null)) }
    val scheme = MaterialTheme.colorScheme
    val builtIns = remember { BuiltInTypes.available(model.personas.personas.map { it.name }) }

    val save = {
        model.run {
            val name = card.name.trim()
            if (name.isBlank()) throw app.sudopersona.core.UserError("Give it a name, e.g. ${card.kind.example()}.")
            val relayId = relay?.takeIf { it != noRelay }
            val icon = card.icon.trim()
            val color = card.color ?: defaultColor
            val base = existing ?: model.personas.newPersona(name, icon, relayId)
            val saved = model.personas.savePersona(base.copy(name = name, icon = icon, color = color, relayId = relayId, reprompt = card.reprompt, kind = card.kind))
            DeviceSettings.setBrowser(saved.id, BrowserChoice(preset, profile.trim(), path.trim(), args.ifBlank { "{url}" }, isolated = isolated))
            model.changed()
            if (existing == null) model.openPersona(saved.id)
            onClose()
        }
    }

    VaultDialog(
        title = if (existing == null) "New ${card.kind.label()}" else "Edit ${existing.name}",
        onDismiss = onClose,
        dirty = card.name != existing?.name.orEmpty() || card.icon != existing?.icon.orEmpty(),
        actions = {
            if (existing != null) {
                DialogGhost("Delete Persona", danger = true) {
                    model.run {
                        model.personas.deletePersona(existing)
                        model.changed()
                        if (model.personaId == existing.id) model.openPersona(null)
                        onClose()
                    }
                }
                Spacer(Modifier.weight(1f))
            }
            DialogPrimary(if (existing == null) "Create ${card.kind.label()}" else "Save", onClick = save)
        },
    ) {
        IdentityCard(
            card,
            kinds = listOf(Kind.PERSON, Kind.CATEGORY),
            builtIns = if (existing == null) builtIns else emptyList(),
            customLabel = "Custom Category",
            intro = { k -> if (k == Kind.CATEGORY) "A category groups one area of your life, e.g. Gaming. Its profiles (e.g. XboxShooter69) hold its accounts." else "A persona is who you present as, e.g. John Smith. Its profiles (e.g. Gaming, Financial, or a handle like XboxShooter69) hold its accounts." },
            repromptLabel = "Ask for the master password before revealing or copying secrets (all its profiles)",
            onSubmit = save,
        )

        VaultSelect(
            "Email Relay",
            listOf(noRelay) + model.personas.relays.map { it.id },
            relay,
            { id -> if (id == noRelay) "None (type aliases yourself)" else model.personas.relays.firstOrNull { it.id == id }?.name ?: id },
            placeholder = "Select Email Relay",
        ) { relay = it }
        if (model.personas.relays.isEmpty()) {
            Text("No relays yet. Add one in Settings → Email Relays to mint a new alias for every login.", fontSize = 12.sp, color = scheme.onSurfaceVariant)
        }

        val primary = DeviceSettings.primaryBrowser()
        VaultSelect(
            "Browser",
            listOf(DeviceSettings.USE_PRIMARY) + BrowserPlatform.presets.map { it.id },
            preset,
            { id ->
                if (id == DeviceSettings.USE_PRIMARY) "Primary Browser (${BrowserPlatform.presets.firstOrNull { it.id == primary.preset }?.label ?: primary.preset})"
                else BrowserPlatform.presets.firstOrNull { it.id == id }?.label ?: id
            },
            placeholder = "Select Browser",
        ) { preset = it }
        // The browser that will really open (the main one when following it).
        val effective = if (preset == DeviceSettings.USE_PRIMARY) primary.preset else preset
        val p = BrowserPlatform.presets.firstOrNull { it.id == effective }
        if (preset == DeviceSettings.USE_PRIMARY) Text("Uses the primary browser set in Settings. Change it there for every persona at once.", fontSize = 12.sp, color = scheme.onSurfaceVariant)
        else if (p?.hint?.isNotBlank() == true) Text(p.hint, fontSize = 12.sp, color = scheme.onSurfaceVariant)
        if (p?.supportsProfiles == true) SeparateProfileFields(isolated, { isolated = it }, profile, { profile = it }, card.name.ifBlank { "John Smith" })
        if (preset != DeviceSettings.USE_PRIMARY && (preset == "custom" || (preset != "system" && Platform.deviceKind.clientId == "desktop"))) {
            VaultInput(if (preset == "custom") "Program Path" else "Program Path (optional)", path, { path = it }, placeholder = "Leave empty to find it automatically")
        }
        if (preset == "custom") VaultInput("Arguments", args, { args = it }, placeholder = "--profile {profile} {url}")

        Text(
            "SudoVault keeps this persona in your vault and files its items under the folder “${existing?.folder ?: "SudoPersona/${card.name.ifBlank { "<name>" }}"}”. " +
                "The browser choice is stored on this device only; set it separately on your phone and computer.",
            fontSize = 12.sp,
            color = scheme.onSurfaceVariant,
        )
    }
}

/* ------------------------------------------------------------------ persona view: persona, profiles, accounts, items */

@Composable
private fun PersonaView(model: AppModel, p: Persona, onEdit: () -> Unit) {
    var addProfile by remember { mutableStateOf(false) }
    var editProfile by remember { mutableStateOf<Profile?>(null) }
    var addAccountTo by remember { mutableStateOf<Profile?>(null) }
    var killAll by remember { mutableStateOf(false) }
    var killProfile by remember { mutableStateOf<Profile?>(null) }
    var burnProfile by remember { mutableStateOf<Profile?>(null) }
    val allItems = model.personas.allItems(p)
    val picked = p.profiles.firstOrNull { it.id == model.profileId }
    val selectProfile: (Profile) -> Unit = {
        if (model.profileId != it.id) model.accountId = null
        model.profileId = it.id
    }
    val selectAccount: (Account) -> Unit = { model.accountId = it.id }
    val divider = MaterialTheme.colorScheme.outlineVariant

    @Composable
    fun accounts(profile: Profile, modifier: Modifier, scroll: Boolean, onBack: (() -> Unit)?) = AccountList(
        model, p, profile, model.accountId, selectAccount,
        onAdd = { addAccountTo = profile },
        modifier = modifier, scroll = scroll, onBack = onBack,
    )

    // Remembered for each persona on this device.
    var collapsed by remember(p.id) { mutableStateOf(LayoutPrefs.profilesCollapsed(p.id)) }
    fun setCollapsed(v: Boolean) {
        collapsed = v
        LayoutPrefs.setProfilesCollapsed(p.id, v)
    }

    @Composable
    fun profiles(selectedId: String?, modifier: Modifier, scroll: Boolean, collapsible: Boolean = false) = ProfileList(
        model, p, selectedId, selectProfile, onAdd = { addProfile = true },
        onEdit = { editProfile = it }, onKill = { killProfile = it }, onBurn = { burnProfile = it },
        modifier = modifier, scroll = scroll,
        onCollapse = if (collapsible) ({ setCollapsed(true) }) else null,
    )

    @Composable
    fun rail(selectedId: String?, modifier: Modifier) =
        ProfileRail(p, selectedId, selectProfile, onAdd = { addProfile = true }, onExpand = { setCollapsed(false) }, modifier = modifier)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = maxWidth
        // The Persona, Profiles and Accounts columns all have the same width; the items area takes the rest.
        val fourPanes = width >= 1280.dp
        val pane = if (fourPanes) 300.dp else 280.dp
        if (width >= 860.dp) {
            // Wide screens show a profile and an account side by side, so start with the first profile.
            val profile = picked ?: p.profiles.firstOrNull()
            val account = profile?.accounts?.firstOrNull { it.id == model.accountId }
            Row(Modifier.fillMaxSize()) {
                if (fourPanes) {
                    PersonaPanel(model, p, allItems, onEdit, onAddProfile = { addProfile = true }, onKill = { killAll = true },
                        Modifier.width(pane).fillMaxHeight().verticalScroll(rememberScrollState()), profile = profile)
                    VerticalDivider(color = divider)
                    if (collapsed) rail(profile?.id, Modifier.width(56.dp).fillMaxHeight())
                    else profiles(profile?.id, Modifier.width(pane).fillMaxHeight(), scroll = true, collapsible = true)
                } else {
                    // The persona card and its profiles scroll together in one column. When folded up, the profiles get a narrow bar beside it.
                    Column(Modifier.width(pane).fillMaxHeight().verticalScroll(rememberScrollState())) {
                        PersonaPanel(model, p, allItems, onEdit, onAddProfile = { addProfile = true }, onKill = { killAll = true }, Modifier.fillMaxWidth(), profile = profile)
                        if (!collapsed) profiles(profile?.id, Modifier.fillMaxWidth(), scroll = false, collapsible = true)
                    }
                    if (collapsed) {
                        VerticalDivider(color = divider)
                        rail(profile?.id, Modifier.width(56.dp).fillMaxHeight())
                    }
                }
                VerticalDivider(color = divider)
                if (profile != null) {
                    accounts(profile, Modifier.width(pane).fillMaxHeight(), scroll = true, onBack = null)
                    VerticalDivider(color = divider)
                }
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    when {
                        account != null -> AccountDetail(model, p, account, onBack = null)
                        profile == null -> EmptyDetail("Add a profile for each part of ${p.name}'s life, e.g. Gaming or Financial. Its accounts and their logins go under it.")
                        else -> EmptyDetail("Select an account to see its logins, cards, identities and notes.")
                    }
                }
            }
        } else {
            // Phones and narrow windows show one level at a time, with back buttons.
            val account = picked?.accounts?.firstOrNull { it.id == model.accountId }
            when {
                account != null -> AccountDetail(model, p, account, onBack = { model.accountId = null })
                picked != null -> accounts(picked, Modifier.fillMaxSize(), scroll = true, onBack = {
                    model.profileId = null
                    model.accountId = null
                })
                else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    TextButton(onClick = { model.openPersona(null) }, modifier = Modifier.padding(start = 8.dp, top = 8.dp)) { Text("← All Personas") }
                    PersonaPanel(model, p, allItems, onEdit, onAddProfile = { addProfile = true }, onKill = { killAll = true }, Modifier.fillMaxWidth())
                    profiles(null, Modifier.fillMaxWidth(), scroll = false)
                }
            }
        }
    }
    if (addProfile) ProfileDialog(model, p, null) { addProfile = false }
    editProfile?.let { pr -> ProfileDialog(model, p, pr) { editProfile = null } }
    addAccountTo?.let { pr -> AccountDialog(model, p, null, profile = pr) { addAccountTo = null } }
    if (killAll) KillDialog("Kill Switch: ${p.name}", "Applies to every login with an alias in all of ${p.name}'s profiles. Vault items stay; their alias status is updated.", onDismiss = { killAll = false }) { mode ->
        killAll = false
        model.run {
            val r = model.personas.killMany(allItems, mode)
            model.changed()
            model.message = killSummary(r, mode)
        }
    }
    burnProfile?.let { pr -> BurnDialog(model, p, pr) { burnProfile = null } }
    killProfile?.let { pr ->
        KillDialog("Kill Switch: ${pr.name}", "Applies to every login with an alias in ${pr.name}'s accounts. Vault items stay; their alias status is updated.", onDismiss = { killProfile = null }) { mode ->
            killProfile = null
            model.run {
                val r = model.personas.killMany(model.personas.profileItems(p, pr), mode)
                model.changed()
                model.message = killSummary(r, mode)
            }
        }
    }
}

/** A profile's bio as its own card: the picture and name on top, then the bio you can edit. */
@Composable
private fun ProfileBioCard(model: AppModel, p: Persona, profile: Profile, bio: String) {
    Panel(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProfileAvatar(p, profile, 36.dp)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(profile.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (profile.accounts.size == 1) "1 account" else "${profile.accounts.size} accounts", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        HorizontalDivider(Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
        BioSection(
            model,
            text = bio,
            placeholder = "What ${profile.name} is about: handle, play style, who knows it… anything to keep consistent.",
        ) { model.personas.saveProfileBio(p, profile, it) }
    }
}

/**
 * A "Bio" label with the text below and a pencil to edit it right there. It's saved locked in the
 * vault, so it syncs to every device. [onSave] gets the new text (empty clears it).
 */
@Composable
private fun BioSection(model: AppModel, text: String, placeholder: String, onSave: suspend (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    var editing by remember { mutableStateOf(false) }
    var draft by remember(text) { mutableStateOf(text) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionLabel("Bio", Modifier.weight(1f).padding(start = 2.dp))
            if (!editing) SmallIcon(Icons.Outlined.Edit, if (text.isEmpty()) "Write Bio" else "Edit Bio") {
                draft = text
                editing = true
            }
        }
        if (editing) {
            VaultInput(null, draft, { if (it.length <= VaultNotes.MAX_BIO) draft = it }, placeholder = placeholder, minLines = 4)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${draft.length}/${VaultNotes.MAX_BIO}", fontSize = 11.sp, color = scheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                DialogGhost("Cancel") {
                    draft = text
                    editing = false
                }
                DialogPrimary("Save", enabled = !model.busy) {
                    model.run {
                        onSave(draft)
                        model.changed()
                        editing = false
                        model.message = "Bio saved."
                    }
                }
            }
        } else if (text.isEmpty()) {
            Text("No bio yet.", fontSize = 13.sp, color = scheme.onSurfaceVariant)
        } else {
            Text(text, fontSize = 13.sp, lineHeight = 19.sp)
        }
    }
}

/** The left area: the main button, the identity and settings card, and the upkeep card. */
@Composable
private fun PersonaPanel(
    model: AppModel,
    p: Persona,
    allItems: List<VaultItem>,
    onEdit: () -> Unit,
    onAddProfile: () -> Unit,
    onKill: () -> Unit,
    modifier: Modifier,
    /** The profile picked in the Profiles column. Its bio card shows under the persona's. */
    profile: Profile? = null,
) {
    val c = personaColor(p)
    val s = statsOf(allItems)
    val bios = model.personas.bios(p)
    val relay = model.personas.relays.firstOrNull { it.id == p.relayId }
    val browser = DeviceSettings.browserFor(p.id)
    val scheme = MaterialTheme.colorScheme
    var confirmDelete by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var burning by remember { mutableStateOf(false) }
    if (exporting) ExportDialog(model, p) { exporting = false }
    if (burning) BurnDialog(model, p) { burning = false }
    Column(modifier.padding(horizontal = 14.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(
            onClick = onAddProfile,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(50),
            colors = ButtonDefaults.buttonColors(containerColor = c, contentColor = Color.White),
        ) {
            Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("New Category or Profile", fontWeight = FontWeight.SemiBold)
        }
        Panel(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PersonaAvatar(p, 44.dp)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(p.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text("${s.logins} logins · ${s.live} live aliases", fontSize = 12.sp, color = scheme.onSurfaceVariant)
                }
            }
            HorizontalDivider(Modifier.padding(top = 4.dp), color = scheme.outlineVariant)
            BioSection(
                model,
                text = bios.persona,
                placeholder = "Who ${p.name} is: backstory, birthday, location, interests… anything to keep consistent.",
            ) { model.personas.savePersonaBio(p, it) }
            HorizontalDivider(color = scheme.outlineVariant)
            CoverIdentitySection(model, p, bios.cover)
            HorizontalDivider(color = scheme.outlineVariant)
            MessagingSection(model, p)
            HorizontalDivider(color = scheme.outlineVariant)
            InfoLine(Icons.Outlined.Language, "Browser", browserLabel(browser)) {
                Tip("Open ${browserLabel(browser)}") {
                    IconButton(onClick = { runCatching { BrowserPlatform.open(null, browser) }.onFailure { model.message = it.message } }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Outlined.Link, "Open Browser", Modifier.size(18.dp), tint = scheme.onSurfaceVariant)
                    }
                }
            }
            InfoLine(Icons.Outlined.MailOutline, "Email Relay", relay?.name ?: "None (manual aliases)")
            if (relay != null && relay.domain.isNotBlank()) InfoLine(Icons.Outlined.AlternateEmail, "Alias Domain", relay.domain)
            InfoLine(Icons.Outlined.Folder, "Vault Folder", p.folder)
            if (p.reprompt) InfoLine(Icons.Outlined.Lock, "Protection", "Master password re-prompt")
            Text("Profiles use this browser and relay unless they set their own.", fontSize = 11.5.sp, color = scheme.onSurfaceVariant)
        }
        if (profile != null) ProfileBioCard(model, p, profile, bios.of(profile))
        Panel(Modifier.fillMaxWidth()) {
            SectionLabel("Maintenance", Modifier.padding(start = 2.dp, top = 2.dp, bottom = 4.dp))
            WideButton(Icons.Outlined.Edit, "Edit Persona", onClick = onEdit)
            WideButton(Icons.Outlined.Description, "Export Summary…") { exporting = true }
            WideButton(Icons.Outlined.PowerSettingsNew, "Kill Switch…", danger = true, onClick = onKill)
            WideButton(Icons.Outlined.LocalFireDepartment, "Burn Persona…", danger = true) { burning = true }
            WideButton(Icons.Outlined.Delete, "Delete Persona", danger = true) { confirmDelete = true }
        }
    }
    if (confirmDelete) ConfirmDialog(
        "Delete ${p.name}?",
        if (p.profiles.isEmpty()) "Removes the persona. Its vault folder and items are not touched."
        else "${p.name} still has ${p.profiles.size} profile(s). Delete their accounts and then the profiles first (use the kill switch for their aliases), then delete the persona.",
        confirm = "Delete Persona",
        onDismiss = { confirmDelete = false },
    ) {
        confirmDelete = false
        model.run {
            model.personas.deletePersona(p)
            model.changed()
            model.openPersona(null)
            model.message = "Deleted ${p.name}."
        }
    }
}

/**
 * The Profiles column folded up: a narrow bar of profile pictures (tap to pick, hover to see the
 * name) with buttons to open it again and to add a profile. Keeps the screen tidy for categories
 * like Gaming whose profiles you rarely switch between.
 */
@Composable
private fun ProfileRail(p: Persona, selectedId: String?, onSelect: (Profile) -> Unit, onAdd: () -> Unit, onExpand: () -> Unit, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier.background(scheme.surface).verticalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SmallIcon(Icons.Outlined.KeyboardDoubleArrowRight, "Show Profiles", onClick = onExpand)
        p.profiles.forEach { pr ->
            val selected = pr.id == selectedId
            Tip(pr.name) {
                Box(
                    Modifier.clip(RoundedCornerShape(10.dp))
                        .border(2.dp, if (selected) scheme.primary else Color.Transparent, RoundedCornerShape(10.dp))
                        .clickable { onSelect(pr) }
                        .padding(4.dp),
                ) { ProfileAvatar(p, pr, 32.dp) }
            }
        }
        SmallIcon(Icons.Outlined.Add, "New Category or Profile", onClick = onAdd)
    }
}

/** The second area: the persona's profiles (like Gaming, Financial). The picked one is highlighted. */
@Composable
private fun ProfileList(
    model: AppModel,
    p: Persona,
    selectedId: String?,
    onSelect: (Profile) -> Unit,
    onAdd: () -> Unit,
    onEdit: (Profile) -> Unit,
    onKill: (Profile) -> Unit,
    onBurn: (Profile) -> Unit,
    modifier: Modifier,
    scroll: Boolean,
    /** Folds the column into a narrow bar of pictures ([ProfileRail]). Empty where it can't fold up. */
    onCollapse: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val c = personaColor(p)
    Column(modifier.background(scheme.surface)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            SectionLabel("Profiles")
            Spacer(Modifier.width(8.dp))
            Text("${p.profiles.size}", fontSize = 12.sp, color = scheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Tip("New Category or Profile") {
                IconButton(onClick = onAdd, modifier = Modifier.size(32.dp)) { Icon(Icons.Outlined.Add, "New Category or Profile", Modifier.size(18.dp), tint = scheme.onSurfaceVariant) }
            }
            if (onCollapse != null) SmallIcon(Icons.Outlined.KeyboardDoubleArrowLeft, "Collapse Profiles", onClick = onCollapse)
        }
        Column((if (scroll) Modifier.weight(1f).verticalScroll(rememberScrollState()) else Modifier).padding(start = 8.dp, end = 8.dp, bottom = 12.dp)) {
            if (p.profiles.isEmpty()) {
                Text(
                    "No profiles yet.\nAdd one per part of life, e.g. “Gaming”.",
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 32.dp),
                )
            }
            ReorderableColumn(
                items = p.profiles,
                key = { it.id },
                onReorder = { list -> model.run { model.personas.reorderProfiles(p, list.map { it.id }); model.changed() } },
                spacing = 2.dp,
                dragFrom = DragFrom.ROW,
            ) { pr, _ ->
                val selected = pr.id == selectedId
                val relay = pr.relayId?.let { id -> model.personas.relays.firstOrNull { it.id == id } }
                val ownBrowser = DeviceSettings.ownProfileBrowser(pr.id) != null
                val shape = RoundedCornerShape(10.dp)
                Row(
                    Modifier.fillMaxWidth().clip(shape)
                        .background(if (selected) scheme.surfaceContainerHighest else Color.Transparent)
                        .border(1.dp, if (selected) scheme.outline else Color.Transparent, shape)
                        .clickable { onSelect(pr) }
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ProfileAvatar(p, pr, 32.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(pr.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(
                                if (pr.accounts.size == 1) "1 account" else "${pr.accounts.size} accounts",
                                relay?.name,
                                "own browser".takeIf { ownBrowser },
                                "re-prompt".takeIf { pr.reprompt },
                            ).joinToString(" · "),
                            fontSize = 11.5.sp, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    // The profile's own buttons, on its card.
                    val browser = DeviceSettings.browserFor(p, pr)
                    SmallIcon(Icons.Outlined.Link, "Open ${browserLabel(browser)}") {
                        runCatching { BrowserPlatform.open(null, browser) }.onFailure { model.message = it.message }
                    }
                    SmallIcon(Icons.Outlined.Edit, "Edit ${pr.name}") { onEdit(pr) }
                    SmallIcon(Icons.Outlined.PowerSettingsNew, "Kill Switch for ${pr.name}", tint = scheme.error) { onKill(pr) }
                    SmallIcon(Icons.Outlined.LocalFireDepartment, "Burn ${pr.name}", tint = scheme.error) { onBurn(pr) }
                }
            }
        }
    }
}

/** The third area: one profile's accounts (like Discord, Steam), with the profile's own buttons on top. */
@Composable
private fun AccountList(
    model: AppModel,
    p: Persona,
    profile: Profile,
    selectedId: String?,
    onSelect: (Account) -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier,
    scroll: Boolean,
    onBack: (() -> Unit)?,
) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier.background(scheme.surface)) {
        // On phones the profile list isn't on screen, so the back button says where you are.
        if (onBack != null) {
            TextButton(onClick = onBack, modifier = Modifier.padding(start = 8.dp, top = 8.dp)) { Text("← ${p.name} › ${profile.name}") }
            // Phones have no persona column for the profile's bio card, so it goes at the top of this screen.
            Box(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) { ProfileBioCard(model, p, profile, model.personas.bios(p).of(profile)) }
        }
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            SectionLabel("Accounts")
            Spacer(Modifier.width(8.dp))
            Text("${profile.accounts.size}", fontSize = 12.sp, color = scheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Tip("New Account") {
                IconButton(onClick = onAdd, modifier = Modifier.size(32.dp)) { Icon(Icons.Outlined.Add, "New Account", Modifier.size(18.dp), tint = scheme.onSurfaceVariant) }
            }
        }
        Column((if (scroll) Modifier.weight(1f).verticalScroll(rememberScrollState()) else Modifier).padding(start = 8.dp, end = 8.dp, bottom = 12.dp)) {
            if (profile.accounts.isEmpty()) {
                Text(
                    "No accounts yet.\nAdd one per site ${profile.name} uses, e.g. “Xbox” or “Discord”.",
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 32.dp),
                )
            }
            ReorderableColumn(
                items = profile.accounts,
                key = { it.id },
                onReorder = { list -> model.run { model.personas.reorderAccounts(p, profile, list.map { it.id }); model.changed() } },
                spacing = 2.dp,
            ) { a, handle ->
                val selected = a.id == selectedId
                val items = model.personas.itemsFor(p, a)
                val logins = items.filter { it.type == ItemType.LOGIN }
                val email = logins.firstNotNullOfOrNull { it.loginEmail() }
                val statuses = logins.mapNotNull { AliasStatus.of(it) }
                val shape = RoundedCornerShape(10.dp)
                Row(
                    Modifier.fillMaxWidth().clip(shape)
                        .background(if (selected) scheme.surfaceContainerHighest else Color.Transparent)
                        .border(1.dp, if (selected) scheme.outline else Color.Transparent, shape)
                        .clickable { onSelect(a) }
                        .padding(start = 2.dp, end = 12.dp, top = 9.dp, bottom = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    handle()
                    Spacer(Modifier.width(4.dp))
                    SiteTile(a.name, site = accountSite(a, logins))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(a.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                            TwoFactor.best(logins)?.let { method ->
                                Spacer(Modifier.width(6.dp))
                                AuthenticatorMark(method, 16.dp)
                            }
                        }
                        Text(
                            email ?: listOfNotNull(a.website.ifBlank { null }, if (items.size == 1) "1 item" else "${items.size} items").joinToString(" · "),
                            fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, color = scheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    StatusDot(statuses)
                }
            }
        }
    }
}

/**
 * How a login's alias is tracked, and the fixes when it no longer matches:
 * - relay alias: which relay made it, its id there (what the off switch uses) and when it last changed;
 * - typed-in alias: there's no relay to ask, so only the status matters and the card stays small;
 * - email changed after the alias was saved: a warning with "Use New Email" / "Restore Alias";
 * - no alias saved (like a login made in another app): "Track This Email".
 */
@Composable
private fun AliasRecord(model: AppModel, item: VaultItem, status: String?, relayName: String?, onStopTracking: () -> Unit) {
    if (item.type != ItemType.LOGIN || item.readOnlyReason != null) return
    val scheme = MaterialTheme.colorScheme
    val email = item.loginEmail()
    var useNew by remember { mutableStateOf(false) }

    if (status == null) {
        if (email == null || item.aliasTrackingOff()) return
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { Hint("Not tracked as an alias, so the kill switch can't reach it.") }
            ActionButton(Icons.Outlined.Add, "Track This Email") {
                model.run {
                    model.personas.trackCurrentEmail(item)
                    model.changed()
                    model.message = "Tracking $email as a hand-typed alias."
                }
            }
        }
        return
    }

    val manual = item.isManualAlias()
    val mismatch = item.aliasMismatch()
    val recorded = item.recordedAliasEmail()
    if (mismatch) {
        Panel(Modifier.fillMaxWidth(), padding = 14.dp) {
            Text("Email doesn't match the alias on record", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = scheme.error)
            Text(
                "This login now uses ${email ?: "no email"}, but the recorded alias is $recorded" +
                    (if (relayName != null) " at $relayName" else "") +
                    ". The kill switch would act on $recorded, not the address the site has.",
                fontSize = 13.sp,
                color = scheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                if (email != null) ActionButton(Icons.Outlined.Check, "Use New Email") { if (manual) model.run {
                    model.personas.trackCurrentEmail(item)
                    model.changed()
                    model.message = "Now tracking $email."
                } else useNew = true }
                ActionButton(Icons.Outlined.Restore, "Restore Alias") {
                    model.run {
                        model.personas.restoreAliasEmail(item)
                        model.changed()
                        model.message = "Email set back to $recorded."
                    }
                }
            }
        }
    }
    // Typed in and matching: the email above says it all. Only a relay alias has more to show.
    if (!manual) {
        DetailCard {
            row { FieldRow("Relay", { Text(relayName ?: "Relay removed", fontSize = 13.sp) }) { SmallIcon(Icons.Outlined.Delete, "Stop Tracking This Alias", tint = scheme.error, onClick = onStopTracking) } }
            row { FieldRow("Alias ID", { Text(item.field(Fields.ALIAS_ID).orEmpty(), fontFamily = FontFamily.Monospace, fontSize = 13.sp) }) }
            item.field(Fields.ALIAS_CHANGED)?.let { changed -> row { FieldRow("Alias Changed", { Text(prettyTime(changed), fontSize = 13.sp) }) } }
        }
    }
    if (useNew) {
        var deactivate by remember { mutableStateOf(status == AliasStatus.ACTIVE) }
        VaultDialog(
            "Use ${email.orEmpty()}?",
            { useNew = false },
            actions = {
                DialogGhost("Cancel") { useNew = false }
                DialogPrimary("Use New Email", enabled = !model.busy) {
                    useNew = false
                    model.run {
                        model.personas.trackCurrentEmail(item, deactivateOld = deactivate)
                        model.changed()
                        model.message = "Now tracking $email as a hand-typed alias." + if (deactivate) " Old alias deactivated at ${relayName ?: "the relay"}." else ""
                    }
                }
            },
        ) {
            Text(
                "SudoVault will track $email as a hand-typed alias. ${relayName ?: "The relay"} didn't make it, so the kill switch can only record its status; turn it off at its provider yourself.",
                fontSize = 14.sp,
                color = scheme.onSurfaceVariant,
            )
            if (status == AliasStatus.ACTIVE) VaultCheck(deactivate, "Deactivate the old alias $recorded at ${relayName ?: "the relay"} (it stops getting this site's mail)") { deactivate = it }
        }
    }
}

/**
 * Stops tracking a login's alias: for logins that use your real email, the relay's own login, or an
 * address you look after somewhere else. The alias details are removed (the email stays, and so does
 * the alias at the relay). It happens straight away, and Undo in the pop-up puts the details back.
 */
private fun stopTrackingWithUndo(model: AppModel, item: VaultItem) = model.run {
    val session = model.session // Undo goes to this profile even if another one is on screen by then
    session.personas.stopTrackingAlias(item)
    model.changed()
    model.undo = {
        model.run {
            if (!session.isUnlocked) throw app.sudopersona.core.UserError("Unlock your ${session.profile.label} profile to track ${item.name}'s alias again.")
            session.personas.restoreAliasRecord(item)
            model.changed()
            model.message = "Tracking ${item.name}'s alias again."
        }
    }
    model.message = "No longer tracking an alias for ${item.name}. The kill switch and audit skip it now."
}

/**
 * Deletes an account. Items still in it go to the trash at the same time (they can be restored for
 * 30 days, like anything in the trash), with a choice to turn off their working aliases first.
 */
@Composable
private fun DeleteAccountDialog(model: AppModel, persona: Persona, account: Account, items: List<VaultItem>, onClose: () -> Unit) {
    val liveAliases = items.count { AliasStatus.of(it) == AliasStatus.ACTIVE }
    var deactivate by remember { mutableStateOf(liveAliases > 0) }
    VaultDialog(
        "Delete ${account.name}?",
        onClose,
        actions = {
            DialogGhost("Cancel", onClick = onClose)
            DialogDanger(if (items.isEmpty()) "Delete Account" else "Trash Items & Delete", enabled = !model.busy) {
                onClose()
                model.run {
                    val atRelay = model.personas.deleteAccount(persona, account, trashItems = true, deactivateAliases = deactivate && liveAliases > 0)
                    model.changed()
                    model.accountId = null
                    model.message = buildString {
                        append("Deleted ${account.name}")
                        if (items.isNotEmpty()) append("; ${if (items.size == 1) "1 item" else "${items.size} items"} moved to the trash")
                        append('.')
                        if (deactivate && liveAliases > 0) {
                            append(if (atRelay == liveAliases) " Aliases deactivated." else " $atRelay of $liveAliases aliases deactivated at the relay; turn the rest off there yourself.")
                        }
                    }
                }
            }
        },
    ) {
        val scheme = MaterialTheme.colorScheme
        Text(
            if (items.isEmpty()) "Removes the account from ${persona.name}."
            else "${account.name} has ${if (items.size == 1) "1 item" else "${items.size} items"}. They move to the trash (restore them from Trash within 30 days), then the account is removed from ${persona.name}.",
            fontSize = 14.sp,
            color = scheme.onSurfaceVariant,
        )
        if (liveAliases > 0) {
            VaultCheck(deactivate, "Deactivate ${if (liveAliases == 1) "its live alias" else "its $liveAliases live aliases"} first (mail to them stops)") { deactivate = it }
        }
    }
}

/** Shows that two-step sign-in is on for this account (set up on the site; nothing to set here). A shield with a padlock: green means app or key, amber means text message or email. */
@Composable
private fun AuthenticatorMark(method: TwoFactor, size: androidx.compose.ui.unit.Dp) {
    val color = when {
        method.strong -> if (isDark()) Color(0xFF5FD99A) else Color(0xFF157A4A)
        else -> if (isDark()) Color(0xFFFFC857) else Color(0xFFA15C00)
    }
    val tip = "Two-Step Login: ${method.label}"
    // A shield with a padlock shape cut out in the page colour.
    val cutout = MaterialTheme.colorScheme.surface
    Tip(tip) {
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Shield, tip, Modifier.fillMaxSize(), tint = color)
            Icon(Icons.Filled.Lock, null, Modifier.size(size * 0.5f), tint = cutout)
        }
    }
}

/**
 * How an account's aliases are doing, as one dot: green means working aliases, amber means only
 * turned-off ones, red means only deleted or forgotten ones, grey means no aliases yet.
 */
@Composable
private fun StatusDot(statuses: List<String>) {
    val dark = isDark()
    val scheme = MaterialTheme.colorScheme
    val (color, label) = when {
        statuses.any { it == "active" } -> (if (dark) Color(0xFF5FD99A) else Color(0xFF157A4A)) to "${statuses.count { it == "active" }} live alias(es)"
        statuses.any { it == "disabled" || it == "retired" } -> (if (dark) Color(0xFFF0C060) else Color(0xFF8F6400)) to "Aliases deactivated"
        statuses.isNotEmpty() -> scheme.error to "Aliases deleted"
        else -> scheme.outline to "No aliases"
    }
    Tip(label) { Box(Modifier.size(8.dp).clip(CircleShape).background(color)) }
}

@Composable
private fun EmptyDetail(text: String) {
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(Icons.Outlined.Shield, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.outline)
        Spacer(Modifier.height(12.dp))
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

/** The persona label at the top of profile and account windows. */
@Composable
private fun PersonaChip(persona: Persona) {
    val c = personaColor(persona)
    Row(
        Modifier.clip(RoundedCornerShape(50))
            .background(lerp(MaterialTheme.colorScheme.surface, c, 0.18f))
            .border(1.dp, c, RoundedCornerShape(50))
            .padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PersonaAvatar(persona, 22.dp)
        Spacer(Modifier.width(8.dp))
        Text(persona.name, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

/**
 * Makes or edits a profile, like Gaming in John Doe: the same creator card as personas (built-in ones,
 * icon, colour, password re-prompt), plus its own relay and this device's browser. Editing can move it to another persona.
 */
@Composable
private fun ProfileDialog(model: AppModel, persona: Persona, existing: Profile?, onClose: () -> Unit) {
    val card = remember {
        IdentityState(existing?.kind ?: Kind.CATEGORY, existing?.name.orEmpty(), existing?.icon.orEmpty(), existing?.color, existing?.reprompt ?: false, defaultColor = null)
    }
    var owner by remember { mutableStateOf(persona.id) }
    var relay by remember { mutableStateOf(existing?.relayId.orEmpty()) }
    val browser = remember { BrowserOverrideState(existing?.let { DeviceSettings.ownProfileBrowser(it.id) }) }
    var confirmDelete by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    val target = model.personas.personas.firstOrNull { it.id == owner } ?: persona
    val personaRelay = model.personas.relays.firstOrNull { it.id == target.relayId }
    val builtIns = remember { BuiltInTypes.available(persona.profiles.map { it.name }) }
    val noun = card.kind.label()

    val save = {
        model.run {
            val name = card.name.trim()
            if (name.isBlank()) throw app.sudopersona.core.UserError("Give it a name, e.g. ${card.kind.example()}.")
            val relayId = relay.ifEmpty { null }
            var home = persona
            if (existing != null && target.id != persona.id) {
                model.personas.moveProfile(persona, existing, target)
                home = target
            }
            val base = existing ?: model.personas.newProfile(name, relayId)
            val saved = model.personas.saveProfile(
                home,
                base.copy(name = name, relayId = relayId, icon = card.icon.trim(), color = card.color, reprompt = card.reprompt, kind = card.kind),
            )
            DeviceSettings.setProfileBrowser(saved.id, browser.choice())
            model.changed()
            if (home.id != persona.id) model.openPersona(home.id)
            if (existing == null || home.id != persona.id) {
                model.profileId = saved.id
                model.accountId = null
            }
            if (home.id != persona.id) model.message = "Moved ${saved.name} to ${home.name}."
            onClose()
        }
    }
    VaultDialog(
        title = if (existing == null) "New $noun" else "Edit ${existing.name}",
        onDismiss = onClose,
        dirty = card.name != existing?.name.orEmpty() || card.icon != existing?.icon.orEmpty(),
        actions = {
            if (existing != null) {
                DialogGhost("Delete", danger = true) { confirmDelete = true }
                Spacer(Modifier.weight(1f))
            }
            DialogPrimary(if (existing == null) "Create $noun" else "Save", enabled = !model.busy, onClick = save)
        },
    ) {
        if (existing == null) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("In", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                PersonaChip(persona)
            }
        } else {
            VaultSelect("Persona", model.personas.personas.map { it.id }, owner, { id -> model.personas.personas.firstOrNull { it.id == id }?.name ?: id }) { owner = it }
            if (owner != persona.id) {
                Text(
                    "Moves ${existing.name} and its accounts to ${target.name}: its folders are renamed in Bitwarden and its items updated.",
                    fontSize = 12.sp,
                    color = scheme.onSurfaceVariant,
                )
            }
        }

        IdentityCard(
            card,
            kinds = listOf(Kind.CATEGORY, Kind.PROFILE),
            builtIns = if (existing == null) builtIns else emptyList(),
            customLabel = "Custom Category",
            intro = { k ->
                if (k == Kind.CATEGORY) "A category is one part of ${target.name}'s life, e.g. Gaming or Financial, keeping its accounts apart from the others."
                else "A profile is one identity ${target.name} uses on several sites, e.g. the handle XboxShooter69, so a breach or a link stays inside it."
            },
            fallbackColor = personaColor(target),
            fallbackLabel = "Same as ${target.name}",
            repromptLabel = "Ask for the master password before revealing or copying secrets in here",
            onSubmit = save,
        )
        if (target.reprompt) Text("${target.name} already asks for the master password for everything in it.", fontSize = 12.sp, color = scheme.onSurfaceVariant)

        RelayOverrideSelect(
            model, relay,
            inheritLabel = "Same as ${target.name} (${personaRelay?.name ?: "manual aliases"})",
            note = "New logins in here get their alias from this relay; an account can pick its own. Each account still gets its own alias.",
        ) { relay = it }

        BrowserOverrideFields(browser, "Same as ${target.name} (${browserLabel(DeviceSettings.browserFor(target.id))})", card.name.ifBlank { card.kind.example() })

        Text(
            "Its accounts are filed under the vault folder “${target.folder}/${card.name.ifBlank { "<name>" }}”." +
                (if (existing != null) " Renaming renames its folders in Bitwarden too; items move with them." else "") +
                " The browser choice is stored on this device only.",
            fontSize = 12.sp,
            color = scheme.onSurfaceVariant,
        )
    }
    if (confirmDelete && existing != null) ConfirmDialog(
        "Delete ${existing.name}?",
        if (existing.accounts.isEmpty()) "Removes it from ${persona.name}."
        else "${existing.name} still has ${existing.accounts.size} account(s). Delete them first (use the kill switch for their aliases), or move it to another persona.",
        confirm = "Delete",
        onDismiss = { confirmDelete = false },
    ) {
        confirmDelete = false
        model.run {
            model.personas.deleteProfile(persona, existing)
            DeviceSettings.setProfileBrowser(existing.id, null)
            model.changed()
            if (model.profileId == existing.id) {
                model.profileId = null
                model.accountId = null
            }
            model.message = "Deleted ${existing.name}."
            onClose()
        }
    }
}

/** Makes an account in [profile], or edits [existing]: a site or service, like Discord, with its own relay and browser if you want. */
@Composable
private fun AccountDialog(model: AppModel, persona: Persona, existing: Account?, profile: Profile? = null, onClose: () -> Unit) {
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var website by remember { mutableStateOf(existing?.website.orEmpty()) }
    var relay by remember { mutableStateOf(existing?.relayId.orEmpty()) }
    val browser = remember { BrowserOverrideState(existing?.let { DeviceSettings.ownAccountBrowser(it.id) }) }
    val scheme = MaterialTheme.colorScheme
    val owner = profile ?: existing?.let { persona.profileOf(it) }
    val parentName = owner?.name ?: persona.name
    val parentRelay = model.personas.relayFor(persona, owner)
    val parentBrowser = DeviceSettings.browserFor(persona, owner)
    val save = {
        model.run {
            if (name.isBlank()) throw app.sudopersona.core.UserError("Give the account a name, e.g. Discord.")
            val base = existing ?: model.personas.newAccount(name.trim(), website.trim())
            val saved = model.personas.saveAccount(persona, owner, base.copy(name = name.trim(), website = website.trim(), relayId = relay.ifEmpty { null }))
            DeviceSettings.setAccountBrowser(saved.id, browser.choice())
            model.changed()
            owner?.let { model.profileId = it.id }
            model.accountId = saved.id
            onClose()
        }
    }
    VaultDialog(
        title = if (existing == null) "New Account" else "Edit ${existing.name}",
        onDismiss = onClose,
        dirty = name != existing?.name.orEmpty() || website != existing?.website.orEmpty(),
        actions = { DialogPrimary(if (existing == null) "Create Account" else "Save", enabled = !model.busy, onClick = save) },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("In", fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PersonaChip(persona)
                owner?.let {
                    Icon(Icons.Outlined.ChevronRight, null, Modifier.size(16.dp), tint = scheme.onSurfaceVariant)
                    ProfileAvatar(persona, it, 26.dp)
                    Text(it.name, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SiteTile(name.ifBlank { "?" }, 42.dp, site = existing?.website) // only the saved site, so half-typed names are never looked up
            Box(Modifier.weight(1f)) { VaultInput("Name", name, { name = it }, placeholder = "e.g. Discord", onSubmit = save) }
        }
        VaultInput("Website", website, { website = it }, placeholder = "Optional, e.g. discord.com", keyboard = KeyboardType.Uri, onSubmit = save)

        RelayOverrideSelect(
            model, relay,
            inheritLabel = "Same as $parentName (${parentRelay?.name ?: "manual aliases"})",
            note = "New logins in this account get their alias from this relay.",
        ) { relay = it }

        BrowserOverrideFields(browser, "Same as $parentName (${browserLabel(parentBrowser)})", name.ifBlank { "Discord" })

        val folder = owner?.let { "${persona.folder}/${it.name}/${name.ifBlank { "<name>" }}" } ?: "${persona.folder}/${name.ifBlank { "<name>" }}"
        Text(
            "An account is one site or service. Its logins, cards, identities and notes are filed in the vault folder “$folder”." +
                (if (existing != null) " Renaming renames that folder in Bitwarden too; its items move with it." else "") +
                " The browser choice is stored on this device only.",
            fontSize = 12.sp,
            color = scheme.onSurfaceVariant,
        )
    }
}

/* ------------------------------------------------------------------ account → items */

@Composable
private fun AccountDetail(model: AppModel, persona: Persona, account: Account, onBack: (() -> Unit)?) {
    var menu by remember { mutableStateOf(false) }
    var newType by remember { mutableStateOf<ItemType?>(null) }
    var editing by remember { mutableStateOf<VaultItem?>(null) }
    var editAccount by remember { mutableStateOf(false) }
    var killAccount by remember { mutableStateOf(false) }
    var deleteAccount by remember { mutableStateOf(false) }
    var linkRealInfo by remember { mutableStateOf(false) }
    var askPassword by remember { mutableStateOf<(() -> Unit)?>(null) }
    val items = model.personas.itemsFor(persona, account)
    val browser = DeviceSettings.browserFor(persona, account)
    val guard: (() -> Unit) -> Unit = { action -> if (persona.repromptFor(persona.profileOf(account))) askPassword = action else action() }
    val scheme = MaterialTheme.colorScheme

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 22.dp)) {
        if (onBack != null) TextButton(onClick = onBack) { Text("← ${persona.profileOf(account)?.name ?: persona.name}") }
        Row(verticalAlignment = Alignment.CenterVertically) {
            SiteTile(account.name, 48.dp, site = accountSite(account, items))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(account.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                    TwoFactor.best(items)?.let { method ->
                        Spacer(Modifier.width(8.dp))
                        AuthenticatorMark(method, 20.dp)
                    }
                }
                Text(
                    listOfNotNull(account.website.ifBlank { null }, if (items.size == 1) "1 item" else "${items.size} items").joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
            Box {
                SmallIcon(Icons.Outlined.Add, "New Item", tint = scheme.primary) { menu = true }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    ItemType.entries.forEach { t ->
                        DropdownMenuItem(text = { Text(t.label) }, onClick = {
                            newType = t
                            menu = false
                        })
                    }
                    DropdownMenuItem(text = { Text("Recovery Codes") }, onClick = {
                        editing = RecoveryCodes.new()
                        menu = false
                    })
                    HorizontalDivider()
                    DropdownMenuItem(text = { Text("Real Info") }, onClick = {
                        linkRealInfo = true
                        menu = false
                    })
                }
            }
            SmallIcon(Icons.Outlined.Edit, "Edit Account") { editAccount = true }
            SmallIcon(Icons.Outlined.PowerSettingsNew, "Kill Switch for ${account.name}", tint = scheme.error) { killAccount = true }
            SmallIcon(Icons.Outlined.Delete, "Delete Account", tint = scheme.error) { deleteAccount = true }
        }
        Spacer(Modifier.height(18.dp))
        AccountRealInfo(model, account)
        if (items.isEmpty()) Hint("Add a login (SudoVault mints an alias and a strong password), a card, an identity, or a note (e.g. recovery codes, account numbers). Any item can carry encrypted file attachments.")
        ReorderableColumn(
            items = items,
            key = { it.id ?: it.name },
            onReorder = { list -> model.run { model.personas.reorderItems(persona, account, list.mapNotNull { it.id }); model.changed() } },
            spacing = 28.dp,
        ) { item, handle ->
            ItemCard(
                model, item, browser, handle, guard,
                onEdit = { editing = item },
                movedTo = model.personas.movedTo(persona, account, item),
                onMoveBack = {
                    model.run {
                        model.personas.moveBack(persona, account, item)
                        model.changed()
                        model.message = "Moved ${item.name} back to ${persona.accountFolder(account)}."
                    }
                },
            )
        }
    }
    when (newType) {
        ItemType.LOGIN -> NewLoginDialog(model, persona, account) { newType = null }
        null -> Unit
        else -> ItemEditor(model, persona, account, VaultItem(type = newType!!, name = ""), onClose = { newType = null })
    }
    editing?.let { ItemEditor(model, persona, account, it, onClose = { editing = null }) }
    if (editAccount) AccountDialog(model, persona, account) { editAccount = false }
    if (killAccount) KillDialog("Kill Switch: ${account.name}", "Applies to every login with an alias in ${account.name}. Vault items stay; their alias status is updated.", onDismiss = { killAccount = false }) { mode ->
        killAccount = false
        model.run {
            val r = model.personas.killMany(items, mode)
            model.changed()
            model.message = killSummary(r, mode)
        }
    }
    if (deleteAccount) DeleteAccountDialog(model, persona, account, items) { deleteAccount = false }
    if (linkRealInfo) LinkRealInfoDialog(model, account) { linkRealInfo = false }
    askPassword?.let { action ->
        RepromptDialog(model, onDismiss = { askPassword = null }) {
            askPassword = null
            action()
        }
    }
}

/** One item: a header, a card of rows (label, value, icon buttons), the alias details, then the alias buttons. */
@Composable
private fun ItemCard(
    model: AppModel,
    item: VaultItem,
    browser: BrowserChoice,
    handle: @Composable () -> Unit,
    guard: (() -> Unit) -> Unit,
    onEdit: () -> Unit,
    /** The folder the item was moved to in another vault app, or empty if it's in its account folder. */
    movedTo: String? = null,
    onMoveBack: () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val status = if (item.type == ItemType.LOGIN) AliasStatus.of(item) else null
    var confirm by remember { mutableStateOf<KillMode?>(null) }
    var more by remember { mutableStateOf(false) }
    var deletingAtSite by remember { mutableStateOf(false) }
    var confirmingDeletion by remember { mutableStateOf(false) }
    val deletion = if (item.type == ItemType.LOGIN) item.deletionStatus() else null
    val relay = model.personas.relayOf(item)
    val relayLabel = relay?.name?.takeIf { it.isNotBlank() } ?: "Relay"
    // Some relays delete for good, some can bring an alias back, and others can't be talked to (the status is only saved here).
    val deleteIsPermanent = relay?.kind == RelayKind.SIMPLELOGIN
    val aliasText = item.loginEmail() ?: item.username.orEmpty()
    val saver = rememberFileSaver { saved -> if (saved) model.message = "Saved the decrypted file." }
    val picker = rememberFilePicker { file ->
        if (file != null) model.run {
            model.vault.addAttachment(item, file.name, file.bytes)
            model.changed()
            model.message = "Attached ${file.name} (encrypted)."
        }
    }
    /** Can [mode] be taken back with Undo? If so it runs straight away; if not it asks first. */
    fun undoable(mode: KillMode) = when (mode) {
        KillMode.DEACTIVATE -> true
        KillMode.DELETE -> !deleteIsPermanent
        KillMode.FORGET -> false
    }
    fun runKill(mode: KillMode) = model.run {
        val session = model.session // Undo goes to this profile even if another one is on screen by then
        val before = status
        val atRelay = session.personas.kill(item, mode)
        model.changed()
        // A passkey item's status isn't changed, so there's nothing on it for Undo to put back.
        if (undoable(mode) && item.readOnlyReason == null) model.undo = {
            model.run {
                if (!session.isUnlocked) throw app.sudopersona.core.UserError("Unlock your ${session.profile.label} profile to undo this.")
                val latest = session.vault.snapshot?.items?.firstOrNull { it.id == item.id } ?: throw app.sudopersona.core.UserError("${item.name} is no longer in the vault.")
                val revived = session.personas.revive(latest)
                // If it was turned off before it was deleted, Undo puts it back to turned off, not on.
                if (before != AliasStatus.ACTIVE) session.personas.kill(revived, KillMode.DEACTIVATE)
                model.changed()
                model.message = if (before == AliasStatus.ACTIVE) "Alias turned back on." else "Alias back to deactivated."
            }
        }
        model.message = (if (atRelay) "Alias ${mode.verb} at ${relay?.name ?: "the relay"}."
        else "Marked ${mode.verb}. ${relay?.name ?: "This relay"} has no API for it: turn $aliasText off there yourself.") +
            // The mail stops for good, but the account itself is still on the site.
            if (mode != KillMode.DEACTIVATE && deletion == null) " The account at the site still exists: ⋯ › Delete Account at Site closes it." else ""
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // One card: a header strip (name, labels, edit, ⋯ menu) above the item's fields.
        val recovery = item.isRecoveryCodes()
        DetailCard(header = {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                handle()
                Spacer(Modifier.width(2.dp))
                Text(item.name.ifBlank { item.type.label }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(10.dp))
                Badge(if (recovery) "Recovery Codes" else item.type.label, BadgeTone.NEUTRAL)
                if (status != null) {
                    Spacer(Modifier.width(6.dp))
                    Badge(AliasStatus.label(status), statusTone(status))
                }
                if (deletion != null) {
                    Spacer(Modifier.width(6.dp))
                    Badge(deletion.label, deletion.tone())
                }
            }
            // This is the vault's own favourite mark, so the star shows in the vault's other apps too.
            if (item.readOnlyReason == null) {
                SmallIcon(
                    if (item.favorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                    if (item.favorite) "Remove from Favorites" else "Add to Favorites",
                    tint = if (item.favorite) Color(0xFFE8B931) else Color.Unspecified,
                ) {
                    model.run {
                        model.vault.save(item.copy(favorite = !item.favorite))
                        model.changed()
                    }
                }
            }
            SmallIcon(Icons.Outlined.Edit, "Edit Item", onClick = onEdit)
            Box {
                SmallIcon(Icons.Outlined.MoreVert, "More") { more = true }
                DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                    // Each choice has a short label, plus one grey line under it when the action does more than it says.
                    @Composable
                    fun entry(text: String, icon: ImageVector, danger: Boolean = false, note: String? = null, action: () -> Unit) = DropdownMenuItem(
                        text = {
                            Column(Modifier.widthIn(max = 260.dp)) {
                                Text(text, color = if (danger) scheme.error else Color.Unspecified)
                                if (note != null) Text(note, fontSize = 11.5.sp, lineHeight = 14.sp, color = scheme.onSurfaceVariant)
                            }
                        },
                        leadingIcon = { Icon(icon, null, Modifier.size(18.dp), tint = if (danger) scheme.error else scheme.onSurfaceVariant) },
                        onClick = {
                            more = false
                            action()
                        },
                    )
                    if (item.readOnlyReason == null) entry("Attach File", Icons.Outlined.AttachFile, action = picker)
                    if (status != null) {
                        HorizontalDivider()
                        if (item.readOnlyReason == null) entry("Stop Tracking Alias", Icons.Outlined.LinkOff, note = "Drops the alias details here. The email and the alias at the relay stay.") { stopTrackingWithUndo(model, item) }
                        when (status) {
                            "active" -> entry("Deactivate Alias", Icons.Outlined.Pause) { runKill(KillMode.DEACTIVATE) }
                            "disabled", "retired" -> entry("Reactivate Alias", Icons.Outlined.PlayArrow) { model.run { model.personas.revive(item); model.changed(); model.message = "Alias reactivated." } }
                            "deleted" -> if (relay?.kind != RelayKind.SIMPLELOGIN) entry("Restore Alias", Icons.Outlined.Restore) { model.run { model.personas.revive(item); model.changed(); model.message = "Alias restored." } }
                        }
                        if (AliasStatus.allows(status, KillMode.DELETE)) when {
                            deleteIsPermanent -> entry("Delete Alias (permanent)", Icons.Outlined.Delete, danger = true, note = "$relayLabel can't bring it back. Mail to it is rejected.") { confirm = KillMode.DELETE }
                            relay?.kind == RelayKind.ADDY -> entry("Delete Alias (restorable)", Icons.Outlined.Delete, danger = true, note = "Mail to it is rejected. Restore it any time.") { runKill(KillMode.DELETE) }
                            else -> entry("Delete Alias", Icons.Outlined.Delete, danger = true, note = "Only recorded here: delete it at $relayLabel yourself.") { runKill(KillMode.DELETE) }
                        }
                        // This relay has no "forget"; it would just do the same as Delete.
                        if (AliasStatus.allows(status, KillMode.FORGET) && relay?.kind != RelayKind.SIMPLELOGIN) entry(
                            "Unlink & Remove (permanent)",
                            Icons.Outlined.PowerSettingsNew,
                            danger = true,
                            note = if (relay?.kind == RelayKind.ADDY) "Removes it from your $relayLabel account for good. The login stays." else "Marks it gone for good here. The login stays.",
                        ) { confirm = KillMode.FORGET }
                    }
                    if (item.type == ItemType.LOGIN) {
                        HorizontalDivider()
                        when (deletion) {
                            null, DeletionStatus.PLANNED -> {
                                // Only built while the menu is open, so the deletion list loads the first time it's needed.
                                val level = remember(item.id) { model.personas.deletionSiteFor(item)?.level }
                                entry(
                                    "Delete Account at Site…",
                                    Icons.Outlined.PersonRemove,
                                    note = level?.let { "${it.label} to delete, per JustDeleteMe. Tracks your request." } ?: "Find the site's deletion page and track your request.",
                                ) { deletingAtSite = true }
                                if (deletion == DeletionStatus.PLANNED) entry("Remove From Deletion To-Do", Icons.Outlined.Close) {
                                    model.run { model.personas.withdrawDeletion(item); model.changed(); model.message = "Took ${item.name} off the deletion to-do list." }
                                }
                            }
                            DeletionStatus.REQUESTED -> {
                                entry("Confirm Account Deleted…", Icons.Outlined.TaskAlt, danger = true, note = "The site has deleted it. Moves this login to the trash.") { confirmingDeletion = true }
                                entry("Withdraw Deletion Request", Icons.Outlined.Close) { withdrawDeletionWithUndo(model, item) }
                            }
                            DeletionStatus.CONFIRMED -> entry("Clear Deletion Record", Icons.Outlined.Close, note = "This login was restored after its account was deleted.") {
                                model.run { model.personas.withdrawDeletion(item); model.changed(); model.message = "Cleared ${item.name}'s deletion record." }
                            }
                        }
                    }
                    HorizontalDivider()
                    entry(
                        "Move to Trash",
                        Icons.Outlined.Delete,
                        danger = true,
                        note = if (status == AliasStatus.ACTIVE) "Also deactivates its alias. Undo brings both back." else null,
                    ) { trashItemWithUndo(model, item, relay?.name) }
                }
            }
        }) {
            when (item.type) {
                ItemType.LOGIN -> {
                    val email = item.loginEmail().orEmpty()
                    val user = item.loginUsername() ?: if (email.isBlank()) item.username.orEmpty() else ""
                    // The order is: where, who, secret, then the extras.
                    item.uris.firstOrNull()?.let { uri ->
                        row {
                            FieldRow("Website", { Text(uri, fontFamily = FontFamily.Monospace, fontSize = 13.sp) }) {
                                SmallIcon(Icons.Outlined.Language, "Open in ${browserLabel(browser)}") {
                                    runCatching { BrowserPlatform.open(uri, browser) }.onFailure { model.message = it.message }
                                }
                            }
                        }
                    }
                    if (email.isNotBlank()) row { CopyField(model, "Email", email, mono = true) }
                    if (user.isNotBlank()) row { CopyField(model, "Username", user, mono = true) }
                    if (!item.password.isNullOrBlank()) row { SecretField(model, "Password", item.password, guard) }
                    item.field(Fields.PASSWORD_HINT)?.takeIf { it.isNotBlank() }?.let { hint ->
                        row { FieldRow("Password Hint", { Text(hint, fontSize = 13.sp) }) }
                    }
                    TwoFactor.of(item.field(Fields.TWO_FACTOR))?.let { method ->
                        row {
                            FieldRow("Two-Step Login", {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    AuthenticatorMark(method, 14.dp)
                                    Spacer(Modifier.width(6.dp))
                                    Text(method.label, fontSize = 13.sp)
                                }
                            })
                        }
                    }
                    if (item.passwordHistory.isNotEmpty()) row { PasswordHistoryField(model, item, guard) }
                    item.totp?.takeIf { it.isNotBlank() }?.let { key -> row { TotpField(model, key, guard) } }
                }
                ItemType.CARD -> {
                    val c = item.card ?: CardData()
                    if (!c.cardholderName.isNullOrBlank()) row { CopyField(model, "Cardholder", c.cardholderName) }
                    if (!c.number.isNullOrBlank()) row { SecretField(model, "Number", c.number, guard, masked = maskCard(c.number)) }
                    val exp = listOf(c.expMonth.orEmpty().padStart(2, '0'), c.expYear.orEmpty().takeLast(2)).filter { it.isNotBlank() && it != "00" }.joinToString("/")
                    if (exp.isNotBlank()) row { CopyField(model, "Expiry", exp, mono = true) }
                    if (!c.code.isNullOrBlank()) row { SecretField(model, "Security Code", c.code, guard) }
                    if (!c.brand.isNullOrBlank()) row { CopyField(model, "Brand", c.brand) }
                }
                ItemType.IDENTITY -> {
                    val i = item.identity ?: IdentityData()
                    val name = listOfNotNull(i.title, i.firstName, i.middleName, i.lastName).filter { it.isNotBlank() }.joinToString(" ")
                    if (name.isNotBlank()) row { CopyField(model, "Full Name", name) }
                    if (!i.email.isNullOrBlank()) row { CopyField(model, "Email", i.email, mono = true) }
                    if (!i.phone.isNullOrBlank()) row { CopyField(model, "Phone", i.phone, mono = true) }
                    val address = listOfNotNull(i.address1, i.address2, i.address3, listOfNotNull(i.city, i.state).filter { it.isNotBlank() }.joinToString(", ").ifBlank { null }, i.postalCode, i.country).filter { it.isNotBlank() }.joinToString(", ")
                    if (address.isNotBlank()) row { CopyField(model, "Address", address) }
                    if (!i.company.isNullOrBlank()) row { CopyField(model, "Company", i.company) }
                    if (!i.username.isNullOrBlank()) row { CopyField(model, "Username", i.username, mono = true) }
                    if (!i.passportNumber.isNullOrBlank()) row { SecretField(model, "Passport", i.passportNumber, guard) }
                    if (!i.licenseNumber.isNullOrBlank()) row { SecretField(model, "Licence", i.licenseNumber, guard) }
                    if (!i.ssn.isNullOrBlank()) row { SecretField(model, "SSN / SIN", i.ssn, guard) }
                }
                ItemType.SECURE_NOTE -> if (recovery) row { RecoveryCodesField(model, item, guard) }
            }
            val notes = item.notes
            if (!recovery && !notes.isNullOrBlank() && (item.type == ItemType.SECURE_NOTE || notes != "Created by SudoPersona.")) {
                row {
                    FieldRow(if (item.type == ItemType.SECURE_NOTE) "Note" else "Notes", { Text(notes, fontFamily = FontFamily.Monospace, fontSize = 13.sp) }) {
                        SmallIcon(Icons.Outlined.ContentCopy, "Copy") { guard { Platform.copySecret(notes, model.clipboardClearSeconds) } }
                    }
                }
            }
            item.attachments.forEach { a ->
                row {
                    FieldRow("Attachment", { Text("${a.fileName}${a.sizeName?.let { " · $it" } ?: ""}", fontSize = 13.sp) }) {
                        SmallIcon(Icons.Outlined.Download, "Save Decrypted Copy") {
                            guard { model.run { saver(a.fileName, model.vault.readAttachment(item, a.id)) } }
                        }
                        SmallIcon(Icons.Outlined.Delete, "Remove Attachment", tint = scheme.error) {
                            model.run { model.vault.removeAttachment(item, a.id); model.changed() }
                        }
                    }
                }
            }
        }

        // the alias details
        AliasRecord(model, item, status, relay?.name, onStopTracking = { stopTrackingWithUndo(model, item) })
        DeletionRecord(model, item, browser, onConfirm = { confirmingDeletion = true })
        EmailChangeReminder(model, item, browser)
        LeakRecord(model, item)
        item.readOnlyReason?.let { Hint("Read-only in SudoVault: $it") }
        movedTo?.let { where ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) {
                    Hint("Moved in a Bitwarden app: it's now in “$where”, not this account's folder. It still belongs here.")
                }
                // Read-only items (passkeys) can't be saved again by this app, so move those in the vault's own apps.
                if (item.readOnlyReason == null) ActionButton(Icons.Outlined.Folder, "Move Back", onClick = onMoveBack)
            }
        }

    }
    if (deletingAtSite) DeleteAtSiteDialog(model, item, browser) { deletingAtSite = false }
    if (confirmingDeletion) ConfirmDeletionDialog(model, item, relay?.name) { confirmingDeletion = false }
    // Only things that can't be undone ask first; everything else runs straight away with Undo.
    confirm?.let { mode ->
        ConfirmDialog(
            if (mode == KillMode.DELETE) "Delete Alias Permanently?" else "Unlink & Remove from $relayLabel?",
            "$aliasText\n\n" + killDescription(mode) + "\n\nThis can't be undone.",
            confirm = if (mode == KillMode.DELETE) "Delete Alias" else "Unlink & Remove",
            onDismiss = { confirm = null },
        ) {
            confirm = null
            runKill(mode)
        }
    }
}

/**
 * Recovery codes as a checklist: hidden until shown (the password re-prompt applies), copied one at a
 * time, ticked once you've used one (it's crossed out, not deleted), and a count of how many are left.
 */
@Composable
private fun RecoveryCodesField(model: AppModel, item: VaultItem, guard: (() -> Unit) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    var shown by remember { mutableStateOf(false) }
    val codes = item.recoveryCodes()
    val used = item.usedRecoveryCodes()
    val left = codes.count { it !in used }
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (codes.isEmpty()) "No codes yet. Edit to paste them, one per line." else "$left of ${codes.size} left",
                fontSize = 12.5.sp,
                color = if (codes.isNotEmpty() && left <= RecoveryCodes.LOW) scheme.error else scheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (codes.isNotEmpty()) SmallIcon(if (shown) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, if (shown) "Hide Codes" else "Show Codes") {
                if (shown) shown = false else guard { shown = true }
            }
        }
        codes.forEachIndexed { i, code ->
            val isUsed = code in used
            Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}.", fontSize = 12.sp, color = scheme.onSurfaceVariant, modifier = Modifier.width(28.dp))
                Text(
                    if (shown) code else "•".repeat(code.length.coerceIn(6, 12)),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    color = if (isUsed) scheme.onSurfaceVariant else scheme.onSurface,
                    textDecoration = if (isUsed) TextDecoration.LineThrough else null,
                    modifier = Modifier.weight(1f),
                )
                if (isUsed) Text("Used", fontSize = 11.5.sp, color = scheme.onSurfaceVariant, modifier = Modifier.padding(end = 4.dp))
                SmallIcon(Icons.Outlined.ContentCopy, "Copy Code (auto-clears)") {
                    guard {
                        Platform.copySecret(code, model.clipboardClearSeconds)
                        model.message = "Code copied; clears in ${model.clipboardClearSeconds}s. Mark it used once the site accepts it."
                    }
                }
                if (item.readOnlyReason == null) SmallIcon(if (isUsed) Icons.AutoMirrored.Outlined.Undo else Icons.Outlined.TaskAlt, if (isUsed) "Mark Unused" else "Mark Used") {
                    model.run {
                        model.personas.setRecoveryCodeUsed(item, code, !isUsed)
                        model.changed()
                    }
                }
            }
        }
    }
}

private fun maskCard(n: String?): String = n?.filter { it.isDigit() }?.takeLast(4)?.let { "•••• •••• •••• $it" } ?: ""

/** "2026-12-04T13:04:34Z" → "2026-12-04 13:04". */
private fun prettyTime(iso: String): String = iso.replace('T', ' ').take(16)

private fun statusTone(status: String): BadgeTone = when (status) {
    "active" -> BadgeTone.OK
    "disabled", "retired" -> BadgeTone.WARN
    "deleted", "forgotten" -> BadgeTone.DANGER
    else -> BadgeTone.NEUTRAL
}

@Composable
private fun CopyField(model: AppModel, label: String, value: String, mono: Boolean = false) {
    FieldRow(label, { Text(value, fontSize = 13.sp, fontFamily = if (mono) FontFamily.Monospace else null) }) {
        SmallIcon(Icons.Outlined.ContentCopy, "Copy ${label.lowercase()}") {
            Platform.copyPlain(value)
            model.message = "$label copied."
        }
    }
}

/** A hidden secret with show and copy icons (both need the persona's master password re-prompt). */
@Composable
private fun SecretField(model: AppModel, label: String, value: String, guard: (() -> Unit) -> Unit, masked: String? = null) {
    var shown by remember { mutableStateOf(false) }
    FieldRow(label, {
        Text(
            if (shown) value else masked ?: "••••••••••••••••••••",
            fontSize = 13.sp,
            fontFamily = FontFamily.Monospace,
            color = if (shown) Color.Unspecified else MaterialTheme.colorScheme.onSurfaceVariant,
            letterSpacing = if (shown) 0.sp else 1.sp,
        )
    }) {
        SmallIcon(if (shown) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, if (shown) "Hide" else "Reveal") {
            if (shown) shown = false else guard { shown = true }
        }
        SmallIcon(Icons.Outlined.ContentCopy, "Copy ${label.lowercase()} (auto-clears)") {
            guard {
                Platform.copySecret(value, model.clipboardClearSeconds)
                model.message = "$label copied; clears in ${model.clipboardClearSeconds}s."
            }
        }
    }
}

/** The current two-step code from the item's authenticator key, with the seconds left. */
@Composable
private fun TotpField(model: AppModel, key: String, guard: (() -> Unit) -> Unit) {
    var now by remember { mutableStateOf(epochSeconds()) }
    LaunchedEffect(key) {
        while (true) {
            delay(1000)
            now = epochSeconds()
        }
    }
    val code = remember(key, now / 30) { model.core.totp(key) }
    if (code == null) {
        FieldRow("2FA Code", { Text("Stored key isn't a valid TOTP key.", fontSize = 13.sp, color = MaterialTheme.colorScheme.error) })
        return
    }
    val remaining = code.periodSeconds - (now % code.periodSeconds).toInt()
    val pretty = if (code.code.length == 6) "${code.code.take(3)} ${code.code.drop(3)}" else code.code
    FieldRow("2FA Code", {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(pretty, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
            Spacer(Modifier.width(8.dp))
            Text("${remaining}s", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }) {
        SmallIcon(Icons.Outlined.ContentCopy, "Copy Code") { guard { Platform.copySecret(code.code, remaining.coerceAtLeast(5)) } }
    }
}

@OptIn(kotlin.time.ExperimentalTime::class)
private fun epochSeconds(): Long = kotlin.time.Clock.System.now().epochSeconds

/* ------------------------------------------------------------------ new login (sign-up) */

/** Which field's maker (username or password) is open below it. */
private enum class GenTarget { USERNAME, PASSWORD }

/** The persona › account labels at the top of item windows. */
@Composable
private fun ContextChips(persona: Persona, account: Account) {
    val c = personaColor(persona)
    val scheme = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.clip(RoundedCornerShape(50))
                .background(lerp(scheme.surface, c, 0.18f))
                .border(1.dp, c, RoundedCornerShape(50))
                .padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PersonaAvatar(persona, 22.dp)
            Spacer(Modifier.width(8.dp))
            Text(persona.name, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
        persona.profileOf(account)?.let { pr ->
            Icon(Icons.Outlined.ChevronRight, null, Modifier.size(16.dp), tint = scheme.onSurfaceVariant)
            Row(
                Modifier.clip(RoundedCornerShape(50))
                    .background(scheme.surfaceContainerHigh)
                    .border(1.dp, scheme.outlineVariant, RoundedCornerShape(50))
                    .padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ProfileAvatar(persona, pr, 22.dp)
                Spacer(Modifier.width(8.dp))
                Text(pr.name, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
        }
        Icon(Icons.Outlined.ChevronRight, null, Modifier.size(16.dp), tint = scheme.onSurfaceVariant)
        Row(
            Modifier.clip(RoundedCornerShape(50))
                .background(scheme.surfaceContainerHigh)
                .border(1.dp, scheme.outlineVariant, RoundedCornerShape(50))
                .padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SiteTile(account.name, 22.dp, site = account.website)
            Spacer(Modifier.width(8.dp))
            Text(account.name, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
    }
}

/** A username box with a "make one" icon. The maker opens right below it. */
@Composable
private fun UsernameWithGenerator(
    model: AppModel,
    value: String,
    onChange: (String) -> Unit,
    website: String,
    open: Boolean,
    onToggle: (Boolean) -> Unit,
    label: String = "Username",
    placeholder: String = "Optional. Only if the site asks for one.",
    /** Offers a username in this persona's style when it has a cover identity. */
    persona: Persona? = null,
) {
    val cover = remember(persona) { persona?.let { model.personas.bios(it).cover } }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        VaultInput(label, value, onChange, placeholder = placeholder, mono = value.isNotEmpty(), trailing = {
            if (cover != null) SmallIcon(Icons.Outlined.Person, "Use ${persona!!.name}'s Username Style") { onChange(cover.suggestUsername()) }
            SmallIcon(Icons.Outlined.AutoAwesome, if (open) "Hide Generator" else "Generate a Username", tint = if (open) MaterialTheme.colorScheme.primary else Color.Unspecified) { onToggle(!open) }
        })
        AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            InlineGenerator(model, GenMode.USERNAME, listOf(GenMode.USERNAME), website, onClose = { onToggle(false) }) {
                onChange(it)
                onToggle(false)
            }
        }
    }
}

/** A password box with show and "make one" icons. The maker opens right below it. */
@Composable
private fun PasswordWithGenerator(
    model: AppModel,
    value: String,
    onChange: (String) -> Unit,
    website: String,
    open: Boolean,
    onToggle: (Boolean) -> Unit,
    startShown: Boolean = false,
    /** Whose password it is. Their name, cover identity and the site make a password weaker if it uses them. */
    persona: Persona? = null,
) {
    var shown by remember { mutableStateOf(startShown) }
    val personal = remember(persona, website) { persona?.let { personalWords(model, it) }.orEmpty() + listOfNotNull(app.sudopersona.core.hostOf(website)?.substringBefore('.')) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        VaultInput("Password", value, onChange, placeholder = "Optional. Leave empty to save without a password", secret = !shown, mono = true, trailing = {
            SmallIcon(if (shown) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, if (shown) "Hide" else "Show") { shown = !shown }
            SmallIcon(Icons.Outlined.AutoAwesome, if (open) "Hide Generator" else "Generate a Password", tint = if (open) MaterialTheme.colorScheme.primary else Color.Unspecified) { onToggle(!open) }
        })
        StrengthBar(value, userInputs = personal)
        AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            InlineGenerator(model, GenMode.PASSWORD, listOf(GenMode.PASSWORD, GenMode.PASSPHRASE), website, onClose = { onToggle(false) }) {
                onChange(it)
                shown = true
                onToggle(false)
            }
        }
    }
}

/** Words anyone who knows [p] would try first: its name, and its cover identity's name, handle, city and birth year. */
private fun personalWords(model: AppModel, p: Persona): List<String> {
    val c = model.personas.bios(p).cover
    return (p.name.split(Regex("\\s+")) + listOfNotNull(c?.firstName, c?.lastName, c?.handle, c?.city, c?.birthDate?.take(4)) + p.profiles.map { it.name })
        .map { it.trim() }.filter { it.length >= 3 }
}

private const val PASSWORD_HINT_PLACEHOLDER = "Optional. A reminder only you'd understand, never the password"

/** Saves that two-step sign-in is turned on at the site. Nothing is set up here; it's just a note. "" means off or unknown. */
@Composable
private fun TwoStepSelect(value: String, onPick: (String) -> Unit) {
    VaultSelect(
        "Two-Step Login",
        listOf("") + TwoFactor.entries.map { it.id },
        value,
        { id -> TwoFactor.of(id)?.label ?: "Off / Not Set Up" },
    ) { onPick(it) }
}

@Composable
private fun NewLoginDialog(model: AppModel, p: Persona, account: Account, onClose: () -> Unit) {
    var site by remember { mutableStateOf(account.website) }
    var name by remember { mutableStateOf("") }
    var manual by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf(runCatching { model.core.generators.password(model.personas.passwordOptions) }.getOrDefault("")) }
    var hint by remember { mutableStateOf("") }
    var twoStep by remember { mutableStateOf("") }
    var force by remember { mutableStateOf(false) }
    var gen by remember { mutableStateOf<GenTarget?>(null) }
    val relay = model.personas.relayFor(p, account)
    val needsManual = relay == null || relay.kind == RelayKind.MANUAL
    val scheme = MaterialTheme.colorScheme
    val save = {
        model.run {
            val r = model.personas.signup(p, account, site, name, password, force, manual.takeIf { needsManual }, username, passwordHint = hint, twoFactor = TwoFactor.of(twoStep))
            model.recordSignup(p)
            model.changed()
            Platform.copyPlain(r.aliasEmail)
            model.message = "Saved ${r.item.name}. ${r.aliasEmail} copied."
            onClose()
        }
    }

    VaultDialog(
        title = "New Login",
        onDismiss = onClose,
        dirty = site != account.website || listOf(name, manual, username, hint).any { it.isNotBlank() },
        actions = { DialogPrimary(if (needsManual) "Save Login" else "Mint Alias & Save", enabled = !model.busy, onClick = save) },
    ) {
        ContextChips(p, account)
        remember { model.signupTimingWarning(p, account) }?.let { Text(it, fontSize = 13.sp, color = scheme.error) }
        VaultInput("Website", site, { site = it }, placeholder = "example.com or https://example.com/signup", keyboard = KeyboardType.Uri)
        VaultInput("Item Name", name, { name = it }, placeholder = "Optional. Defaults to the domain.")
        if (needsManual) {
            VaultInput("Email", manual, { manual = it }, placeholder = "you@example.com", keyboard = KeyboardType.Email, mono = manual.isNotEmpty())
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Email", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                        .background(scheme.surfaceContainerLowest)
                        .border(1.dp, scheme.outlineVariant, RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.AlternateEmail, null, Modifier.size(16.dp), tint = scheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text("A new ${relay!!.name} alias is minted when you save", fontSize = 14.sp, color = scheme.onSurfaceVariant)
                }
            }
        }
        UsernameWithGenerator(model, username, { username = it }, site, gen == GenTarget.USERNAME, { gen = if (it) GenTarget.USERNAME else null }, persona = p)
        PasswordWithGenerator(model, password, { password = it }, site, gen == GenTarget.PASSWORD, { gen = if (it) GenTarget.PASSWORD else null }, persona = p)
        VaultInput("Password Hint", hint, { hint = it }, placeholder = PASSWORD_HINT_PLACEHOLDER)
        TwoStepSelect(twoStep) { twoStep = it }
        Column { VaultCheck(force, "Allow a second account on the same site") { force = it } }
        Text(
            if (needsManual) "SudoVault saves the login and its password to “${p.accountFolder(account)}”. ${(p.profileOf(account)?.name ?: p.name)} has no email relay, so type the address you use for this site."
            else "SudoVault mints a unique ${relay!!.name} alias, generates the password on this device and saves both to “${p.accountFolder(account)}”. ${relay.name} ${if (relay.hideSite) "sees neither the site nor the persona" else "sees the domain, never the persona"}.",
            fontSize = 12.sp,
            color = scheme.onSurfaceVariant,
        )
    }
}

/* ------------------------------------------------------------------ item editor (all kinds) */

@Composable
private fun ItemEditor(model: AppModel, persona: Persona, account: Account, start: VaultItem, onClose: () -> Unit) {
    var name by remember { mutableStateOf(start.name) }
    var notes by remember { mutableStateOf(start.notes.orEmpty()) }
    var email by remember { mutableStateOf(start.loginEmail().orEmpty()) }
    var username by remember { mutableStateOf(start.loginUsername() ?: if (start.loginEmail() == null) start.username.orEmpty() else "") }
    var password by remember { mutableStateOf(start.password.orEmpty()) }
    var website by remember { mutableStateOf(start.uris.firstOrNull().orEmpty()) }
    var totp by remember { mutableStateOf(start.totp.orEmpty()) }
    var hint by remember { mutableStateOf(start.field(Fields.PASSWORD_HINT).orEmpty()) }
    var twoStep by remember { mutableStateOf(start.twoFactor()?.id.orEmpty()) }
    var passkeyElsewhere by remember { mutableStateOf(start.field(Fields.PASSKEY) == "elsewhere") }
    var card by remember { mutableStateOf(start.card ?: CardData()) }
    var identity by remember { mutableStateOf(start.identity ?: IdentityData()) }
    var gen by remember { mutableStateOf<GenTarget?>(null) }
    val isNew = start.id == null
    val cover = remember(persona) { model.personas.bios(persona).cover }

    val save = {
        model.run {
            val trimmed = { s: String -> s.trim().ifEmpty { null } }
            val isLogin = start.type == ItemType.LOGIN
            val base = if (isLogin) {
                start.withField(Fields.EMAIL, trimmed(email)).withField(Fields.PASSWORD_HINT, checkedPasswordHint(hint, password))
                    .withField(Fields.TWO_FACTOR, twoStep.ifEmpty { null })
                    .withField(Fields.PASSKEY, if (passkeyElsewhere) "elsewhere" else null)
            } else start
            val item = base.copy(
                name = name.trim(),
                notes = trimmed(notes),
                // The vault has one username box: the username if there is one, or else the email (for autofill).
                username = if (isLogin) trimmed(username) ?: trimmed(email) else start.username,
                password = if (isLogin) password.ifEmpty { null } else start.password,
                uris = if (isLogin) listOfNotNull(trimmed(website)?.let { app.sudopersona.core.normalizeSite(it).uri }) else start.uris,
                totp = if (isLogin) trimmed(totp) else start.totp,
                card = if (start.type == ItemType.CARD) card else start.card,
                identity = if (start.type == ItemType.IDENTITY) identity else start.identity,
            )
            model.personas.saveItem(persona, account, item)
            model.changed()
            onClose()
        }
    }

    VaultDialog(
        title = if (isNew) "New ${if (start.isRecoveryCodes()) "Recovery Codes" else start.type.label}" else "Edit ${start.name}",
        onDismiss = onClose,
        dirty = name != start.name || notes != start.notes.orEmpty() || password != start.password.orEmpty() ||
            email != start.loginEmail().orEmpty() || website != start.uris.firstOrNull().orEmpty() || totp != start.totp.orEmpty() ||
            username != (start.loginUsername() ?: if (start.loginEmail() == null) start.username.orEmpty() else "") || twoStep != start.twoFactor()?.id.orEmpty() ||
            hint != start.field(Fields.PASSWORD_HINT).orEmpty() || card != (start.card ?: CardData()) || identity != (start.identity ?: IdentityData()),
        actions = { DialogPrimary(if (isNew) "Create ${if (start.isRecoveryCodes()) "Recovery Codes" else start.type.label}" else "Save", enabled = !model.busy, onClick = save) },
    ) {
        ContextChips(persona, account)
        VaultInput("Name", name, { name = it }, placeholder = when (start.type) {
            ItemType.CARD -> "e.g. Example Bank Travel Visa"
            ItemType.IDENTITY -> "e.g. Banking KYC profile"
            ItemType.SECURE_NOTE -> "e.g. Recovery codes"
            ItemType.LOGIN -> "e.g. Online banking"
        })
        when (start.type) {
            ItemType.LOGIN -> {
                VaultInput("Website", website, { website = it }, placeholder = "example.com", keyboard = KeyboardType.Uri)
                VaultInput("Email", email, { email = it }, placeholder = "you@example.com", keyboard = KeyboardType.Email, mono = email.isNotEmpty())
                UsernameWithGenerator(model, username, { username = it }, website, gen == GenTarget.USERNAME, { gen = if (it) GenTarget.USERNAME else null }, persona = persona)
                PasswordWithGenerator(model, password, { password = it }, website, gen == GenTarget.PASSWORD, { gen = if (it) GenTarget.PASSWORD else null }, persona = persona)
                VaultInput("Password Hint", hint, { hint = it }, placeholder = PASSWORD_HINT_PLACEHOLDER)
                TwoStepSelect(twoStep) { twoStep = it }
                Column { VaultCheck(passkeyElsewhere, "Passkey set up elsewhere (phone, security key or another app)") { passkeyElsewhere = it } }
                VaultInput("Authenticator Key", totp, { totp = it }, secret = true, mono = true, placeholder = "Optional. JBSWY3DP… or otpauth://…")
            }
            ItemType.CARD -> {
                VaultInput("Cardholder Name", card.cardholderName.orEmpty(), { card = card.copy(cardholderName = it) }, trailing = cover?.let { c ->
                    @Composable { SmallIcon(Icons.Outlined.Person, "Use ${persona.name}'s Cover Name") { card = card.copy(cardholderName = c.fullName) } }
                })
                VaultInput("Brand", card.brand.orEmpty(), { card = card.copy(brand = it) }, placeholder = "e.g. Visa")
                VaultInput("Number", card.number.orEmpty(), { card = card.copy(number = it) }, secret = true, mono = true, keyboard = KeyboardType.Number)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.weight(1f)) { VaultInput("Exp. Month", card.expMonth.orEmpty(), { card = card.copy(expMonth = it) }, placeholder = "MM", mono = true, keyboard = KeyboardType.Number) }
                    Box(Modifier.weight(1f)) { VaultInput("Exp. Year", card.expYear.orEmpty(), { card = card.copy(expYear = it) }, placeholder = "YYYY", mono = true, keyboard = KeyboardType.Number) }
                    Box(Modifier.weight(1f)) { VaultInput("Security Code", card.code.orEmpty(), { card = card.copy(code = it) }, secret = true, mono = true, keyboard = KeyboardType.Number) }
                }
            }
            ItemType.IDENTITY -> {
                if (cover != null) DialogGhost("Fill From ${persona.name}'s Cover Identity") {
                    identity = identity.copy(
                        firstName = cover.firstName,
                        lastName = cover.lastName.ifBlank { null },
                        city = cover.city.ifBlank { identity.city },
                        state = cover.region.ifBlank { identity.state },
                        country = cover.country.ifBlank { identity.country },
                        username = identity.username?.takeIf { it.isNotBlank() } ?: cover.suggestUsername(),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.weight(0.6f)) { VaultInput("Title", identity.title.orEmpty(), { identity = identity.copy(title = it) }, placeholder = "Mx") }
                    Box(Modifier.weight(1f)) { VaultInput("First Name", identity.firstName.orEmpty(), { identity = identity.copy(firstName = it) }) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.weight(1f)) { VaultInput("Middle Name", identity.middleName.orEmpty(), { identity = identity.copy(middleName = it) }) }
                    Box(Modifier.weight(1f)) { VaultInput("Last Name", identity.lastName.orEmpty(), { identity = identity.copy(lastName = it) }) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.weight(1f)) { VaultInput("Email", identity.email.orEmpty(), { identity = identity.copy(email = it) }, keyboard = KeyboardType.Email) }
                    Box(Modifier.weight(1f)) { VaultInput("Phone", identity.phone.orEmpty(), { identity = identity.copy(phone = it) }, keyboard = KeyboardType.Phone) }
                }
                VaultInput("Address Line 1", identity.address1.orEmpty(), { identity = identity.copy(address1 = it) })
                VaultInput("Address Line 2", identity.address2.orEmpty(), { identity = identity.copy(address2 = it) })
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.weight(1f)) { VaultInput("City", identity.city.orEmpty(), { identity = identity.copy(city = it) }) }
                    Box(Modifier.weight(1f)) { VaultInput("State / Province", identity.state.orEmpty(), { identity = identity.copy(state = it) }) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.weight(1f)) { VaultInput("Postal Code", identity.postalCode.orEmpty(), { identity = identity.copy(postalCode = it) }) }
                    Box(Modifier.weight(1f)) { VaultInput("Country", identity.country.orEmpty(), { identity = identity.copy(country = it) }) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.weight(1f)) { VaultInput("Company", identity.company.orEmpty(), { identity = identity.copy(company = it) }) }
                    Box(Modifier.weight(1f)) { VaultInput("Username", identity.username.orEmpty(), { identity = identity.copy(username = it) }) }
                }
                VaultInput("Passport Number", identity.passportNumber.orEmpty(), { identity = identity.copy(passportNumber = it) }, secret = true, mono = true)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.weight(1f)) { VaultInput("Licence Number", identity.licenseNumber.orEmpty(), { identity = identity.copy(licenseNumber = it) }, secret = true, mono = true) }
                    Box(Modifier.weight(1f)) { VaultInput("SSN / SIN", identity.ssn.orEmpty(), { identity = identity.copy(ssn = it) }, secret = true, mono = true) }
                }
            }
            ItemType.SECURE_NOTE -> Unit
        }
        VaultInput(
            if (start.isRecoveryCodes()) "Codes (one per line)" else if (start.type == ItemType.SECURE_NOTE) "Note" else "Notes",
            notes,
            { notes = it },
            placeholder = if (start.isRecoveryCodes()) "Paste the codes the site gave you" else if (start.type == ItemType.SECURE_NOTE) "Recovery codes, account numbers, answers…" else "Optional",
            mono = true,
            minLines = if (start.type == ItemType.SECURE_NOTE) 6 else 2,
        )
        if (isNew) Text("Files can be attached after saving.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The site whose icon an account shows: its own website, or else its first login's. */
private fun accountSite(account: Account, items: List<VaultItem>): String? =
    account.website.ifBlank { null } ?: items.firstOrNull { it.type == ItemType.LOGIN && it.uris.isNotEmpty() }?.uris?.first()
