package app.sudopersona.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Done
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sudopersona.persona.ExportOptions
import app.sudopersona.persona.ImportTarget
import app.sudopersona.persona.NO_FOLDER
import app.sudopersona.persona.Persona
import app.sudopersona.persona.RelayCheckSettings
import app.sudopersona.persona.defaultImportTarget
import app.sudopersona.persona.planAccounts
import app.sudopersona.persona.summaryFileName

/* ------------------------------------------------------------------ import existing vault items */

/**
 * Import: one row for each vault folder the app doesn't look after yet. Each folder becomes a
 * profile (you pick the name) in a persona (an existing one if the name matches), with one
 * account for each website.
 */
@Composable
internal fun ImportDialog(model: AppModel, onClose: () -> Unit) {
    // Read once when the window opens, so a sync or relay check in the background can't undo what you typed.
    val sources = remember { model.personas.importSources() }
    val existing = model.personas.personas
    val targets = remember(sources) { mutableStateListOf<ImportTarget>().apply { addAll(sources.map { defaultImportTarget(it, existing) }) } }
    val scheme = MaterialTheme.colorScheme
    val chosen = sources.indices.filter { targets[it].include }
    val itemCount = chosen.sumOf { sources[it].items.size }
    val running = model.importProgress != null

    VaultDialog(
        "Import from Bitwarden",
        onDismiss = { if (!running) onClose() },
        actions = {
            DialogGhost("Cancel") { if (!running) onClose() }
            DialogPrimary(
                model.importProgress ?: "Import $itemCount Item${if (itemCount == 1) "" else "s"}",
                enabled = itemCount > 0 && !model.busy && chosen.all { targets[it].persona.isNotBlank() && targets[it].profile.isNotBlank() },
            ) { model.importFolders(sources.zip(targets)) { onClose() } }
        },
    ) {
        if (sources.isEmpty()) {
            Text("Everything in this vault is already in a persona. Nothing to import.", fontSize = 14.sp, color = scheme.onSurfaceVariant)
            return@VaultDialog
        }
        Text(
            "Each Bitwarden folder becomes a profile inside a persona, and each website in it becomes an account. " +
                "Items are moved into the new folders, so they stay readable in every Bitwarden app. Nothing is deleted; folders the import empties are removed.",
            fontSize = 13.sp,
            color = scheme.onSurfaceVariant,
        )
        Text(
            "Type an existing persona's name to add to it. Imported logins have no alias recorded yet: the Audit tab lists them, and Track This Email records each one's current email.",
            fontSize = 12.sp,
            color = scheme.onSurfaceVariant,
        )
        sources.forEachIndexed { i, source ->
            val t = targets[i]
            HorizontalDivider(color = scheme.outlineVariant)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(t.include, { targets[i] = t.copy(include = it) }, modifier = Modifier.size(32.dp))
                Spacer(Modifier.width(6.dp))
                Column(Modifier.weight(1f)) {
                    Text(source.folderName, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, fontFamily = if (source.folderId == null) null else FontFamily.Monospace)
                    val accounts = remember(source) { planAccounts(source.items).size }
                    Text(
                        "${source.logins} login${if (source.logins == 1) "" else "s"}, ${source.items.size - source.logins} other item${if (source.items.size - source.logins == 1) "" else "s"} → $accounts account${if (accounts == 1) "" else "s"}",
                        fontSize = 12.sp,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
            if (t.include) {
                Row(Modifier.padding(start = 38.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        val match = existing.firstOrNull { it.name.equals(t.persona.trim(), ignoreCase = true) }
                        VaultInput(if (match != null) "Persona (existing)" else "Persona (new)", t.persona, { targets[i] = t.copy(persona = it.take(40)) })
                    }
                    Column(Modifier.weight(1f)) {
                        VaultInput("Profile", t.profile, { targets[i] = t.copy(profile = it.take(60)) })
                    }
                }
            }
        }
        if (sources.any { it.folderId == null }) {
            Text("$NO_FOLDER holds items that aren't in any Bitwarden folder.", fontSize = 12.sp, color = scheme.onSurfaceVariant)
        }
    }
}

/* ------------------------------------------------------------------ export a persona */

/** Export a persona: look at its summary, then copy it or save it as a Markdown file. */
@Composable
internal fun ExportDialog(model: AppModel, persona: Persona, onClose: () -> Unit) {
    var options by remember { mutableStateOf(ExportOptions()) }
    val text = remember(options, model.revision) { model.personaSummary(persona, options) }
    val saver = rememberFileSaver { saved -> if (saved) model.message = "Saved ${persona.name}'s summary." }
    val scheme = MaterialTheme.colorScheme
    VaultDialog(
        "Export ${persona.name}",
        onClose,
        actions = {
            DialogGhost("Copy") {
                app.sudopersona.platform.Platform.copyPlain(text)
                model.message = "Copied ${persona.name}'s summary."
            }
            DialogPrimary("Save as File…") { saver(summaryFileName(persona), text.encodeToByteArray()) }
        },
    ) {
        Text(
            "A readable summary of ${persona.name}: profiles, accounts, logins, aliases and their status, and the real info linked to them. " +
                "It never includes passwords, 2FA keys, card numbers, recovery codes or notes.",
            fontSize = 13.sp,
            color = scheme.onSurfaceVariant,
        )
        Column {
            VaultCheck(options.usernames, "Include usernames and login emails") { options = options.copy(usernames = it) }
            VaultCheck(options.bios, "Include bios") { options = options.copy(bios = it) }
            VaultCheck(options.messaging, "Include messaging identities (Signal, SimpleX, Matrix)") { options = options.copy(messaging = it) }
            VaultCheck(options.realInfo, "Include real info (labels and hints like ••42 only)") { options = options.copy(realInfo = it) }
        }
        Panel(Modifier.fillMaxWidth()) {
            Text(text, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, lineHeight = 16.sp)
        }
        Text("Anyone with this file can see which sites and aliases belong to ${persona.name}. Keep it somewhere private.", fontSize = 12.sp, color = scheme.onSurfaceVariant)
    }
}

/* ------------------------------------------------------------------ alias status from the relay (Audit tab) */

/** The Relay Status box: when it last checked, Check Now, the automatic-check switch, and Update Vault to Match. */
@Composable
internal fun RelayStatusPanel(model: AppModel) {
    val relays = model.personas.checkableRelays()
    val check = model.personas.relayCheck
    val drifts = model.personas.aliasDrifts()
    val scheme = MaterialTheme.colorScheme
    Panel(Modifier.fillMaxWidth(), padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.CloudSync, null, Modifier.size(20.dp), tint = scheme.onSurfaceVariant)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Alias Status from Relays", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(
                    when {
                        relays.isEmpty() -> "No login here uses an Addy.io or SimpleLogin relay with an API token, so there's nothing to check."
                        model.checkingRelays -> "Checking ${relays.joinToString { it.name }}…"
                        check == null -> "Not checked yet. Asks ${relays.joinToString { it.name }} whether each alias is still active and who has mailed it, and flags any that differ from the vault or got mail from someone other than their site."
                        else -> "Checked ${relays.joinToString { it.name }} at ${check.checkedAt.take(16).replace('T', ' ')} UTC. " +
                            if (drifts.isEmpty()) "Every alias matches." else "${drifts.size} differ from the vault."
                    },
                    fontSize = 12.5.sp,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
        if (relays.isNotEmpty()) {
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton(Icons.Outlined.Sync, if (check == null) "Check Relays Now" else "Check Again") { model.checkRelaysNow() }
                if (drifts.isNotEmpty()) ActionButton(Icons.Outlined.Done, "Update Vault to Match (${drifts.size})") { model.acceptRelayStatus() }
                Spacer(Modifier.weight(1f))
                Text("Every ${RelayCheckSettings.EVERY_HOURS} hours", fontSize = 12.5.sp, color = scheme.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
                Switch(checked = model.relayCheckPrefs.auto, onCheckedChange = { model.setRelayCheckAuto(it) })
            }
            Text(
                "Only the profile on screen is checked, and only while it's unlocked. Update Vault to Match records the relay's status on those logins; nothing is changed at the relay. To turn an alias back on instead, open its login.",
                fontSize = 11.5.sp,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}
