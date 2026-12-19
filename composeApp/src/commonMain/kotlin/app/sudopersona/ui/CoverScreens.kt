package app.sudopersona.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cake
import androidx.compose.material.icons.outlined.Casino
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sudopersona.persona.CoverGenerator
import app.sudopersona.persona.CoverIdentity
import app.sudopersona.persona.Persona
import app.sudopersona.persona.UsernameStyle
import app.sudopersona.platform.Platform
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

@OptIn(ExperimentalTime::class)
private fun today(): String = Clock.System.now().toString().take(10)

/**
 * "Cover Identity" in the persona panel: the persona's made-up name, birthday, city and username
 * style, plus a username idea to copy. If there's none yet, you can make one.
 */
@Composable
internal fun CoverIdentitySection(model: AppModel, p: Persona, cover: CoverIdentity?) {
    val scheme = MaterialTheme.colorScheme
    var editing by remember { mutableStateOf<CoverIdentity?>(null) }
    var suggestion by remember(cover) { mutableStateOf(cover?.suggestUsername()) }
    editing?.let { start -> CoverIdentityDialog(model, p, start, isNew = cover == null) { editing = null } }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionLabel("Cover Identity", Modifier.weight(1f).padding(start = 2.dp))
            if (cover != null) SmallIcon(Icons.Outlined.Edit, "Edit Cover Identity") { editing = cover }
            else SmallIcon(Icons.Outlined.Casino, "Generate Cover Identity") { editing = model.personas.generateCover(p) }
        }
        if (cover == null) {
            Text(
                "No cover identity yet. Generate a name, birthday, city and username style for ${p.name}; the audit then flags accounts that don't match.",
                fontSize = 12.5.sp,
                color = scheme.onSurfaceVariant,
            )
            return@Column
        }
        InfoLine(Icons.Outlined.Person, "Name", cover.fullName)
        if (cover.birthDate.isNotBlank()) {
            InfoLine(Icons.Outlined.Cake, "Born", cover.birthDate + (cover.ageOn(today())?.let { " · age $it" } ?: ""))
        }
        if (cover.place.isNotBlank()) InfoLine(Icons.Outlined.Place, "Lives In", cover.place)
        InfoLine(Icons.Outlined.AlternateEmail, "Usernames", suggestion.orEmpty()) {
            SmallIcon(Icons.Outlined.Refresh, "Another Username") { suggestion = cover.suggestUsername() }
            SmallIcon(Icons.Outlined.ContentCopy, "Copy Username") {
                suggestion?.let { Platform.copyPlain(it) }
                model.message = "Username copied."
            }
        }
        Text(cover.usernameStyle.label, fontSize = 11.5.sp, color = scheme.onSurfaceVariant)
    }
}

/** Change a cover identity, or check a new one. The dice button makes a new one but keeps the country and style you picked. */
@Composable
private fun CoverIdentityDialog(model: AppModel, p: Persona, start: CoverIdentity, isNew: Boolean, onClose: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    var c by remember { mutableStateOf(start) }
    var confirmRemove by remember { mutableStateOf(false) }
    val reroll = {
        c = model.personas.generateCover(
            p,
            country = c.country.takeIf { it in CoverGenerator.countries },
            style = c.usernameStyle,
        )
    }
    VaultDialog(
        title = if (isNew) "Cover Identity for ${p.name}" else "Edit ${p.name}'s Cover Identity",
        onDismiss = onClose,
        dirty = !isNew && c != start,
        actions = {
            if (!isNew) DialogGhost("Remove", danger = true) { confirmRemove = true }
            DialogGhost("Randomize") { reroll() }
            DialogPrimary("Save", enabled = !model.busy) {
                model.run {
                    model.personas.saveCoverIdentity(p, c)
                    model.changed()
                    onClose()
                    model.message = "Cover identity saved."
                }
            }
        },
    ) {
        Text(
            "Use these details whenever a site asks, so every account of ${p.name} tells the same story. " +
                "Saved encrypted in your vault. The audit flags identities, cards, usernames and date-of-birth fields that don't match.",
            fontSize = 13.sp,
            color = scheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f)) { VaultInput("First Name", c.firstName, { c = c.copy(firstName = it) }) }
            Box(Modifier.weight(1f)) { VaultInput("Last Name", c.lastName, { c = c.copy(lastName = it) }) }
        }
        VaultInput("Date of Birth", c.birthDate, { c = c.copy(birthDate = it) }, placeholder = "YYYY-MM-DD", mono = true)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f)) { VaultInput("City", c.city, { c = c.copy(city = it) }) }
            Box(Modifier.weight(1f)) { VaultInput("State / Province", c.region, { c = c.copy(region = it) }) }
        }
        VaultSelect(
            "Country",
            CoverGenerator.countries + listOf("Other"),
            if (c.country.isBlank()) null else c.country.takeIf { it in CoverGenerator.countries } ?: "Other",
            { it },
        ) { picked ->
            if (picked == "Other") c = c.copy(country = "")
            else if (picked != c.country) {
                val place = model.personas.generateCover(p, country = picked, style = c.usernameStyle)
                c = c.copy(city = place.city, region = place.region, country = place.country)
            }
        }
        if (c.country !in CoverGenerator.countries) {
            VaultInput(null, c.country, { c = c.copy(country = it) }, placeholder = "Country")
        }
        VaultSelect("Username Style", UsernameStyle.entries, c.usernameStyle, { it.label }) { c = c.copy(usernameStyle = it) }
        if (c.usernameStyle == UsernameStyle.HANDLE) {
            VaultInput("Handle", c.handle, { c = c.copy(handle = it) }, placeholder = "e.g. quietfox", mono = true, trailing = {
                SmallIcon(Icons.Outlined.Casino, "New Handle") { c = c.copy(handle = CoverGenerator.handle()) }
            })
        }
        Text(
            "Example: ${runCatching { c.validated().suggestUsername() }.getOrElse { "-" }}",
            fontSize = 12.5.sp,
            color = scheme.onSurfaceVariant,
        )
    }
    if (confirmRemove) ConfirmDialog(
        "Remove ${p.name}'s cover identity?",
        "The audit stops checking ${p.name}'s accounts against it. Your accounts aren't changed.",
        confirm = "Remove",
        onDismiss = { confirmRemove = false },
    ) {
        confirmRemove = false
        model.run {
            model.personas.saveCoverIdentity(p, null)
            model.changed()
            onClose()
            model.message = "Cover identity removed."
        }
    }
}
